<?php
declare(strict_types=1);

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require_once __DIR__ . '/people_call_support.php';

function dost_call_test_assert(bool $condition, string $message): void
{
    if (!$condition) {
        fwrite(STDERR, "FAIL: {$message}\n");
        exit(1);
    }
}

$now = 1770000000;
$secret = str_repeat('turn-secret-', 4);
$credentials = dost_call_turn_credentials(
    array('turn:turn.example.net:3478?transport=udp', 'turns:turn.example.net:5349'),
    $secret,
    'firebase-user-123',
    $now,
    3600
);
dost_call_test_assert(is_array($credentials) && count($credentials) === 1, 'TURN credentials should be produced for valid settings.');
dost_call_test_assert(
    $credentials[0]['username'] === ($now + 3600) . ':firebase-user-123',
    'TURN username must encode the bounded expiration and authenticated Firebase UID.'
);
dost_call_test_assert(
    hash_equals(
        base64_encode(hash_hmac('sha1', $credentials[0]['username'], $secret, true)),
        $credentials[0]['credential']
    ),
    'TURN credential must use the coturn REST HMAC-SHA1 format.'
);
dost_call_test_assert(
    dost_call_turn_credentials(array('https://attacker.example/'), $secret, 'firebase-user-123', $now, 3600) === false,
    'TURN URLs must not permit non-TURN schemes.'
);
dost_call_test_assert(
    dost_call_turn_credentials(array('turn:turn.example.net:3478'), 'short', 'firebase-user-123', $now, 3600) === false,
    'The shared TURN secret must not be accepted when too short.'
);

$call = array(
    'callerUid' => 'alice',
    'calleeUid' => 'bob',
    'mediaType' => 'audio',
    'status' => 'ringing',
    'expiresAt' => $now + 3600,
    'ringExpiresAt' => $now + 60
);
$chat = array('members' => array('alice', 'bob'), 'ageCohort' => 'adult');
dost_call_test_assert(dost_call_valid_context($call, $chat, 'alice', $now, true), 'An unexpired call in an adult two-person chat should authorize its participant.');
$videoCall = $call;
$videoCall['mediaType'] = 'video';
dost_call_test_assert(
    dost_call_valid_context($videoCall, $chat, 'alice', $now, true),
    'A video call should authorize its participants.'
);
$invalidMediaCall = $call;
$invalidMediaCall['mediaType'] = 'screen';
dost_call_test_assert(
    !dost_call_valid_context($invalidMediaCall, $chat, 'alice', $now, true),
    'Unsupported call media types must not be authorized.'
);
dost_call_test_assert(
    !dost_call_valid_context($call, $chat, 'mallory', $now, false),
    'A nonparticipant must not access call credentials or send a call notification.'
);
$minorChat = $chat;
$minorChat['ageCohort'] = 'minor';
dost_call_test_assert(
    !dost_call_valid_context($call, $minorChat, 'alice', $now, false),
    'Calls must not be authorized for a non-adult chat.'
);
$expiredCall = $call;
$expiredCall['expiresAt'] = $now;
dost_call_test_assert(
    !dost_call_valid_context($expiredCall, $chat, 'alice', $now, false),
    'Expired calls must not obtain TURN credentials.'
);
$answeredCall = $call;
$answeredCall['status'] = 'accepted';
dost_call_test_assert(
    !dost_call_valid_context($answeredCall, $chat, 'alice', $now, true),
    'An answered call must not trigger another incoming-call push.'
);
dost_call_test_assert(
    dost_call_valid_context($answeredCall, $chat, 'alice', $now + 120, false),
    'An accepted call may obtain TURN credentials after its ringing window expires.'
);
$endedCall = $call;
$endedCall['status'] = 'ended';
dost_call_test_assert(
    !dost_call_valid_context($endedCall, $chat, 'alice', $now, false),
    'A call that has ended must not obtain TURN credentials.'
);
$expiredRingingCall = $call;
$expiredRingingCall['ringExpiresAt'] = $now;
dost_call_test_assert(
    !dost_call_valid_context($expiredRingingCall, $chat, 'alice', $now, false),
    'An unanswered call must not obtain TURN credentials after its ringing window.'
);

$rateLimitKey = 'support-test-' . bin2hex(random_bytes(12));
$rateLimitPath = rtrim(sys_get_temp_dir(), DIRECTORY_SEPARATOR)
    . DIRECTORY_SEPARATOR . 'dost-people-call-rate-limit'
    . DIRECTORY_SEPARATOR . hash('sha256', $rateLimitKey) . '.json';
$firstRequestAllowed = dost_call_rate_limit_allows($rateLimitKey, 1, 60, $now);
$secondRequestAllowed = dost_call_rate_limit_allows($rateLimitKey, 1, 60, $now + 1);
if (is_file($rateLimitPath)) {
    unlink($rateLimitPath);
}
dost_call_test_assert($firstRequestAllowed, 'The first request within a UID rate-limit window should pass.');
dost_call_test_assert(!$secondRequestAllowed, 'Repeated requests within a UID rate-limit window should be denied.');

