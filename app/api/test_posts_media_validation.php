<?php

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require_once __DIR__ . '/posts_support.php';
require_once __DIR__ . '/posts_media_validation.php';

if ($argc !== 3 || !is_file($argv[1]) || !is_dir($argv[2]) || !function_exists('finfo_open')) {
    fwrite(STDERR, "Usage: php test_posts_media_validation.php <ffprobe-path> <fixture-directory>; PHP Fileinfo is required.\n");
    exit(1);
}

$config = array('posts_ffprobe_path' => $argv[1]);
$cases = array(
    array('video15.mp4', 'video', 'video/mp4', null),
    array('video151.mp4', 'video', 'video/mp4', 415),
    array('audio30.wav', 'audio', 'audio/wav', null),
    array('audio301.wav', 'audio', 'audio/wav', 415),
    array('audio30.m4a', 'audio', 'audio/mp4', null),
    array('video15-av.mp4', 'video', 'video/mp4', null),
    array('video15.mp4', 'audio', 'audio/mp4', 415),
    array('audio30.wav', 'image', 'image/png', 415)
);
foreach ($cases as $case) {
    list($filename, $type, $mime, $expectedStatus) = $case;
    $path = $argv[2] . DIRECTORY_SEPARATOR . $filename;
    if (!is_file($path)) {
        fwrite(STDERR, "Missing test fixture: {$filename}\n");
        exit(1);
    }
    $result = dost_posts_validate_media_file($path, array('mediaType' => $type, 'mimeType' => $mime), $config);
    $actualStatus = $result['status'] ?? null;
    if ($actualStatus !== $expectedStatus) {
        fwrite(STDERR, "FAIL: {$filename} as {$mime}: expected " . var_export($expectedStatus, true)
            . ', got ' . var_export($result, true) . "\n");
        exit(1);
    }
}
$missingInspector = dost_posts_validate_media_file(
    $argv[2] . DIRECTORY_SEPARATOR . 'video15.mp4',
    array('mediaType' => 'video', 'mimeType' => 'video/mp4'),
    array('posts_ffprobe_path' => $argv[2] . DIRECTORY_SEPARATOR . 'missing-ffprobe')
);
if (($missingInspector['status'] ?? null) !== 503) {
    fwrite(STDERR, "FAIL: a missing inspector must fail closed.\n");
    exit(1);
}
fwrite(STDOUT, "Posts media validation tests passed.\n");
