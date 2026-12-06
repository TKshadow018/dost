package com.snigtus.dost

import android.content.Context
import android.util.Log
import android.net.Uri
import android.media.MediaMetadataRetriever
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

internal enum class PostsAudience(val firestoreValue: String) {
    CIRCLE("circle"),
    PUBLIC("public")
}

internal enum class PostsFeedFilter(val apiValue: String) {
    ALL("all"),
    CIRCLE("circle"),
    PUBLIC("public")
}

internal data class PostMediaRef(
    val assetId: String,
    val mediaType: String,
    val mimeType: String,
    val sizeBytes: Long
)

internal data class PostItem(
    val id: String,
    val authorUid: String,
    val authorDisplayName: String,
    val audience: PostsAudience,
    val text: String,
    val createdAt: String,
    val createdAtMillis: Long,
    val media: List<PostMediaRef>
)

internal data class PostsEligibility(
    val canUsePosts: Boolean,
    val canUsePublic: Boolean
)

internal fun postsEligibility(
    ageCohort: String?,
    adultEligible: Boolean,
    adultEligibleUntilSeconds: Long?,
    nowSeconds: Long
): PostsEligibility {
    val canUsePosts = ageCohort == "teen" || ageCohort == "adult"
    val canUsePublic = ageCohort == "adult"
        && adultEligible
        && adultEligibleUntilSeconds != null
        && adultEligibleUntilSeconds > nowSeconds
    return PostsEligibility(canUsePosts, canUsePublic)
}

internal fun sortPostsNewestFirst(posts: List<PostItem>): List<PostItem> =
    posts.sortedWith(compareByDescending<PostItem> { Instant.parse(it.createdAt) }.thenByDescending { it.id })

internal data class PostsFeedCursor(
    val createdAt: String,
    val postId: String
)

internal data class PostsFeedCursors(
    val public: PostsFeedCursor? = null,
    val circle: PostsFeedCursor? = null,
    val publicDone: Boolean = false,
    val circleDone: Boolean = false
)

internal data class PostsFeedPage(
    val posts: List<PostItem>,
    val cursors: PostsFeedCursors
) {
    val hasMore: Boolean
        get() = !cursors.publicDone || !cursors.circleDone
}

internal data class PostComment(
    val id: String,
    val authorUid: String,
    val authorDisplayName: String,
    val text: String,
    val mentionUids: List<String>,
    val createdAtMillis: Long
)

internal fun visiblePostComments(
    comments: List<PostComment>,
    blockedAuthorUids: Set<String>
): List<PostComment> = comments.filterNot { it.authorUid in blockedAuthorUids }

internal data class PostDraftMedia(
    val assetId: String,
    val mediaType: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String
)

internal data class LocalPostsDraft(
    val text: String = "",
    val audience: PostsAudience = PostsAudience.CIRCLE,
    val media: List<PostDraftMedia> = emptyList(),
    val serverPostId: String? = null
)

internal const val POSTS_TEXT_MAX_CHARS = 5000
internal const val POSTS_COMMENT_MAX_CHARS = 1000
internal const val POSTS_IMAGE_MAX_BYTES = 20L * 1024L * 1024L
internal const val POSTS_VIDEO_MAX_BYTES = 200L * 1024L * 1024L
internal const val POSTS_TOTAL_MEDIA_MAX_BYTES = 300L * 1024L * 1024L
internal const val POSTS_MAX_IMAGES = 10
internal const val POSTS_MAX_AUDIO = 1
internal const val POSTS_MAX_VIDEO = 1
internal const val POSTS_VIDEO_MAX_DURATION_MS = 15_000L
internal const val POSTS_AUDIO_MAX_DURATION_MS = 30_000L

internal fun postsMediaLimitError(
    mediaType: String,
    sizeBytes: Long,
    current: List<PostDraftMedia>
): String? {
    if (sizeBytes <= 0L) return "The selected file is empty."
    val count = current.count { it.mediaType == mediaType }
    when (mediaType) {
        "image" -> {
            if (count >= POSTS_MAX_IMAGES) return "A post can include up to 10 images."
            if (sizeBytes > POSTS_IMAGE_MAX_BYTES) return "Each image must be 20 MB or smaller."
        }
        "audio" -> {
            if (count >= POSTS_MAX_AUDIO) return "A post can include one audio clip."
        }
        "video" -> {
            if (count >= POSTS_MAX_VIDEO) return "A post can include one video."
            if (sizeBytes > POSTS_VIDEO_MAX_BYTES) return "A video must be 200 MB or smaller."
        }
        else -> return "Choose an image, audio clip, or video."
    }
    val total = current.sumOf { it.sizeBytes } + sizeBytes
    if (total > POSTS_TOTAL_MEDIA_MAX_BYTES) return "Attachments in one post cannot exceed 300 MB."
    return null
}

