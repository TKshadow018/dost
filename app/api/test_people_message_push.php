<?php
declare(strict_types=1);

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require_once __DIR__ . '/people_call_support.php';

function dost_message_push_test_assert(bool $condition, string $message): void
{
    if (!$condition) {
        fwrite(STDERR, "FAIL: {$message}\n");
        exit(1);
    }
}

$request = array('chat_id' => 'chat_123', 'message_id' => 'message-123');
dost_message_push_test_assert(
    dost_message_push_request_is_valid($request),
    'A bounded chat and message ID should be accepted.'
);
dost_message_push_test_assert(
    !dost_message_push_request_is_valid(array('chat_id' => 'chat/123', 'message_id' => 'message-123')),
    'Path separators must not be accepted in IDs.'
);
dost_message_push_test_assert(
    !dost_message_push_request_is_valid($request + array('text' => 'message body')),
    'The notification request must not accept message content or extra fields.'
);
dost_message_push_test_assert(
    dost_message_push_request_is_valid($request + array('cipher' => true)),
    'Cipher notification requests should accept only the explicit metadata-only mode flag.'
);
dost_message_push_test_assert(
    !dost_message_push_request_is_valid($request + array('cipher' => false)),
    'Cipher notification mode must not be selectable with a false or ambiguous flag.'
);
dost_message_push_test_assert(
    dost_message_push_request_is_valid($request + array('circle_group' => true)),
    'Circle group notifications should accept only the explicit metadata-only group flag.'
);
dost_message_push_test_assert(
    !dost_message_push_request_is_valid($request + array('circle_group' => false)),
    'Circle group notification mode must not be selectable with a false or ambiguous flag.'
);
dost_message_push_test_assert(
    dost_message_push_request_is_valid($request + array(
        'circle_group' => true,
        'circle_group_unverified' => true,
    )),
    'Unverified Circle group notifications should accept the paired metadata-only flags.'
);
dost_message_push_test_assert(
    !dost_message_push_request_is_valid($request + array('circle_group_unverified' => true)),
    'Unverified Circle group mode must require the group flag.'
);
dost_message_push_test_assert(
    !dost_message_push_request_is_valid($request + array(
        'circle_group' => true,
        'circle_group_unverified' => false,
    )),
    'Unverified Circle group mode must not accept a false cohort flag.'
);

$chat = array('members' => array('alice', 'bob'), 'ageCohort' => 'adult');
$message = array(
    'senderUid' => 'alice',
    'text' => 'A valid message',
    'createdAt' => 1770000000
);
dost_message_push_test_assert(
    dost_message_push_context_is_valid($chat, $message, 'alice'),
    'Only the authenticated sender of a message in an adult two-person chat should be accepted.'
);
dost_message_push_test_assert(
    !dost_message_push_context_is_valid($chat, $message, 'mallory'),
    'A nonparticipant must not send a notification for the message.'
);
$wrongSender = $message;
$wrongSender['senderUid'] = 'bob';
dost_message_push_test_assert(
    !dost_message_push_context_is_valid($chat, $wrongSender, 'alice'),
    'The persisted message sender must match the authenticated caller.'
);
$minorChat = $chat;
$minorChat['ageCohort'] = 'minor';
dost_message_push_test_assert(
    !dost_message_push_context_is_valid($minorChat, $message, 'alice'),
    'Message notifications must not be authorized for a non-adult chat.'
);

