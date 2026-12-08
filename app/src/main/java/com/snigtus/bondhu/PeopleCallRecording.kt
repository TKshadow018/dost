package com.snigtus.dost

import android.content.Context
import android.media.AudioFormat
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.webrtc.audio.JavaAudioDeviceModule
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val CALL_RECORDING_SAMPLE_RATE = 8_000
internal const val MAX_CALL_RECORDING_SECONDS = 60 * 60

internal fun canRequestCallRecording(
    isPremium: Boolean,
    contactConsent: Boolean,
    callConsent: Boolean
): Boolean = isPremium && contactConsent && callConsent

internal fun downsampleAudioToMono8k(
    data: ByteArray,
    audioFormat: Int,
    channelCount: Int,
    sampleRate: Int
): ByteArray {
    require(channelCount in 1..2)
    require(sampleRate >= CALL_RECORDING_SAMPLE_RATE)
    val bytesPerSample = when (audioFormat) {
        AudioFormat.ENCODING_PCM_16BIT -> 2
        AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> throw IOException("The device returned an unsupported call recording format.")
    }
    val inputFrames = data.size / (bytesPerSample * channelCount)
    if (inputFrames == 0) return ByteArray(0)
    val outputFrames = inputFrames * CALL_RECORDING_SAMPLE_RATE / sampleRate
    val input = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    val output = ByteBuffer.allocate(outputFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
    repeat(outputFrames) { outputIndex ->
        val sourceFrame = (outputIndex * sampleRate / CALL_RECORDING_SAMPLE_RATE).coerceAtMost(inputFrames - 1)
        val sourceIndex = sourceFrame * channelCount
        val monoSample = when (audioFormat) {
            AudioFormat.ENCODING_PCM_16BIT -> {
                var sum = 0
                repeat(channelCount) { channel -> sum += input.getShort((sourceIndex + channel) * 2).toInt() }
                (sum / channelCount).toShort()
            }
            else -> {
                var sum = 0f
                repeat(channelCount) { channel -> sum += input.getFloat((sourceIndex + channel) * 4) }
                (sum / channelCount).coerceIn(-1f, 1f).times(Short.MAX_VALUE).roundToInt().toShort()
            }
        }
        output.putShort(monoSample)
    }
    return output.array()
}

internal class PeopleCallRecording(
    context: Context,
    callId: String
) {
    private val directory = File(context.applicationContext.filesDir, "call-recordings").apply {
        if (!exists() && !mkdirs()) throw IOException("Could not create the private call-recordings folder.")
    }
    private val safeCallId = callId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100)
    private val localAudioFile = File(directory, ".$safeCallId.local.tmp")
    private val remoteAudioFile = File(directory, ".$safeCallId.remote.tmp")
    private val recordingFile = File(directory, "$safeCallId.wav")
    private val startedAtNanos = System.nanoTime()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "PeopleCallRecording").apply { isDaemon = true }
    }
    private val lock = Any()
    private val localAudio = RandomAccessFile(localAudioFile, "rw")
    private val remoteAudio = RandomAccessFile(remoteAudioFile, "rw")
    private var closed = false
    private var finishResult: CompletableFuture<File>? = null
    private var recordingError: IOException? = null

    init {
        localAudio.setLength(0)
        remoteAudio.setLength(0)
    }

    fun appendLocal(samples: JavaAudioDeviceModule.AudioSamples) = enqueue(samples, local = true)

    fun appendRemote(samples: JavaAudioDeviceModule.AudioSamples) = enqueue(samples, local = false)

    private fun enqueue(samples: JavaAudioDeviceModule.AudioSamples, local: Boolean) {
        val data = samples.data.copyOf()
        val audioFormat = samples.audioFormat
        val channelCount = samples.channelCount
        val sampleRate = samples.sampleRate
        val capturedAtNanos = System.nanoTime()
        synchronized(lock) {
            if (closed) return
            executor.execute {
                try {
                    writeSamples(data, audioFormat, channelCount, sampleRate, capturedAtNanos, local)
                } catch (error: Exception) {
                    recordingError = error as? IOException
                        ?: IOException("Call audio could not be recorded.", error)
                    Log.e(TAG, "Could not write call recording audio.", error)
                }
            }
        }
    }

    private fun writeSamples(
        data: ByteArray,
        audioFormat: Int,
        channelCount: Int,
        sampleRate: Int,
        capturedAtNanos: Long,
        local: Boolean
    ) {
        if (recordingError != null) return
        val pcm = downsampleAudioToMono8k(data, audioFormat, channelCount, sampleRate)
        val sampleCount = pcm.size / 2
        if (sampleCount == 0) return
        val elapsedNanos = (capturedAtNanos - startedAtNanos).coerceAtLeast(0L)
        val capturedEndFrame = elapsedNanos * CALL_RECORDING_SAMPLE_RATE / 1_000_000_000L
        val startFrame = (capturedEndFrame - sampleCount).coerceAtLeast(0L)
        if (startFrame >= MAX_CALL_RECORDING_SECONDS.toLong() * CALL_RECORDING_SAMPLE_RATE) return
        val frameCount = min(
            sampleCount.toLong(),
            MAX_CALL_RECORDING_SECONDS.toLong() * CALL_RECORDING_SAMPLE_RATE - startFrame
        ).toInt()
        val target = if (local) localAudio else remoteAudio
        target.seek(startFrame * 2)
        target.write(pcm, 0, frameCount * 2)
    }

    suspend fun finish(): File = withContext(Dispatchers.IO) {
        val result = synchronized(lock) {
            finishResult ?: CompletableFuture<File>().also { future ->
                closed = true
                executor.execute {
                    try {
                        future.complete(buildRecording())
                    } catch (error: Exception) {
                        future.completeExceptionally(error)
                    }
                }
                executor.shutdown()
                finishResult = future
            }
        }
        result.get()
    }

    private fun buildRecording(): File {
        try {
            recordingError?.let { throw IOException("Call recording stopped because audio capture failed.", it) }
            localAudio.fd.sync()
            remoteAudio.fd.sync()
            val localBytes = localAudio.length().coerceAtMost(
                MAX_CALL_RECORDING_SECONDS.toLong() * CALL_RECORDING_SAMPLE_RATE * 2
            )
            val remoteBytes = remoteAudio.length().coerceAtMost(
                MAX_CALL_RECORDING_SECONDS.toLong() * CALL_RECORDING_SAMPLE_RATE * 2
            )
            if (localBytes == 0L || remoteBytes == 0L) {
                throw IOException("Call recording needs audio from both participants.")
            }
            val frameCount = max(localBytes, remoteBytes) / 2
            val dataSize = Math.multiplyExact(frameCount, 4L)
            if (dataSize > Int.MAX_VALUE - 36L) {
                throw IOException("The call recording is too large to save.")
            }
            writeWaveFile(frameCount.toInt(), dataSize.toInt())
            return recordingFile
        } catch (error: Exception) {
            recordingFile.delete()
            throw if (error is IOException) error else IOException("Could not save the call recording.", error)
        } finally {
            runCatching { localAudio.close() }
            runCatching { remoteAudio.close() }
            localAudioFile.delete()
            remoteAudioFile.delete()
        }
    }

    private fun writeWaveFile(frameCount: Int, dataSize: Int) {
        val chunkFrames = 4_096
        RandomAccessFile(localAudioFile, "r").use { local ->
            RandomAccessFile(remoteAudioFile, "r").use { remote ->
                BufferedOutputStream(FileOutputStream(recordingFile)).use { output ->
                    output.write("RIFF".toByteArray(Charsets.US_ASCII))
                    output.writeIntLittleEndian(36 + dataSize)
                    output.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
                    output.writeIntLittleEndian(16)
                    output.writeShortLittleEndian(1)
                    output.writeShortLittleEndian(2)
                    output.writeIntLittleEndian(CALL_RECORDING_SAMPLE_RATE)
                    output.writeIntLittleEndian(CALL_RECORDING_SAMPLE_RATE * 4)
                    output.writeShortLittleEndian(4)
                    output.writeShortLittleEndian(16)
                    output.write("data".toByteArray(Charsets.US_ASCII))
                    output.writeIntLittleEndian(dataSize)
                    var frameOffset = 0
                    while (frameOffset < frameCount) {
                        val frames = min(chunkFrames, frameCount - frameOffset)
                        val trackBytes = frames * 2
                        val localChunk = ByteArray(trackBytes)
                        val remoteChunk = ByteArray(trackBytes)
                        readAvailable(local, frameOffset.toLong() * 2, localChunk)
                        readAvailable(remote, frameOffset.toLong() * 2, remoteChunk)
                        val interleaved = ByteArray(frames * 4)
                        repeat(frames) { index ->
                            interleaved[index * 4] = localChunk[index * 2]
                            interleaved[index * 4 + 1] = localChunk[index * 2 + 1]
                            interleaved[index * 4 + 2] = remoteChunk[index * 2]
                            interleaved[index * 4 + 3] = remoteChunk[index * 2 + 1]
                        }
                        output.write(interleaved)
                        frameOffset += frames
                    }
                }
            }
        }
    }

    private fun readAvailable(file: RandomAccessFile, offset: Long, destination: ByteArray) {
        if (offset >= file.length()) return
        val count = min(destination.size.toLong(), file.length() - offset).toInt()
        file.seek(offset)
        file.readFully(destination, 0, count)
    }

    private fun java.io.OutputStream.writeIntLittleEndian(value: Int) {
        write(value and 0xff)
        write(value ushr 8 and 0xff)
        write(value ushr 16 and 0xff)
        write(value ushr 24 and 0xff)
    }

    private fun java.io.OutputStream.writeShortLittleEndian(value: Int) {
        write(value and 0xff)
        write(value ushr 8 and 0xff)
    }

    private companion object {
        const val TAG = "PeopleCallRecording"
    }
}
