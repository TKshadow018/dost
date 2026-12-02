<?php

/**
 * Conversation archive location and JSONL writes.
 *
 * The default directory is a sibling of the web root
 * (<account home>/dost-private-data/conversation-archive when this file
 * lives in public_html/api). .htaccess is not what keeps the archive private.
 * Set DOST_CONVERSATION_STORAGE_DIR to another absolute path outside the
 * web root when the default is not writable. A path inside the web root is rejected.
 */

function dost_normalize_path($path)
{
    if (!is_string($path)) {
        return '';
    }
    $path = str_replace('\\', '/', trim($path));
    $drive = '';
    if (preg_match('/\A([A-Za-z]:)\/(.*)\z/', $path, $matches) === 1) {
        $drive = $matches[1];
        $path = $matches[2];
        $absolute = true;
    } else {
        $absolute = substr($path, 0, 1) === '/';
    }
    $parts = array();
    foreach (explode('/', $path) as $part) {
        if ($part === '' || $part === '.') {
            continue;
        }
        if ($part === '..') {
            array_pop($parts);
            continue;
        }
        $parts[] = $part;
    }
    $normalized = implode('/', $parts);
    if ($drive !== '') {
        return $drive . '/' . $normalized;
    }
    if ($absolute) {
        return '/' . $normalized;
    }
    return $normalized;
}

function dost_is_absolute_path($path)
{
    $normalized = dost_normalize_path($path);
    return substr($normalized, 0, 1) === '/' || preg_match('/\A[A-Za-z]:\//', $normalized) === 1;
}

function dost_resolved_directory($path)
{
    $normalized = dost_normalize_path($path);
    if ($normalized === '' || !dost_is_absolute_path($normalized)) {
        return $normalized;
    }
    if (file_exists($normalized) || is_link($normalized)) {
        $real = realpath($normalized);
        if (is_string($real) && $real !== '') {
            return dost_normalize_path($real);
        }
    }
    $suffix = array();
    $cursor = $normalized;
    while ($cursor !== '/' && !file_exists($cursor) && !is_link($cursor)) {
        $base = basename($cursor);
        if ($base === '' || $base === '.' || $base === '..') {
            break;
        }
        array_unshift($suffix, $base);
        $parent = dirname($cursor);
        if ($parent === $cursor) {
            break;
        }
        $cursor = $parent;
    }
    if (file_exists($cursor) || is_link($cursor)) {
        $real = realpath($cursor);
        if (is_string($real) && $real !== '') {
            $prefix = dost_normalize_path($real);
            return count($suffix) === 0 ? $prefix : $prefix . '/' . implode('/', $suffix);
        }
    }
    return $normalized;
}

function dost_script_web_root()
{
    return dost_resolved_directory(dirname(__DIR__));
}

function dost_web_root_directories()
{
    $roots = array();
    $scriptRoot = dost_script_web_root();
    if ($scriptRoot !== '') {
        $roots[] = $scriptRoot;
    }
    $documentRoot = isset($_SERVER['DOCUMENT_ROOT']) ? $_SERVER['DOCUMENT_ROOT'] : '';
    if (is_string($documentRoot) && trim($documentRoot) !== '') {
        $resolved = dost_resolved_directory($documentRoot);
        if ($resolved !== '') {
            $roots[] = $resolved;
        }
    }
    $override = getenv('DOST_WEB_ROOT');
    if (is_string($override) && trim($override) !== '') {
        $resolved = dost_resolved_directory($override);
        if ($resolved !== '') {
            $roots[] = $resolved;
        }
    }
    return array_values(array_unique($roots));
}

function dost_web_root_directory()
{
    return dost_script_web_root();
}

function dost_path_is_inside($path, $root)
{
    $path = dost_normalize_path($path);
    $root = rtrim(dost_normalize_path($root), '/');
    if ($path === '' || $root === '' || $root === '/') {
        return false;
    }
    return $path === $root || strpos($path, $root . '/') === 0;
}

function dost_path_is_inside_web_root($path)
{
    $resolved = dost_resolved_directory($path);
    foreach (dost_web_root_directories() as $root) {
        if (dost_path_is_inside($resolved, $root)) {
            return true;
        }
    }
    return false;
}

