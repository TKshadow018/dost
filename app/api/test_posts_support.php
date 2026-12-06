<?php
declare(strict_types=1);

if (PHP_SAPI !== 'cli') {
    http_response_code(404);
    exit;
}

require_once __DIR__ . '/posts_support.php';
define('DOST_POSTS_FEED_LIBRARY_ONLY', true);
require_once __DIR__ . '/posts_feed.php';

function dost_posts_test_assert(bool $condition, string $message): void
{
    if (!$condition) {
        fwrite(STDERR, "FAIL: {$message}\n");
        exit(1);
    }
}

function dost_posts_test_asset($index, $type, $mimeType, $sizeBytes): array
{
    return array(
        'assetId' => sprintf('00000000-0000-4000-8000-%012x', $index),
        'mediaType' => $type,
        'mimeType' => $mimeType,
        'sizeBytes' => $sizeBytes
    );
}

dost_posts_test_assert(
    dost_posts_valid_id('00000000-0000-4000-8000-000000000001'),
    'Generated UUID asset ids should be accepted.'
);
dost_posts_test_assert(
    !dost_posts_valid_id('../outside'),
    'Path fragments must not be accepted as asset ids.'
);
dost_posts_test_assert(
    DOST_POSTS_USER_MEDIA_QUOTA_BYTES === 1073741824,
    'The active media quota must be 1 GiB per account.'
);
$teenAccess = dost_posts_age_access(array('dostAgeCohort' => 'teen'), 100);
$adultAccess = dost_posts_age_access(array(
    'dostAgeCohort' => 'adult',
    'dostAgeEligible' => true,
    'dostAgeEligibleUntil' => 101
), 100);
$expiredAdultAccess = dost_posts_age_access(array(
    'dostAgeCohort' => 'adult',
    'dostAgeEligible' => true,
    'dostAgeEligibleUntil' => 100
), 100);
$unverifiedAccess = dost_posts_age_access(array(), 100);
dost_posts_test_assert(
    $teenAccess['can_use_posts'] && !$teenAccess['can_use_public']
    && $adultAccess['can_use_posts'] && $adultAccess['can_use_public']
    && $expiredAdultAccess['can_use_posts'] && !$expiredAdultAccess['can_use_public']
    && !$unverifiedAccess['can_use_posts'] && !$unverifiedAccess['can_use_public'],
    'Only age-cohort verified users may use Posts, and Public requires an active adult claim.'
);
dost_posts_test_assert(
    dost_posts_audience_allowed($teenAccess, 'circle')
    && !dost_posts_audience_allowed($teenAccess, 'public')
    && !dost_posts_audience_allowed($unverifiedAccess, 'circle'),
    'Audience checks must allow teen Circle posts only and deny unverified accounts.'
);
dost_posts_test_assert(
    dost_posts_valid_timestamp('2026-12-06T10:15:30.123456789Z')
    && !dost_posts_valid_timestamp('2026-12-06 10:15:30'),
    'Feed cursors must use validated RFC 3339 UTC timestamps.'
);

$mixedMedia = array();
for ($index = 1; $index <= 10; $index++) {
    $mixedMedia[] = dost_posts_test_asset($index, 'image', 'image/jpeg', 10485760);
}
$mixedMedia[] = dost_posts_test_asset(11, 'audio', 'audio/mpeg', 1048576);
$mixedMedia[] = dost_posts_test_asset(12, 'video', 'video/mp4', 208666624);
dost_posts_test_assert(
    dost_posts_valid_media_manifest($mixedMedia, 314572800),
    'A mixed post within all per-file and 300 MiB total limits should pass.'
);
dost_posts_test_assert(
    !dost_posts_valid_media_manifest($mixedMedia, 314572799),
    'The manifest total must exactly match the attachment sizes.'
);

$tooManyImages = $mixedMedia;
$tooManyImages[] = dost_posts_test_asset(13, 'image', 'image/png', 1);
dost_posts_test_assert(
    !dost_posts_valid_media_manifest($tooManyImages, 314572801),
    'Posts must not exceed ten images or the aggregate size cap.'
);

$oversizedImage = array(dost_posts_test_asset(20, 'image', 'image/jpeg', DOST_POST_IMAGE_MAX_BYTES + 1));
dost_posts_test_assert(
    !dost_posts_valid_media_manifest($oversizedImage, DOST_POST_IMAGE_MAX_BYTES + 1),
    'An image above 20 MiB must be rejected.'
);

$oversizedVideo = array(dost_posts_test_asset(21, 'video', 'video/mp4', DOST_POST_VIDEO_MAX_BYTES + 1));
dost_posts_test_assert(
    !dost_posts_valid_media_manifest($oversizedVideo, DOST_POST_VIDEO_MAX_BYTES + 1),
    'A video above 200 MiB must be rejected.'
);

$duplicateAssets = array(
    dost_posts_test_asset(22, 'image', 'image/jpeg', 1),
    dost_posts_test_asset(22, 'image', 'image/jpeg', 1)
);
dost_posts_test_assert(
    !dost_posts_valid_media_manifest($duplicateAssets, 2),
    'A post manifest must not reuse a media id.'
);

