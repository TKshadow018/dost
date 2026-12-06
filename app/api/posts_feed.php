<?php

require_once __DIR__ . '/posts_support.php';

function dost_posts_feed_respond($status, $payload)
{
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    echo json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function dost_posts_feed_filter($filter, $uid)
{
    $filters = array(
        array('fieldFilter' => array(
            'field' => array('fieldPath' => 'status'),
            'op' => 'EQUAL',
            'value' => array('stringValue' => 'published')
        ))
    );
    if ($filter === 'public') {
        $filters[] = array('fieldFilter' => array(
            'field' => array('fieldPath' => 'audience'),
            'op' => 'EQUAL',
            'value' => array('stringValue' => 'public')
        ));
    } elseif ($filter === 'circle') {
        $filters[] = array('fieldFilter' => array(
            'field' => array('fieldPath' => 'audience'),
            'op' => 'EQUAL',
            'value' => array('stringValue' => 'circle')
        ));
        $filters[] = array('fieldFilter' => array(
            'field' => array('fieldPath' => 'circleUids'),
            'op' => 'ARRAY_CONTAINS',
            'value' => array('stringValue' => $uid)
        ));
    } else {
        return false;
    }
    return count($filters) === 1
        ? $filters[0]
        : array('compositeFilter' => array('op' => 'AND', 'filters' => $filters));
}

function dost_posts_feed_timestamp($document)
{
    $createdAt = dost_posts_document_fields($document)['createdAt'] ?? '';
    if (!is_string($createdAt)) {
        return 0;
    }
    $timestamp = strtotime($createdAt);
    if ($timestamp === false) {
        return 0;
    }
    $milliseconds = 0;
    if (preg_match('/\.(\d{1,9})/', $createdAt, $matches) === 1) {
        $milliseconds = (int) substr(str_pad($matches[1], 3, '0'), 0, 3);
    }
    return $timestamp * 1000 + $milliseconds;
}

function dost_posts_feed_sort_key($createdAt)
{
    if (!is_string($createdAt)
        || preg_match('/\A(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?Z\z/', $createdAt, $matches) !== 1
    ) {
        return false;
    }
    $fraction = isset($matches[2]) ? str_pad($matches[2], 9, '0') : str_repeat('0', 9);
    return $matches[1] . '.' . substr($fraction, 0, 9) . 'Z';
}

function dost_posts_feed_id($document)
{
    $name = isset($document['name']) && is_string($document['name']) ? $document['name'] : '';
    $parts = explode('/', $name);
    $id = end($parts);
    return is_string($id) ? $id : '';
}

function dost_posts_feed_request_cursor($prefix)
{
    $timeKey = $prefix . '_created_at';
    $idKey = $prefix . '_post_id';
    $hasTime = isset($_GET[$timeKey]);
    $hasId = isset($_GET[$idKey]);
    if (!$hasTime && !$hasId) {
        return null;
    }
    if (!$hasTime || !$hasId
        || !is_string($_GET[$timeKey])
        || !dost_posts_valid_timestamp($_GET[$timeKey])
        || !isset($_GET[$idKey])
        || !is_string($_GET[$idKey])
        || !dost_posts_valid_id($_GET[$idKey])
    ) {
        return false;
    }
    return array('createdAt' => $_GET[$timeKey], 'postId' => $_GET[$idKey]);
}

function dost_posts_feed_request_done($prefix)
{
    $key = $prefix . '_done';
    if (!isset($_GET[$key])) {
        return false;
    }
    if (!is_string($_GET[$key]) || !in_array($_GET[$key], array('0', '1'), true)) {
        return null;
    }
    return $_GET[$key] === '1';
}

function dost_posts_feed_source_page($projectId, $serviceToken, $uid, $filter, $cursor)
{
    $documents = dost_posts_firestore_query(
        $projectId,
        $serviceToken,
        dost_posts_feed_filter($filter, $uid),
        21,
        $cursor
    );
    if ($documents === false) {
        return false;
    }
    return array(
        'documents' => array_slice($documents, 0, 20),
        'has_more' => count($documents) > 20,
        'cursor' => $cursor
    );
}

function dost_posts_feed_merge_pages($sourcePages)
{
    $candidates = array();
    foreach ($sourcePages as $source => $page) {
        foreach ($page['documents'] as $document) {
            $id = dost_posts_feed_id($document);
            $createdAt = dost_posts_document_fields($document)['createdAt'] ?? '';
            $sortKey = dost_posts_feed_sort_key($createdAt);
            if (!dost_posts_valid_id($id) || !dost_posts_valid_timestamp($createdAt) || $sortKey === false) {
                return false;
            }
            $candidates[] = array(
                'source' => $source, 'document' => $document, 'id' => $id,
                'created_at' => $createdAt, 'sort_key' => $sortKey
            );
        }
    }
    usort($candidates, function ($left, $right) {
        $order = strcmp($right['sort_key'], $left['sort_key']);
        return $order !== 0 ? $order : strcmp($right['id'], $left['id']);
    });
    $selected = array_slice($candidates, 0, 20);
    $consumed = array();
    foreach ($selected as $candidate) {
        $source = $candidate['source'];
        $consumed[$source] = ($consumed[$source] ?? 0) + 1;
        $sourcePages[$source]['cursor'] = array(
            'createdAt' => $candidate['created_at'], 'postId' => $candidate['id']
        );
    }
    $states = array();
    foreach ($sourcePages as $source => $page) {
        $done = !$page['has_more'] && ($consumed[$source] ?? 0) === count($page['documents']);
        $cursor = $page['cursor'];
        $states[$source] = array(
            'done' => $done,
            'next' => $done || $cursor === null ? null : array(
                'created_at' => $cursor['createdAt'], 'post_id' => $cursor['postId']
            )
        );
    }
    return array('documents' => array_column($selected, 'document'), 'states' => $states);
}

function dost_posts_feed_paths($projectId, $uid, $documents)
{
    $root = dost_account_firestore_documents_root($projectId);
    $paths = array();
    $authors = array();
    foreach ($documents as $document) {
        $authorUid = dost_posts_document_fields($document)['authorUid'] ?? '';
        if (!is_string($authorUid)
            || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $authorUid) !== 1
            || $authorUid === $uid
            || isset($authors[$authorUid])
        ) {
            continue;
        }
        $authors[$authorUid] = true;
        $paths[] = 'peopleBlocks/' . $uid . '/blockedUsers/' . $authorUid;
        $paths[] = 'peopleBlocks/' . $authorUid . '/blockedUsers/' . $uid;
        $paths[] = 'circleContacts/' . $uid . '/contacts/' . $authorUid;
        $paths[] = 'circleContacts/' . $authorUid . '/contacts/' . $uid;
        $paths[] = 'circleProfiles/' . $uid;
        $paths[] = 'circleProfiles/' . $authorUid;
    }
    return array($root, $paths);
}