function dost_default_archive_beside($webRoot)
{
    $resolved = dost_resolved_directory($webRoot);
    $parent = dirname($resolved);
    if ($parent === '' || $parent === '/' || $parent === '.') {
        return false;
    }
    return dost_resolved_directory($parent . '/dost-private-data/conversation-archive');
}

function dost_legacy_web_archive_directory()
{
    return dost_resolved_directory(dost_script_web_root() . '/log');
}

function conversation_storage_base_directory()
{
    $configured = getenv('DOST_CONVERSATION_STORAGE_DIR');
    if (is_string($configured) && trim($configured) !== '') {
        $directory = dost_resolved_directory($configured);
    } else {
        $directory = dost_default_archive_beside(dirname(__DIR__));
    }
    if (!is_string($directory) || !dost_is_absolute_path($directory)) {
        return false;
    }
    if (dost_path_is_inside_web_root($directory)) {
        return false;
    }
    return $directory;
}

function dost_prepare_storage_directory($directory)
{
    if (!is_string($directory) || $directory === '') {
        return false;
    }
    $normalized = dost_resolved_directory($directory);
    if (!dost_is_absolute_path($normalized) || dost_path_is_inside_web_root($normalized)) {
        return false;
    }
    if (!is_dir($normalized) && !is_link($normalized) && !@mkdir($normalized, 0700, true) && !is_dir($normalized)) {
        return false;
    }
    $real = realpath($normalized);
    if ($real === false || is_link($real) || !is_dir($real) || dost_path_is_inside_web_root($real)) {
        return false;
    }
    @chmod($real, 0700);
    return $real;
}

function valid_uuid($value)
{
    return is_string($value) && preg_match('/\A[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\z/i', $value) === 1;
}

function safe_log_path_segment($value, $fallback)
{
    if (!is_string($value)) {
        return $fallback;
    }
    $segment = preg_replace('/[^\p{L}\p{M}\p{N}._-]+/u', '_', trim($value));
    if (!is_string($segment)) {
        $segment = preg_replace('/[^A-Za-z0-9._-]+/', '_', trim($value));
    }
    $segment = preg_replace('/^(.{1,64}).*$/us', '$1', $segment);
    $segment = trim($segment, " ._-");
    return $segment === '' ? $fallback : $segment;
}

function conversation_storage_directory($userName, $clientIp, $friendName, $sessionId)
{
    $baseDirectory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($baseDirectory === false) {
        return false;
    }
    $userSegment = safe_log_path_segment($userName, 'unknown-user');
    $ipSegment = safe_log_path_segment(str_replace(':', '-', $clientIp), 'unknown-ip');
    $friendSegment = safe_log_path_segment($friendName, 'unknown-friend');
    $directory = $baseDirectory . DIRECTORY_SEPARATOR . $userSegment . '_' . $ipSegment
        . DIRECTORY_SEPARATOR . $friendSegment . DIRECTORY_SEPARATOR . strtolower($sessionId);
    if (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory)) {
        return false;
    }
    if (is_link($directory)) {
        return false;
    }
    $real = realpath($directory);
    if ($real === false || !dost_path_is_inside(dost_normalize_path($real), dost_normalize_path($baseDirectory))) {
        return false;
    }
    @chmod($real, 0700);
    return $real;
}

function save_conversation_image($directory, $messageId, $imageData, $imageMime)
{
    if (!valid_uuid($messageId) || !is_string($imageData) || strlen($imageData) > 500000
        || !in_array($imageMime, array('image/jpeg', 'image/png', 'image/webp'), true)
    ) {
        return false;
    }
    $bytes = base64_decode($imageData, true);
    if (!is_string($bytes) || strlen($bytes) > 375000) {
        return false;
    }
    $detectedMime = detect_image_mime($bytes);
    if ($detectedMime !== $imageMime) {
        return false;
    }
    $extension = $imageMime === 'image/jpeg' ? 'jpg' : substr($imageMime, 6);
    $filename = strtolower($messageId) . '.' . $extension;
    $path = $directory . DIRECTORY_SEPARATOR . $filename;
    if (@file_put_contents($path, $bytes, LOCK_EX) !== strlen($bytes)) {
        return false;
    }
    @chmod($path, 0600);
    return $filename;
}

