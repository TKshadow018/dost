<?php

require_once __DIR__ . '/age_eligibility_support.php';
require_once __DIR__ . '/account_deletion_support.php';

const DOST_POST_IMAGE_MAX_BYTES = 20971520;
const DOST_POST_VIDEO_MAX_BYTES = 209715200;
const DOST_POST_TOTAL_MAX_BYTES = 314572800;
const DOST_POSTS_USER_MEDIA_QUOTA_BYTES = 1073741824;

function dost_posts_config()
{
    $config = array();
    $configPath = __DIR__ . '/config.php';
    if (is_file($configPath)) {
        $loaded = require $configPath;
        if (is_array($loaded)) {
            $config = $loaded;
        }
    }
    return $config;
}

function dost_posts_setting($environmentKey, $configKey, $config)
{
    $value = getenv($environmentKey);
    if (is_string($value) && trim($value) !== '') {
        return trim($value);
    }
    return isset($config[$configKey]) && is_string($config[$configKey])
        ? trim($config[$configKey])
        : '';
}

function dost_posts_age_access($claims, $now)
{
    $claims = is_array($claims) ? $claims : array();
    $cohort = isset($claims['dostAgeCohort']) && is_string($claims['dostAgeCohort'])
        ? $claims['dostAgeCohort']
        : 'unverified';
    $expiry = $claims['dostAgeEligibleUntil'] ?? null;
    $adultEligible = $cohort === 'adult'
        && ($claims['dostAgeEligible'] ?? false) === true
        && (is_int($expiry) || is_float($expiry))
        && $expiry > $now;
    return array(
        'age_cohort' => $cohort,
        'can_use_posts' => in_array($cohort, array('teen', 'adult'), true),
        'can_use_public' => $adultEligible
    );
}

function dost_posts_audience_allowed($identity, $audience)
{
    if (!is_array($identity) || ($identity['can_use_posts'] ?? false) !== true) {
        return false;
    }
    if ($audience === 'circle') {
        return true;
    }
    return $audience === 'public' && ($identity['can_use_public'] ?? false) === true;
}

function dost_posts_authorize($authorization, $config, $now)
{
    if (!is_string($authorization)
        || preg_match('/\ABearer\s+(\S+)\z/i', trim($authorization), $matches) !== 1
        || strlen($matches[1]) > 8192
    ) {
        return array('status' => 401, 'error' => 'Sign in to use Posts.');
    }
    if (!is_int($now)) {
        return array('status' => 503, 'error' => 'Posts are temporarily unavailable.');
    }
    $projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
    $apiKey = dost_posts_setting('DOST_FIREBASE_WEB_API_KEY', 'firebase_web_api_key', $config);
    if ($projectId === '' || $apiKey === '') {
        return array('status' => 503, 'error' => 'Posts are not configured.');
    }
    $identity = dost_age_http_json(
        'https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=' . rawurlencode($apiKey),
        array(),
        array('idToken' => $matches[1])
    );
    if ($identity === false) {
        return array('status' => 503, 'error' => 'Firebase identity verification is unavailable.');
    }
    if ($identity['status'] !== 200
        || !isset($identity['body']['users'][0]['localId'])
        || !is_string($identity['body']['users'][0]['localId'])
        || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $identity['body']['users'][0]['localId']) !== 1
    ) {
        return array('status' => 401, 'error' => 'Sign in again to use Posts.');
    }
    $uid = $identity['body']['users'][0]['localId'];
    $serviceToken = dost_posts_service_token(
        $config,
        'https://www.googleapis.com/auth/identitytoolkit'
    );
    if (!is_string($serviceToken)) {
        return array('status' => 503, 'error' => 'Firebase identity verification is unavailable.');
    }
    $account = dost_age_http_json(
        'https://identitytoolkit.googleapis.com/v1/projects/' . rawurlencode($projectId) . '/accounts:lookup',
        array('Authorization: Bearer ' . $serviceToken),
        array('localId' => array($uid))
    );
    if ($account === false || $account['status'] !== 200) {
        return array('status' => 503, 'error' => 'Firebase identity verification is unavailable.');
    }
    $accountUser = $account['body']['users'][0] ?? null;
    if (!is_array($accountUser)
        || !isset($accountUser['localId'])
        || !is_string($accountUser['localId'])
        || !hash_equals($uid, $accountUser['localId'])
        || ($accountUser['disabled'] ?? false) === true
    ) {
        return array('status' => 401, 'error' => 'Sign in again to use Posts.');
    }
    $claims = array();
    if (isset($accountUser['customAttributes'])) {
        if (!is_string($accountUser['customAttributes'])) {
            return array('status' => 503, 'error' => 'Firebase age verification is unavailable.');
        }
        $decodedClaims = json_decode($accountUser['customAttributes'], true);
        if (!is_array($decodedClaims)) {
            return array('status' => 503, 'error' => 'Firebase age verification is unavailable.');
        }
        $claims = $decodedClaims;
    }
    return array_merge(
        array('status' => 200, 'uid' => $uid),
        dost_posts_age_access($claims, $now)
    );
}

