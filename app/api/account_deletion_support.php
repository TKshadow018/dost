<?php

function dost_account_http_json($method, $url, $headers = array(), $payload = null)
{
    if (isset($GLOBALS['dost_account_http_transport']) && is_callable($GLOBALS['dost_account_http_transport'])) {
        return call_user_func($GLOBALS['dost_account_http_transport'], $method, $url, $headers, $payload);
    }
    if (!function_exists('curl_init') || !is_string($method) || !is_string($url)) {
        return false;
    }
    $requestHeaders = array('Accept: application/json');
    $encoded = null;
    if ($payload !== null) {
        $encoded = json_encode($payload, JSON_UNESCAPED_SLASHES);
        if (!is_string($encoded)) {
            return false;
        }
        $requestHeaders[] = 'Content-Type: application/json';
    }
    foreach ($headers as $header) {
        if (!is_string($header) || preg_match('/[\r\n]/', $header) === 1) {
            return false;
        }
        $requestHeaders[] = $header;
    }
    $curl = curl_init($url);
    if ($curl === false) {
        return false;
    }
    $options = array(
        CURLOPT_CUSTOMREQUEST => strtoupper($method),
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_HTTPHEADER => $requestHeaders,
        CURLOPT_CONNECTTIMEOUT => 10,
        CURLOPT_TIMEOUT => 30,
        CURLOPT_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_REDIR_PROTOCOLS => CURLPROTO_HTTPS,
        CURLOPT_FOLLOWLOCATION => false
    );
    if ($encoded !== null) {
        $options[CURLOPT_POSTFIELDS] = $encoded;
    }
    curl_setopt_array($curl, $options);
    $response = curl_exec($curl);
    $status = (int) curl_getinfo($curl, CURLINFO_HTTP_CODE);
    $tooLarge = is_string($response) && strlen($response) > 262144;
    curl_close($curl);
    if (!is_string($response) || $tooLarge) {
        return false;
    }
    $decoded = json_decode($response, true);
    return array(
        'status' => $status,
        'body' => is_array($decoded) ? $decoded : array()
    );
}

function dost_account_firestore_url($projectId, $resourcePath)
{
    if (!is_string($projectId) || preg_match('/\A[a-zA-Z0-9.-]{1,128}\z/', $projectId) !== 1
        || !is_string($resourcePath)
    ) {
        return false;
    }
    $segments = explode('/', $resourcePath);
    if (count($segments) === 0) {
        return false;
    }
    foreach ($segments as $segment) {
        if ($segment === '' || $segment === '.' || $segment === '..' || strpos($segment, "\0") !== false) {
            return false;
        }
    }
    return 'https://firestore.googleapis.com/v1/projects/' . rawurlencode($projectId)
        . '/databases/(default)/documents/' . implode('/', array_map('rawurlencode', $segments));
}

function dost_account_firestore_delete_document($projectId, $serviceToken, $documentName)
{
    if (!is_string($serviceToken) || $serviceToken === '' || !is_string($documentName)) {
        return false;
    }
    $prefix = 'projects/' . $projectId . '/databases/(default)/documents/';
    if (strpos($documentName, $prefix) !== 0) {
        return false;
    }
    $resourcePath = substr($documentName, strlen($prefix));
    if (!is_string($resourcePath) || count(explode('/', $resourcePath)) % 2 !== 0) {
        return false;
    }
    $url = dost_account_firestore_url($projectId, $resourcePath);
    if ($url === false) {
        return false;
    }
    $response = dost_account_http_json('DELETE', $url, array('Authorization: Bearer ' . $serviceToken));
    return $response !== false && in_array($response['status'], array(200, 404), true);
}

