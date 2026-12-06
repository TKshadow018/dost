<?php

require_once __DIR__ . '/account_deletion_support.php';
require_once __DIR__ . '/posts_support.php';

function dost_deletion_fs_assert($condition, $message)
{
    if (!$condition) {
        fwrite(STDERR, "FAIL: " . $message . "\n");
        exit(1);
    }
}

$root = 'projects/demo/databases/(default)/documents';
$store = array();
function dost_deletion_fs_put($path, $fields)
{
    global $store, $root;
    $encoded = array();
    foreach ($fields as $key => $value) {
        if (is_array($value)) {
            $encoded[$key] = array('arrayValue' => array('values' => array_map(function ($item) {
                return array('stringValue' => $item);
            }, $value)));
        } else {
            $encoded[$key] = array('stringValue' => $value);
        }
    }
    $store[$root . '/' . $path] = $encoded;
}
function dost_deletion_fs_has($path)
{
    global $store, $root;
    return isset($store[$root . '/' . $path]);
}
function dost_deletion_fs_field($path, $field)
{
    global $store, $root;
    $fields = $store[$root . '/' . $path];
    if (!isset($fields[$field])) {
        return null;
    }
    if (isset($fields[$field]['stringValue'])) {
        return $fields[$field]['stringValue'];
    }
    return array_map(function ($value) {
        return $value['stringValue'];
    }, isset($fields[$field]['arrayValue']['values']) ? $fields[$field]['arrayValue']['values'] : array());
}

$GLOBALS['dost_account_http_transport'] = function ($method, $url, $headers, $payload) use (&$store) {
    $prefix = 'https://firestore.googleapis.com/v1/';
    if (strpos($url, $prefix) !== 0) {
        return array('status' => 500, 'body' => array());
    }
    $path = rawurldecode(substr($url, strlen($prefix)));
    $query = '';
    if (strpos($path, '?') !== false) {
        list($path, $query) = explode('?', $path, 2);
    }
    $matches = function ($fields, $where) {
        if ($where === null) {
            return true;
        }
        $filter = $where['fieldFilter'];
        $field = $filter['field']['fieldPath'];
        $value = $filter['value']['stringValue'];
        if (!isset($fields[$field])) {
            return false;
        }
        if ($filter['op'] === 'EQUAL') {
            return isset($fields[$field]['stringValue']) && $fields[$field]['stringValue'] === $value;
        }
        $values = isset($fields[$field]['arrayValue']['values']) ? $fields[$field]['arrayValue']['values'] : array();
        foreach ($values as $item) {
            if ($item['stringValue'] === $value) {
                return true;
            }
        }
        return false;
    };
    if ($method === 'POST' && substr($path, -9) === ':runQuery') {
        $parent = substr($path, 0, -9);
        $from = $payload['structuredQuery']['from'][0];
        $where = isset($payload['structuredQuery']['where']) ? $payload['structuredQuery']['where'] : null;
        $rows = array();
        foreach ($store as $name => $fields) {
            if (strpos($name, $parent . '/') !== 0) {
                continue;
            }
            $rest = explode('/', substr($name, strlen($parent) + 1));
            $direct = count($rest) === 2;
            if (!empty($from['allDescendants'])) {
                if ($rest[count($rest) - 2] !== $from['collectionId']) {
                    continue;
                }
            } elseif (!$direct || $rest[0] !== $from['collectionId']) {
                continue;
            }
            if ($matches($fields, $where)) {
                $rows[] = array('document' => array('name' => $name, 'fields' => $fields));
            }
            if (count($rows) >= $payload['structuredQuery']['limit']) {
                break;
            }
        }
        return array('status' => 200, 'body' => count($rows) ? $rows : array(array('readTime' => 'now')));
    }
    if ($method === 'POST' && substr($path, -18) === ':listCollectionIds') {
        $parent = substr($path, 0, -18);
        $ids = array();
        foreach (array_keys($store) as $name) {
            if (strpos($name, $parent . '/') === 0) {
                $rest = explode('/', substr($name, strlen($parent) + 1));
                $ids[$rest[0]] = true;
            }
        }
        return array('status' => 200, 'body' => array('collectionIds' => array_keys($ids)));
    }
    if ($method === 'POST' && substr($path, -16) === 'documents:commit') {
        foreach ($payload['writes'] as $write) {
            if (isset($write['transform'])) {
                $name = $write['transform']['document'];
                if (!isset($store[$name])) {
                    return array('status' => 400, 'body' => array());
                }
                foreach ($write['transform']['fieldTransforms'] as $transform) {
                    $field = $transform['fieldPath'];
                    $current = isset($store[$name][$field]['arrayValue']['values'])
                        ? $store[$name][$field]['arrayValue']['values'] : array();
                    if (isset($transform['removeAllFromArray'])) {
                        $remove = $transform['removeAllFromArray']['values'];
                        $current = array_values(array_filter($current, function ($item) use ($remove) {
                            return !in_array($item, $remove, true);
                        }));
                    } else {
                        foreach ($transform['appendMissingElements']['values'] as $item) {
                            if (!in_array($item, $current, true)) {
                                $current[] = $item;
                            }
                        }
                    }
                    $store[$name][$field] = array('arrayValue' => array('values' => $current));
                }
            } else {
                $name = $write['update']['name'];
                if (!isset($store[$name])) {
                    return array('status' => 400, 'body' => array());
                }
                foreach ($write['updateMask']['fieldPaths'] as $field) {
                    $store[$name][$field] = $write['update']['fields'][$field];
                }
            }
        }
        return array('status' => 200, 'body' => array());
    }
    if ($method === 'GET' && $query !== '') {
        $documents = array();
        foreach ($store as $name => $fields) {
            if (strpos($name, $path . '/') === 0 && count(explode('/', substr($name, strlen($path) + 1))) === 1) {
                $documents[] = array('name' => $name, 'fields' => $fields);
            }
        }
        return array('status' => 200, 'body' => array('documents' => $documents));
    }
    if ($method === 'GET') {
        return isset($store[$path])
            ? array('status' => 200, 'body' => array('name' => $path, 'fields' => $store[$path]))
            : array('status' => 404, 'body' => array());
    }
    if ($method === 'DELETE') {
        unset($store[$path]);
        return array('status' => 200, 'body' => array());
    }
    return array('status' => 500, 'body' => array());
};

