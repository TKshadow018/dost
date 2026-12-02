<?php

function dost_account_http_json($method, $url, $headers = array(), $payload = null)
{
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

function dost_account_firestore_delete_matching_documents(
    $projectId,
    $serviceToken,
    $collectionId,
    $fieldPath,
    $value,
    $allDescendants = false
) {
    if (!is_string($collectionId) || preg_match('/\A[A-Za-z0-9_-]{1,1500}\z/', $collectionId) !== 1
        || !is_string($fieldPath) || preg_match('/\A[A-Za-z0-9_.-]{1,1500}\z/', $fieldPath) !== 1
        || !is_string($value) || $value === ''
    ) {
        return false;
    }
    $url = 'https://firestore.googleapis.com/v1/projects/' . rawurlencode($projectId)
        . '/databases/(default)/documents:runQuery';
    $from = array('collectionId' => $collectionId);
    if ($allDescendants) {
        $from['allDescendants'] = true;
    }
    $query = array(
        'structuredQuery' => array(
            'from' => array($from),
            'where' => array(
                'fieldFilter' => array(
                    'field' => array('fieldPath' => $fieldPath),
                    'op' => 'EQUAL',
                    'value' => array('stringValue' => $value)
                )
            ),
            'limit' => 100
        )
    );
    for ($batch = 0; $batch < 100; $batch++) {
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
            if (isset($row['document']) && is_array($row['document'])) {
                $documents[] = $row['document'];
            }
        }
        if (count($documents) === 0) {
            return true;
        }
        foreach ($documents as $document) {
            if (!isset($document['name'])
                || !dost_account_firestore_delete_document($projectId, $serviceToken, $document['name'])
            ) {
                return false;
            }
        }
    }
    return false;
}

function dost_account_delete_firestore_data($projectId, $serviceToken, $uid)
{
    if (!is_string($uid) || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1) {
        return false;
    }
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
    $queries = array(
        array('circleHandles', 'ownerUid', false),
        array('circleInviteLinks', 'ownerUid', false),
        array('contacts', 'contactUid', true),
        array('incoming', 'senderUid', true)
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
    $documents = array(
        'publicProfiles/' . $uid,
        'circleProfiles/' . $uid,
        'circlePresence/' . $uid,
        'circleProfilePhotos/' . $uid,
        'peopleCallTokens/' . $uid,
        'peopleMessageTokens/' . $uid,
        'peopleBlocks/' . $uid
    );
    foreach ($documents as $documentPath) {
        $url = dost_account_firestore_url($projectId, $documentPath);
        if ($url === false) {
            return false;
        }
        $response = dost_account_http_json(
            'DELETE',
            $url,
            array('Authorization: Bearer ' . $serviceToken)
        );
        if ($response === false || !in_array($response['status'], array(200, 404), true)) {
            return false;
        }
    }
    return true;
}
