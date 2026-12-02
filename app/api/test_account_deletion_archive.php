<?php

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

function dost_account_archive_test_assert($condition, $message)
{
    if (!$condition) {
        throw new RuntimeException($message);
    }
}

$root = sys_get_temp_dir() . DIRECTORY_SEPARATOR . 'dost-account-deletion-' . bin2hex(random_bytes(5));
$webRoot = $root . DIRECTORY_SEPARATOR . 'public_html';
$archiveRoot = $root . DIRECTORY_SEPARATOR . 'private' . DIRECTORY_SEPARATOR . 'archive';
if (!mkdir($webRoot, 0700, true)) {
    fwrite(STDERR, "FAIL: Could not create the temporary web root.\n");
    exit(1);
}
putenv('DOST_WEB_ROOT=' . $webRoot);
putenv('DOST_CONVERSATION_STORAGE_DIR=' . $archiveRoot);
$_SERVER['DOCUMENT_ROOT'] = $webRoot;

require_once __DIR__ . '/archive_store.php';

$failure = null;
try {
    $accountUid = 'account-delete-test';
    $otherUid = 'other-account-test';
    $friendId = '66666666-6666-4666-8666-666666666666';
    $message = array(
        'message_id' => '88888888-8888-4888-8888-888888888888',
        'role' => 'user',
        'content' => 'account-linked archive event',
        'timestamp_ms' => 1700000000000
    );
    $installations = array(
        array('55555555-5555-4555-8555-555555555555', '77777777-7777-4777-8777-777777777777'),
        array('99999999-9999-4999-8999-999999999999', 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa')
    );
    foreach ($installations as $installation) {
        dost_account_archive_test_assert(
            append_conversation_event(
                $installation[0],
                'Account user',
                '203.0.113.20',
                'Friend',
                $friendId,
                $installation[1],
                $message,
                $accountUid
            ),
            'Could not index a signed-in account archive.'
        );
    }
    $otherInstall = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
    $otherSession = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc';
    dost_account_archive_test_assert(
        append_conversation_event(
            $otherInstall,
            'Other user',
            '203.0.113.21',
            'Friend',
            $friendId,
            $otherSession,
            $message,
            $otherUid
        ),
        'Could not create the unrelated account archive.'
    );

    $deletedSessions = dost_delete_account_archive($accountUid);
    $accountIndex = $archiveRoot . DIRECTORY_SEPARATOR . '_by_account'
        . DIRECTORY_SEPARATOR . hash('sha256', $accountUid) . '.txt';
    dost_account_archive_test_assert($deletedSessions === 2, 'Account deletion did not remove both indexed installations.');
    dost_account_archive_test_assert(!is_file($accountIndex), 'The deleted account index remains.');
    dost_account_archive_test_assert(
        dost_account_archive_deleted($archiveRoot, $accountUid),
        'The account deletion marker was not retained.'
    );
    dost_account_archive_test_assert(
        dost_delete_account_archive($accountUid) === 0,
        'Repeating account archive deletion was not idempotent.'
    );
    dost_account_archive_test_assert(
        !append_conversation_event(
            $installations[0][0],
            'Account user',
            '203.0.113.20',
            'Friend',
            $friendId,
            $installations[0][1],
            $message,
            $accountUid
        ),
        'A delayed authenticated log recreated a deleted account archive.'
    );
    $otherDirectory = $archiveRoot . DIRECTORY_SEPARATOR . 'Other_user_203.0.113.21'
        . DIRECTORY_SEPARATOR . 'Friend' . DIRECTORY_SEPARATOR . $otherSession;
    dost_account_archive_test_assert(is_dir($otherDirectory), 'Account deletion removed another user archive.');
    fwrite(STDOUT, "PASS: account deletion removed indexed installs, blocked delayed logs, and preserved other accounts.\n");
} catch (Throwable $error) {
    $failure = $error;
} finally {
    if (is_dir($root) && !dost_remove_archive_tree($root)) {
        $failure = $failure ?: new RuntimeException('Could not remove the temporary archive fixture.');
    }
    putenv('DOST_WEB_ROOT');
    putenv('DOST_CONVERSATION_STORAGE_DIR');
    unset($_ENV['DOST_WEB_ROOT'], $_SERVER['DOST_WEB_ROOT']);
    unset($_ENV['DOST_CONVERSATION_STORAGE_DIR'], $_SERVER['DOST_CONVERSATION_STORAGE_DIR']);
}
if ($failure !== null) {
    fwrite(STDERR, 'FAIL: ' . $failure->getMessage() . "\n");
    exit(1);
}