function dost_account_firestore_delete_collection($projectId, $serviceToken, $collectionPath)
{
    $url = dost_account_firestore_url($projectId, $collectionPath);
    if ($url === false || !is_string($serviceToken) || $serviceToken === '') {
        return false;
    }
    $pageToken = '';
    for ($page = 0; $page < 100; $page++) {
        $pageUrl = $url . '?pageSize=100';
        if ($pageToken !== '') {
            $pageUrl .= '&pageToken=' . rawurlencode($pageToken);
        }
        $response = dost_account_http_json(
            'GET',
            $pageUrl,
            array('Authorization: Bearer ' . $serviceToken)
        );
        if ($response === false) {
            return false;
        }
        if ($response['status'] === 404) {
            return true;
        }
        if ($response['status'] !== 200) {
            return false;
        }
        $documents = isset($response['body']['documents']) && is_array($response['body']['documents'])
            ? $response['body']['documents']
            : array();
        foreach ($documents as $document) {
            if (!is_array($document) || !isset($document['name'])
                || !dost_account_firestore_delete_document($projectId, $serviceToken, $document['name'])
            ) {
                return false;
            }
        }
        $pageToken = isset($response['body']['nextPageToken']) && is_string($response['body']['nextPageToken'])
            ? $response['body']['nextPageToken']
            : '';
        if ($pageToken === '') {
            return true;
        }
    }
    return false;
}

function dost_account_firestore_documents_root($projectId)
{
    return 'projects/' . $projectId . '/databases/(default)/documents';
}

function dost_account_firestore_api_base()
{
    return 'https://firestore.googleapis.com/v1/';
}

function dost_account_firestore_valid_name($projectId, $documentName)
{
    $prefix = dost_account_firestore_documents_root($projectId) . '/';
    return is_string($documentName) && strpos($documentName, $prefix) === 0
        && count(explode('/', substr($documentName, strlen($prefix)))) % 2 === 0
        && strpos($documentName, '..') === false;
}

/**
 * Runs a structured query and returns the matching documents (at most $limit), or false.
 * $parentName is a full document name for subcollection queries, or null for the root.
 */
function dost_account_firestore_query($projectId, $serviceToken, $parentName, $collectionId, $allDescendants, $where, $limit = 100)
{
    if (!is_string($collectionId) || preg_match('/\A[A-Za-z0-9_-]{1,1500}\z/', $collectionId) !== 1) {
        return false;
    }
    $parent = $parentName === null ? dost_account_firestore_documents_root($projectId) : $parentName;
    if ($parentName !== null && !dost_account_firestore_valid_name($projectId, $parentName)) {
        return false;
    }
    $from = array('collectionId' => $collectionId);
    if ($allDescendants) {
        $from['allDescendants'] = true;
    }
    $query = array('structuredQuery' => array('from' => array($from), 'limit' => $limit));
    if ($where !== null) {
        $query['structuredQuery']['where'] = $where;
    }
    $url = dost_account_firestore_api_base() . implode('/', array_map('rawurlencode', explode('/', $parent))) . ':runQuery';
    $url = str_replace('%28default%29', '(default)', $url);
    $response = dost_account_http_json(
        'POST',
        $url,
        array('Authorization: Bearer ' . $serviceToken),
        $query
    );
    if ($response === false || $response['status'] !== 200 || !is_array($response['body'])) {
        return false;
    }
    $documents = array();
    foreach ($response['body'] as $row) {
        if (is_array($row) && isset($row['document']['name']) && is_string($row['document']['name'])) {
            $documents[] = $row['document'];
        }
    }
    return $documents;
}

function dost_account_field_filter($fieldPath, $op, $value)
{
    return array(
        'fieldFilter' => array(
            'field' => array('fieldPath' => $fieldPath),
            'op' => $op,
            'value' => array('stringValue' => $value)
        )
    );
}

/**
 * Repeats a query and applies $handler to every match. The handler must make each document
 * stop matching (delete it or change the matched field), otherwise processing stops with false.
 */
function dost_account_firestore_process_query($projectId, $serviceToken, $parentName, $collectionId, $allDescendants, $where, $handler)
{
    $previous = array();
    for ($batch = 0; $batch < 200; $batch++) {
        $documents = dost_account_firestore_query(
            $projectId,
            $serviceToken,
            $parentName,
            $collectionId,
            $allDescendants,
            $where
        );
        if ($documents === false) {
            return false;
        }
        if (count($documents) === 0) {
            return true;
        }
        $names = array();
        foreach ($documents as $document) {
            $names[] = $document['name'];
            if (isset($previous[$document['name']])) {
                return false;
            }
            if (!call_user_func($handler, $document)) {
                return false;
            }
        }
        $previous = array_fill_keys($names, true);
    }
    return false;
}