function dost_posts_authorization_header($server)
{
    foreach (array('HTTP_AUTHORIZATION', 'REDIRECT_HTTP_AUTHORIZATION') as $key) {
        if (isset($server[$key]) && is_string($server[$key])) {
            return trim($server[$key]);
        }
    }
    return '';
}

function dost_posts_service_token($config, $scope = 'https://www.googleapis.com/auth/datastore')
{
    $projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
    $serviceAccountPath = dost_posts_setting(
        'DOST_FIREBASE_SERVICE_ACCOUNT_PATH',
        'firebase_service_account_path',
        $config
    );
    if ($projectId === '' || $serviceAccountPath === ''
        || !is_file($serviceAccountPath) || !is_readable($serviceAccountPath)
    ) {
        return false;
    }
    $realPath = realpath($serviceAccountPath);
    $documentRoot = isset($_SERVER['DOCUMENT_ROOT']) && is_string($_SERVER['DOCUMENT_ROOT'])
        ? realpath($_SERVER['DOCUMENT_ROOT'])
        : false;
    if (!is_string($realPath)
        || ($documentRoot !== false
            && ($realPath === $documentRoot
                || strpos($realPath, rtrim($documentRoot, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR) === 0))
    ) {
        return false;
    }
    $contents = file_get_contents($realPath);
    $credentials = is_string($contents) ? json_decode($contents, true) : null;
    if (!is_array($credentials)
        || !isset($credentials['project_id'])
        || $credentials['project_id'] !== $projectId
    ) {
        return false;
    }
    return dost_age_service_account_token($credentials, $scope);
}

function dost_posts_storage_directory($config)
{
    $directory = dost_posts_setting('DOST_POSTS_STORAGE_DIR', 'posts_storage_directory', $config);
    if ($directory === '') {
        return false;
    }
    if (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory)) {
        return false;
    }
    $realPath = realpath($directory);
    $documentRoot = isset($_SERVER['DOCUMENT_ROOT']) && is_string($_SERVER['DOCUMENT_ROOT'])
        ? realpath($_SERVER['DOCUMENT_ROOT'])
        : false;
    if (!is_string($realPath)
        || ($documentRoot !== false
            && ($realPath === $documentRoot
                || strpos($realPath, rtrim($documentRoot, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR) === 0))
    ) {
        return false;
    }
    @chmod($realPath, 0700);
    return $realPath;
}

function dost_posts_valid_id($value)
{
    return is_string($value)
        && preg_match('/\A[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}\z/i', $value) === 1;
}

function dost_posts_valid_timestamp($value)
{
    return is_string($value)
        && preg_match('/\A\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?Z\z/', $value) === 1;
}

function dost_posts_valid_media_manifest($media, $totalBytes)
{
    if (!is_array($media) || count($media) > 12
        || !is_int($totalBytes) || $totalBytes < 0 || $totalBytes > DOST_POST_TOTAL_MAX_BYTES
    ) {
        return false;
    }
    $counts = array('image' => 0, 'audio' => 0, 'video' => 0);
    $ids = array();
    $sum = 0;
    foreach ($media as $item) {
        if (!is_array($item)
            || !isset($item['assetId'], $item['mediaType'], $item['mimeType'], $item['sizeBytes'])
            || !dost_posts_valid_id($item['assetId'])
            || !is_string($item['mediaType'])
            || !isset($counts[$item['mediaType']])
            || !is_string($item['mimeType'])
            || strlen($item['mimeType']) > 128
            || preg_match('/\A(?:image|audio|video)\/[A-Za-z0-9.+-]+\z/i', $item['mimeType']) !== 1
            || strtolower($item['mimeType']) === 'image/svg+xml'
            || !is_int($item['sizeBytes'])
            || $item['sizeBytes'] < 1
            || isset($ids[$item['assetId']])
        ) {
            return false;
        }
        $category = strtolower(strtok($item['mimeType'], '/'));
        if ($category !== $item['mediaType']) {
            return false;
        }
        if ($item['mediaType'] === 'image' && $item['sizeBytes'] > DOST_POST_IMAGE_MAX_BYTES) {
            return false;
        }
        if ($item['mediaType'] === 'video' && $item['sizeBytes'] > DOST_POST_VIDEO_MAX_BYTES) {
            return false;
        }
        $counts[$item['mediaType']]++;
        if ($counts['image'] > 10 || $counts['audio'] > 1 || $counts['video'] > 1) {
            return false;
        }
        $ids[$item['assetId']] = true;
        $sum += $item['sizeBytes'];
        if ($sum > DOST_POST_TOTAL_MAX_BYTES) {
            return false;
        }
    }
    return $sum === $totalBytes;
}

function dost_posts_decode_value($value)
{
    if (!is_array($value)) {
        return null;
    }
    if (array_key_exists('stringValue', $value)) {
        return $value['stringValue'];
    }
    if (array_key_exists('integerValue', $value)) {
        return (int) $value['integerValue'];
    }
    if (array_key_exists('doubleValue', $value)) {
        return (float) $value['doubleValue'];
    }
    if (array_key_exists('booleanValue', $value)) {
        return $value['booleanValue'] === true;
    }
    if (array_key_exists('timestampValue', $value)) {
        return $value['timestampValue'];
    }
    if (isset($value['arrayValue']) && is_array($value['arrayValue'])) {
        $values = $value['arrayValue']['values'] ?? array();
        return is_array($values) ? array_map('dost_posts_decode_value', $values) : null;
    }
    if (isset($value['mapValue']['fields']) && is_array($value['mapValue']['fields'])) {
        return dost_posts_decode_fields($value['mapValue']['fields']);
    }
    return null;
}

function dost_posts_decode_fields($fields)
{
    if (!is_array($fields)) {
        return array();
    }
    $decoded = array();
    foreach ($fields as $key => $value) {
        if (is_string($key)) {
            $decoded[$key] = dost_posts_decode_value($value);
        }
    }
    return $decoded;
}

function dost_posts_document_fields($document)
{
    return isset($document['fields']) && is_array($document['fields'])
        ? dost_posts_decode_fields($document['fields'])
        : array();
}

function dost_posts_http_json($url, $headers, $payload)
{
    if (isset($GLOBALS['dost_posts_http_transport']) && is_callable($GLOBALS['dost_posts_http_transport'])) {
        return call_user_func($GLOBALS['dost_posts_http_transport'], $url, $headers, $payload);
    }
    if (!function_exists('curl_init') || !is_string($url)) {
        return false;
    }
    $encoded = json_encode($payload, JSON_UNESCAPED_SLASHES);
    if (!is_string($encoded)) {
        return false;
    }
    $requestHeaders = array('Accept: application/json', 'Content-Type: application/json');
    foreach ($headers as $header) {
        if (!is_string($header) || preg_match('/[\r\n]/', $header) === 1) {
            return false;
        }
        $requestHeaders[] = $header;
    }
    $curl = curl_init($url);
    if ($curl === false) {
        return false;
    }
    curl_setopt_array($curl, array(
        CURLOPT_POST => true,
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_HTTPHEADER => $requestHeaders,
        CURLOPT_POSTFIELDS => $encoded,
        CURLOPT_CONNECTTIMEOUT => 10,
        CURLOPT_TIMEOUT => 30,
        CURLOPT_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_REDIR_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_FOLLOWLOCATION => false
    ));
    $response = curl_exec($curl);
    $status = (int) curl_getinfo($curl, CURLINFO_HTTP_CODE);
    $tooLarge = is_string($response) && strlen($response) > 2097152;
    curl_close($curl);
    if (!is_string($response) || $tooLarge) {
        return false;
    }
    $decoded = json_decode($response, true);
    return array(
        'status' => $status,
        'body' => is_array($decoded) ? $decoded : array()
    );
}

function dost_posts_document_path($projectId, $path)
{
    if (!is_string($path) || $path === '') {
        return false;
    }
    return dost_account_firestore_url($projectId, $path);
}

function dost_posts_get_document($projectId, $serviceToken, $path)
{
    $url = dost_posts_document_path($projectId, $path);
    if ($url === false) {
        return false;
    }
    return dost_account_firestore_get(
        $projectId,
        $serviceToken,
        dost_account_firestore_documents_root($projectId) . '/' . $path
    );
}

function dost_posts_media_entries($document)
{
    $fields = dost_posts_document_fields($document);
    return isset($fields['media']) && is_array($fields['media']) ? $fields['media'] : array();
}

function dost_posts_asset_path($root, $uid, $assetId)
{
    if (!is_string($root) || !is_string($uid)
        || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1
        || !dost_posts_valid_id($assetId)
    ) {
        return false;
    }
    $directory = rtrim($root, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR . hash('sha256', $uid);
    if (is_link($directory)
        || (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory))
    ) {
        return false;
    }
    @chmod($directory, 0700);
    return $directory . DIRECTORY_SEPARATOR . $assetId . '.bin';
}

function dost_posts_storage_lock($root, $uid)
{
    $directory = rtrim($root, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR . hash('sha256', $uid);
    if (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory)) {
        return false;
    }
    return dost_posts_storage_directory_lock($directory);
}

function dost_posts_storage_directory_lock($directory)
{
    if (!is_dir($directory) || is_link($directory)) {
        return false;
    }
    $path = $directory . DIRECTORY_SEPARATOR . '.quota.lock';
    if (is_link($path)) {
        return false;
    }
    $handle = @fopen($path, 'c');
    if ($handle === false || !flock($handle, LOCK_EX)) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        return false;
    }
    @chmod($path, 0600);
    return $handle;
}

