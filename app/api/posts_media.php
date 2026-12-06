<?php

require_once __DIR__ . '/posts_support.php';
require_once __DIR__ . '/posts_media_validation.php';
require_once __DIR__ . '/posts_cleanup_support.php';

function dost_posts_media_respond($status, $payload)
{
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    echo json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function dost_posts_media_header($name)
{
    $key = 'HTTP_' . strtoupper(str_replace('-', '_', $name));
    if (isset($_SERVER[$key]) && is_string($_SERVER[$key])) {
        return trim($_SERVER[$key]);
    }
    return '';
}

function dost_posts_media_find($document, $assetId)
{
    foreach (dost_posts_media_entries($document) as $entry) {
        if (is_array($entry) && ($entry['assetId'] ?? '') === $assetId) {
            return $entry;
        }
    }
    return null;
}

function dost_posts_media_send_file($path, $method)
{
    $size = filesize($path);
    if (!is_int($size) || $size < 1) {
        dost_posts_media_respond(404, array('error' => 'Media is unavailable.'));
    }
    $start = 0;
    $end = $size - 1;
    $status = 200;
    $range = dost_posts_media_header('Range');
    if ($range !== '') {
        if (preg_match('/\Abytes=(\d*)-(\d*)\z/', $range, $matches) !== 1
            || ($matches[1] === '' && $matches[2] === '')
        ) {
            header('Content-Range: bytes */' . $size);
            dost_posts_media_respond(416, array('error' => 'Invalid media range.'));
        }
        if ($matches[1] === '') {
            $suffix = (int) $matches[2];
            if ($suffix < 1) {
                header('Content-Range: bytes */' . $size);
                dost_posts_media_respond(416, array('error' => 'Invalid media range.'));
            }
            $start = max(0, $size - $suffix);
        } else {
            $start = (int) $matches[1];
            if ($matches[2] !== '') {
                $end = min($size - 1, (int) $matches[2]);
            }
        }
        if ($start >= $size || $end < $start) {
            header('Content-Range: bytes */' . $size);
            dost_posts_media_respond(416, array('error' => 'Invalid media range.'));
        }
        $status = 206;
    }
    $length = $end - $start + 1;
    http_response_code($status);
    header('Content-Type: application/octet-stream');
    header('Content-Disposition: attachment; filename="dost-post-media.bin"');
    header('X-Content-Type-Options: nosniff');
    header('Cache-Control: private, no-store, max-age=0');
    header('Accept-Ranges: bytes');
    header('Content-Length: ' . $length);
    if ($status === 206) {
        header('Content-Range: bytes ' . $start . '-' . $end . '/' . $size);
    }
    if ($method === 'HEAD') {
        exit;
    }
    $handle = fopen($path, 'rb');
    if ($handle === false || fseek($handle, $start) !== 0) {
        if (is_resource($handle)) {
            fclose($handle);
        }
        error_log('Dost post media could not be opened for streaming.');
        exit;
    }
    $remaining = $length;
    while ($remaining > 0 && !feof($handle)) {
        $chunk = fread($handle, min(1048576, $remaining));
        if (!is_string($chunk) || $chunk === '') {
            break;
        }
        echo $chunk;
        $remaining -= strlen($chunk);
        flush();
    }
    fclose($handle);
    exit;
}

$method = isset($_SERVER['REQUEST_METHOD']) && is_string($_SERVER['REQUEST_METHOD'])
    ? strtoupper($_SERVER['REQUEST_METHOD'])
    : '';
if (!in_array($method, array('GET', 'HEAD', 'PUT', 'POST', 'DELETE'), true)) {
    header('Allow: GET, HEAD, PUT, POST, DELETE');
    dost_posts_media_respond(405, array('error' => 'This request method is not supported.'));
}

$authorization = dost_posts_authorization_header($_SERVER);
$config = dost_posts_config();
$identity = dost_posts_authorize($authorization, $config, time());
if (!is_array($identity) || ($identity['status'] ?? 503) !== 200
    || !isset($identity['uid']) || !is_string($identity['uid'])
) {
    $status = is_array($identity) && isset($identity['status']) ? (int) $identity['status'] : 503;
    $message = is_array($identity) && isset($identity['error']) && is_string($identity['error'])
        ? $identity['error']
        : 'Posts media is temporarily unavailable.';
    dost_posts_media_respond($status, array('error' => $message));
}
$projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
$serviceToken = dost_posts_service_token($config);
if ($projectId === '' || !is_string($serviceToken)) {
    error_log('Dost Posts media service is not configured.');
    dost_posts_media_respond(503, array('error' => 'Posts media is temporarily unavailable.'));
}
$postId = isset($_GET['post_id']) && is_string($_GET['post_id']) ? $_GET['post_id'] : '';
if (!dost_posts_valid_id($postId)) {
    dost_posts_media_respond(400, array('error' => 'A valid post id is required.'));
}
$post = dost_posts_get_document($projectId, $serviceToken, 'posts/' . $postId);
if ($post === false) {
    dost_posts_media_respond(503, array('error' => 'Could not verify access to this post.'));
}
if ($post === null) {
    dost_posts_media_respond(404, array('error' => 'Post not found.'));
}
$postFields = dost_posts_document_fields($post);
$uid = $identity['uid'];
$authorUid = $postFields['authorUid'] ?? '';
$postStatus = $postFields['status'] ?? '';
$action = isset($_GET['action']) && is_string($_GET['action']) ? $_GET['action'] : '';

if ($method === 'DELETE') {
    if ($authorUid !== $uid) {
        dost_posts_media_respond(403, array('error' => 'Only the post author can delete this post.'));
    }
    $root = dost_posts_storage_directory($config);
    $mediaEntries = dost_posts_media_entries($post);
    $lock = false;
    $references = array();
    if (count($mediaEntries) > 0) {
        $lock = $root === false ? false : dost_posts_storage_lock($root, $uid);
        if ($lock === false) {
            dost_posts_media_respond(503, array('error' => 'Posts media storage is not configured.'));
        }
        $current = dost_posts_get_document($projectId, $serviceToken, 'posts/' . $postId);
        if ($current === false) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond(503, array('error' => 'Could not verify the post for deletion.'));
        }
        if ($current === null) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond(200, array('deleted' => true));
        }
        $currentFields = dost_posts_document_fields($current);
        if (($currentFields['authorUid'] ?? '') !== $uid
            || ($currentFields['createdAt'] ?? null) !== ($postFields['createdAt'] ?? null)
            || dost_posts_media_entries($current) !== $mediaEntries
        ) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond(409, array('error' => 'The post changed. Refresh and retry deletion.'));
        }
        $references = dost_posts_other_asset_references($projectId, $serviceToken, $uid, $postId);
        if ($references === false) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond(503, array('error' => 'Could not verify media ownership. Try again.'));
        }
    }
    foreach ($mediaEntries as $entry) {
        $assetId = is_array($entry) ? ($entry['assetId'] ?? '') : '';
        if (isset($references[$assetId])) {
            continue;
        }
        $path = $root === false ? false : dost_posts_asset_path($root, $uid, $assetId);
        if ($path === false || (is_file($path) && !unlink($path))) {
            dost_posts_storage_unlock($lock);
            error_log('Dost post media could not be removed during post deletion.');
            dost_posts_media_respond(503, array('error' => 'Could not remove post media. Please retry.'));
        }
    }
    if (!dost_account_firestore_process_query(
        $projectId,
        $serviceToken,
        null,
        'items',
        true,
        dost_account_field_filter('postId', 'EQUAL', $postId),
        function ($bookmark) use ($projectId, $serviceToken) {
            return dost_account_firestore_delete_tree($projectId, $serviceToken, $bookmark['name']);
        }
    )) {
        dost_posts_storage_unlock($lock);
        error_log('Dost bookmarks could not be removed during post deletion.');
        dost_posts_media_respond(503, array('error' => 'Could not remove saved-post references. Please retry.'));
    }
    if (!dost_account_firestore_delete_tree(
        $projectId,
        $serviceToken,
        dost_account_firestore_documents_root($projectId) . '/posts/' . $postId
    )) {
        dost_posts_storage_unlock($lock);
        error_log('Dost post document could not be removed after media deletion.');
        dost_posts_media_respond(503, array('error' => 'Could not delete the post. Please retry.'));
    }
    dost_posts_storage_unlock($lock);
    dost_posts_media_respond(200, array('deleted' => true));
}