function dost_account_firestore_delete_matching_documents(
    $projectId,
    $serviceToken,
    $collectionId,
    $fieldPath,
    $value,
    $allDescendants = false
) {
    if (!is_string($fieldPath) || preg_match('/\A[A-Za-z0-9_.-]{1,1500}\z/', $fieldPath) !== 1
        || !is_string($value) || $value === ''
    ) {
        return false;
    }
    return dost_account_firestore_process_query(
        $projectId,
        $serviceToken,
        null,
        $collectionId,
        $allDescendants,
        dost_account_field_filter($fieldPath, 'EQUAL', $value),
        function ($document) use ($projectId, $serviceToken) {
            return dost_account_firestore_delete_tree($projectId, $serviceToken, $document['name']);
        }
    );
}

/** Deletes a document together with every subcollection below it. */
function dost_account_firestore_delete_tree($projectId, $serviceToken, $documentName, $depth = 0)
{
    if ($depth > 6 || !dost_account_firestore_valid_name($projectId, $documentName)) {
        return false;
    }
    $url = dost_account_firestore_api_base()
        . str_replace('%28default%29', '(default)', implode('/', array_map('rawurlencode', explode('/', $documentName))))
        . ':listCollectionIds';
    $pageToken = '';
    for ($page = 0; $page < 50; $page++) {
        $payload = array('pageSize' => 100);
        if ($pageToken !== '') {
            $payload['pageToken'] = $pageToken;
        }
        $response = dost_account_http_json('POST', $url, array('Authorization: Bearer ' . $serviceToken), $payload);
        if ($response === false || !in_array($response['status'], array(200, 404), true)) {
            return false;
        }
        $collectionIds = isset($response['body']['collectionIds']) && is_array($response['body']['collectionIds'])
            ? $response['body']['collectionIds']
            : array();
        foreach ($collectionIds as $collectionId) {
            $ok = dost_account_firestore_process_query(
                $projectId,
                $serviceToken,
                $documentName,
                $collectionId,
                false,
                null,
                function ($child) use ($projectId, $serviceToken, $depth) {
                    return dost_account_firestore_delete_tree($projectId, $serviceToken, $child['name'], $depth + 1);
                }
            );
            if (!$ok) {
                return false;
            }
        }
        $pageToken = isset($response['body']['nextPageToken']) && is_string($response['body']['nextPageToken'])
            ? $response['body']['nextPageToken']
            : '';
        if ($pageToken === '') {
            break;
        }
    }
    return dost_account_firestore_delete_document($projectId, $serviceToken, $documentName);
}

function dost_account_firestore_get($projectId, $serviceToken, $documentName)
{
    if (!dost_account_firestore_valid_name($projectId, $documentName)) {
        return false;
    }
    $url = dost_account_firestore_api_base()
        . str_replace('%28default%29', '(default)', implode('/', array_map('rawurlencode', explode('/', $documentName))));
    $response = dost_account_http_json('GET', $url, array('Authorization: Bearer ' . $serviceToken));
    if ($response === false) {
        return false;
    }
    if ($response['status'] === 404) {
        return null;
    }
    return $response['status'] === 200 ? $response['body'] : false;
}

function dost_account_firestore_commit($projectId, $serviceToken, $writes)
{
    $url = dost_account_firestore_api_base() . 'projects/' . rawurlencode($projectId)
        . '/databases/(default)/documents:commit';
    $response = dost_account_http_json(
        'POST',
        $url,
        array('Authorization: Bearer ' . $serviceToken),
        array('writes' => $writes)
    );
    return $response !== false && $response['status'] === 200;
}

function dost_account_string_array_values($document, $field)
{
    $values = array();
    if (isset($document['fields'][$field]['arrayValue']['values'])
        && is_array($document['fields'][$field]['arrayValue']['values'])
    ) {
        foreach ($document['fields'][$field]['arrayValue']['values'] as $value) {
            if (isset($value['stringValue']) && is_string($value['stringValue'])) {
                $values[] = $value['stringValue'];
            }
        }
    }
    return $values;
}

function dost_account_string_field($document, $field)
{
    return isset($document['fields'][$field]['stringValue']) && is_string($document['fields'][$field]['stringValue'])
        ? $document['fields'][$field]['stringValue']
        : '';
}

/**
 * Removes the user from a Circle group: deletes their messages and per-user documents, removes
 * them from members/admins, hands admin to the next member when needed, and deletes an empty group.
 */
