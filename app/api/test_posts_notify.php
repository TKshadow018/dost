<?php
declare(strict_types=1);

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

define('DOST_POSTS_NOTIFY_LIBRARY_ONLY', true);
require_once __DIR__ . '/posts_notify.php';

function posts_notify_test_assert(bool $condition, string $message): void
{
    if (!$condition) {
        fwrite(STDERR, "FAIL: {$message}\n");
        exit(1);
    }
}

function posts_notify_test_device(string $id, string $token): array
{
    return array(
        'name' => 'projects/test/databases/(default)/documents/'
            . 'peopleMessageTokens/recipient/devices/' . $id,
        'fields' => array('token' => array('stringValue' => $token))
    );
}

$goodToken = str_repeat('g', 32);
$staleToken = str_repeat('s', 32);
$deletedTokens = 0;
$sentTokens = array();
$goodAttempts = 0;
$GLOBALS['dost_account_http_transport'] = function ($method, $url) use (
    $goodToken,
    $staleToken,
    &$deletedTokens
) {
    if ($method === 'POST' && strpos($url, ':runQuery') !== false) {
        return array('status' => 200, 'body' => array(
            array('document' => posts_notify_test_device('good', $goodToken)),
            array('document' => posts_notify_test_device('stale', $staleToken))
        ));
    }
    if ($method === 'DELETE') {
        $deletedTokens++;
        return array('status' => 200, 'body' => array());
    }
    return false;
};
$GLOBALS['dost_posts_http_transport'] = function ($url, $headers, $payload) use (
    &$sentTokens,
    &$goodAttempts,
    $goodToken,
    $staleToken
) {
    $token = $payload['message']['token'] ?? '';
    $sentTokens[] = $token;
    if ($token === $staleToken) {
        return array('status' => 404, 'body' => array('error' => array(
            'status' => 'NOT_FOUND',
            'details' => array(array('errorCode' => 'UNREGISTERED'))
        )));
    }
    if ($token === $goodToken && ++$goodAttempts === 1) {
        return array('status' => 503, 'body' => array('error' => array('status' => 'UNAVAILABLE')));
    }
    return array('status' => 200, 'body' => array('name' => 'projects/test/messages/1'));
};

try {
    posts_notify_test_assert(
        dost_posts_notify_send(
            'test',
            'firestore-token',
            'messaging-token',
            'recipient',
            '00000000-0000-4000-8000-000000000001',
            '00000000-0000-4000-8000-000000000004',
            'comment'
        ),
        'An unregistered device must not fail delivery to another device.'
    );
    posts_notify_test_assert(
        $deletedTokens === 1 && $goodAttempts === 2 && count($sentTokens) === 3,
        'Unregistered tokens must be removed, transient errors retried, and all devices attempted.'
    );

    $claims = 0;
    $GLOBALS['dost_account_http_transport'] = function ($method, $url) use (&$claims) {
        if ($method !== 'PATCH' || strpos($url, 'currentDocument.exists=false') === false) {
            return false;
        }
        $claims++;
        if ($claims === 1) {
            return array('status' => 200, 'body' => array());
        }
        return array('status' => 400, 'body' => array(
            'error' => array('status' => 'FAILED_PRECONDITION')
        ));
    };
    $postId = '00000000-0000-4000-8000-000000000002';
    $commentId = '00000000-0000-4000-8000-000000000003';
    posts_notify_test_assert(
        dost_posts_notify_claim_comment('test', 'firestore-token', $postId, $commentId) === true,
        'The first notification attempt must claim the comment.'
    );
    posts_notify_test_assert(
        dost_posts_notify_claim_comment('test', 'firestore-token', $postId, $commentId) === false,
        'A replayed comment notification must not claim or send again.'
    );
    $released = false;
    $GLOBALS['dost_account_http_transport'] = function ($method, $url) use (&$released) {
        if ($method === 'DELETE' && strpos($url, '/notificationState/dispatch') !== false) {
            $released = true;
            return array('status' => 200, 'body' => array());
        }
        return false;
    };
    posts_notify_test_assert(
        dost_posts_notify_release_comment('test', 'firestore-token', $postId, $commentId)
        && $released,
        'Failed notification attempts must release their claim so a retry can proceed.'
    );
    fwrite(STDOUT, "Posts notification tests passed.\n");
} finally {
    unset($GLOBALS['dost_account_http_transport'], $GLOBALS['dost_posts_http_transport']);
}