function dost_posts_storage_unlock($handle)
{
    if (is_resource($handle)) {
        flock($handle, LOCK_UN);
        fclose($handle);
    }
}

function dost_posts_user_media_usage($root, $uid)
{
    if (!is_string($root) || !is_string($uid)
        || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1
    ) {
        return false;
    }
    $directory = rtrim($root, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR . hash('sha256', $uid);
    if (!is_dir($directory)) {
        return 0;
    }
    $entries = scandir($directory);
    if (!is_array($entries)) {
        return false;
    }
    $total = 0;
    foreach ($entries as $entry) {
        if ($entry === '.' || $entry === '..' || $entry === '.quota.lock') {
            continue;
        }
        if (preg_match('/\A[0-9a-f-]{36}\.bin\z|\A[0-9a-f-]{36}\.bin\.tmp-[0-9a-f]{16}\z/i', $entry) !== 1) {
            continue;
        }
        $path = $directory . DIRECTORY_SEPARATOR . $entry;
        if (!is_file($path) || is_link($path)) {
            return false;
        }
        $size = filesize($path);
        if (!is_int($size) || $size < 0) {
            return false;
        }
        $total += $size;
        if ($total > DOST_POSTS_USER_MEDIA_QUOTA_BYTES) {
            return $total;
        }
    }
    return $total;
}

function dost_posts_cleanup_stale_uploads($root, $uid, $cutoff)
{
    if (!is_string($root) || !is_string($uid) || !is_int($cutoff)) {
        return false;
    }
    $directory = rtrim($root, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR . hash('sha256', $uid);
    return dost_posts_cleanup_stale_temporary_files($directory, $cutoff);
}

function dost_posts_cleanup_stale_temporary_files($directory, $cutoff)
{
    if (!is_string($directory) || !is_int($cutoff) || is_link($directory)) {
        return false;
    }
    if (!is_dir($directory)) {
        return true;
    }

    $entries = scandir($directory);
    if (!is_array($entries)) {
        return false;
    }
    foreach ($entries as $entry) {
        if (preg_match('/\A[0-9a-f-]{36}\.bin\.tmp-[0-9a-f]{16}\z/i', $entry) !== 1) {
            continue;
        }
        $path = $directory . DIRECTORY_SEPARATOR . $entry;
        if (!is_file($path) || is_link($path)) {
            return false;
        }
        $modified = filemtime($path);
        if (!is_int($modified)) {
            return false;
        }
        if ($modified < $cutoff && !unlink($path)) {
            return false;
        }
    }
    return true;
}

function dost_posts_patch_if_unchanged($projectId, $serviceToken, $postId, $document, $fields)
{
    $updateTime = $document['updateTime'] ?? '';
    if (!dost_posts_valid_id($postId) || !dost_posts_valid_timestamp($updateTime)
        || !is_array($fields) || count($fields) === 0
    ) {
        return false;
    }
    $url = dost_posts_document_path($projectId, 'posts/' . $postId);
    if ($url === false) {
        return false;
    }
    $query = array('currentDocument.updateTime=' . rawurlencode($updateTime));
    foreach (array_keys($fields) as $field) {
        if (!in_array($field, array('status', 'updatedAt'), true)) {
            return false;
        }
        $query[] = 'updateMask.fieldPaths=' . rawurlencode($field);
    }
    return dost_account_http_json(
        'PATCH', $url . '?' . implode('&', $query),
        array('Authorization: Bearer ' . $serviceToken), array('fields' => $fields)
    );
}

function dost_posts_is_blocked($projectId, $serviceToken, $firstUid, $secondUid)
{
    $first = dost_posts_get_document(
        $projectId,
        $serviceToken,
        'peopleBlocks/' . $firstUid . '/blockedUsers/' . $secondUid
    );
    $second = dost_posts_get_document(
        $projectId,
        $serviceToken,
        'peopleBlocks/' . $secondUid . '/blockedUsers/' . $firstUid
    );
    if ($first === false || $second === false) {
        return null;
    }
    return $first !== null || $second !== null;
}

function dost_posts_mutual_circle_access($projectId, $serviceToken, $firstUid, $secondUid)
{
    $firstContact = dost_posts_get_document(
        $projectId,
        $serviceToken,
        'circleContacts/' . $firstUid . '/contacts/' . $secondUid
    );
    $secondContact = dost_posts_get_document(
        $projectId,
        $serviceToken,
        'circleContacts/' . $secondUid . '/contacts/' . $firstUid
    );
    $firstProfile = dost_posts_get_document($projectId, $serviceToken, 'circleProfiles/' . $firstUid);
    $secondProfile = dost_posts_get_document($projectId, $serviceToken, 'circleProfiles/' . $secondUid);
    if ($firstContact === false || $secondContact === false
        || $firstProfile === false || $secondProfile === false
    ) {
        return null;
    }
    $firstContactFields = dost_posts_document_fields($firstContact);
    $secondContactFields = dost_posts_document_fields($secondContact);
    $firstProfileFields = dost_posts_document_fields($firstProfile);
    $secondProfileFields = dost_posts_document_fields($secondProfile);
    return ($firstContactFields['status'] ?? '') === 'accepted'
        && ($secondContactFields['status'] ?? '') === 'accepted'
        && isset($firstProfileFields['uid'], $secondProfileFields['uid'])
        && $firstProfileFields['uid'] === $firstUid
        && $secondProfileFields['uid'] === $secondUid;
}

function dost_posts_validate_mentions($projectId, $serviceToken, $authorUid, $postFields, $mentions)
{
    if (!is_string($authorUid)
        || !is_array($postFields)
        || !isset($postFields['audience'])
        || !in_array($postFields['audience'], array('circle', 'public'), true)
        || !is_array($mentions)
        || count($mentions) > 10
        || array_values($mentions) !== $mentions
    ) {
        return false;
    }
    $circleUids = isset($postFields['circleUids']) && is_array($postFields['circleUids'])
        ? $postFields['circleUids']
        : array();
    $seen = array();
    foreach ($mentions as $mentionedUid) {
        if (!is_string($mentionedUid)
            || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $mentionedUid) !== 1
            || $mentionedUid === $authorUid
            || isset($seen[$mentionedUid])
            || ($postFields['audience'] === 'circle' && !in_array($mentionedUid, $circleUids, true))
        ) {
            return false;
        }
        $seen[$mentionedUid] = true;
        $blocked = dost_posts_is_blocked($projectId, $serviceToken, $authorUid, $mentionedUid);
        if ($blocked === null) {
            return null;
        }
        if ($blocked) {
            return false;
        }
        $mutual = dost_posts_mutual_circle_access($projectId, $serviceToken, $authorUid, $mentionedUid);
        if ($mutual === null) {
            return null;
        }
        if (!$mutual) {
            return false;
        }
    }
    return true;
}

function dost_posts_comment_rate_limit_allows($uid, $now, $limit = 10, $windowSeconds = 60)
{
    if (!is_string($uid) || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1
        || !is_int($now) || !is_int($limit) || $limit < 1
        || !is_int($windowSeconds) || $windowSeconds < 1
    ) {
        return null;
    }
    $directory = rtrim(sys_get_temp_dir(), DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR
        . 'dost-post-comment-rate-limit-' . substr(hash('sha256', __DIR__), 0, 16);
    if (is_link($directory)
        || (!is_dir($directory) && !@mkdir($directory, 0700, true) && !is_dir($directory))
    ) {
        return null;
    }
    @chmod($directory, 0700);
    $path = $directory . DIRECTORY_SEPARATOR . hash('sha256', $uid) . '.json';
    if (is_link($path)) {
        return null;
    }
    $handle = @fopen($path, 'c+');
    if ($handle === false) {
        return null;
    }
    if (!flock($handle, LOCK_EX)) {
        fclose($handle);
        return null;
    }
    $contents = stream_get_contents($handle);
    $timestamps = !is_string($contents) || trim($contents) === ''
        ? array()
        : json_decode($contents, true);
    if (!is_array($timestamps)) {
        flock($handle, LOCK_UN);
        fclose($handle);
        return null;
    }
    $timestamps = array_values(array_filter($timestamps, function ($timestamp) use ($now, $windowSeconds) {
        return is_int($timestamp) && $timestamp > $now - $windowSeconds;
    }));
    $allowed = count($timestamps) < $limit;
    if ($allowed) {
        $timestamps[] = $now;
    }
    rewind($handle);
    $encoded = json_encode($timestamps);
    if (!is_string($encoded) || !ftruncate($handle, 0)
        || fwrite($handle, $encoded) !== strlen($encoded)
    ) {
        $allowed = null;
    }
    fflush($handle);
    @chmod($path, 0600);
    flock($handle, LOCK_UN);
    fclose($handle);
    return $allowed;
}

function dost_posts_can_access($projectId, $serviceToken, $uid, $document, $identity)
{
    $fields = dost_posts_document_fields($document);
    if (!isset($fields['authorUid'], $fields['audience'], $fields['status'])
        || !is_string($fields['authorUid'])
        || !is_string($fields['audience'])
        || !is_string($fields['status'])
    ) {
        return false;
    }
    if (!dost_posts_audience_allowed($identity, $fields['audience'])) {
        return false;
    }
    $authorUid = $fields['authorUid'];
    if ($authorUid === $uid) {
        return in_array($fields['status'], array('uploading', 'published'), true);
    }
    if ($fields['status'] !== 'published') {
        return false;
    }
    $blocked = dost_posts_is_blocked($projectId, $serviceToken, $uid, $authorUid);
    if ($blocked === null || $blocked) {
        return $blocked === null ? null : false;
    }
    if ($fields['audience'] === 'public') {
        return true;
    }
    $circleUids = isset($fields['circleUids']) && is_array($fields['circleUids'])
        ? $fields['circleUids']
        : array();
    if ($fields['audience'] !== 'circle' || !in_array($uid, $circleUids, true)) {
        return false;
    }
    return dost_posts_mutual_circle_access($projectId, $serviceToken, $uid, $authorUid);
}

function dost_posts_firestore_query($projectId, $serviceToken, $where, $limit, $cursor = null)
{
    $root = dost_account_firestore_documents_root($projectId);
    $url = 'https://firestore.googleapis.com/v1/'
        . implode('/', array_map('rawurlencode', explode('/', $root))) . ':runQuery';
    $url = str_replace('%28default%29', '(default)', $url);
    $structuredQuery = array(
        'from' => array(array('collectionId' => 'posts')),
        'orderBy' => array(
            array(
                'field' => array('fieldPath' => 'createdAt'),
                'direction' => 'DESCENDING'
            ),
            array(
                'field' => array('fieldPath' => '__name__'),
                'direction' => 'DESCENDING'
            )
        ),
        'limit' => $limit
    );
    if ($where !== null) {
        $structuredQuery['where'] = $where;
    }
    if ($cursor !== null) {
        if (!is_array($cursor)
            || !isset($cursor['createdAt'], $cursor['postId'])
            || !is_string($cursor['createdAt'])
            || !dost_posts_valid_id($cursor['postId'])
            || !dost_posts_valid_timestamp($cursor['createdAt'])
        ) {
            return false;
        }
        $structuredQuery['startAt'] = array(
            'before' => false,
            'values' => array(
                array('timestampValue' => $cursor['createdAt']),
                array('referenceValue' => $root . '/posts/' . $cursor['postId'])
            )
        );
    }
    $response = dost_posts_http_json(
        $url,
        array('Authorization: Bearer ' . $serviceToken),
        array('structuredQuery' => $structuredQuery)
    );
    if ($response === false || $response['status'] !== 200 || !is_array($response['body'])) {
        return false;
    }
    $documents = array();
    foreach ($response['body'] as $row) {
        if (is_array($row) && isset($row['document']['name']) && is_string($row['document']['name'])) {
            $documents[] = $row['document'];
        }
    }
    return $documents;
}

function dost_posts_batch_get($projectId, $serviceToken, $paths)
{
    $root = dost_account_firestore_documents_root($projectId);
    $names = array();
    foreach (array_values(array_unique($paths)) as $path) {
        if (!is_string($path) || $path === '' || strpos($path, '..') !== false) {
            return false;
        }
        $names[] = $root . '/' . $path;
    }
    if (count($names) === 0) {
        return array();
    }
    $url = 'https://firestore.googleapis.com/v1/'
        . implode('/', array_map('rawurlencode', explode('/', $root))) . ':batchGet';
    $url = str_replace('%28default%29', '(default)', $url);
    $response = dost_posts_http_json(
        $url,
        array('Authorization: Bearer ' . $serviceToken),
        array('documents' => $names)
    );
    if ($response === false || $response['status'] !== 200 || !is_array($response['body'])) {
        return false;
    }
    $documents = array();
    foreach ($response['body'] as $row) {
        if (isset($row['found']['name']) && is_string($row['found']['name'])) {
            $documents[$row['found']['name']] = $row['found'];
        }
    }
    return $documents;
}

function dost_posts_feed_accessible($projectId, $serviceToken, $uid, $document, $relatedDocuments, $identity)
{
    $fields = dost_posts_document_fields($document);
    $authorUid = $fields['authorUid'] ?? '';
    $audience = $fields['audience'] ?? '';
    if (!is_string($authorUid) || !is_string($audience) || ($fields['status'] ?? '') !== 'published') {
        return false;
    }
    if (preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $authorUid) !== 1
        || !in_array($audience, array('circle', 'public'), true)
        || !dost_posts_audience_allowed($identity, $audience)
    ) {
        return false;
    }
    if ($authorUid === $uid) {
        return true;
    }
    $root = dost_account_firestore_documents_root($projectId);
    $blockedPaths = array(
        $root . '/peopleBlocks/' . $uid . '/blockedUsers/' . $authorUid,
        $root . '/peopleBlocks/' . $authorUid . '/blockedUsers/' . $uid
    );
    foreach ($blockedPaths as $path) {
        if (isset($relatedDocuments[$path])) {
            return false;
        }
    }
    if ($audience === 'public') {
        return true;
    }
    if ($audience !== 'circle' || !in_array($uid, $fields['circleUids'] ?? array(), true)) {
        return false;
    }
    $firstContactPath = $root . '/circleContacts/' . $uid . '/contacts/' . $authorUid;
    $secondContactPath = $root . '/circleContacts/' . $authorUid . '/contacts/' . $uid;
    $firstProfilePath = $root . '/circleProfiles/' . $uid;
    $secondProfilePath = $root . '/circleProfiles/' . $authorUid;
    $firstContact = isset($relatedDocuments[$firstContactPath])
        ? dost_posts_document_fields($relatedDocuments[$firstContactPath])
        : array();
    $secondContact = isset($relatedDocuments[$secondContactPath])
        ? dost_posts_document_fields($relatedDocuments[$secondContactPath])
        : array();
    $firstProfile = isset($relatedDocuments[$firstProfilePath])
        ? dost_posts_document_fields($relatedDocuments[$firstProfilePath])
        : array();
    $secondProfile = isset($relatedDocuments[$secondProfilePath])
        ? dost_posts_document_fields($relatedDocuments[$secondProfilePath])
        : array();
    return ($firstContact['status'] ?? '') === 'accepted'
        && ($secondContact['status'] ?? '') === 'accepted'
        && ($firstProfile['uid'] ?? '') === $uid
        && ($secondProfile['uid'] ?? '') === $authorUid;
}

function dost_posts_delete_user_media($storageDirectory, $uid)
{
    if (!is_string($storageDirectory) || !is_string($uid)
        || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1
    ) {
        return false;
    }
    $directory = rtrim($storageDirectory, DIRECTORY_SEPARATOR)
        . DIRECTORY_SEPARATOR . hash('sha256', $uid);
    if (!is_dir($directory)) {
        return true;
    }
    $realPath = realpath($directory);
    if (!is_string($realPath)
        || strpos($realPath, rtrim($storageDirectory, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR) !== 0
    ) {
        return false;
    }
    $entries = scandir($realPath);
    if (!is_array($entries)) {
        return false;
    }
    foreach ($entries as $entry) {
        if ($entry === '.' || $entry === '..') {
            continue;
        }
        $path = $realPath . DIRECTORY_SEPARATOR . $entry;
        if (!is_file($path) || !unlink($path)) {
            return false;
        }
    }
    return rmdir($realPath);
}

function dost_posts_delete_account_data($projectId, $serviceToken, $uid, $storageDirectory)
{
    if (!is_string($uid) || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1) {
        return false;
    }
    if (!is_string($storageDirectory) || $storageDirectory === '') {
        $existingPosts = dost_account_firestore_query(
            $projectId,
            $serviceToken,
            null,
            'posts',
            false,
            dost_account_field_filter('authorUid', 'EQUAL', $uid),
            1
        );
        if ($existingPosts === false || count($existingPosts) > 0) {
            return false;
        }
    } else {
        $storageLock = dost_posts_storage_lock($storageDirectory, $uid);
        if ($storageLock === false) {
            return false;
        }
        $postsDeleted = dost_account_firestore_process_query(
            $projectId,
            $serviceToken,
            null,
            'posts',
            false,
            dost_account_field_filter('authorUid', 'EQUAL', $uid),
            function ($post) use ($projectId, $serviceToken, $uid, $storageDirectory) {
                $fields = dost_posts_document_fields($post);
                foreach (isset($fields['media']) && is_array($fields['media']) ? $fields['media'] : array() as $media) {
                    if (!is_array($media) || !isset($media['assetId'])
                        || !dost_posts_valid_id($media['assetId'])
                    ) {
                        return false;
                    }
                    $path = dost_posts_asset_path($storageDirectory, $uid, $media['assetId']);
                    if ($path === false || (is_file($path) && !unlink($path))) {
                        return false;
                    }
                }
                return dost_account_firestore_delete_tree($projectId, $serviceToken, $post['name']);
            }
        );
        if (!$postsDeleted || !dost_posts_delete_user_media($storageDirectory, $uid)) {
            dost_posts_storage_unlock($storageLock);
            return false;
        }
        dost_posts_storage_unlock($storageLock);
    }
    foreach (array(
        array('comments', 'authorUid'),
        array('likes', 'authorUid'),
        array('items', 'postAuthorUid')
    ) as $query) {
        if (!dost_account_firestore_process_query(
            $projectId,
            $serviceToken,
            null,
            $query[0],
            true,
            dost_account_field_filter($query[1], 'EQUAL', $uid),
            function ($document) use ($projectId, $serviceToken) {
                return dost_account_firestore_delete_tree($projectId, $serviceToken, $document['name']);
            }
        )) {
            return false;
        }
    }
    foreach (array('reporterUid', 'targetUid') as $reportField) {
        if (!dost_account_pseudonymize_reports(
            $projectId,
            $serviceToken,
            'postReports',
            $uid,
            $reportField
        )) {
            return false;
        }
    }
    foreach (array(
        'postBookmarks/' . $uid . '/items',
        'postMutes/' . $uid . '/authors'
    ) as $collectionPath) {
        if (!dost_account_firestore_delete_collection($projectId, $serviceToken, $collectionPath)) {
            return false;
        }
    }
    return true;
}