function dost_account_leave_group($projectId, $serviceToken, $groupName, $uid, $inviteCollection)
{
    $messagesOk = dost_account_firestore_process_query(
        $projectId,
        $serviceToken,
        $groupName,
        'messages',
        false,
        dost_account_field_filter('senderUid', 'EQUAL', $uid),
        function ($message) use ($projectId, $serviceToken) {
            return dost_account_firestore_delete_document($projectId, $serviceToken, $message['name']);
        }
    );
    if (!$messagesOk) {
        return false;
    }
    foreach (array('typingIndicators', $inviteCollection) as $collectionId) {
        if (!dost_account_firestore_delete_document($projectId, $serviceToken, $groupName . '/' . $collectionId . '/' . $uid)) {
            return false;
        }
    }
    $group = dost_account_firestore_get($projectId, $serviceToken, $groupName);
    if ($group === false) {
        return false;
    }
    if ($group === null) {
        return true;
    }
    $remaining = array_values(array_diff(dost_account_string_array_values($group, 'members'), array($uid)));
    if (count($remaining) === 0) {
        return dost_account_firestore_delete_tree($projectId, $serviceToken, $groupName);
    }
    $admins = array_values(array_diff(dost_account_string_array_values($group, 'admins'), array($uid)));
    $fieldTransforms = array(
        array(
            'fieldPath' => 'members',
            'removeAllFromArray' => array('values' => array(array('stringValue' => $uid)))
        ),
        array(
            'fieldPath' => 'admins',
            'removeAllFromArray' => array('values' => array(array('stringValue' => $uid)))
        )
    );
    if (count($admins) === 0) {
        $fieldTransforms[] = array(
            'fieldPath' => 'admins',
            'appendMissingElements' => array('values' => array(array('stringValue' => $remaining[0])))
        );
    }
    $writes = array(array(
        'transform' => array('document' => $groupName, 'fieldTransforms' => $fieldTransforms),
        'currentDocument' => array('exists' => true)
    ));
    if (dost_account_string_field($group, 'lastMessageSenderUid') === $uid) {
        $writes[] = array(
            'update' => array(
                'name' => $groupName,
                'fields' => array(
                    'lastMessage' => array('stringValue' => ''),
                    'lastMessageSenderUid' => array('stringValue' => '')
                )
            ),
            'updateMask' => array('fieldPaths' => array('lastMessage', 'lastMessageSenderUid')),
            'currentDocument' => array('exists' => true)
        );
    }
    return dost_account_firestore_commit($projectId, $serviceToken, $writes);
}

/** Replaces a participant uid on safety reports so records stay reviewable without identifying the account. */
function dost_account_pseudonymize_reports(
    $projectId,
    $serviceToken,
    $collectionId,
    $uid,
    $fieldPath = 'reporterUid'
)
{
    if (!in_array($fieldPath, array('reporterUid', 'targetUid'), true)) {
        return false;
    }
    return dost_account_firestore_process_query(
        $projectId,
        $serviceToken,
        null,
        $collectionId,
        false,
        dost_account_field_filter($fieldPath, 'EQUAL', $uid),
        function ($report) use ($projectId, $serviceToken, $fieldPath) {
            return dost_account_firestore_commit($projectId, $serviceToken, array(array(
                'update' => array(
                    'name' => $report['name'],
                    'fields' => array($fieldPath => array('stringValue' => 'deleted-account'))
                ),
                'updateMask' => array('fieldPaths' => array($fieldPath)),
                'currentDocument' => array('exists' => true)
            )));
        }
    );
}

