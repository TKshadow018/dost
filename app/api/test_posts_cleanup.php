<?php

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require_once __DIR__ . '/posts_cleanup_support.php';

function cleanup_test_assert($condition, $message)
{
    if (!$condition) {
        throw new RuntimeException($message);
    }
}

function cleanup_test_document($id, $status, $assetId, $updatedAt)
{
    return array(
        'name' => 'projects/test/databases/(default)/documents/posts/' . $id,
        'updateTime' => '2026-01-01T00:00:00Z',
        'fields' => array(
            'authorUid' => array('stringValue' => 'alice'),
            'status' => array('stringValue' => $status),
            'createdAt' => array('timestampValue' => '2026-01-01T00:00:00Z'),
            'updatedAt' => array('timestampValue' => $updatedAt),
            'totalMediaBytes' => array('integerValue' => '1'),
            'media' => array('arrayValue' => array('values' => array(array('mapValue' => array('fields' => array(
                'assetId' => array('stringValue' => $assetId),
                'mediaType' => array('stringValue' => 'image'),
                'mimeType' => array('stringValue' => 'image/png'),
                'sizeBytes' => array('integerValue' => '1')
            ))))))
        )
    );
}

$root = sys_get_temp_dir() . DIRECTORY_SEPARATOR . 'dost-posts-cleanup-test-' . bin2hex(random_bytes(8));
cleanup_test_assert(mkdir($root, 0700), 'Could not create the isolated cleanup test directory.');
$uid = 'alice';
$postId = '00000000-0000-4000-8000-000000000001';
$otherId = '00000000-0000-4000-8000-000000000002';
$assetId = '00000000-0000-4000-8000-000000000003';
$directory = $root . DIRECTORY_SEPARATOR . hash('sha256', $uid);
$asset = dost_posts_asset_path($root, $uid, $assetId);
$lockPath = $directory . DIRECTORY_SEPARATOR . '.quota.lock';
$tempPath = $asset . '.tmp-0123456789abcdef';
$document = cleanup_test_document($postId, 'uploading', $assetId, '2025-01-01T00:00:00Z');
$other = null;
$patchStatus = 200;
$deleted = false;
$queryFails = false;
$GLOBALS['dost_account_http_transport'] = function ($method, $url, $headers, $payload) use (&$document, &$patchStatus, &$deleted) {
    if ($method === 'GET') {
        return array('status' => 200, 'body' => $document);
    }
    if ($method === 'PATCH') {
        cleanup_test_assert(strpos($url, 'currentDocument.updateTime=') !== false, 'Expiry must use a version precondition.');
        if ($patchStatus === 200) {
            $document['fields']['status'] = $payload['fields']['status'];
        }
        return array('status' => $patchStatus, 'body' => array());
    }
    if ($method === 'DELETE') {
        $deleted = true;
        return array('status' => 200, 'body' => array());
    }
    return false;
};
$GLOBALS['dost_posts_http_transport'] = function ($url, $headers, $payload) use (&$document, &$other, &$queryFails) {
    if ($queryFails) {
        return false;
    }
    $rows = array(array('document' => $document));
    if ($other !== null) {
        $rows[] = array('document' => $other);
    }
    return array('status' => 200, 'body' => $rows);
};

try {
    cleanup_test_assert(file_put_contents($asset, 'x') === 1, 'Could not create a test asset.');
    $cutoff = strtotime('2026-01-01T00:00:00Z');
    $staleCandidate = $document;
    $document['fields']['status']['stringValue'] = 'published';
    cleanup_test_assert(dost_posts_expire_draft('test', 'token', $root, $staleCandidate, $cutoff), 'Published post check failed.');
    cleanup_test_assert(is_file($asset) && !$deleted, 'Cleanup must not remove published media.');

    $document['fields']['status']['stringValue'] = 'uploading';
    $document['fields']['updatedAt']['timestampValue'] = '2026-02-01T00:00:00Z';
    cleanup_test_assert(dost_posts_expire_draft('test', 'token', $root, $document, $cutoff), 'Active draft check failed.');
    cleanup_test_assert(is_file($asset) && !$deleted, 'Cleanup must preserve a recently updated draft.');

    $document['fields']['updatedAt']['timestampValue'] = '2025-01-01T00:00:00Z';
    $patchStatus = 412;
    cleanup_test_assert(!dost_posts_expire_draft('test', 'token', $root, $document, $cutoff), 'A changed draft must not be expired.');
    cleanup_test_assert(is_file($asset) && !$deleted, 'A version conflict must preserve media and metadata.');

    $patchStatus = 200;
    $queryFails = true;
    cleanup_test_assert(!dost_posts_expire_draft('test', 'token', $root, $document, $cutoff), 'Reference lookup failures must surface.');
    cleanup_test_assert(
        is_file($asset) && !$deleted && $document['fields']['status']['stringValue'] === 'expired',
        'An interrupted cleanup must retain its asset and retryable expiry marker.'
    );
    $queryFails = false;
    $other = cleanup_test_document($otherId, 'published', $assetId, '2025-01-01T00:00:00Z');
    cleanup_test_assert(dost_posts_expire_draft('test', 'token', $root, $document, $cutoff), 'Stale draft cleanup failed.');
    cleanup_test_assert(is_file($asset) && $deleted, 'Media referenced by another post must be preserved.');

    $deleted = false;
    $other = null;
    cleanup_test_assert(dost_posts_expire_draft('test', 'token', $root, $document, $cutoff), 'Interrupted expiry must be retryable.');
    cleanup_test_assert(!is_file($asset) && $deleted, 'Unreferenced expired media must be removed.');

    cleanup_test_assert(file_put_contents($tempPath, 'x') === 1, 'Could not create a test temporary file.');
    touch($tempPath, $cutoff - 1);
    cleanup_test_assert(dost_posts_cleanup_temporary_files($root, $cutoff), 'Temporary file cleanup failed.');
    cleanup_test_assert(!is_file($tempPath), 'Old temporary uploads must be removed.');
    fwrite(STDOUT, "Posts cleanup tests passed.\n");
} finally {
    unset($GLOBALS['dost_account_http_transport'], $GLOBALS['dost_posts_http_transport']);
    foreach (array($asset, $tempPath, $lockPath) as $path) {
        if (is_file($path) && !unlink($path)) {
            throw new RuntimeException('Could not remove a cleanup test fixture.');
        }
    }
    if (!rmdir($directory) || !rmdir($root)) {
        throw new RuntimeException('Could not remove the cleanup test directory.');
    }
}
