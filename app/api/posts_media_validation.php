<?php

function dost_posts_media_mime_matches($declared, $detected)
{
    $types = array(
        'image/jpeg' => array('image/jpeg'),
        'image/png' => array('image/png'),
        'image/gif' => array('image/gif'),
        'image/webp' => array('image/webp'),
        'image/avif' => array('image/avif'),
        'image/heic' => array('image/heic', 'image/heif'),
        'image/heif' => array('image/heic', 'image/heif'),
        'audio/mpeg' => array('audio/mpeg'),
        'audio/mp4' => array('audio/mp4', 'audio/x-m4a', 'video/mp4'),
        'audio/x-m4a' => array('audio/mp4', 'audio/x-m4a', 'video/mp4'),
        'audio/3gpp' => array('audio/3gpp', 'video/3gpp'),
        'audio/wav' => array('audio/wav', 'audio/x-wav'),
        'audio/x-wav' => array('audio/wav', 'audio/x-wav'),
        'audio/ogg' => array('audio/ogg', 'application/ogg'),
        'audio/opus' => array('audio/ogg', 'application/ogg'),
        'audio/aac' => array('audio/aac', 'audio/x-hx-aac'),
        'audio/flac' => array('audio/flac', 'audio/x-flac'),
        'audio/webm' => array('audio/webm', 'video/webm'),
        'video/mp4' => array('video/mp4'),
        'video/quicktime' => array('video/quicktime'),
        'video/3gpp' => array('video/3gpp'),
        'video/webm' => array('video/webm'),
        'video/x-matroska' => array('video/x-matroska')
    );
    if (!is_string($declared) || !is_string($detected)) {
        return false;
    }
    $declared = strtolower($declared);
    return isset($types[$declared]) && in_array(strtolower($detected), $types[$declared], true);
}

function dost_posts_media_probe($binary, $path)
{
    if (!is_string($binary) || $binary === '' || !is_file($binary) || !is_executable($binary)
        || !function_exists('proc_open')
    ) {
        return false;
    }
    $pipes = array();
    $process = @proc_open(array(
        $binary, '-v', 'error', '-protocol_whitelist', 'file,pipe',
        '-show_entries', 'format=duration,start_time:stream=codec_type,duration:stream_disposition=attached_pic:packet=pts_time,duration_time',
        '-show_packets', '-of', 'json', '-i', $path
    ), array(
        0 => array('pipe', 'r'), 1 => array('pipe', 'w'), 2 => array('pipe', 'w')
    ), $pipes);
    if (!is_resource($process)) {
        return false;
    }
    fclose($pipes[0]);
    stream_set_blocking($pipes[1], false);
    stream_set_blocking($pipes[2], false);
    $output = '';
    $errors = '';
    $deadline = microtime(true) + 60;
    $exitCode = -1;
    $failed = false;
    do {
        $output .= stream_get_contents($pipes[1]);
        $errors .= stream_get_contents($pipes[2]);
        $status = proc_get_status($process);
        if (strlen($output) > 16777216 || strlen($errors) > 65536 || microtime(true) > $deadline) {
            $failed = true;
            proc_terminate($process);
            break;
        }
        if (!$status['running']) {
            $exitCode = $status['exitcode'];
            break;
        }
        usleep(10000);
    } while (true);
    $output .= stream_get_contents($pipes[1]);
    fclose($pipes[1]);
    fclose($pipes[2]);
    proc_close($process);
    if ($failed || strlen($output) > 16777216) {
        error_log('Dost post media inspection exceeded its resource limit.');
        return false;
    }
    if ($exitCode !== 0) {
        return null;
    }
    $result = json_decode($output, true);
    return is_array($result) ? $result : null;
}

function dost_posts_media_probe_valid($probe, $mediaType)
{
    if (!is_array($probe) || !in_array($mediaType, array('audio', 'video'), true)
        || !isset($probe['streams'], $probe['packets'], $probe['format']['duration'])
        || !is_array($probe['streams']) || !is_array($probe['packets'])
        || !is_numeric($probe['format']['duration'])
    ) {
        return false;
    }
    $limit = $mediaType === 'video' ? 15.0 : 30.0;
    $duration = (float) $probe['format']['duration'];
    if (!is_finite($duration) || $duration <= 0 || $duration > $limit) {
        return false;
    }
    $hasRequiredStream = false;
    foreach ($probe['streams'] as $stream) {
        if (!is_array($stream)) {
            return false;
        }
        $type = $stream['codec_type'] ?? '';
        if ($type === $mediaType
            && ($type !== 'video' || ($stream['disposition']['attached_pic'] ?? 0) !== 1)
        ) {
            $hasRequiredStream = true;
        }
        if ($mediaType === 'audio' && $type === 'video'
            && ($stream['disposition']['attached_pic'] ?? 0) !== 1
        ) {
            return false;
        }
        if (isset($stream['duration']) && is_numeric($stream['duration'])
            && (!is_finite((float) $stream['duration']) || (float) $stream['duration'] > $limit)
        ) {
            return false;
        }
    }
    $first = null;
    $last = null;
    foreach ($probe['packets'] as $packet) {
        if (!is_array($packet) || !isset($packet['pts_time']) || !is_numeric($packet['pts_time'])) {
            continue;
        }
        $start = (float) $packet['pts_time'];
        $length = isset($packet['duration_time']) && is_numeric($packet['duration_time'])
            ? (float) $packet['duration_time'] : 0.0;
        if (!is_finite($start) || !is_finite($length) || $length < 0) {
            return false;
        }
        $first = $first === null ? $start : min($first, $start);
        $last = $last === null ? $start + $length : max($last, $start + $length);
    }
    $start = isset($probe['format']['start_time']) && is_numeric($probe['format']['start_time'])
        ? (float) $probe['format']['start_time'] : $first;
    return $hasRequiredStream && $first !== null && $start !== null && is_finite($start)
        && $last > $start && $last - $start <= $limit + 0.000001;
}

function dost_posts_validate_media_file($path, $entry, $config)
{
    if (!function_exists('finfo_open')) {
        return array('status' => 503, 'error' => 'Media type validation is not available on the server.');
    }
    $finfo = finfo_open(FILEINFO_MIME_TYPE);
    if ($finfo === false) {
        return array('status' => 503, 'error' => 'Media type validation is not available on the server.');
    }
    $detectedMime = finfo_file($finfo, $path);
    unset($finfo);
    if ($detectedMime === false) {
        return array('status' => 503, 'error' => 'Media type validation failed on the server.');
    }
    if (!dost_posts_media_mime_matches($entry['mimeType'], $detectedMime)) {
        return array('status' => 415, 'error' => 'The file contents do not match a supported media type.');
    }
    if (in_array($entry['mediaType'], array('audio', 'video'), true)) {
        $probe = dost_posts_media_probe(
            dost_posts_setting('DOST_POSTS_FFPROBE_PATH', 'posts_ffprobe_path', $config),
            $path
        );
        if ($probe === false) {
            error_log('Dost post media inspector is unavailable.');
            return array('status' => 503, 'error' => 'Media verification is temporarily unavailable.');
        }
        if (!dost_posts_media_probe_valid($probe, $entry['mediaType'])) {
            return array('status' => 415, 'error' => 'The media is invalid or exceeds the audio or video duration limit.');
        }
    }
    return null;
}