function dost_account_delete_firestore_data($projectId, $serviceToken, $uid)
{
    if (!is_string($uid) || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1) {
        return false;
    }
    $root = dost_account_firestore_documents_root($projectId);

    // 1. Mirror contact entries in other people's lists, including legacy entries without contactUid.
    $ownContacts = dost_account_firestore_process_query(
        $projectId,
        $serviceToken,
        $root . '/circleContacts/' . $uid,
        'contacts',
        false,
        null,
        function ($contact) use ($projectId, $serviceToken, $root, $uid) {
            $parts = explode('/', $contact['name']);
            $contactUid = end($parts);
            if (!is_string($contactUid) || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $contactUid) !== 1
                || !dost_account_firestore_delete_document(
                    $projectId,
                    $serviceToken,
                    $root . '/circleContacts/' . $contactUid . '/contacts/' . $uid
                )
            ) {
                return false;
            }
            return dost_account_firestore_delete_document($projectId, $serviceToken, $contact['name']);
        }
    );
    if (!$ownContacts) {
        return false;
    }

    // 2. One-to-one conversations (and their messages, calls and Cipher copies) end with the account.
    foreach (array('circleDirectChats', 'peopleChats', 'cipherChats') as $collectionId) {
        $ok = dost_account_firestore_process_query(
            $projectId,
            $serviceToken,
            null,
            $collectionId,
            false,
            array(
                'fieldFilter' => array(
                    'field' => array('fieldPath' => 'members'),
                    'op' => 'ARRAY_CONTAINS',
                    'value' => array('stringValue' => $uid)
                )
            ),
            function ($chat) use ($projectId, $serviceToken, $root, $collectionId) {
                if ($collectionId === 'peopleChats') {
                    $parts = explode('/', $chat['name']);
                    if (!dost_account_firestore_delete_document(
                        $projectId,
                        $serviceToken,
                        $root . '/peopleContactApprovals/' . end($parts)
                    )) {
                        return false;
                    }
                }
                return dost_account_firestore_delete_tree($projectId, $serviceToken, $chat['name']);
            }
        );
        if (!$ok) {
            return false;
        }
    }

    // 3. Groups: leave every group the user belongs to.
    foreach (array('circleGroups' => 'invites', 'unverifiedCircleGroups' => 'unverifiedInvites') as $collectionId => $inviteCollection) {
        $ok = dost_account_firestore_process_query(
            $projectId,
            $serviceToken,
            null,
            $collectionId,
            false,
            array(
                'fieldFilter' => array(
                    'field' => array('fieldPath' => 'members'),
                    'op' => 'ARRAY_CONTAINS',
                    'value' => array('stringValue' => $uid)
                )
            ),
            function ($group) use ($projectId, $serviceToken, $uid, $inviteCollection) {
                return dost_account_leave_group($projectId, $serviceToken, $group['name'], $uid, $inviteCollection);
            }
        );
        if (!$ok) {
            return false;
        }
    }

    // 4. The user's own subcollections.
    $subcollections = array(
        'circleContacts/' . $uid . '/contacts',
        'peopleCallTokens/' . $uid . '/devices',
        'peopleMessageTokens/' . $uid . '/devices',
        'peopleBlocks/' . $uid . '/blockedUsers',
        'peopleContactRequests/' . $uid . '/incoming'
    );
    foreach ($subcollections as $collectionPath) {
        if (!dost_account_firestore_delete_collection($projectId, $serviceToken, $collectionPath)) {
            return false;
        }
    }

    // 5. Documents elsewhere that point at the user.
    $queries = array(
        array('circleHandles', 'ownerUid', false),
        array('circleInviteLinks', 'ownerUid', false),
        array('peopleContactApprovals', 'recipientUid', false),
        array('peopleContactApprovals', 'senderUid', false),
        array('contacts', 'contactUid', true),
        array('incoming', 'senderUid', true),
        array('invites', 'inviteeUid', true),
        array('unverifiedInvites', 'inviteeUid', true)
    );
    foreach ($queries as $query) {
        if (!dost_account_firestore_delete_matching_documents(
            $projectId,
            $serviceToken,
            $query[0],
            $query[1],
            $uid,
            $query[2]
        )) {
            return false;
        }
    }

    // 6. Safety reports are kept for moderation but no longer identify the deleted reporter.
    foreach (array('peopleReports', 'safetyReports') as $collectionId) {
        if (!dost_account_pseudonymize_reports($projectId, $serviceToken, $collectionId, $uid)) {
            return false;
        }
    }

    // 7. Top-level documents keyed by the uid.
    $documents = array(
        'publicProfiles/' . $uid,
        'circleProfiles/' . $uid,
        'circlePresence/' . $uid,
        'circleProfilePhotos/' . $uid,
        'circleProfileCards/' . $uid,
        'circleContacts/' . $uid,
        'peopleCallTokens/' . $uid,
        'peopleMessageTokens/' . $uid,
        'peopleBlocks/' . $uid,
        'peopleContactRequests/' . $uid
    );
    foreach ($documents as $documentPath) {
        if (!dost_account_firestore_delete_document($projectId, $serviceToken, $root . '/' . $documentPath)) {
            return false;
        }
    }
    return true;
}