function dost_posts_feed_to_api($document)
{
    $fields = dost_posts_document_fields($document);
    $media = isset($fields['media']) && is_array($fields['media']) ? $fields['media'] : array();
    $totalBytes = $fields['totalMediaBytes'] ?? 0;
    if (!dost_posts_valid_media_manifest($media, $totalBytes)) {
        return false;
    }
    $id = dost_posts_feed_id($document);
    if (!dost_posts_valid_id($id)) {
        return false;
    }
    $authorUid = $fields['authorUid'] ?? '';
    $authorName = $fields['authorDisplayName'] ?? 'Dost user';
    $audience = $fields['audience'] ?? '';
    $text = $fields['text'] ?? '';
    if (!is_string($authorUid)
        || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $authorUid) !== 1
        || !is_string($authorName)
        || strlen($authorName) > 180
        || !is_string($text)
        || strlen($text) > 20000
        || !in_array($audience, array('circle', 'public'), true)
    ) {
        return false;
    }
    $createdAt = $fields['createdAt'] ?? '';
    $createdAtMillis = dost_posts_feed_timestamp($document);
    if (!is_string($createdAt) || $createdAtMillis <= 0
        || dost_posts_feed_sort_key($createdAt) === false
    ) {
        return false;
    }
    $resultMedia = array();
    foreach ($media as $entry) {
        $resultMedia[] = array(
            'asset_id' => $entry['assetId'],
            'media_type' => $entry['mediaType'],
            'mime_type' => $entry['mimeType'],
            'size_bytes' => $entry['sizeBytes']
        );
    }
    return array(
        'post_id' => $id,
        'author_uid' => $authorUid,
        'author_display_name' => $authorName,
        'audience' => $audience,
        'text' => $text,
        'created_at' => $createdAt,
        'created_at_millis' => $createdAtMillis,
        'media' => $resultMedia
    );
}