internal fun postsDurationLimitError(mediaType: String, durationMillis: Long): String? = when {
    mediaType == "video" && durationMillis > POSTS_VIDEO_MAX_DURATION_MS ->
        "Videos must be 15 seconds or shorter."
    mediaType == "audio" && durationMillis > POSTS_AUDIO_MAX_DURATION_MS ->
        "Audio clips must be 30 seconds or shorter."
    durationMillis <= 0L -> "The media duration could not be verified."
    else -> null
}

internal class PostsDraftStore(context: Context, uid: String) {
    private val appContext = context.applicationContext
    private val directory = File(
        File(appContext.filesDir, "posts-drafts"),
        sha256(uid)
    )
    private val draftFile = File(directory, "draft.json")

    fun load(): LocalPostsDraft {
        if (!draftFile.isFile) return LocalPostsDraft()
        val json = try {
            JSONObject(draftFile.readText(Charsets.UTF_8))
        } catch (error: JSONException) {
            throw IOException("The saved post draft could not be read.", error)
        }
        val mediaJson = json.optJSONArray("media") ?: JSONArray()
        val media = (0 until mediaJson.length()).map { index ->
            val item = mediaJson.optJSONObject(index)
                ?: throw IOException("The saved post draft contains invalid media.")
            PostDraftMedia(
                assetId = item.optString("assetId"),
                mediaType = item.optString("mediaType"),
                mimeType = item.optString("mimeType"),
                sizeBytes = item.optLong("sizeBytes", -1L),
                localPath = item.optString("localPath")
            ).also(::requireValidMediaPath)
        }
        val audienceValue = json.optString("audience", PostsAudience.CIRCLE.firestoreValue)
        val audience = PostsAudience.values().firstOrNull { it.firestoreValue == audienceValue }
            ?: throw IOException("The saved post draft has an invalid privacy setting.")
        val serverPostId = json.optString("serverPostId").takeIf(String::isNotBlank)
        if (serverPostId != null
            && !serverPostId.matches(
                Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}")
            )
        ) {
            throw IOException("The saved post draft has an invalid server id.")
        }
        return LocalPostsDraft(
            text = json.optString("text"),
            audience = audience,
            media = media,
            serverPostId = serverPostId
        )
    }

    fun save(draft: LocalPostsDraft) {
        if (draft.text.length > POSTS_TEXT_MAX_CHARS) {
            throw IOException("Post text must be 5,000 characters or fewer.")
        }
        draft.media.forEach(::requireValidMediaPath)
        if (draft.media.sumOf { it.sizeBytes } > POSTS_TOTAL_MEDIA_MAX_BYTES) {
            throw IOException("Attachments in one post cannot exceed 300 MB.")
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not save the post draft.")
        }
        val media = JSONArray()
        draft.media.forEach { item ->
            media.put(JSONObject()
                .put("assetId", item.assetId)
                .put("mediaType", item.mediaType)
                .put("mimeType", item.mimeType)
                .put("sizeBytes", item.sizeBytes)
                .put("localPath", item.localPath))
        }
        val json = JSONObject()
            .put("text", draft.text)
            .put("audience", draft.audience.firestoreValue)
            .put("media", media)
            .put("serverPostId", draft.serverPostId.orEmpty())
        val temporaryFile = File(directory, "draft.json.tmp")
        FileOutputStream(temporaryFile).use { output ->
            output.write(json.toString().toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        try {
            Files.move(
                temporaryFile.toPath(),
                draftFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (error: IOException) {
            temporaryFile.delete()
            throw IOException("Could not save the post draft.", error)
        }
    }

    suspend fun importMedia(uri: Uri, current: List<PostDraftMedia>): PostDraftMedia =
        withContext(Dispatchers.IO) {
            val mimeType = appContext.contentResolver.getType(uri)
                ?: throw IOException("The selected file type could not be identified.")
            if (!mimeType.matches(Regex("(image|audio|video)/[A-Za-z0-9.+-]+", RegexOption.IGNORE_CASE))
                || mimeType.equals("image/svg+xml", ignoreCase = true)
            ) {
                throw IOException("Choose a media format supported by this device.")
            }
            val mediaType = mimeType.substringBefore('/').lowercase()
            val maxBytes = when (mediaType) {
                "image" -> POSTS_IMAGE_MAX_BYTES
                "video" -> POSTS_VIDEO_MAX_BYTES
                else -> POSTS_TOTAL_MEDIA_MAX_BYTES
            }
            val assetId = UUID.randomUUID().toString()
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Could not create a private post draft.")
            }
            val target = File(directory, "$assetId.bin")
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open the selected media.")
            try {
                input.use { source ->
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var copied = 0L
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            copied += read
                            if (copied > maxBytes) {
                                throw IOException(
                                    if (mediaType == "image") "Each image must be 20 MB or smaller."
                                    else if (mediaType == "video") "A video must be 200 MB or smaller."
                                    else "Attachments in one post cannot exceed 300 MB."
                                )
                            }
                            output.write(buffer, 0, read)
                        }
                        output.fd.sync()
                    }
                }
                val attachment = PostDraftMedia(
                    assetId = assetId,
                    mediaType = mediaType,
                    mimeType = mimeType,
                    sizeBytes = target.length(),
                    localPath = target.absolutePath
                )
                postsMediaLimitError(mediaType, attachment.sizeBytes, current)?.let {
                    throw IOException(it)
                }
                if (mediaType == "audio" || mediaType == "video") {
                    validateDuration(target, mediaType)?.let { throw IOException(it) }
                }
                attachment
            } catch (error: Exception) {
                target.delete()
                if (error is IOException) throw error
                throw IOException("Could not import the selected media.", error)
            }
        }

    fun newAudioRecordingFile(): File {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create a private post draft.")
        }
        return File(directory, "recording-${UUID.randomUUID()}.m4a")
    }

    suspend fun importAudioRecording(file: File, current: List<PostDraftMedia>): PostDraftMedia =
        withContext(Dispatchers.IO) {
            val expectedRoot = directory.canonicalFile
            if (!file.canonicalPath.startsWith(expectedRoot.path + File.separator)
                || !file.isFile
            ) {
                throw IOException("The audio recording is unavailable.")
            }
            val sizeBytes = file.length()
            postsMediaLimitError("audio", sizeBytes, current)?.let { throw IOException(it) }
            validateDuration(file, "audio")?.let { throw IOException(it) }
            val assetId = UUID.randomUUID().toString()
            val target = File(directory, "$assetId.bin")
            try {
                Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (error: IOException) {
                throw IOException("Could not save the audio recording.", error)
            }
            PostDraftMedia(
                assetId = assetId,
                mediaType = "audio",
                mimeType = "audio/mp4",
                sizeBytes = target.length(),
                localPath = target.absolutePath
            )
        }

    fun removeMedia(assetId: String) {
        if (!assetId.matches(Regex("[0-9a-fA-F-]{36}"))) return
        val file = File(directory, "$assetId.bin")
        requireValidMediaPath(file.absolutePath)
        if (file.exists() && !file.delete()) {
            throw IOException("Could not remove the selected media from this draft.")
        }
    }

    fun clear() {
        if (directory.exists() && !directory.deleteRecursively()) {
            throw IOException("Could not clear the local post draft.")
        }
    }

    private fun requireValidMediaPath(media: PostDraftMedia) {
        if (!media.assetId.matches(Regex("[0-9a-fA-F-]{36}"))
            || media.mediaType !in setOf("image", "audio", "video")
            || media.sizeBytes <= 0L
            || media.mimeType.substringBefore('/') != media.mediaType
        ) {
            throw IOException("The saved post draft contains invalid media.")
        }
        requireValidMediaPath(media.localPath)
    }

    private fun requireValidMediaPath(path: String) {
        val expectedRoot = directory.canonicalFile
        val file = File(path).canonicalFile
        if (!file.path.startsWith(expectedRoot.path + File.separator)
            || !file.isFile
            || file.length() <= 0L
        ) {
            throw IOException("The saved post draft refers to unavailable media.")
        }
    }

    private fun validateDuration(file: File, mediaType: String): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: return "The media duration could not be verified."
            postsDurationLimitError(mediaType, duration)
        } catch (error: RuntimeException) {
            "This media format could not be read by the device."
        } finally {
            retriever.release()
        }
    }

    companion object {
        fun clearForAccount(context: Context, uid: String) {
            if (uid.isBlank()) return
            val directory = File(
                File(context.applicationContext.filesDir, "posts-drafts"),
                sha256(uid)
            )
            if (directory.exists() && !directory.deleteRecursively()) {
                throw IOException("Could not remove local post drafts for this account.")
            }
        }

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}