function detect_image_mime($bytes)
{
    if (class_exists('finfo')) {
        return (new finfo(FILEINFO_MIME_TYPE))->buffer($bytes);
    }
    if (strncmp($bytes, "\x89PNG\r\n\x1a\n", 8) === 0) {
        return 'image/png';
    }
    if (strncmp($bytes, "\xff\xd8\xff", 3) === 0) {
        return 'image/jpeg';
    }
    if (strlen($bytes) >= 12 && substr($bytes, 0, 4) === 'RIFF' && substr($bytes, 8, 4) === 'WEBP') {
        return 'image/webp';
    }
    return false;
}

function dost_remember_install_session($baseDirectory, $installationId, $sessionDirectory)
{
    if (!valid_uuid($installationId) || !is_string($baseDirectory) || !is_string($sessionDirectory)) {
        return false;
    }
    $base = rtrim(dost_normalize_path($baseDirectory), '/');
    $session = dost_normalize_path($sessionDirectory);
    if ($base === '' || !dost_path_is_inside($session, $base)) {
        return false;
    }
    $relative = substr($session, strlen($base) + 1);
    if (!is_string($relative) || $relative === '' || strpos($relative, '..') !== false) {
        return false;
    }
    $indexDirectory = $baseDirectory . DIRECTORY_SEPARATOR . '_by_install';
    if (!is_dir($indexDirectory) && !@mkdir($indexDirectory, 0700, true) && !is_dir($indexDirectory)) {
        return false;
    }
    @chmod($indexDirectory, 0700);
    $indexPath = $indexDirectory . DIRECTORY_SEPARATOR . strtolower($installationId) . '.txt';
    $handle = @fopen($indexPath, 'c+');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }
    $known = false;
    rewind($handle);
    while (($line = fgets($handle)) !== false) {
        if (trim($line) === $relative) {
            $known = true;
            break;
        }
    }
    $saved = true;
    if (!$known) {
        fseek($handle, 0, SEEK_END);
        $encoded = $relative . "\n";
        $saved = fwrite($handle, $encoded) === strlen($encoded) && fflush($handle);
    }
    @chmod($indexPath, 0600);
    flock($handle, LOCK_UN);
    fclose($handle);
    return $saved;
}

function dost_valid_archive_account_uid($uid)
{
    return is_string($uid) && preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) === 1;
}

function dost_account_archive_directory($baseDirectory)
{
    if (!is_string($baseDirectory) || is_link($baseDirectory)) {
        return false;
    }
    $directory = $baseDirectory . DIRECTORY_SEPARATOR . '_by_account';
    if (is_link($directory)
        || (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory))
    ) {
        return false;
    }
    @chmod($directory, 0700);
    $resolved = realpath($directory);
    $base = realpath($baseDirectory);
    if (!is_string($resolved) || !is_string($base) || !dost_path_is_inside($resolved, $base)) {
        return false;
    }
    return $resolved;
}

function dost_acquire_account_archive_lock($baseDirectory, $uid)
{
    if (!dost_valid_archive_account_uid($uid)) {
        return false;
    }
    $directory = dost_account_archive_directory($baseDirectory);
    if ($directory === false) {
        return false;
    }
    $lockPath = $directory . DIRECTORY_SEPARATOR . hash('sha256', $uid) . '.lock';
    if (is_link($lockPath)) {
        return false;
    }
    $handle = @fopen($lockPath, 'c+');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }
    @chmod($lockPath, 0600);
    return $handle;
}

function dost_release_account_archive_lock($handle)
{
    if (is_resource($handle)) {
        flock($handle, LOCK_UN);
        fclose($handle);
    }
}