if ($method === 'POST' && $action === 'publish') {
    if ($authorUid !== $uid || $postStatus !== 'uploading') {
        dost_posts_media_respond(403, array('error' => 'This post cannot be published by this account.'));
    }
    if (!dost_posts_audience_allowed($identity, $postFields['audience'] ?? '')) {
        dost_posts_media_respond(403, array('error' => 'This account cannot publish to this audience.'));
    }
    $media = dost_posts_media_entries($post);
    $fields = dost_posts_document_fields($post);
    $totalBytes = $fields['totalMediaBytes'] ?? null;
    if (!dost_posts_valid_media_manifest($media, $totalBytes)) {
        dost_posts_media_respond(400, array('error' => 'The post media manifest is invalid.'));
    }
    $root = dost_posts_storage_directory($config);
    if ($root === false) {
        dost_posts_media_respond(503, array('error' => 'Posts media storage is not configured.'));
    }
    $lock = dost_posts_storage_lock($root, $uid);
    if ($lock === false) {
        dost_posts_media_respond(503, array('error' => 'Could not reserve media storage for this account.'));
    }
    $post = dost_posts_get_document($projectId, $serviceToken, 'posts/' . $postId);
    $fields = dost_posts_document_fields($post);
    if ($post === false) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not verify the post draft.'));
    }
    if ($post === null || ($fields['authorUid'] ?? '') !== $uid || ($fields['status'] ?? '') !== 'uploading') {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(409, array('error' => 'This draft is no longer available. Retry the post.'));
    }
    $media = dost_posts_media_entries($post);
    if (!dost_posts_valid_media_manifest($media, $fields['totalMediaBytes'] ?? null)) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(400, array('error' => 'The post media manifest is invalid.'));
    }
    $references = dost_posts_other_asset_references($projectId, $serviceToken, $uid, $postId);
    if ($references === false) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not verify media ownership. Try again.'));
    }
    foreach ($media as $entry) {
        if (isset($references[$entry['assetId']])) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond(409, array('error' => 'This attachment is already used by another post.'));
        }
        $path = dost_posts_asset_path($root, $uid, $entry['assetId']);
        if ($path === false || !is_file($path) || filesize($path) !== $entry['sizeBytes']) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond(409, array('error' => 'A media upload is incomplete. Retry the upload.'));
        }
        $validationError = dost_posts_validate_media_file($path, $entry, $config);
        if ($validationError !== null) {
            dost_posts_storage_unlock($lock);
            dost_posts_media_respond($validationError['status'], array('error' => $validationError['error']));
        }
    }
    $response = dost_posts_patch_if_unchanged($projectId, $serviceToken, $postId, $post, array(
        'status' => array('stringValue' => 'published'),
        'updatedAt' => array('timestampValue' => gmdate('Y-m-d\TH:i:s\Z'))
    ));
    dost_posts_storage_unlock($lock);
    if ($response === false || $response['status'] !== 200) {
        error_log('Dost post publishing failed in Firestore.');
        dost_posts_media_respond(503, array('error' => 'Could not publish the post. Please retry.'));
    }
    dost_posts_media_respond(200, array('published' => true));
}