internal class PostsApiException(val status: Int, message: String) : IOException(message)

internal class PostsApiClient(
    context: Context,
    private val firebaseApp: FirebaseApp?
) {
    private val applicationContext = context.applicationContext

    suspend fun feed(
        uid: String,
        filter: PostsFeedFilter,
        cursors: PostsFeedCursors = PostsFeedCursors()
    ): PostsFeedPage {
        val query = buildString {
            append("posts_feed.php?filter=${filter.apiValue}")
            cursors.public?.let {
                append("&public_created_at=${encode(it.createdAt)}&public_post_id=${encode(it.postId)}")
            }
            cursors.circle?.let {
                append("&circle_created_at=${encode(it.createdAt)}&circle_post_id=${encode(it.postId)}")
            }
            append("&public_done=${if (cursors.publicDone) 1 else 0}")
            append("&circle_done=${if (cursors.circleDone) 1 else 0}")
        }
        val response = request(uid, "GET", query)
        val posts = response.optJSONArray("posts")
            ?: throw IOException("The Posts service returned an invalid feed.")
        val parsedPosts = (0 until posts.length()).map { index ->
            val item = posts.optJSONObject(index)
                ?: throw IOException("The Posts service returned an invalid post.")
            val mediaArray = item.optJSONArray("media") ?: JSONArray()
            val media = (0 until mediaArray.length()).map { mediaIndex ->
                val attachment = mediaArray.optJSONObject(mediaIndex)
                    ?: throw IOException("The Posts service returned invalid media.")
                PostMediaRef(
                    assetId = attachment.optString("asset_id"),
                    mediaType = attachment.optString("media_type"),
                    mimeType = attachment.optString("mime_type"),
                    sizeBytes = attachment.optLong("size_bytes", -1L)
                ).also {
                    if (!it.assetId.matches(Regex("[0-9a-fA-F-]{36}"))
                        || it.mediaType !in setOf("image", "audio", "video")
                        || it.sizeBytes <= 0L
                    ) {
                        throw IOException("The Posts service returned invalid media.")
                    }
                }
            }
            val audience = PostsAudience.values().firstOrNull {
                it.firestoreValue == item.optString("audience")
            } ?: throw IOException("The Posts service returned an invalid post audience.")
            PostItem(
                id = item.optString("post_id"),
                authorUid = item.optString("author_uid"),
                authorDisplayName = item.optString("author_display_name", "Dost user"),
                audience = audience,
                text = item.optString("text"),
                createdAt = item.optString("created_at"),
                createdAtMillis = item.optLong("created_at_millis"),
                media = media
            ).also {
                if (!it.id.matches(Regex("[0-9a-fA-F-]{36}"))
                    || it.authorUid.isBlank()
                    || it.text.length > POSTS_TEXT_MAX_CHARS
                    || !it.createdAt.matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?Z"))
                ) {
                    throw IOException("The Posts service returned an invalid post.")
                }
            }
        }
        fun cursor(name: String): PostsFeedCursor? {
            val item = response.optJSONObject(name) ?: return null
            val createdAt = item.optString("created_at")
            val postId = item.optString("post_id")
            if (!createdAt.matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,9})?Z"))
                || !postId.matches(Regex("[0-9a-fA-F-]{36}"))
            ) {
                throw IOException("The Posts service returned an invalid feed cursor.")
            }
            return PostsFeedCursor(createdAt, postId)
        }
        return PostsFeedPage(
            posts = parsedPosts,
            cursors = PostsFeedCursors(
                public = cursor("next_public"),
                circle = cursor("next_circle"),
                publicDone = response.optBoolean("public_done"),
                circleDone = response.optBoolean("circle_done")
            )
        )
    }

    suspend fun upload(uid: String, postId: String, media: PostDraftMedia) {
        val token = idToken(uid)
        val file = File(media.localPath)
        if (!file.isFile || file.length() != media.sizeBytes) {
            throw IOException("The local media file is unavailable. Re-select it and retry.")
        }
        withContext(Dispatchers.IO) {
            val connection = connection(
                "POST",
                "posts_media.php?action=upload&post_id=${encode(postId)}&asset_id=${encode(media.assetId)}",
                token
            ).apply {
                doOutput = true
                setFixedLengthStreamingMode(file.length())
                setRequestProperty("Content-Type", media.mimeType)
                readTimeout = UPLOAD_TIMEOUT_MS
            }
            try {
                FileInputStream(file).use { input ->
                    connection.outputStream.use { output -> input.copyTo(output, 64 * 1024) }
                }
                readResponse(connection, "Could not upload this attachment.")
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun publish(uid: String, postId: String) {
        request(
            uid,
            "POST",
            "posts_media.php?action=publish&post_id=${encode(postId)}",
            JSONObject().put("post_id", postId)
        )
    }

    suspend fun deletePost(uid: String, postId: String) {
        request(uid, "DELETE", "posts_media.php?post_id=${encode(postId)}")
    }

    suspend fun createComment(
        uid: String,
        postId: String,
        commentId: String,
        text: String,
        mentionUids: List<String>
    ) {
        val response = request(
            uid,
            "POST",
            "posts_comment.php",
            JSONObject()
                .put("post_id", postId)
                .put("comment_id", commentId)
                .put("text", text)
                .put("mention_uids", JSONArray().apply { mentionUids.forEach(::put) })
        )
        check(response.optString("comment_id") == commentId) {
            "The Posts service returned an invalid comment id."
        }
    }

    suspend fun notifyComment(uid: String, postId: String, commentId: String) {
        var attempt = 0
        while (true) {
            try {
                request(
                    uid,
                    "POST",
                    "posts_notify.php",
                    JSONObject().put("post_id", postId).put("comment_id", commentId)
                )
                return
            } catch (error: CancellationException) {
                throw error
            } catch (error: PostsApiException) {
                if (attempt >= 1 || error.status !in 500..599) throw error
                attempt++
                delay(400L)
            } catch (error: IOException) {
                if (attempt >= 1) throw error
                attempt++
                delay(400L)
            }
        }
    }

    suspend fun download(uid: String, postId: String, media: PostMediaRef): File =
        withContext(Dispatchers.IO) {
            val cacheDirectory = File(applicationContext.cacheDir, "posts_media")
            if (!cacheDirectory.exists() && !cacheDirectory.mkdirs()) {
                throw IOException("Could not prepare the media cache.")
            }
            val cached = File(cacheDirectory, "${media.assetId}.bin")
            if (cached.isFile && cached.length() == media.sizeBytes) return@withContext cached
            if (cached.exists() && !cached.delete()) {
                throw IOException("Could not replace the cached media.")
            }
            val temporary = File(cacheDirectory, "${media.assetId}.tmp")
            val token = idToken(uid)
            val connection = connection(
                "GET",
                "posts_media.php?post_id=${encode(postId)}&asset_id=${encode(media.assetId)}",
                token
            ).apply {
                readTimeout = UPLOAD_TIMEOUT_MS
            }
            try {
                val status = connection.responseCode
                if (status !in 200..299) {
                    throw PostsApiException(status, readError(connection, "Could not load this attachment."))
                }
                var copied = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            copied += read
                            if (copied > media.sizeBytes) {
                                throw IOException("The media service returned an oversized file.")
                            }
                            output.write(buffer, 0, read)
                        }
                        output.fd.sync()
                    }
                }
                if (copied != media.sizeBytes) {
                    throw IOException("The media download was incomplete. Retry.")
                }
                Files.move(
                    temporary.toPath(),
                    cached.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
                cached
            } catch (error: Exception) {
                temporary.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }

    private suspend fun request(
        uid: String,
        method: String,
        path: String,
        body: JSONObject? = null
    ): JSONObject {
        val token = idToken(uid)
        return withContext(Dispatchers.IO) {
            val connection = connection(method, path, token).apply {
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            try {
                if (body != null) {
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                readResponse(connection, "The Posts service is unavailable.")
            } finally {
                connection.disconnect()
            }
        }
    }

    private suspend fun idToken(uid: String): String {
        val app = firebaseApp ?: throw IOException("Firebase is not configured for Posts.")
        val user = FirebaseAuth.getInstance(app).currentUser
            ?: throw IOException("Sign in again to use Posts.")
        if (user.uid != uid) throw IOException("Sign in again to use Posts.")
        return user.getIdToken(false).await().token
            ?: throw IOException("Firebase did not return an ID token.")
    }

    private fun connection(method: String, path: String, token: String): HttpURLConnection =
        (URL("$API_ROOT/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }

    private fun readResponse(connection: HttpURLConnection, fallback: String): JSONObject {
        val status = connection.responseCode
        val response = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText().take(MAX_RESPONSE_CHARS) }
            .orEmpty()
        val json = try {
            JSONObject(response)
        } catch (error: JSONException) {
            throw IOException("The Posts service returned an invalid response.", error)
        }
        if (status !in 200..299) {
            throw PostsApiException(status, json.optString("error").ifBlank {
                "$fallback (HTTP $status)."
            })
        }
        return json
    }

    private fun readError(connection: HttpURLConnection, fallback: String): String {
        val response = connection.errorStream?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText().take(MAX_RESPONSE_CHARS) }
            .orEmpty()
        return try {
            JSONObject(response).optString("error").ifBlank { fallback }
        } catch (_: JSONException) {
            fallback
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val API_ROOT = "https://bisque-bear-900175.hostingersite.com/api"
        const val MAX_RESPONSE_CHARS = 1_048_576
        const val UPLOAD_TIMEOUT_MS = 180_000
    }
}

internal class PostsRepository(context: Context) {
    private val applicationContext = context.applicationContext
    private val app = FirebaseApp.getApps(applicationContext).firstOrNull()
    private val firestore = app?.let(FirebaseFirestore::getInstance)
    private val api = PostsApiClient(applicationContext, app)
    private fun database(): FirebaseFirestore =
        firestore ?: throw IllegalStateException("Firebase is not configured for Posts.")

    private fun requireSignedIn(uid: String) {
        check(uid.isNotBlank() && app?.let { FirebaseAuth.getInstance(it).currentUser?.uid } == uid) {
            "Sign in again to use Posts."
        }
    }

    suspend fun eligibility(uid: String): PostsEligibility {
        requireSignedIn(uid)
        val user = app?.let { FirebaseAuth.getInstance(it).currentUser }
            ?: throw IOException("Sign in again to use Posts.")
        if (user.uid != uid) throw IOException("Sign in again to use Posts.")
        fun result(claims: Map<String, Any>): PostsEligibility =
            postsEligibility(
                ageCohort = claims["dostAgeCohort"] as? String,
                adultEligible = claims["dostAgeEligible"] == true,
                adultEligibleUntilSeconds = (claims["dostAgeEligibleUntil"] as? Number)?.toLong(),
                nowSeconds = System.currentTimeMillis() / 1000L
            )

        val current = result(user.getIdToken(false).await().claims)
        return if (current.canUsePublic) current else result(user.getIdToken(true).await().claims)
    }

    suspend fun feed(
        uid: String,
        filter: PostsFeedFilter,
        cursors: PostsFeedCursors = PostsFeedCursors()
    ): PostsFeedPage {
        requireSignedIn(uid)
        return api.feed(uid, filter, cursors)
    }

    suspend fun publishDraft(uid: String, draft: LocalPostsDraft): String {
        requireSignedIn(uid)
        val access = eligibility(uid)
        require(access.canUsePosts) {
            "Complete age setup before using Posts."
        }
        require(draft.audience != PostsAudience.PUBLIC || access.canUsePublic) {
            "Public posts require current adult eligibility."
        }
        require(draft.text.length <= POSTS_TEXT_MAX_CHARS)
        val totalBytes = draft.media.sumOf { it.sizeBytes }
        require(totalBytes <= POSTS_TOTAL_MEDIA_MAX_BYTES) {
            "Attachments in one post cannot exceed 300 MB."
        }
        val postId = draft.serverPostId ?: UUID.randomUUID().toString()
        val document = database().collection(POSTS).document(postId)
        val existing = document.get().await()
        if (existing.exists()) {
            check(existing.getString("authorUid") == uid) {
                "This post draft no longer belongs to the signed-in account."
            }
            check(existing.getString("audience") == draft.audience.firestoreValue) {
                "The saved post privacy setting changed. Discard this draft and start again."
            }
            val expectedMedia = draft.media.map { item ->
                mapOf(
                    "assetId" to item.assetId,
                    "mediaType" to item.mediaType,
                    "mimeType" to item.mimeType,
                    "sizeBytes" to item.sizeBytes
                )
            }
            check((existing.get("media") as? List<*>) == expectedMedia) {
                "The saved post attachments changed. Discard this draft and start again."
            }
            val status = existing.getString("status")
            check(status == "uploading" || status == "published") {
                "This post draft cannot be resumed. Discard it and start again."
            }
            if (status == "published") {
                if (existing.getString("text") != draft.text) {
                    document.update(
                        "text",
                        draft.text,
                        "updatedAt",
                        FieldValue.serverTimestamp()
                    ).await()
                }
                return postId
            }
            document.update(
                "text",
                draft.text,
                "updatedAt",
                FieldValue.serverTimestamp()
            ).await()
        } else {
            val audience = draft.audience
            val displayName = authorDisplayName(uid, audience)
            val circleUids = if (audience == PostsAudience.CIRCLE) {
                acceptedContactUids(uid) + uid
            } else {
                listOf(uid)
            }
            val media = draft.media.map { item ->
                mapOf(
                    "assetId" to item.assetId,
                    "mediaType" to item.mediaType,
                    "mimeType" to item.mimeType,
                    "sizeBytes" to item.sizeBytes
                )
            }
            val status = if (media.isEmpty()) "published" else "uploading"
            document.set(mapOf(
                "authorUid" to uid,
                "authorDisplayName" to displayName,
                "audience" to audience.firestoreValue,
                "circleUids" to circleUids.distinct(),
                "text" to draft.text,
                "media" to media,
                "totalMediaBytes" to totalBytes,
                "status" to status,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )).await()
        }
        if (draft.media.isNotEmpty()) {
            draft.media.forEach { api.upload(uid, postId, it) }
            api.publish(uid, postId)
        }
        return postId
    }

    suspend fun updateText(uid: String, post: PostItem, text: String) {
        requireSignedIn(uid)
        require(post.authorUid == uid)
        require(text.length <= POSTS_TEXT_MAX_CHARS)
        require(text.isNotBlank() || post.media.isNotEmpty()) {
            "A post needs text or at least one attachment."
        }
        database().collection(POSTS).document(post.id).update(
            "text",
            text,
            "updatedAt",
            FieldValue.serverTimestamp()
        ).await()
    }

    suspend fun deletePost(uid: String, post: PostItem) {
        requireSignedIn(uid)
        require(post.authorUid == uid)
        api.deletePost(uid, post.id)
    }

    suspend fun deleteDraft(uid: String, postId: String) {
        requireSignedIn(uid)
        try {
            api.deletePost(uid, postId)
        } catch (error: PostsApiException) {
            if (error.status != 404) throw error
        }
    }

    fun listenComments(
        uid: String,
        postId: String,
        blockedAuthorUids: Set<String>,
        onComments: (List<PostComment>) -> Unit,
        onError: (Exception) -> Unit
    ): ListenerRegistration {
        requireSignedIn(uid)
        return database().collection(POSTS).document(postId).collection(COMMENTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    onError(error)
                    return@addSnapshotListener
                }
                val parsed = mutableListOf<PostComment>()
                for (document in snapshot?.documents.orEmpty()) {
                    val mentions = document.get("mentionUids") as? List<*>
                    if (mentions == null || mentions.any { it !is String }) {
                        onError(IOException("A comment contains invalid mention data."))
                        return@addSnapshotListener
                    }
                    parsed += PostComment(
                        id = document.id,
                        authorUid = document.getString("authorUid").orEmpty(),
                        authorDisplayName = document.getString("authorDisplayName").orEmpty(),
                        text = document.getString("text").orEmpty(),
                        mentionUids = mentions.filterIsInstance<String>(),
                        createdAtMillis = document.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                    )
                }
                onComments(visiblePostComments(parsed.sortedBy { it.createdAtMillis }, blockedAuthorUids))
            }
    }

    suspend fun blockedPostAuthors(uid: String): Set<String> {
        requireSignedIn(uid)
        return database().collection(BLOCKS).document(uid).collection(BLOCKED_USERS)
            .get().await().documents.mapTo(mutableSetOf()) { it.id }
    }

    suspend fun addComment(
        uid: String,
        post: PostItem,
        text: String,
        mentionUids: List<String>
    ): String {
        requireSignedIn(uid)
        require(text.isNotBlank() && text.length <= POSTS_COMMENT_MAX_CHARS)
        require(mentionUids.size <= 10 && mentionUids.all(String::isNotBlank))
        val commentId = UUID.randomUUID().toString()
        api.createComment(uid, post.id, commentId, text.trim(), mentionUids.distinct())
        return commentId
    }

    suspend fun validateMentionTargets(uid: String, mentionedUids: List<String>) {
        requireSignedIn(uid)
        val database = database()
        for (mentionedUid in mentionedUids.distinct()) {
            if (mentionedUid == uid) continue
            val ownContact = database.collection(CIRCLE_CONTACTS).document(uid)
                .collection(CONTACTS).document(mentionedUid).get().await()
            val peerContact = database.collection(CIRCLE_CONTACTS).document(mentionedUid)
                .collection(CONTACTS).document(uid).get().await()
            if (ownContact.getString("status") != "accepted"
                || peerContact.getString("status") != "accepted"
            ) {
                throw IOException("You can mention only accepted Circle contacts.")
            }
            val profileCard = database.collection(CIRCLE_PROFILE_CARDS).document(mentionedUid).get().await()
            if (!profileCard.exists()) {
                throw IOException("That Circle contact cannot be mentioned.")
            }
        }
    }

    suspend fun deleteComment(uid: String, postId: String, commentId: String) {
        requireSignedIn(uid)
        database().collection(POSTS).document(postId)
            .collection(COMMENTS).document(commentId).delete().await()
    }

    suspend fun isLiked(uid: String, postId: String): Boolean {
        requireSignedIn(uid)
        return database().collection(POSTS).document(postId)
            .collection(LIKES).document(uid).get().await().exists()
    }

    suspend fun toggleLike(uid: String, postId: String): Boolean {
        requireSignedIn(uid)
        val reference = database().collection(POSTS).document(postId).collection(LIKES).document(uid)
        val existing = reference.get().await()
        if (existing.exists()) {
            reference.delete().await()
            return false
        }
        reference.set(mapOf(
            "authorUid" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
        return true
    }

    suspend fun isBookmarked(uid: String, postId: String): Boolean {
        requireSignedIn(uid)
        return database().collection(BOOKMARKS).document(uid)
            .collection(ITEMS).document(postId).get().await().exists()
    }

    suspend fun toggleBookmark(uid: String, postId: String, postAuthorUid: String): Boolean {
        requireSignedIn(uid)
        require(postAuthorUid.isNotBlank())
        val reference = database().collection(BOOKMARKS).document(uid)
            .collection(ITEMS).document(postId)
        if (reference.get().await().exists()) {
            reference.delete().await()
            return false
        }
        reference.set(mapOf(
            "postId" to postId,
            "postAuthorUid" to postAuthorUid,
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
        return true
    }

    suspend fun mutedAuthors(uid: String): Set<String> {
        requireSignedIn(uid)
        return database().collection(MUTES).document(uid).collection(AUTHORS)
            .get().await().documents.mapTo(mutableSetOf()) { it.id }
    }

    suspend fun toggleMute(uid: String, authorUid: String): Boolean {
        requireSignedIn(uid)
        require(authorUid.isNotBlank() && authorUid != uid)
        val reference = database().collection(MUTES).document(uid)
            .collection(AUTHORS).document(authorUid)
        if (reference.get().await().exists()) {
            reference.delete().await()
            return false
        }
        reference.set(mapOf("createdAt" to FieldValue.serverTimestamp())).await()
        return true
    }

    suspend fun blockAuthor(uid: String, authorUid: String) {
        requireSignedIn(uid)
        PeopleRepository(applicationContext).blockCircleContact(uid, authorUid)
    }

    suspend fun reportPost(uid: String, post: PostItem, reason: String) {
        requireSignedIn(uid)
        require(post.authorUid != uid)
        val trimmed = reason.trim()
        require(trimmed.isNotBlank() && trimmed.length <= 500)
        database().collection(REPORTS).document().set(mapOf(
            "reporterUid" to uid,
            "targetUid" to post.authorUid,
            "postId" to post.id,
            "reason" to trimmed,
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp()
        )).await()
    }

    suspend fun notifyComment(uid: String, postId: String, commentId: String) {
        requireSignedIn(uid)
        api.notifyComment(uid, postId, commentId)
    }

    suspend fun downloadMedia(uid: String, post: PostItem, media: PostMediaRef): File {
        requireSignedIn(uid)
        return api.download(uid, post.id, media)
    }

    internal suspend fun currentAuthorDisplayName(uid: String, audience: PostsAudience): String =
        authorDisplayName(uid, audience)

    private suspend fun authorDisplayName(uid: String, audience: PostsAudience): String {
        val collection = if (audience == PostsAudience.PUBLIC) PUBLIC_PROFILES else CIRCLE_PROFILE_CARDS
        val snapshot = try {
            database().collection(collection).document(uid).get().await()
        } catch (error: FirebaseFirestoreException) {
            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Log.w("PostsRepository", "Author profile is private or unavailable; using a generic post identity.", error)
                return "Dost user"
            }
            throw error
        }
        val isPublic = audience != PostsAudience.PUBLIC || snapshot.getBoolean("isPublic") == true
        return if (isPublic) {
            snapshot.getString("displayName")
                ?.let(::sanitizeCircleDisplayName)
                ?.takeIf(String::isNotBlank)
                ?: "Dost user"
        } else {
            "Dost user"
        }
    }

    private suspend fun acceptedContactUids(uid: String): List<String> =
        database().collection(CIRCLE_CONTACTS).document(uid).collection(CONTACTS)
            .whereEqualTo("status", "accepted")
            .get().await().documents.map { it.id }
            .filter { it.isNotBlank() && it != uid }

    private companion object {
        const val POSTS = "posts"
        const val COMMENTS = "comments"
        const val LIKES = "likes"
        const val BOOKMARKS = "postBookmarks"
        const val ITEMS = "items"
        const val MUTES = "postMutes"
        const val AUTHORS = "authors"
        const val REPORTS = "postReports"
        const val PUBLIC_PROFILES = "publicProfiles"
        const val CIRCLE_PROFILE_CARDS = "circleProfileCards"
        const val CIRCLE_CONTACTS = "circleContacts"
        const val CONTACTS = "contacts"
        const val BLOCKS = "peopleBlocks"
        const val BLOCKED_USERS = "blockedUsers"
    }
}