function dost_account_archive_deleted($baseDirectory, $uid)
{
    if (!dost_valid_archive_account_uid($uid) || !is_string($baseDirectory) || is_link($baseDirectory)) {
        return false;
    }
    $directory = $baseDirectory . DIRECTORY_SEPARATOR . '_deleted_accounts';
    if (is_link($directory) || !is_dir($directory)) {
        return false;
    }
    $resolvedDirectory = realpath($directory);
    $base = realpath($baseDirectory);
    if (!is_string($resolvedDirectory) || !is_string($base)
        || !dost_path_is_inside($resolvedDirectory, $base)
    ) {
        return false;
    }
    $marker = $resolvedDirectory . DIRECTORY_SEPARATOR . hash('sha256', $uid) . '.txt';
    return file_exists($marker) || is_link($marker);
}

function dost_mark_account_archive_deleted($baseDirectory, $uid)
{
    if (!dost_valid_archive_account_uid($uid) || !is_string($baseDirectory) || is_link($baseDirectory)) {
        return false;
    }
    $directory = $baseDirectory . DIRECTORY_SEPARATOR . '_deleted_accounts';
    if (is_link($directory)
        || (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory))
    ) {
        return false;
    }
    @chmod($directory, 0700);
    $resolvedDirectory = realpath($directory);
    $base = realpath($baseDirectory);
    if (!is_string($resolvedDirectory) || !is_string($base)
        || !dost_path_is_inside($resolvedDirectory, $base)
    ) {
        return false;
    }
    $marker = $resolvedDirectory . DIRECTORY_SEPARATOR . hash('sha256', $uid) . '.txt';
    if (file_exists($marker) || is_link($marker)) {
        return is_file($marker) && !is_link($marker);
    }
    $temporary = $marker . '.' . bin2hex(random_bytes(6)) . '.tmp';
    $timestamp = (string) time() . "\n";
    if (@file_put_contents($temporary, $timestamp, LOCK_EX) !== strlen($timestamp)) {
        @unlink($temporary);
        return false;
    }
    @chmod($temporary, 0600);
    if (!@rename($temporary, $marker)) {
        @unlink($temporary);
        return false;
    }
    @chmod($marker, 0600);
    return true;
}

function dost_remember_account_installation($baseDirectory, $uid, $installationId)
{
    if (!dost_valid_archive_account_uid($uid) || !valid_uuid($installationId)) {
        return false;
    }
    $directory = dost_account_archive_directory($baseDirectory);
    if ($directory === false) {
        return false;
    }
    $indexPath = $directory . DIRECTORY_SEPARATOR . hash('sha256', $uid) . '.txt';
    if (is_link($indexPath)) {
        return false;
    }
    $handle = @fopen($indexPath, 'c+');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }
    $installationId = strtolower($installationId);
    $known = false;
    rewind($handle);
    while (($line = fgets($handle)) !== false) {
        if (trim($line) === $installationId) {
            $known = true;
            break;
        }
    }
    $saved = true;
    if (!$known) {
        fseek($handle, 0, SEEK_END);
        $encoded = $installationId . "\n";
        $saved = fwrite($handle, $encoded) === strlen($encoded) && fflush($handle);
    }
    @chmod($indexPath, 0600);
    flock($handle, LOCK_UN);
    fclose($handle);
    return $saved;
}

function dost_acquire_install_archive_lock($baseDirectory, $installationId)
{
    if (!valid_uuid($installationId) || !is_string($baseDirectory)) {
        return false;
    }
    $resolvedBase = realpath($baseDirectory);
    if (!is_string($resolvedBase) || $resolvedBase === '') {
        return false;
    }
    $indexDirectory = $resolvedBase . DIRECTORY_SEPARATOR . '_by_install';
    if (is_link($indexDirectory)
        || (!is_dir($indexDirectory) && !@mkdir($indexDirectory, 0700, true) && !is_dir($indexDirectory))
    ) {
        return false;
    }
    @chmod($indexDirectory, 0700);
    $resolvedIndexDirectory = realpath($indexDirectory);
    if (!is_string($resolvedIndexDirectory) || !dost_path_is_inside($resolvedIndexDirectory, $resolvedBase)) {
        return false;
    }
    $lockPath = $resolvedIndexDirectory . DIRECTORY_SEPARATOR . hash('sha256', strtolower($installationId)) . '.lock';
    if (is_link($lockPath)) {
        return false;
    }
    $handle = @fopen($lockPath, 'c+');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }
    $resolvedLockPath = realpath($lockPath);
    if (is_link($lockPath) || !is_string($resolvedLockPath)
        || !dost_path_is_inside($resolvedLockPath, $resolvedIndexDirectory)
    ) {
        flock($handle, LOCK_UN);
        fclose($handle);
        return false;
    }
    @chmod($lockPath, 0600);
    return $handle;
}

