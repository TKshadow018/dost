<?php

require_once __DIR__ . '/posts_support.php';

function dost_posts_notify_respond($status, $payload)
{
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    header('Cache-Control: no-store');
    echo json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function dost_posts_notify_request()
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

function dost_posts_notify_token_is_invalid($response)
{
    if (!is_array($response)) {
        return false;
    }
    $error = $response['body']['error'] ?? null;
    if (!is_array($error)) {
        return false;
    }
    foreach (isset($error['details']) && is_array($error['details']) ? $error['details'] : array() as $detail) {
        if (!is_array($detail)
            || ($detail['@type'] ?? '') !== 'type.googleapis.com/google.firebase.fcm.v1.FcmError'
        ) {
            continue;
        }
        $status = (int) ($response['status'] ?? 0);
        $errorCode = $detail['errorCode'] ?? '';
        if (($status === 404 && $errorCode === 'UNREGISTERED')
            || ($status === 400 && $errorCode === 'INVALID_ARGUMENT')
            || ($status === 403 && $errorCode === 'SENDER_ID_MISMATCH')
        ) {
            return true;
        }
    }
    return false;
}

function dost_posts_notify_send(
    $projectId,
    $dataToken,
    $messagingToken,
    $recipientUid,
    $postId,
    $commentId,
    $activity
) {
    $root = dost_account_firestore_documents_root($projectId);
    $devices = dost_account_firestore_query(
        $projectId,
        $dataToken,
        $root . '/peopleMessageTokens/' . $recipientUid,
        'devices',
        false,
        null,
        20
    );
    if ($devices === false) {
        return false;
    }
    $deliveryFailed = false;
    foreach ($devices as $device) {
        $token = dost_posts_document_fields($device)['token'] ?? '';
        if (!is_string($token) || strlen($token) < 32 || strlen($token) > 4096) {
            continue;
        }
        $unregistered = false;
        $attempt = 0;
        while (true) {
            $response = dost_posts_http_json(
                'https://fcm.googleapis.com/v1/projects/' . rawurlencode($projectId) . '/messages:send',
                array('Authorization: Bearer ' . $messagingToken),
                array('message' => array(
                    'token' => $token,
                    'data' => array(
                        'type' => 'post_activity',
                        'recipient_uid' => $recipientUid,
                        'post_id' => $postId,
                        'comment_id' => $commentId,
                        'activity' => $activity
                    ),
                    'android' => array('priority' => 'high')
                ))
            );
            if (is_array($response) && ($response['status'] ?? 0) === 200) {
                break;
            }
            if (dost_posts_notify_token_is_invalid($response)) {
                $deviceName = $device['name'] ?? '';
                if (!is_string($deviceName)
                    || !dost_account_firestore_delete_document($projectId, $dataToken, $deviceName)
                ) {
                    error_log('Dost Posts could not remove an invalid notification token.');
                }
                $unregistered = true;
                break;
            }
            $status = is_array($response) ? (int) ($response['status'] ?? 0) : 0;
            if ($attempt < 2 && ($response === false || in_array($status, array(429, 500, 502, 503, 504), true))) {
                $attempt++;
                usleep(250000 * $attempt);
                continue;
            }
            error_log('Dost Posts notification delivery failed.');
            $deliveryFailed = true;
            break;
        }
        if ($unregistered) {
            continue;
        }
    }
    return !$deliveryFailed;
}

function dost_posts_notify_claim_comment($projectId, $serviceToken, $postId, $commentId)
{
    if (!dost_posts_valid_id($postId) || !dost_posts_valid_id($commentId)) {
        return null;
    }
    $url = dost_posts_document_path(
        $projectId,
        'posts/' . $postId . '/comments/' . $commentId . '/notificationState/dispatch'
    );
    if ($url === false) {
        return null;
    }
    $response = dost_account_http_json(
        'PATCH',
        $url . '?currentDocument.exists=false',
        array('Authorization: Bearer ' . $serviceToken),
        array('fields' => array(
            'postId' => array('stringValue' => $postId),
            'commentId' => array('stringValue' => $commentId),
            'status' => array('stringValue' => 'claimed'),
            'createdAt' => array('timestampValue' => gmdate('Y-m-d\TH:i:s\Z'))
        ))
    );
    if ($response === false) {
        return null;
    }
    if (($response['status'] ?? 0) === 200) {
        return true;
    }
    $errorStatus = $response['body']['error']['status'] ?? '';
    if (in_array($response['status'] ?? 0, array(409, 412), true)
        || (($response['status'] ?? 0) === 400 && $errorStatus === 'FAILED_PRECONDITION')
    ) {
        return false;
    }
    error_log('Dost Posts notification replay claim failed.');
    return null;
}

function dost_posts_notify_release_comment($projectId, $serviceToken, $postId, $commentId)
{
    if (!dost_posts_valid_id($postId) || !dost_posts_valid_id($commentId)) {
        return false;
    }
    $documentName = dost_account_firestore_documents_root($projectId)
        . '/posts/' . $postId . '/comments/' . $commentId . '/notificationState/dispatch';
    return dost_account_firestore_delete_document($projectId, $serviceToken, $documentName);
}

if (defined('DOST_POSTS_NOTIFY_LIBRARY_ONLY')) {
    return;
}

if (!isset($_SERVER['REQUEST_METHOD']) || $_SERVER['REQUEST_METHOD'] !== 'POST') {
    header('Allow: POST');
    dost_posts_notify_respond(405, array('error' => 'POST requests only.'));
}
$request = dost_posts_notify_request();
if ($request === false
    || !isset($request['post_id'], $request['comment_id'])
    || !is_string($request['post_id'])
    || !is_string($request['comment_id'])
    || !dost_posts_valid_id($request['post_id'])
    || !dost_posts_valid_id($request['comment_id'])
) {
    dost_posts_notify_respond(400, array('error' => 'A valid post and comment are required.'));
}
$config = dost_posts_config();
$identity = dost_posts_authorize(dost_posts_authorization_header($_SERVER), $config, time());
if (!is_array($identity) || ($identity['status'] ?? 503) !== 200
    || !isset($identity['uid']) || !is_string($identity['uid'])
) {
    $status = is_array($identity) && isset($identity['status']) ? (int) $identity['status'] : 503;
    $message = is_array($identity) && isset($identity['error']) && is_string($identity['error'])
        ? $identity['error']
        : 'Post notifications are temporarily unavailable.';
    dost_posts_notify_respond($status, array('error' => $message));
}
$projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
$dataToken = dost_posts_service_token($config);
$messagingToken = dost_posts_service_token($config, 'https://www.googleapis.com/auth/firebase.messaging');
if ($projectId === '' || !is_string($dataToken) || !is_string($messagingToken)) {
    error_log('Dost Posts notification service is not configured.');
    dost_posts_notify_respond(503, array('error' => 'Post notifications are temporarily unavailable.'));
}
$uid = $identity['uid'];
$postId = $request['post_id'];
$commentId = $request['comment_id'];
$post = dost_posts_get_document($projectId, $dataToken, 'posts/' . $postId);
$comment = dost_posts_get_document($projectId, $dataToken, 'posts/' . $postId . '/comments/' . $commentId);
if ($post === false || $comment === false) {
    dost_posts_notify_respond(503, array('error' => 'Could not verify the post notification.'));
}
if ($post === null || $comment === null) {
    dost_posts_notify_respond(404, array('error' => 'The post or comment no longer exists.'));
}
$access = dost_posts_can_access($projectId, $dataToken, $uid, $post, $identity);
if ($access === null) {
    dost_posts_notify_respond(503, array('error' => 'Could not verify post visibility.'));
}
$postFields = dost_posts_document_fields($post);
$commentFields = dost_posts_document_fields($comment);
if ($access !== true || ($postFields['status'] ?? '') !== 'published'
    || ($commentFields['authorUid'] ?? '') !== $uid
) {
    dost_posts_notify_respond(403, array('error' => 'This account cannot send that post notification.'));
}

$recipients = array();
$postOwner = $postFields['authorUid'] ?? '';
if (is_string($postOwner) && $postOwner !== '' && $postOwner !== $uid) {
    $recipients[$postOwner] = 'comment';
}
$mentions = isset($commentFields['mentionUids']) && is_array($commentFields['mentionUids'])
    ? $commentFields['mentionUids']
    : array();
if (count($mentions) > 10) {
    dost_posts_notify_respond(400, array('error' => 'Too many people were mentioned.'));
}
foreach ($mentions as $mentionedUid) {
    if (!is_string($mentionedUid)
        || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $mentionedUid) !== 1
        || $mentionedUid === $uid
    ) {
        dost_posts_notify_respond(400, array('error' => 'A mention is invalid.'));
    }
    if ($mentionedUid === $postOwner) {
        continue;
    }
    if (($postFields['audience'] ?? '') === 'circle'
        && !in_array($mentionedUid, $postFields['circleUids'] ?? array(), true)
    ) {
        dost_posts_notify_respond(400, array('error' => 'Only people included in this Circle post can be mentioned.'));
    }
    $isBlocked = dost_posts_is_blocked($projectId, $dataToken, $uid, $mentionedUid);
    if ($isBlocked === null) {
        dost_posts_notify_respond(503, array('error' => 'Could not verify a mentioned account.'));
    }
    $mutual = dost_posts_mutual_circle_access($projectId, $dataToken, $uid, $mentionedUid);
    if ($mutual === null) {
        dost_posts_notify_respond(503, array('error' => 'Could not verify a mentioned account.'));
    }
    if ($isBlocked || !$mutual) {
        dost_posts_notify_respond(400, array('error' => 'Only current Circle contacts can be mentioned.'));
    }
    if (isset($recipients[$mentionedUid])) {
        $recipients[$mentionedUid] = 'mention';
    } else {
        $recipients[$mentionedUid] = 'mention';
    }
}

