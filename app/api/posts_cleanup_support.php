<?php

require_once __DIR__ . '/posts_support.php';

const DOST_POSTS_DRAFT_RETENTION_SECONDS = 30 * 24 * 60 * 60;

function dost_posts_other_asset_references($projectId, $serviceToken, $uid, $postId)
{
    $where = dost_account_field_filter('authorUid', 'EQUAL', $uid);
    $cursor = null;
    $assets = array();
    for ($page = 0; $page < 5000; $page++) {
        $documents = dost_posts_firestore_query($projectId, $serviceToken, $where, 20, $cursor);
        if ($documents === false) {
            return false;
        }
        foreach ($documents as $document) {
            $name = $document['name'] ?? '';
            $id = is_string($name) ? basename($name) : '';
            $fields = dost_posts_document_fields($document);
            if (!dost_posts_valid_id($id) || ($fields['authorUid'] ?? '') !== $uid
                || !isset($fields['media']) || !is_array($fields['media'])
            ) {
                return false;
            }
            if ($id === $postId) {
                continue;
            }
            foreach ($fields['media'] as $entry) {
                if (!is_array($entry) || !dost_posts_valid_id($entry['assetId'] ?? null)) {
                    return false;
                }
                $assets[$entry['assetId']] = true;
            }
        }
        if (count($documents) < 20) {
            return $assets;
        }
        $last = end($documents);
        $createdAt = dost_posts_document_fields($last)['createdAt'] ?? '';
        $id = basename($last['name']);
        if (!dost_posts_valid_timestamp($createdAt) || !dost_posts_valid_id($id)) {
            return false;
        }
        $next = array('createdAt' => $createdAt, 'postId' => $id);
        if ($next === $cursor) {
            return false;
        }
        $cursor = $next;
    }
    return false;
}

function dost_posts_expire_draft($projectId, $serviceToken, $root, $candidate, $cutoff)
{
    $fields = dost_posts_document_fields($candidate);
    $uid = $fields['authorUid'] ?? '';
    $name = $candidate['name'] ?? '';
    $prefix = dost_account_firestore_documents_root($projectId) . '/posts/';
    if (!is_string($uid) || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $uid) !== 1
        || !is_string($name) || strpos($name, $prefix) !== 0
    ) {
        return false;
    }
    $postId = substr($name, strlen($prefix));
    if (!dost_posts_valid_id($postId)) {
        return false;
    }
    $lock = dost_posts_storage_lock($root, $uid);
    if ($lock === false) {
        return false;
    }
    try {
        $document = dost_posts_get_document($projectId, $serviceToken, 'posts/' . $postId);
        if ($document === false) {
            return false;
        }
        if ($document === null) {
            return true;
        }
        $fields = dost_posts_document_fields($document);
        if (($fields['authorUid'] ?? '') !== $uid) {
            return false;
        }
        $status = $fields['status'] ?? '';
        if ($status !== 'uploading' && $status !== 'expired') {
            return true;
        }
        if (!dost_posts_valid_media_manifest($fields['media'] ?? null, $fields['totalMediaBytes'] ?? null)) {
            return false;
        }
        if ($status === 'uploading') {
            $updatedAt = $fields['updatedAt'] ?? '';
            $updatedTimestamp = dost_posts_valid_timestamp($updatedAt) ? strtotime($updatedAt) : false;
            if ($updatedTimestamp === false) {
                return false;
            }
            if ($updatedTimestamp >= $cutoff) {
                return true;
            }
            $response = dost_posts_patch_if_unchanged($projectId, $serviceToken, $postId, $document, array(
                'status' => array('stringValue' => 'expired')
            ));
            if ($response === false || $response['status'] !== 200) {
                return false;
            }
        }
        $references = dost_posts_other_asset_references($projectId, $serviceToken, $uid, $postId);
        if ($references === false) {
            return false;
        }
        foreach ($fields['media'] as $entry) {
            if (isset($references[$entry['assetId']])) {
                continue;
            }
            $path = dost_posts_asset_path($root, $uid, $entry['assetId']);
            if ($path === false || is_link($path) || (is_file($path) && !unlink($path))) {
                return false;
            }
        }
        return dost_account_firestore_delete_document($projectId, $serviceToken, $name);
    } finally {
        dost_posts_storage_unlock($lock);
    }
}

function dost_posts_cleanup_temporary_files($root, $cutoff)
{
    $entries = scandir($root);
    if (!is_array($entries)) {
        return false;
    }
    foreach ($entries as $entry) {
        if (preg_match('/\A[0-9a-f]{64}\z/', $entry) !== 1) {
            continue;
        }
        $directory = $root . DIRECTORY_SEPARATOR . $entry;
        $lock = dost_posts_storage_directory_lock($directory);
        if ($lock === false) {
            return false;
        }
        try {
            if (!dost_posts_cleanup_stale_temporary_files($directory, $cutoff)) {
                return false;
            }
        } finally {
            dost_posts_storage_unlock($lock);
        }
    }
    return true;
}

function dost_posts_run_cleanup($projectId, $serviceToken, $root, $now)
{
    $cutoff = $now - DOST_POSTS_DRAFT_RETENTION_SECONDS;
    $expired = dost_account_field_filter('status', 'EQUAL', 'expired');
    $stale = array('compositeFilter' => array('op' => 'AND', 'filters' => array(
        dost_account_field_filter('status', 'EQUAL', 'uploading'),
        array('fieldFilter' => array(
            'field' => array('fieldPath' => 'updatedAt'),
            'op' => 'LESS_THAN',
            'value' => array('timestampValue' => gmdate('Y-m-d\TH:i:s\Z', $cutoff))
        ))
    )));
    foreach (array($expired, $stale) as $filter) {
        $ok = dost_account_firestore_process_query(
            $projectId, $serviceToken, null, 'posts', false, $filter,
            function ($document) use ($projectId, $serviceToken, $root, $cutoff) {
                return dost_posts_expire_draft($projectId, $serviceToken, $root, $document, $cutoff);
            }
        );
        if (!$ok) {
            return false;
        }
    }
    return dost_posts_cleanup_temporary_files($root, $cutoff);
}
