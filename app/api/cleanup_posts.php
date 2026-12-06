<?php

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require_once __DIR__ . '/posts_cleanup_support.php';

$config = dost_posts_config();
$root = dost_posts_storage_directory($config);
$projectId = dost_posts_setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id', $config);
$token = dost_posts_service_token($config);
if ($root === false || $projectId === '' || !is_string($token)) {
    fwrite(STDERR, "Posts cleanup is not configured.\n");
    exit(1);
}
if (!dost_posts_run_cleanup($projectId, $token, $root, time())) {
    fwrite(STDERR, "Posts cleanup failed; retry and inspect server logs.\n");
    exit(1);
}
fwrite(STDOUT, "Posts draft cleanup completed.\n");