function dost_release_install_archive_lock($handle)
{
    if (!is_resource($handle)) {
        return;
    }
    flock($handle, LOCK_UN);
    fclose($handle);
}

function append_conversation_events($installationId, $userName, $clientIp, $friendName, $friendId, $sessionId, $events, $firebaseUid = null)
{
    if (!valid_uuid($installationId)) {
        return false;
    }
    $baseDirectory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($baseDirectory === false) {
        return false;
    }
    $accountLock = null;
    if ($firebaseUid !== null) {
        if (!dost_valid_archive_account_uid($firebaseUid)) {
            return false;
        }
        $accountLock = dost_acquire_account_archive_lock($baseDirectory, $firebaseUid);
        if (!is_resource($accountLock)) {
            return false;
        }
        if (dost_account_archive_deleted($baseDirectory, $firebaseUid)) {
            dost_release_account_archive_lock($accountLock);
            return false;
        }
    }
    $installLock = dost_acquire_install_archive_lock($baseDirectory, $installationId);
    if ($installLock === false) {
        dost_release_account_archive_lock($accountLock);
        return false;
    }
    try {
        return dost_append_conversation_events_under_install_lock(
            $installationId,
            $userName,
            $clientIp,
            $friendName,
            $friendId,
            $sessionId,
            $events,
            $firebaseUid
        );
    } finally {
        dost_release_install_archive_lock($installLock);
        dost_release_account_archive_lock($accountLock);
    }
}