// Contacts, including a legacy mirror entry without a contactUid field.
dost_deletion_fs_put('circleContacts/u1/contacts/u2', array('status' => 'accepted', 'contactUid' => 'u2'));
dost_deletion_fs_put('circleContacts/u2/contacts/u1', array('status' => 'accepted', 'contactUid' => 'u1'));
dost_deletion_fs_put('circleContacts/u1/contacts/u3', array('status' => 'accepted'));
dost_deletion_fs_put('circleContacts/u3/contacts/u1', array('status' => 'accepted'));
dost_deletion_fs_put('circleContacts/u4/contacts/u1', array('status' => 'pending', 'contactUid' => 'u1'));
dost_deletion_fs_put('circleContacts/u2/contacts/u3', array('status' => 'accepted', 'contactUid' => 'u3'));
// One-to-one chats.
dost_deletion_fs_put('circleDirectChats/u1_u2', array('members' => array('u1', 'u2')));
dost_deletion_fs_put('circleDirectChats/u1_u2/messages/m1', array('senderUid' => 'u2', 'text' => 'hi'));
dost_deletion_fs_put('circleDirectChats/u2_u3', array('members' => array('u2', 'u3')));
dost_deletion_fs_put('peopleChats/u1_u5', array('members' => array('u1', 'u5')));
dost_deletion_fs_put('peopleChats/u1_u5/calls/c1', array('callerUid' => 'u1'));
dost_deletion_fs_put('peopleChats/u1_u5/calls/c1/callerCandidates/x', array('candidate' => 'x'));
dost_deletion_fs_put('peopleContactApprovals/u1_u5', array('recipientUid' => 'u5', 'senderUid' => 'u1'));
dost_deletion_fs_put('cipherChats/u1_u2', array('members' => array('u1', 'u2')));
// Groups.
dost_deletion_fs_put('circleGroups/g1', array(
    'members' => array('u1', 'u2', 'u3'), 'admins' => array('u1'), 'lastMessage' => 'bye', 'lastMessageSenderUid' => 'u1'
));
dost_deletion_fs_put('circleGroups/g1/messages/a', array('senderUid' => 'u1', 'text' => 'bye'));
dost_deletion_fs_put('circleGroups/g1/messages/b', array('senderUid' => 'u2', 'text' => 'hello'));
dost_deletion_fs_put('circleGroups/g1/typingIndicators/u1', array('typing' => 'yes'));
dost_deletion_fs_put('circleGroups/g2', array('members' => array('u1'), 'admins' => array('u1')));
dost_deletion_fs_put('circleGroups/g2/messages/c', array('senderUid' => 'u1', 'text' => 'solo'));
dost_deletion_fs_put('circleGroups/g3', array('members' => array('u2'), 'admins' => array('u2')));
dost_deletion_fs_put('circleGroups/g3/invites/u1', array('inviteeUid' => 'u1', 'status' => 'pending'));
dost_deletion_fs_put('unverifiedCircleGroups/g4', array('members' => array('u1', 'u6'), 'admins' => array('u6')));
// Requests, handles, reports and owned documents.
dost_deletion_fs_put('peopleContactRequests/u7/incoming/u1', array('senderUid' => 'u1', 'recipientUid' => 'u7'));
dost_deletion_fs_put('peopleContactRequests/u1/incoming/u8', array('senderUid' => 'u8', 'recipientUid' => 'u1'));
dost_deletion_fs_put('circleHandles/alice', array('ownerUid' => 'u1'));
dost_deletion_fs_put('circleHandles/bob', array('ownerUid' => 'u2'));
dost_deletion_fs_put('peopleReports/r1', array('reporterUid' => 'u1', 'targetUid' => 'u9'));
dost_deletion_fs_put('peopleReports/r2', array('reporterUid' => 'u9', 'targetUid' => 'u1'));
dost_deletion_fs_put('postReports/r1', array(
    'reporterUid' => 'u1',
    'targetUid' => 'u8',
    'postId' => '00000000-0000-4000-8000-000000000001',
    'reason' => 'Report filed by deleted account',
    'status' => 'open'
));
dost_deletion_fs_put('postReports/r2', array(
    'reporterUid' => 'u9',
    'targetUid' => 'u1',
    'postId' => '00000000-0000-4000-8000-000000000002',
    'reason' => 'Report about deleted account',
    'status' => 'open'
));
dost_deletion_fs_put('publicProfiles/u1', array('name' => 'A'));
dost_deletion_fs_put('publicProfiles/u2', array('name' => 'B'));

