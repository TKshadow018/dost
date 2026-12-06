<?php
declare(strict_types=1);

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

define('DOST_POSTS_COMMENT_LIBRARY_ONLY', true);
require_once __DIR__ . '/posts_comment.php';

function posts_comment_test_assert(bool $condition, string $message): void
{
    if (!$condition) {
        fwrite(STDERR, "FAIL: {$message}\n");
        exit(1);
    }
}

function posts_comment_test_document(string $path, array $fields): array
{
    $encoded = array();
    foreach ($fields as $key => $value) {
        $encoded[$key] = is_bool($value)
            ? array('booleanValue' => $value)
            : array('stringValue' => $value);
    }
    return array(
        'name' => 'projects/test/databases/(default)/documents/' . $path,
        'fields' => $encoded
    );
}

$documents = array(
    'circleContacts/alice/contacts/bob' => posts_comment_test_document(
        'circleContacts/alice/contacts/bob',
        array('status' => 'accepted')
    ),
    'circleContacts/bob/contacts/alice' => posts_comment_test_document(
        'circleContacts/bob/contacts/alice',
        array('status' => 'accepted')
    ),
    'circleProfiles/alice' => posts_comment_test_document(
        'circleProfiles/alice',
        array('uid' => 'alice')
    ),
    'circleProfiles/bob' => posts_comment_test_document(
        'circleProfiles/bob',
        array('uid' => 'bob')
    )
);
$blocked = false;
$transportFails = false;
$rateUid = 'comment-rate-limit-' . bin2hex(random_bytes(8));
$rateDirectory = rtrim(sys_get_temp_dir(), DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR
    . 'dost-post-comment-rate-limit-' . substr(hash('sha256', __DIR__), 0, 16);
$ratePath = $rateDirectory . DIRECTORY_SEPARATOR . hash('sha256', $rateUid) . '.json';
$GLOBALS['dost_account_http_transport'] = function ($method, $url) use (
    &$documents,
    &$blocked,
    &$transportFails
) {
    if ($transportFails) {
        return false;
    }
    $path = rawurldecode((string) parse_url($url, PHP_URL_PATH));
    $prefix = '/v1/projects/test/databases/(default)/documents/';
    if (strpos($path, $prefix) !== 0) {
        return false;
    }
    $documentPath = substr($path, strlen($prefix));
    if ($blocked && $documentPath === 'peopleBlocks/alice/blockedUsers/bob') {
        return array(
            'status' => 200,
            'body' => posts_comment_test_document($documentPath, array('createdAt' => 'now'))
        );
    }
    return isset($documents[$documentPath])
        ? array('status' => 200, 'body' => $documents[$documentPath])
        : array('status' => 404, 'body' => array());
};

try {
    $publicPost = array('audience' => 'public', 'circleUids' => array('alice'));
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array()) === true,
        'A comment without mentions should pass validation.'
    );
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('bob')) === true,
        'Current unblocked Circle contacts may be mentioned on Public posts.'
    );
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('not-a-contact')) === false,
        'Non-contacts must not be mentioned.'
    );
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('alice')) === false,
        'A commenter cannot mention themselves.'
    );
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('bob', 'bob')) === false,
        'Duplicate mention targets must be rejected.'
    );

    $circlePost = array('audience' => 'circle', 'circleUids' => array('alice'));
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $circlePost, array('bob')) === false,
        'Circle comments cannot mention people outside the post audience.'
    );
    $blocked = true;
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('bob')) === false,
        'Blocked Circle contacts must not be mentioned.'
    );
    $blocked = false;
    unset($documents['circleContacts/bob/contacts/alice']);
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('bob')) === false,
        'A one-way contact record must not permit mentions.'
    );
    $transportFails = true;
    posts_comment_test_assert(
        dost_posts_validate_mentions('test', 'token', 'alice', $publicPost, array('bob')) === null,
        'Relationship lookup failures must fail closed and remain distinguishable.'
    );
    for ($index = 0; $index < 10; $index++) {
        posts_comment_test_assert(
            dost_posts_comment_rate_limit_allows($rateUid, 1000),
            'The configured per-user comment allowance should pass.'
        );
    }
    posts_comment_test_assert(
        dost_posts_comment_rate_limit_allows($rateUid, 1000) === false,
        'The next comment inside the minute window must be rate limited.'
    );
    posts_comment_test_assert(
        dost_posts_comment_rate_limit_allows($rateUid, 1060),
        'The comment limit should reset after the 60-second window.'
    );
    fwrite(STDOUT, "Posts comment tests passed.\n");
} finally {
    unset($GLOBALS['dost_account_http_transport']);
    if (is_file($ratePath) && !unlink($ratePath)) {
        throw new RuntimeException('Could not remove the comment rate-limit test fixture.');
    }
}