$fields = dost_call_decode_firestore_fields(array(
    'uid' => array('stringValue' => 'alice'),
    'members' => array('arrayValue' => array('values' => array(
        array('stringValue' => 'alice'),
        array('stringValue' => 'bob')
    ))),
    'profile' => array('mapValue' => array('fields' => array(
        'displayName' => array('stringValue' => 'Alice')
    )))
));
dost_call_test_assert(
    $fields['uid'] === 'alice'
    && $fields['members'] === array('alice', 'bob')
    && $fields['profile']['displayName'] === 'Alice',
    'Firestore REST fields must decode nested maps and arrays.'
);

// Friend Circle 1:1 calls.
dost_call_test_assert(
    dost_call_request_is_circle(array('chat_id' => 'a_b', 'call_id' => 'c', 'circle_direct' => true)),
    'circle_direct = true marks a Circle call request.'
);
dost_call_test_assert(
    !dost_call_request_is_circle(array('chat_id' => 'a_b', 'call_id' => 'c'))
    && !dost_call_request_is_circle(array('chat_id' => 'a_b', 'call_id' => 'c', 'circle_direct' => 'true'))
    && !dost_call_request_is_circle(array('chat_id' => 'a_b', 'call_id' => 'c', 'circle_direct' => 1)),
    'Only a strict boolean true selects the Circle call path; People requests are unchanged.'
);
$circleChat = array('members' => array('child', 'parent'));
$circleCall = array(
    'callerUid' => 'parent',
    'calleeUid' => 'child',
    'mediaType' => 'video',
    'status' => 'ringing',
    'expiresAt' => $now + 3600,
    'ringExpiresAt' => $now + 60
);
dost_call_test_assert(
    dost_circle_call_valid_context($circleCall, $circleChat, 'parent', 'child_parent', $now, true)
    && dost_circle_call_valid_context($circleCall, $circleChat, 'child', 'child_parent', $now, true),
    'Both members of a Circle chat can use its ringing call, with no age-group requirement.'
);
dost_call_test_assert(
    !dost_circle_call_valid_context($circleCall, $circleChat, 'mallory', 'child_parent', $now, true),
    'An outsider must not authorize a Circle call.'
);
dost_call_test_assert(
    !dost_circle_call_valid_context($circleCall, $circleChat, 'parent', 'parent_child', $now, true)
    && !dost_circle_call_valid_context($circleCall, $circleChat, 'parent', 'other_chat', $now, true),
    'The Circle chat id must be the sorted member uids.'
);
dost_call_test_assert(
    !dost_circle_call_valid_context($circleCall, array('members' => array('parent', 'child')), 'parent', 'child_parent', $now, true),
    'Unsorted Circle chat members are rejected.'
);
dost_call_test_assert(
    !dost_circle_call_valid_context($circleCall, array('members' => array('child', 'parent', 'uncle')), 'parent', 'child_parent', $now, true),
    'Circle calls are 1:1 only.'
);
$forgedCircleCall = $circleCall;
$forgedCircleCall['calleeUid'] = 'mallory';
dost_call_test_assert(
    !dost_circle_call_valid_context($forgedCircleCall, $circleChat, 'parent', 'child_parent', $now, true),
    'A Circle call callee must be the other chat member.'
);
$badMediaCircleCall = $circleCall;
$badMediaCircleCall['mediaType'] = 'screen';
dost_call_test_assert(
    !dost_circle_call_valid_context($badMediaCircleCall, $circleChat, 'parent', 'child_parent', $now, true),
    'Circle calls accept only audio or video.'
);
$acceptedCircleCall = $circleCall;
$acceptedCircleCall['status'] = 'accepted';
dost_call_test_assert(
    !dost_circle_call_valid_context($acceptedCircleCall, $circleChat, 'parent', 'child_parent', $now, true)
    && dost_circle_call_valid_context($acceptedCircleCall, $circleChat, 'parent', 'child_parent', $now, false),
    'Push needs a ringing Circle call; ICE servers also work once it is accepted.'
);
$expiredCircleCall = $circleCall;
$expiredCircleCall['expiresAt'] = $now - 1;
dost_call_test_assert(
    !dost_circle_call_valid_context($expiredCircleCall, $circleChat, 'parent', 'child_parent', $now, false),
    'An expired Circle call is rejected.'
);
dost_call_test_assert(
    dost_circle_call_contacts_accepted(array('status' => 'accepted'), array('status' => 'accepted'))
    && !dost_circle_call_contacts_accepted(array('status' => 'accepted'), array('status' => 'pending'))
    && !dost_circle_call_contacts_accepted(array('status' => 'accepted'), array()),
    'Circle calls require mutual accepted contacts.'
);
dost_call_test_assert(
    dost_circle_call_caller_name(array('displayName' => '  Ammu ')) === 'Ammu'
    && dost_circle_call_caller_name(array()) === 'Dost user'
    && dost_circle_call_caller_name(array('displayName' => str_repeat('x', 181))) === 'Dost user',
    'The Circle caller name comes from the name card with a safe fallback.'
);
dost_call_test_assert(
    !dost_call_valid_context($circleCall, $circleChat, 'parent', $now, true),
    'A Circle chat (no adult cohort) must never pass the People (18+) call check.'
);

fwrite(STDOUT, "PASS: People call authorization and TURN credential checks passed.\n");