dost_deletion_fs_assert(
    dost_posts_delete_account_data('demo', 'token', 'u1', ''),
    'Posts deletion reported failure.'
);
dost_deletion_fs_assert(dost_deletion_fs_has('postReports/r1'), 'A report filed by the deleted account was removed.');
dost_deletion_fs_assert(dost_deletion_fs_has('postReports/r2'), 'A report about the deleted account was removed.');
dost_deletion_fs_assert(
    dost_deletion_fs_field('postReports/r1', 'reporterUid') === 'deleted-account'
    && dost_deletion_fs_field('postReports/r1', 'reason') === 'Report filed by deleted account',
    'A report filed by the deleted account was not retained with its identity removed.'
);
dost_deletion_fs_assert(
    dost_deletion_fs_field('postReports/r2', 'targetUid') === 'deleted-account'
    && dost_deletion_fs_field('postReports/r2', 'reason') === 'Report about deleted account',
    'A report about the deleted account was not retained with its identity removed.'
);

dost_deletion_fs_assert(dost_account_delete_firestore_data('demo', 'token', 'u1'), 'Deletion reported failure.');

foreach (array(
    'circleContacts/u1/contacts/u2', 'circleContacts/u2/contacts/u1', 'circleContacts/u1/contacts/u3',
    'circleContacts/u3/contacts/u1', 'circleContacts/u4/contacts/u1', 'circleDirectChats/u1_u2',
    'circleDirectChats/u1_u2/messages/m1', 'peopleChats/u1_u5', 'peopleChats/u1_u5/calls/c1',
    'peopleChats/u1_u5/calls/c1/callerCandidates/x', 'peopleContactApprovals/u1_u5', 'cipherChats/u1_u2',
    'circleGroups/g1/messages/a', 'circleGroups/g1/typingIndicators/u1', 'circleGroups/g2',
    'circleGroups/g2/messages/c', 'circleGroups/g3/invites/u1', 'peopleContactRequests/u7/incoming/u1',
    'peopleContactRequests/u1/incoming/u8', 'circleHandles/alice', 'publicProfiles/u1'
) as $gone) {
    dost_deletion_fs_assert(!dost_deletion_fs_has($gone), $gone . ' was not deleted.');
}
foreach (array(
    'circleContacts/u2/contacts/u3', 'circleDirectChats/u2_u3', 'circleGroups/g1', 'circleGroups/g1/messages/b',
    'circleGroups/g3', 'unverifiedCircleGroups/g4', 'circleHandles/bob', 'peopleReports/r1', 'peopleReports/r2',
    'postReports/r1', 'postReports/r2', 'publicProfiles/u2'
) as $kept) {
    dost_deletion_fs_assert(dost_deletion_fs_has($kept), $kept . ' should have been kept.');
}
dost_deletion_fs_assert(dost_deletion_fs_field('circleGroups/g1', 'members') === array('u2', 'u3'), 'u1 is still a g1 member.');
dost_deletion_fs_assert(dost_deletion_fs_field('circleGroups/g1', 'admins') === array('u2'), 'g1 did not get a new admin.');
dost_deletion_fs_assert(dost_deletion_fs_field('circleGroups/g1', 'lastMessage') === '', 'g1 still shows the deleted message.');
dost_deletion_fs_assert(dost_deletion_fs_field('unverifiedCircleGroups/g4', 'members') === array('u6'), 'u1 is still a g4 member.');
dost_deletion_fs_assert(dost_deletion_fs_field('peopleReports/r1', 'reporterUid') === 'deleted-account', 'Reporter uid was kept.');

// Running the deletion again is a no-op that still succeeds, so a failed request can be retried.
dost_deletion_fs_assert(dost_account_delete_firestore_data('demo', 'token', 'u1'), 'Retrying deletion failed.');

echo "Account deletion Firestore tests passed.\n";