if (defined('DOST_POSTS_FEED_LIBRARY_ONLY')) {
    return;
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
        : 'Posts are temporarily unavailable.';
    dost_posts_feed_respond($status, array('error' => $message));
}
if (($identity['can_use_posts'] ?? false) !== true) {
    dost_posts_feed_respond(403, array('error' => 'Complete age setup before using Posts.'));
}
if (!isset($_SERVER['REQUEST_METHOD']) || $_SERVER['REQUEST_METHOD'] !== 'GET') {
    header('Allow: GET');
    dost_posts_feed_respond(405, array('error' => 'GET requests only.'));
}
$filter = isset($_GET['filter']) && is_string($_GET['filter']) ? $_GET['filter'] : 'all';
if (!in_array($filter, array('all', 'circle', 'public'), true)) {
    dost_posts_feed_respond(400, array('error' => 'Choose a valid feed filter.'));
}
if ($filter === 'public' && ($identity['can_use_public'] ?? false) !== true) {
    dost_posts_feed_respond(403, array('error' => 'Public posts require current adult eligibility.'));
}
$projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
$serviceToken = dost_posts_service_token($config);
if ($projectId === '' || !is_string($serviceToken)) {
    error_log('Dost Posts feed service is not configured.');
    dost_posts_feed_respond(503, array('error' => 'Posts are temporarily unavailable.'));
}

$uid = $identity['uid'];
$filters = $filter === 'all'
    ? (($identity['can_use_public'] ?? false) === true ? array('public', 'circle') : array('circle'))
    : array($filter);
$sourcePages = array();
foreach ($filters as $audienceFilter) {
    $cursor = dost_posts_feed_request_cursor($audienceFilter);
    $done = dost_posts_feed_request_done($audienceFilter);
    if ($cursor === false || $done === null || ($done && $cursor !== null)) {
        dost_posts_feed_respond(400, array('error' => 'The feed cursor is invalid.'));
    }
    if ($done) {
        $sourcePages[$audienceFilter] = array('documents' => array(), 'has_more' => false, 'cursor' => null);
        continue;
    }
    $result = dost_posts_feed_source_page($projectId, $serviceToken, $uid, $audienceFilter, $cursor);
    if ($result === false) {
        error_log('Dost Posts feed query failed.');
        dost_posts_feed_respond(503, array('error' => 'Could not load posts. Try again.'));
    }
    $sourcePages[$audienceFilter] = $result;
}

$merged = dost_posts_feed_merge_pages($sourcePages);
if ($merged === false) {
    error_log('Dost Posts feed encountered an invalid cursor record.');
    dost_posts_feed_respond(503, array('error' => 'A post could not be loaded safely.'));
}
$documents = $merged['documents'];
list($root, $relationshipPaths) = dost_posts_feed_paths($projectId, $uid, $documents);
$relationships = dost_posts_batch_get($projectId, $serviceToken, $relationshipPaths);
if ($relationships === false) {
    error_log('Dost Posts feed could not verify Circle and block relationships.');
    dost_posts_feed_respond(503, array('error' => 'Could not verify post visibility. Try again.'));
}
$posts = array();
foreach ($documents as $document) {
    if (!dost_posts_feed_accessible($projectId, $serviceToken, $uid, $document, $relationships, $identity)) {
        continue;
    }
    $post = dost_posts_feed_to_api($document);
    if ($post === false) {
        error_log('Dost Posts feed encountered an invalid post record.');
        dost_posts_feed_respond(503, array('error' => 'A post could not be loaded safely.'));
    }
    $posts[] = $post;
}
dost_posts_feed_respond(200, array(
    'posts' => $posts,
    'next_public' => $merged['states']['public']['next'] ?? null,
    'next_circle' => $merged['states']['circle']['next'] ?? null,
    'public_done' => $merged['states']['public']['done'] ?? true,
    'circle_done' => $merged['states']['circle']['done'] ?? true
));
