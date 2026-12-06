<?php

require_once __DIR__ . '/posts_support.php';

function dost_posts_comment_respond($status, $payload)
{
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    echo json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function dost_posts_comment_request()
{
    $length = isset($_SERVER['CONTENT_LENGTH']) ? (int) $_SERVER['CONTENT_LENGTH'] : 0;
    if ($length < 1 || $length > 16384) {
        return false;
    }
    $body = file_get_contents('php://input');
    if (!is_string($body) || strlen($body) !== $length) {
        return false;
    }
    $request = json_decode($body, true);
    return is_array($request) ? $request : false;
}

function dost_posts_comment_display_name($projectId, $serviceToken, $uid, $audience)
{
    $collection = $audience === 'public' ? 'publicProfiles' : 'circleProfileCards';
    $profile = dost_posts_get_document($projectId, $serviceToken, $collection . '/' . $uid);
    if ($profile === false) {
        return false;
    }
    $fields = dost_posts_document_fields($profile);
    if ($audience === 'public' && ($fields['isPublic'] ?? false) !== true) {
        return 'Dost user';
    }
    $name = $fields['displayName'] ?? '';
    if (!is_string($name) || $name === '') {
        return 'Dost user';
    }
    $nameLength = preg_match_all('/./us', $name);
    return is_int($nameLength) && $nameLength <= 60 ? $name : 'Dost user';
}

if (defined('DOST_POSTS_COMMENT_LIBRARY_ONLY')) {
    return;
}

if (!isset($_SERVER['REQUEST_METHOD']) || $_SERVER['REQUEST_METHOD'] !== 'POST') {
    header('Allow: POST');
    dost_posts_comment_respond(405, array('error' => 'POST requests only.'));
}
$request = dost_posts_comment_request();
if ($request === false
    || !isset($request['post_id'], $request['comment_id'], $request['text'], $request['mention_uids'])
    || !is_string($request['post_id'])
    || !is_string($request['comment_id'])
    || !is_string($request['text'])
    || !is_array($request['mention_uids'])
    || !dost_posts_valid_id($request['post_id'])
    || !dost_posts_valid_id($request['comment_id'])
) {
    dost_posts_comment_respond(400, array('error' => 'A valid post comment is required.'));
}
$text = trim($request['text']);
$textLength = preg_match_all('/./us', $text);
if ($text === '' || $textLength === false || $textLength > 1000) {
    dost_posts_comment_respond(400, array('error' => 'Comments must contain 1 to 1,000 characters.'));
}
$config = dost_posts_config();
$identity = dost_posts_authorize(dost_posts_authorization_header($_SERVER), $config, time());
if (!is_array($identity) || ($identity['status'] ?? 503) !== 200
    || !isset($identity['uid']) || !is_string($identity['uid'])
) {
    $status = is_array($identity) && isset($identity['status']) ? (int) $identity['status'] : 503;
    $message = is_array($identity) && isset($identity['error']) && is_string($identity['error'])
        ? $identity['error']
        : 'Post comments are temporarily unavailable.';
    dost_posts_comment_respond($status, array('error' => $message));
}
$rateLimitAllowed = dost_posts_comment_rate_limit_allows($identity['uid'], time());
if ($rateLimitAllowed === null) {
    error_log('Dost Posts comment rate limiter is unavailable.');
    dost_posts_comment_respond(503, array('error' => 'Post comments are temporarily unavailable.'));
}
if ($rateLimitAllowed === false) {
    header('Retry-After: 60');
    dost_posts_comment_respond(429, array('error' => 'Too many comments. Try again shortly.'));
}
$projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
$serviceToken = dost_posts_service_token($config);
if ($projectId === '' || !is_string($serviceToken)) {
    error_log('Dost Posts comment service is not configured.');
    dost_posts_comment_respond(503, array('error' => 'Post comments are temporarily unavailable.'));
}
$uid = $identity['uid'];
$postId = $request['post_id'];
$commentId = $request['comment_id'];
$post = dost_posts_get_document($projectId, $serviceToken, 'posts/' . $postId);
if ($post === false) {
    dost_posts_comment_respond(503, array('error' => 'Could not verify access to this post.'));
}
if ($post === null) {
    dost_posts_comment_respond(404, array('error' => 'Post not found.'));
}
$postFields = dost_posts_document_fields($post);
$access = dost_posts_can_access($projectId, $serviceToken, $uid, $post, $identity);
if ($access === null) {
    dost_posts_comment_respond(503, array('error' => 'Could not verify post visibility.'));
}
if ($access !== true || ($postFields['status'] ?? '') !== 'published') {
    dost_posts_comment_respond(403, array('error' => 'This account cannot comment on that post.'));
}
$mentionValidation = dost_posts_validate_mentions(
    $projectId,
    $serviceToken,
    $uid,
    $postFields,
    $request['mention_uids']
);
if ($mentionValidation === null) {
    dost_posts_comment_respond(503, array('error' => 'Could not verify the mentioned accounts.'));
}
if ($mentionValidation !== true) {
    dost_posts_comment_respond(400, array('error' => 'Only current Circle contacts can be mentioned.'));
}
$displayName = dost_posts_comment_display_name(
    $projectId,
    $serviceToken,
    $uid,
    $postFields['audience'] ?? ''
);
if ($displayName === false) {
    dost_posts_comment_respond(503, array('error' => 'Could not verify the comment author.'));
}
$createdAt = gmdate('Y-m-d\TH:i:s\Z');
$mentionValues = array();
foreach ($request['mention_uids'] as $mentionedUid) {
    $mentionValues[] = array('stringValue' => $mentionedUid);
}
$commentUrl = dost_posts_document_path(
    $projectId,
    'posts/' . $postId . '/comments/' . $commentId
);
if ($commentUrl === false) {
    dost_posts_comment_respond(400, array('error' => 'The comment path is invalid.'));
}
$response = dost_account_http_json(
    'PATCH',
    $commentUrl . '?currentDocument.exists=false',
    array('Authorization: Bearer ' . $serviceToken),
    array('fields' => array(
        'authorUid' => array('stringValue' => $uid),
        'authorDisplayName' => array('stringValue' => $displayName),
        'text' => array('stringValue' => $text),
        'mentionUids' => array('arrayValue' => array('values' => $mentionValues)),
        'createdAt' => array('timestampValue' => $createdAt),
        'updatedAt' => array('timestampValue' => $createdAt)
    ))
);
if ($response === false) {
    error_log('Dost Posts comment write failed.');
    dost_posts_comment_respond(503, array('error' => 'Could not post your comment. Try again.'));
}
if (($response['status'] ?? 0) === 400
    && ($response['body']['error']['status'] ?? '') === 'FAILED_PRECONDITION'
) {
    dost_posts_comment_respond(409, array('error' => 'This comment was already submitted.'));
}
if (($response['status'] ?? 0) !== 200) {
    error_log('Dost Posts comment write failed in Firestore.');
    dost_posts_comment_respond(503, array('error' => 'Could not post your comment. Try again.'));
}
dost_posts_comment_respond(200, array('comment_id' => $commentId));