$activeSvg = array(dost_posts_test_asset(23, 'image', 'image/svg+xml', 1));
dost_posts_test_assert(
    !dost_posts_valid_media_manifest($activeSvg, 1),
    'SVG files must not be accepted as images.'
);

$decoded = dost_posts_decode_fields(array(
    'text' => array('stringValue' => 'emoji 🌱'),
    'sizeBytes' => array('integerValue' => '42'),
    'media' => array('arrayValue' => array('values' => array(
        array('mapValue' => array('fields' => array(
            'assetId' => array('stringValue' => '00000000-0000-4000-8000-000000000001')
        )))
    )))
));
dost_posts_test_assert(
    $decoded['text'] === 'emoji 🌱'
    && $decoded['sizeBytes'] === 42
    && $decoded['media'][0]['assetId'] === '00000000-0000-4000-8000-000000000001',
    'Firestore media fields must decode nested maps, arrays, and integer values.'
);
dost_posts_test_assert(
    dost_posts_decode_value(array('arrayValue' => array())) === array(),
    'Empty Firestore arrays must remain arrays.'
);

function dost_posts_test_document($index, $timestamp): array
{
    return array(
        'name' => 'projects/test/databases/(default)/documents/posts/'
            . sprintf('00000000-0000-4000-8000-%012x', $index),
        'fields' => array('createdAt' => array('timestampValue' => $timestamp))
    );
}

$public = array();
for ($index = 0; $index < 20; $index++) {
    $public[] = dost_posts_test_document($index + 1, sprintf('2026-01-01T00:01:%02dZ', 59 - $index));
}
$circle = array(dost_posts_test_document(100, '2026-01-01T00:00:00Z'));
$merged = dost_posts_feed_merge_pages(array(
    'public' => array('documents' => $public, 'has_more' => true, 'cursor' => null),
    'circle' => array('documents' => $circle, 'has_more' => false, 'cursor' => null)
));
dost_posts_test_assert(
    count($merged['documents']) === 20
    && $merged['states']['public']['next']['post_id'] === dost_posts_feed_id($public[19])
    && $merged['states']['circle']['next'] === null
    && $merged['states']['circle']['done'] === false,
    'Mixed feed must not advance the Circle cursor past an unconsumed older post.'
);
$mergedNext = dost_posts_feed_merge_pages(array(
    'public' => array(
        'documents' => array(dost_posts_test_document(21, '2026-01-01T00:01:39Z')),
        'has_more' => false,
        'cursor' => array('createdAt' => '2026-01-01T00:01:40Z', 'postId' => dost_posts_feed_id($public[19]))
    ),
    'circle' => array('documents' => $circle, 'has_more' => false, 'cursor' => null)
));
dost_posts_test_assert(
    dost_posts_feed_id($mergedNext['documents'][0]) === dost_posts_feed_id(dost_posts_test_document(21, ''))
    && $mergedNext['states']['public']['done'] && $mergedNext['states']['circle']['done'],
    'Later pages must return newer remaining posts before older posts and finish both sources.'
);
$fractional = dost_posts_feed_merge_pages(array(
    'public' => array('documents' => array(
        dost_posts_test_document(1, '2026-01-01T00:00:00.123000001Z'),
        dost_posts_test_document(2, '2026-01-01T00:00:00Z')
    ), 'has_more' => false, 'cursor' => null),
    'circle' => array('documents' => array(
        dost_posts_test_document(3, '2026-01-01T00:00:00.123Z')
    ), 'has_more' => false, 'cursor' => null)
));
dost_posts_test_assert(
    array_map('dost_posts_feed_id', $fractional['documents']) === array(
        dost_posts_feed_id(dost_posts_test_document(1, '')),
        dost_posts_feed_id(dost_posts_test_document(3, '')),
        dost_posts_feed_id(dost_posts_test_document(2, ''))
    ),
    'Feed merge must compare timestamp fractions with nanosecond precision.'
);
$previousCircleCursor = array(
    'createdAt' => '2025-12-31T23:59:59Z',
    'postId' => dost_posts_feed_id(dost_posts_test_document(99, ''))
);
$unconsumed = dost_posts_feed_merge_pages(array(
    'public' => array('documents' => $public, 'has_more' => true, 'cursor' => null),
    'circle' => array(
        'documents' => array(dost_posts_test_document(100, '2025-12-31T23:59:58Z')),
        'has_more' => false,
        'cursor' => $previousCircleCursor
    )
));
dost_posts_test_assert(
    $unconsumed['states']['circle']['next'] === array(
        'created_at' => $previousCircleCursor['createdAt'],
        'post_id' => $previousCircleCursor['postId']
    ) && !$unconsumed['states']['circle']['done'],
    'An unconsumed source must retain its previous cursor.'
);

fwrite(STDOUT, "Posts support tests passed.\n");