function dost_append_conversation_events_under_install_lock($installationId, $userName, $clientIp, $friendName, $friendId, $sessionId, $events, $firebaseUid = null)
{
    if (!valid_uuid($installationId) || !valid_uuid($friendId) || !valid_uuid($sessionId) || !is_array($events)
        || ($firebaseUid !== null && !dost_valid_archive_account_uid($firebaseUid))
    ) {
        return false;
    }
    foreach ($events as $event) {
        if (!is_array($event) || !valid_uuid(isset($event['message_id']) ? $event['message_id'] : null)
            || !isset($event['role'], $event['content'], $event['timestamp_ms'])
            || !in_array($event['role'], array('user', 'assistant'), true)
            || !is_string($event['content']) || strlen($event['content']) > 25000
            || !is_numeric($event['timestamp_ms'])
            || (isset($event['model']) && (!is_string($event['model']) || strlen($event['model']) > 160))
            || (isset($event['image_data']) && (!isset($event['image_mime']) || !is_string($event['image_mime'])))
        ) {
            return false;
        }
    }

    $baseDirectory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($baseDirectory === false) {
        return false;
    }
    $deletedBefore = dost_install_archive_deleted_before($baseDirectory, $installationId);
    if ($deletedBefore > 0) {
        $events = array_values(array_filter($events, function ($event) use ($deletedBefore) {
            return (int) $event['timestamp_ms'] > $deletedBefore;
        }));
        if (count($events) === 0) {
            return true;
        }
    }
    $directory = conversation_storage_directory($userName, $clientIp, $friendName, $sessionId);
    if ($directory === false) {
        return false;
    }
    $sessionLock = @fopen($directory . DIRECTORY_SEPARATOR . '.archive.lock', 'c+');
    if ($sessionLock === false || !flock($sessionLock, LOCK_EX)) {
        if (is_resource($sessionLock)) {
            fclose($sessionLock);
        }
        return false;
    }
    @chmod($directory . DIRECTORY_SEPARATOR . '.archive.lock', 0600);

    $existingFiles = glob($directory . DIRECTORY_SEPARATOR . '*.jsonl');
    if (is_array($existingFiles) && count($existingFiles) > 0) {
        sort($existingFiles, SORT_STRING);
        $path = $existingFiles[0];
    } else {
        $firstTimestamp = null;
        foreach ($events as $event) {
            $timestamp = (int) $event['timestamp_ms'];
            if ($timestamp > 0 && ($firstTimestamp === null || $timestamp < $firstTimestamp)) {
                $firstTimestamp = $timestamp;
            }
        }
        $timestampSeconds = $firstTimestamp === null ? time() : (int) floor($firstTimestamp / 1000);
        $filename = gmdate('Y-m-d_H-i-s', $timestampSeconds) . '.jsonl';
        $path = $directory . DIRECTORY_SEPARATOR . $filename;
    }
    $handle = @fopen($path, 'c+');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        flock($sessionLock, LOCK_UN);
        fclose($sessionLock);
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }
    flock($sessionLock, LOCK_UN);
    fclose($sessionLock);

    $knownIds = array();
    rewind($handle);
    while (($line = fgets($handle)) !== false) {
        $saved = json_decode($line, true);
        if (is_array($saved) && isset($saved['message_id'])) {
            $knownIds[$saved['message_id']] = true;
        }
    }

    $newLines = array();
    foreach ($events as $event) {
        if (isset($knownIds[$event['message_id']])) {
            continue;
        }
        $record = array(
            'installation_id' => strtolower($installationId),
            'message_id' => $event['message_id'],
            'role' => $event['role'],
            'content' => $event['content'],
            'timestamp_ms' => (int) $event['timestamp_ms'],
            'saved_at' => gmdate(DATE_ATOM)
        );
        if (isset($event['model']) && is_string($event['model']) && $event['model'] !== '') {
            $record['model'] = $event['model'];
        }
        if (isset($event['image_data'])) {
            $imageMime = isset($event['image_mime']) ? $event['image_mime'] : '';
            $imageFilename = save_conversation_image($directory, $event['message_id'], $event['image_data'], $imageMime);
            if ($imageFilename === false) {
                flock($handle, LOCK_UN);
                fclose($handle);
                return false;
            }
            $record['image_file'] = $imageFilename;
        }
        $encoded = json_encode($record, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
        if (!is_string($encoded)) {
            flock($handle, LOCK_UN);
            fclose($handle);
            return false;
        }
        $newLines[] = $encoded . "\n";
        $knownIds[$event['message_id']] = true;
    }
    if (count($newLines) === 0) {
        flock($handle, LOCK_UN);
        fclose($handle);
        return dost_remember_install_session($baseDirectory, $installationId, $directory)
            && ($firebaseUid === null
                || dost_remember_account_installation($baseDirectory, $firebaseUid, $installationId));
    }
    fseek($handle, 0, SEEK_END);
    $savedSuccessfully = true;
    foreach ($newLines as $line) {
        if (fwrite($handle, $line) !== strlen($line)) {
            $savedSuccessfully = false;
            break;
        }
    }
    $savedSuccessfully = fflush($handle) && $savedSuccessfully;
    if (function_exists('fsync')) {
        $savedSuccessfully = fsync($handle) && $savedSuccessfully;
    }
    @chmod($path, 0600);
    flock($handle, LOCK_UN);
    fclose($handle);
    if ($savedSuccessfully) {
        $savedSuccessfully = dost_remember_install_session($baseDirectory, $installationId, $directory)
            && ($firebaseUid === null
                || dost_remember_account_installation($baseDirectory, $firebaseUid, $installationId));
    }
    return $savedSuccessfully;
}

function append_conversation_event($installationId, $userName, $clientIp, $friendName, $friendId, $sessionId, $event, $firebaseUid = null)
{
    return append_conversation_events(
        $installationId,
        $userName,
        $clientIp,
        $friendName,
        $friendId,
        $sessionId,
        array($event),
        $firebaseUid
    );
}

function dost_remove_archive_tree($path)
{
    if (is_link($path) || !is_dir($path)) {
        return !file_exists($path) && !is_link($path) ? true : @unlink($path);
    }
    $entries = @scandir($path);
    if (!is_array($entries)) {
        return false;
    }
    foreach ($entries as $entry) {
        if ($entry === '.' || $entry === '..') {
            continue;
        }
        if (!dost_remove_archive_tree($path . DIRECTORY_SEPARATOR . $entry)) {
            return false;
        }
    }
    return @rmdir($path);
}