$deliveries = array();
foreach ($recipients as $recipientUid => $activity) {
    $blocked = dost_posts_is_blocked($projectId, $dataToken, $uid, $recipientUid);
    if ($blocked === null) {
        dost_posts_notify_respond(503, array('error' => 'Could not verify a notification recipient.'));
    }
    if ($blocked) {
        continue;
    }
    $deliveries[$recipientUid] = $activity;
}
$claim = dost_posts_notify_claim_comment($projectId, $dataToken, $postId, $commentId);
if ($claim === null) {
    dost_posts_notify_respond(503, array('error' => 'Could not verify the comment notification.'));
}
if ($claim === false) {
    dost_posts_notify_respond(200, array('sent' => 0, 'duplicate' => true));
}
foreach ($deliveries as $recipientUid => $activity) {
    if (!dost_posts_notify_send(
        $projectId,
        $dataToken,
        $messagingToken,
        $recipientUid,
        $postId,
        $commentId,
        $activity
    )) {
        if (!dost_posts_notify_release_comment($projectId, $dataToken, $postId, $commentId)) {
            error_log('Dost Posts could not release a failed notification claim.');
        }
        dost_posts_notify_respond(503, array('error' => 'A post notification could not be delivered.'));
    }
}
dost_posts_notify_respond(200, array('sent' => count($recipients), 'duplicate' => false));