if ($method === 'PUT' || ($method === 'POST' && $action === 'upload')) {
    if ($authorUid !== $uid || $postStatus !== 'uploading') {
        dost_posts_media_respond(403, array('error' => 'Only the author can upload to this draft.'));
    }
    if (!dost_posts_audience_allowed($identity, $postFields['audience'] ?? '')) {
        dost_posts_media_respond(403, array('error' => 'This account cannot publish to this audience.'));
    }
    $postMedia = dost_posts_media_entries($post);
    $postMediaBytes = $postFields['totalMediaBytes'] ?? null;
    if (!dost_posts_valid_media_manifest($postMedia, $postMediaBytes)) {
        dost_posts_media_respond(400, array('error' => 'The post media manifest is invalid.'));
    }
    $assetId = isset($_GET['asset_id']) && is_string($_GET['asset_id']) ? $_GET['asset_id'] : '';
    if (!dost_posts_valid_id($assetId)) {
        dost_posts_media_respond(400, array('error' => 'A valid media id is required.'));
    }
    $entry = dost_posts_media_find($post, $assetId);
    $contentLength = isset($_SERVER['CONTENT_LENGTH']) ? (int) $_SERVER['CONTENT_LENGTH'] : 0;
    if (!is_array($entry) || $contentLength !== ($entry['sizeBytes'] ?? -1)) {
        dost_posts_media_respond(400, array('error' => 'The upload does not match the post media manifest.'));
    }
    $contentType = dost_posts_media_header('Content-Type');
    if ($contentType !== '' && strtolower($contentType) !== strtolower($entry['mimeType'])) {
        dost_posts_media_respond(415, array('error' => 'The media type does not match the selected file.'));
    }
    $root = dost_posts_storage_directory($config);
    $path = $root === false ? false : dost_posts_asset_path($root, $uid, $assetId);
    if ($path === false) {
        dost_posts_media_respond(503, array('error' => 'Posts media storage is not configured.'));
    }
    $lock = dost_posts_storage_lock($root, $uid);
    if ($lock === false) {
        dost_posts_media_respond(503, array('error' => 'Could not reserve media storage for this account.'));
    }
    $post = dost_posts_get_document($projectId, $serviceToken, 'posts/' . $postId);
    $fields = dost_posts_document_fields($post);
    if ($post === false) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not verify the post draft.'));
    }
    if ($post === null || ($fields['authorUid'] ?? '') !== $uid || ($fields['status'] ?? '') !== 'uploading'
        || dost_posts_media_find($post, $assetId) !== $entry
    ) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(409, array('error' => 'This draft is no longer available. Retry the post.'));
    }
    $references = dost_posts_other_asset_references($projectId, $serviceToken, $uid, $postId);
    if ($references === false) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not verify media ownership. Try again.'));
    }
    if (isset($references[$assetId])) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(409, array('error' => 'This attachment is already used by another post.'));
    }
    $refreshed = dost_posts_patch_if_unchanged($projectId, $serviceToken, $postId, $post, array(
        'updatedAt' => array('timestampValue' => gmdate('Y-m-d\TH:i:s\Z'))
    ));
    if ($refreshed === false || $refreshed['status'] !== 200) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not update the post draft. Try again.'));
    }
    if (!dost_posts_cleanup_stale_uploads($root, $uid, time() + 1)) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not check the account media quota.'));
    }
    $usage = dost_posts_user_media_usage($root, $uid);
    $existingSize = is_file($path) ? filesize($path) : 0;
    if (!is_int($usage) || !is_int($existingSize) || $existingSize < 0) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not check the account media quota.'));
    }
    $projectedUsage = $usage - $existingSize + $contentLength;
    if ($projectedUsage > DOST_POSTS_USER_MEDIA_QUOTA_BYTES) {
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(413, array(
            'error' => 'This account has reached its 1 GB active media storage limit. Delete a post before uploading more.'
        ));
    }
    $temporaryPath = $path . '.tmp-' . bin2hex(random_bytes(8));
    $output = @fopen($temporaryPath, 'xb');
    $input = @fopen('php://input', 'rb');
    if ($output === false || $input === false) {
        if (is_resource($output)) {
            fclose($output);
        }
        if (is_resource($input)) {
            fclose($input);
        }
        if (is_file($temporaryPath)) {
            unlink($temporaryPath);
        }
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(503, array('error' => 'Could not start the media upload.'));
    }
    @chmod($temporaryPath, 0600);
    $copied = stream_copy_to_stream($input, $output, $contentLength + 1);
    fclose($input);
    fclose($output);
    if (!is_int($copied) || $copied !== $contentLength || filesize($temporaryPath) !== $contentLength) {
        unlink($temporaryPath);
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond(413, array('error' => 'The uploaded file size is invalid.'));
    }
    $validationError = dost_posts_validate_media_file($temporaryPath, $entry, $config);
    if ($validationError !== null) {
        unlink($temporaryPath);
        dost_posts_storage_unlock($lock);
        dost_posts_media_respond($validationError['status'], array('error' => $validationError['error']));
    }
    if (!@rename($temporaryPath, $path)) {
        unlink($temporaryPath);
        dost_posts_storage_unlock($lock);
        error_log('Dost post media upload could not be finalized.');
        dost_posts_media_respond(503, array('error' => 'Could not save the uploaded media.'));
    }
    @chmod($path, 0600);
    dost_posts_storage_unlock($lock);
    dost_posts_media_respond(200, array('uploaded' => true, 'size_bytes' => $contentLength));
}

if ($method === 'GET' || $method === 'HEAD') {
    $access = dost_posts_can_access($projectId, $serviceToken, $uid, $post, $identity);
    if ($access === null) {
        dost_posts_media_respond(503, array('error' => 'Could not verify access to this post.'));
    }
    if ($access !== true || $postStatus !== 'published') {
        dost_posts_media_respond(404, array('error' => 'Media is unavailable.'));
    }
    $assetId = isset($_GET['asset_id']) && is_string($_GET['asset_id']) ? $_GET['asset_id'] : '';
    if (!dost_posts_valid_id($assetId) || dost_posts_media_find($post, $assetId) === null) {
        dost_posts_media_respond(404, array('error' => 'Media is unavailable.'));
    }
    $root = dost_posts_storage_directory($config);
    $path = $root === false ? false : dost_posts_asset_path($root, $authorUid, $assetId);
    if ($path === false || !is_file($path)) {
        dost_posts_media_respond(404, array('error' => 'Media is unavailable.'));
    }
    dost_posts_media_send_file($path, $method);
}

dost_posts_media_respond(400, array('error' => 'The requested media action is invalid.'));