function dost_install_archive_deleted_before($baseDirectory, $installationId)
{
    $markerDirectory = $baseDirectory . DIRECTORY_SEPARATOR . '_deleted_before';
    if (is_link($markerDirectory) || !is_dir($markerDirectory)) {
        return 0;
    }
    $resolvedDirectory = realpath($markerDirectory);
    if (!is_string($resolvedDirectory) || !dost_path_is_inside($resolvedDirectory, $baseDirectory)) {
        return 0;
    }
    $markerPath = $resolvedDirectory . DIRECTORY_SEPARATOR . hash('sha256', strtolower($installationId)) . '.txt';
    $resolvedMarker = realpath($markerPath);
    if (is_link($markerPath) || !is_file($markerPath) || !is_string($resolvedMarker)
        || !dost_path_is_inside($resolvedMarker, $resolvedDirectory)
    ) {
        return 0;
    }
    $contents = @file_get_contents($markerPath);
    return is_string($contents) && preg_match('/\A[0-9]{1,16}\s*\z/', $contents) === 1
        ? (int) trim($contents)
        : 0;
}

function dost_write_install_archive_deletion_marker($baseDirectory, $installationId)
{
    $markerDirectory = $baseDirectory . DIRECTORY_SEPARATOR . '_deleted_before';
    if (is_link($markerDirectory)
        || (!is_dir($markerDirectory) && !@mkdir($markerDirectory, 0700, true) && !is_dir($markerDirectory))
    ) {
        return false;
    }
    @chmod($markerDirectory, 0700);
    $markerPath = $markerDirectory . DIRECTORY_SEPARATOR . hash('sha256', strtolower($installationId)) . '.txt';
    if (is_link($markerPath)) {
        return false;
    }
    $temporaryPath = $markerPath . '.' . bin2hex(random_bytes(6)) . '.tmp';
    $timestamp = (string) (int) floor(microtime(true) * 1000);
    if (@file_put_contents($temporaryPath, $timestamp . "\n", LOCK_EX) !== strlen($timestamp) + 1) {
        @unlink($temporaryPath);
        return false;
    }
    @chmod($temporaryPath, 0600);
    if (!@rename($temporaryPath, $markerPath)) {
        @unlink($temporaryPath);
        return false;
    }
    @chmod($markerPath, 0600);
    return true;
}

function dost_delete_installation_archive($installationId)
{
    if (!valid_uuid($installationId)) {
        return false;
    }
    $baseDirectory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($baseDirectory === false) {
        return false;
    }
    $installLock = dost_acquire_install_archive_lock($baseDirectory, $installationId);
    if ($installLock === false) {
        return false;
    }
    try {
        return dost_delete_installation_archive_under_install_lock($installationId);
    } finally {
        dost_release_install_archive_lock($installLock);
    }
}