$circleGroup = array('members' => array('alice', 'bob', 'teen'));
$circleMessage = array(
    'senderUid' => 'alice',
    'text' => 'A group message',
    'createdAt' => 1770000000
);
dost_message_push_test_assert(
    dost_circle_group_message_push_context_is_valid($circleGroup, $circleMessage, 'alice'),
    'A member should be able to request notifications for their own Circle group message.'
);
dost_message_push_test_assert(
    !dost_circle_group_message_push_context_is_valid($circleGroup, $circleMessage, 'mallory'),
    'A nonmember must not request Circle group notifications.'
);
dost_message_push_test_assert(
    !dost_circle_group_message_push_context_is_valid(
        $circleGroup,
        array_merge($circleMessage, array('senderUid' => 'bob')),
        'alice'
    ),
    'A group notification request must match the persisted message sender.'
);
dost_message_push_test_assert(
    !dost_circle_group_message_push_context_is_valid(
        array('members' => array_fill(0, 33, 'alice')),
        $circleMessage,
        'alice'
    ),
    'Circle groups above the 32-member limit must not trigger notifications.'
);
dost_message_push_test_assert(
    !dost_circle_group_message_push_context_is_valid(
        array('members' => array('alice', 'bob', 'bob')),
        $circleMessage,
        'alice'
    ),
    'Duplicate Circle group members must not receive duplicate notifications.'
);

$cipherChat = array(
    'members' => array('alice', 'bob'),
    'sourceCircleChatId' => 'chat_123',
    'salt' => base64_encode(random_bytes(16)),
    'keyCheck' => 'cipher-key-check'
);
$cipherMessage = array(
    'ct' => base64_encode(random_bytes(32)),
    'nonce' => base64_encode(random_bytes(12)),
    'v' => 1,
    'senderUid' => 'alice',
    'createdAt' => 1770000000
);
dost_message_push_test_assert(
    dost_cipher_message_push_context_is_valid($cipherChat, $cipherMessage, 'alice', 'chat_123'),
    'A ciphertext-only message from a Cipher chat member should be accepted.'
);
dost_message_push_test_assert(
    !dost_cipher_message_push_context_is_valid(
        $cipherChat + array('ageCohort' => 'adult'),
        $cipherMessage + array('text' => 'plaintext'),
        'alice',
        'chat_123'
    ),
    'Cipher notifications must reject any plaintext message field.'
);
dost_message_push_test_assert(
    !dost_cipher_message_push_context_is_valid($cipherChat, $cipherMessage, 'mallory', 'chat_123'),
    'Cipher notifications must reject nonmembers.'
);
dost_message_push_test_assert(
    dost_call_cipher_cohort_is_eligible(array('dostAgeCohort' => 'teen'))
        && dost_call_cipher_cohort_is_eligible(array('dostAgeCohort' => 'adult'))
        && !dost_call_cipher_cohort_is_eligible(array('dostAgeCohort' => 'under13'))
        && !dost_call_cipher_cohort_is_eligible(array()),
    'Cipher notifications require a server-assigned 13+ age cohort, not adult eligibility.'
);
dost_message_push_test_assert(
    dost_call_circle_cohort(array()) === 'unverified'
        && dost_call_circle_cohort(array('dostAgeCohort' => 'unverified')) === 'unverified'
        && dost_call_circle_cohort(array('dostAgeCohort' => 'teen')) === 'teen'
        && dost_call_circle_cohort(array('dostAgeCohort' => 'under13')) === '',
    'Circle notifications must default missing age claims to the isolated unverified cohort.'
);

fwrite(STDOUT, "PASS: People message push authorization checks passed.\n");

$request = array('chat_id' => 'alice_bob', 'message_id' => 'm1');
assert(
    dost_message_push_request_is_valid($request + array('circle_direct' => true)),
    'circle direct push requests are valid'
);
assert(
    !dost_message_push_request_is_valid($request + array('circle_direct' => false)),
    'circle direct must be explicitly true'
);
$circleDirect = array(
    'members' => array('alice', 'bob'),
    'createdBy' => 'alice',
);
$circleDirectMessage = array(
    'senderUid' => 'alice',
    'text' => 'Hello from Circle.',
    'createdAt' => 1700000000,
);
assert(
    dost_circle_direct_message_push_context_is_valid($circleDirect, $circleDirectMessage, 'alice'),
    'circle direct sender can notify'
);
assert(
    !dost_circle_direct_message_push_context_is_valid($circleDirect, $circleDirectMessage, 'mallory'),
    'outsiders cannot notify a circle direct chat'
);