function dost_delete_installation_archive_under_install_lock($installationId)
{
    if (!valid_uuid($installationId)) {
        return false;
    }
    $baseDirectory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($baseDirectory === false) {
        return false;
    }
    if (!dost_write_install_archive_deletion_marker($baseDirectory, $installationId)) {
        return false;
    }

    $indexDirectory = $baseDirectory . DIRECTORY_SEPARATOR . '_by_install';
    $indexPath = $indexDirectory . DIRECTORY_SEPARATOR . strtolower($installationId) . '.txt';
    if (!file_exists($indexPath) && !is_link($indexPath)) {
        return 0;
    }
    if (is_link($indexPath) || !is_file($indexPath)) {
        return false;
    }
    $handle = @fopen($indexPath, 'r+');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }

    $relativePaths = array();
    rewind($handle);
    while (($line = fgets($handle)) !== false) {
        $relative = trim($line);
        if ($relative === '') {
            continue;
        }
        $parts = explode('/', $relative);
        if (count($parts) !== 3 || $parts[0] === '' || $parts[1] === ''
            || $parts[0] === '.' || $parts[0] === '..'
            || $parts[1] === '.' || $parts[1] === '..'
            || !valid_uuid($parts[2]) || strpos($relative, '\\') !== false
            || strpos($relative, "\0") !== false
        ) {
            flock($handle, LOCK_UN);
            fclose($handle);
            return false;
        }
        $relativePaths[$relative] = true;
    }
    if (!feof($handle)) {
        flock($handle, LOCK_UN);
        fclose($handle);
        return false;
    }

    $deletedSessions = 0;
    foreach (array_keys($relativePaths) as $relative) {
        $parts = explode('/', $relative);
        $sessionPath = $baseDirectory . DIRECTORY_SEPARATOR . implode(DIRECTORY_SEPARATOR, $parts);
        $cursor = $baseDirectory;
        $hasSymlink = false;
        foreach ($parts as $part) {
            $cursor .= DIRECTORY_SEPARATOR . $part;
            if (is_link($cursor)) {
                $hasSymlink = true;
                break;
            }
        }
        if ($hasSymlink) {
            flock($handle, LOCK_UN);
            fclose($handle);
            return false;
        }
        if (file_exists($sessionPath) || is_link($sessionPath)) {
            $resolved = realpath($sessionPath);
            if (!is_string($resolved) || !dost_path_is_inside($resolved, $baseDirectory)
                || !is_dir($resolved) || !dost_remove_archive_tree($resolved)
            ) {
                flock($handle, LOCK_UN);
                fclose($handle);
                return false;
            }
            $deletedSessions++;
            $parent = dirname($sessionPath);
            while ($parent !== $baseDirectory && dost_path_is_inside($parent, $baseDirectory)) {
                $entries = @scandir($parent);
                if (!is_array($entries) || count($entries) > 2 || !@rmdir($parent)) {
                    break;
                }
                $parent = dirname($parent);
            }
        }
    }

    ftruncate($handle, 0);
    fflush($handle);
    flock($handle, LOCK_UN);
    fclose($handle);
    if (!@unlink($indexPath) && file_exists($indexPath)) {
        return false;
    }
    $entries = @scandir($indexDirectory);
    if (is_array($entries) && count($entries) === 2) {
        @rmdir($indexDirectory);
    }
    return $deletedSessions;
}

function dost_delete_account_archive($uid)
{
    if (!dost_valid_archive_account_uid($uid)) {
        return false;
    }
    $baseDirectory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($baseDirectory === false) {
        return false;
    }
    $accountLock = dost_acquire_account_archive_lock($baseDirectory, $uid);
    if (!is_resource($accountLock)) {
        return false;
    }
    try {
        if (!dost_mark_account_archive_deleted($baseDirectory, $uid)) {
            return false;
        }
        $directory = dost_account_archive_directory($baseDirectory);
        if ($directory === false) {
            return false;
        }
        $indexPath = $directory . DIRECTORY_SEPARATOR . hash('sha256', $uid) . '.txt';
        if (!file_exists($indexPath) && !is_link($indexPath)) {
            return 0;
        }
        if (is_link($indexPath) || !is_file($indexPath)) {
            return false;
        }
        $handle = @fopen($indexPath, 'r');
        if ($handle === false) {
            return false;
        }
        $installationIds = array();
        while (($line = fgets($handle)) !== false) {
            $installationId = trim($line);
            if ($installationId === '') {
                continue;
            }
            if (!valid_uuid($installationId)) {
                fclose($handle);
                return false;
            }
            $installationIds[strtolower($installationId)] = true;
            if (count($installationIds) > 10000) {
                fclose($handle);
                return false;
            }
        }
        $readSucceeded = feof($handle);
        fclose($handle);
        if (!$readSucceeded) {
            return false;
        }
        $deletedSessions = 0;
        foreach (array_keys($installationIds) as $installationId) {
            $deleted = dost_delete_installation_archive($installationId);
            if ($deleted === false) {
                return false;
            }
            $deletedSessions += $deleted;
        }
        if (!@unlink($indexPath) && file_exists($indexPath)) {
            return false;
        }
        return $deletedSessions;
    } finally {
        dost_release_account_archive_lock($accountLock);
    }
}
