<?php

require_once __DIR__ . '/age_eligibility_support.php';
require_once __DIR__ . '/account_deletion_support.php';
require_once __DIR__ . '/archive_store.php';
require_once __DIR__ . '/posts_support.php';

header('Content-Type: application/json; charset=utf-8');

function dost_delete_account_respond($status, $payload)
{
    http_response_code($status);
    echo json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

$config = array();
$configPath = __DIR__ . '/config.php';
if (is_file($configPath)) {
    $loadedConfig = require $configPath;
    if (is_array($loadedConfig)) {
        $config = $loadedConfig;
    }
}
$setting = function ($environmentKey, $configKey) use ($config) {
    $value = getenv($environmentKey);
    if (is_string($value) && trim($value) !== '') {
        return trim($value);
    }
    return isset($config[$configKey]) && is_string($config[$configKey])
        ? trim($config[$configKey])
        : '';
};

if (isset($_SERVER['REQUEST_METHOD']) && $_SERVER['REQUEST_METHOD'] === 'GET'
    && isset($_GET['config']) && $_GET['config'] === '1'
) {
    $apiKey = $setting('DOST_FIREBASE_WEB_API_KEY', 'firebase_web_api_key');
    if ($apiKey === '') {
        dost_delete_account_respond(503, array('error' => 'Account deletion is not configured'));
    }
    dost_delete_account_respond(200, array(
        'api_key' => $apiKey,
        'google_web_client_id' => $setting('DOST_GOOGLE_WEB_CLIENT_ID', 'google_web_client_id')
    ));
}

if (!isset($_SERVER['REQUEST_METHOD']) || $_SERVER['REQUEST_METHOD'] !== 'POST') {
    header('Allow: POST');
    dost_delete_account_respond(405, array('error' => 'POST requests only'));
}
$contentLength = isset($_SERVER['CONTENT_LENGTH']) ? (int) $_SERVER['CONTENT_LENGTH'] : 0;
if ($contentLength > 16384) {
    dost_delete_account_respond(413, array('error' => 'Request is too large'));
}
$rawBody = file_get_contents('php://input');
if (!is_string($rawBody) || $rawBody === '' || strlen($rawBody) > 16384) {
    dost_delete_account_respond(400, array('error' => 'A valid JSON request body is required'));
}
$request = json_decode($rawBody, true);
if (!is_array($request) || json_last_error() !== JSON_ERROR_NONE
    || !isset($request['confirmation']) || $request['confirmation'] !== 'DELETE'
) {
    dost_delete_account_respond(400, array('error' => 'Confirm account deletion to continue'));
}
$authorization = isset($_SERVER['HTTP_AUTHORIZATION']) && is_string($_SERVER['HTTP_AUTHORIZATION'])
    ? trim($_SERVER['HTTP_AUTHORIZATION'])
    : (isset($_SERVER['REDIRECT_HTTP_AUTHORIZATION']) && is_string($_SERVER['REDIRECT_HTTP_AUTHORIZATION'])
        ? trim($_SERVER['REDIRECT_HTTP_AUTHORIZATION'])
        : '');
if (preg_match('/\ABearer\s+(\S+)\z/i', $authorization, $matches) !== 1 || strlen($matches[1]) > 8192) {
    dost_delete_account_respond(401, array('error' => 'Sign in again to delete your account'));
}

$apiKey = $setting('DOST_FIREBASE_WEB_API_KEY', 'firebase_web_api_key');
$projectId = $setting('DOST_FIREBASE_PROJECT_ID', 'firebase_project_id');
$serviceAccountPath = $setting('DOST_FIREBASE_SERVICE_ACCOUNT_PATH', 'firebase_service_account_path');
if ($apiKey === '' || $projectId === '' || $serviceAccountPath === ''
    || !is_file($serviceAccountPath) || !is_readable($serviceAccountPath)
) {
    error_log('Dost account deletion service is not configured.');
    dost_delete_account_respond(503, array('error' => 'Account deletion is temporarily unavailable'));
}
$resolvedPath = realpath($serviceAccountPath);
$documentRoot = isset($_SERVER['DOCUMENT_ROOT']) && is_string($_SERVER['DOCUMENT_ROOT'])
    ? realpath($_SERVER['DOCUMENT_ROOT'])
    : false;
if (!is_string($resolvedPath)
    || ($documentRoot !== false
        && ($resolvedPath === $documentRoot
            || strpos($resolvedPath, rtrim($documentRoot, DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR) === 0))
) {
    error_log('Dost account deletion service account must be outside the web root.');
    dost_delete_account_respond(503, array('error' => 'Account deletion is temporarily unavailable'));
}
$credentialContents = file_get_contents($resolvedPath);
$credentials = is_string($credentialContents) ? json_decode($credentialContents, true) : null;
if (!is_array($credentials)
    || !isset($credentials['project_id'], $credentials['client_email'], $credentials['private_key'])
    || $credentials['project_id'] !== $projectId
    || !is_string($credentials['client_email']) || !is_string($credentials['private_key'])
) {
    error_log('Dost account deletion service account is invalid or belongs to the wrong project.');
    dost_delete_account_respond(503, array('error' => 'Account deletion is temporarily unavailable'));
}

$identity = dost_age_http_json(
    'https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=' . rawurlencode($apiKey),
    array(),
    array('idToken' => $matches[1])
);
if ($identity === false) {
    error_log('Dost account deletion Firebase identity lookup failed.');
    dost_delete_account_respond(503, array('error' => 'Account deletion is temporarily unavailable'));
}
if ($identity['status'] !== 200
    || !isset($identity['body']['users'][0]['localId'])
    || !is_string($identity['body']['users'][0]['localId'])
    || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $identity['body']['users'][0]['localId']) !== 1
) {
    dost_delete_account_respond(401, array('error' => 'Sign in again to delete your account'));
}
$uid = $identity['body']['users'][0]['localId'];
$serviceToken = dost_age_service_account_token(
    $credentials,
    'https://www.googleapis.com/auth/identitytoolkit https://www.googleapis.com/auth/datastore'
);
if (!is_string($serviceToken)) {
    error_log('Dost account deletion service-account token exchange failed.');
    dost_delete_account_respond(503, array('error' => 'Account deletion is temporarily unavailable'));
}
$accountLookup = dost_age_http_json(
    'https://identitytoolkit.googleapis.com/v1/projects/' . rawurlencode($projectId) . '/accounts:lookup',
    array('Authorization: Bearer ' . $serviceToken),
    array('localId' => array($uid))
);
if ($accountLookup === false || $accountLookup['status'] !== 200
    || !isset($accountLookup['body']['users'][0]['localId'])
    || !is_string($accountLookup['body']['users'][0]['localId'])
    || !hash_equals($uid, $accountLookup['body']['users'][0]['localId'])
) {
    error_log('Dost account deletion could not confirm the user in the configured Firebase project.');
    dost_delete_account_respond(503, array('error' => 'Account deletion is temporarily unavailable'));
}

// Firestore first: every step is idempotent, so a failure here can simply be retried and the
// conversation archive is untouched until the shared data is gone.
if (!dost_posts_delete_account_data(
    $projectId,
    $serviceToken,
    $uid,
    dost_posts_storage_directory($config)
)) {
    error_log('Dost account Posts deletion failed.');
    dost_delete_account_respond(503, array('error' => 'Could not remove Posts data and media; retry deletion'));
}
if (!dost_account_delete_firestore_data($projectId, $serviceToken, $uid)) {
    error_log('Dost account Firestore deletion failed.');
    dost_delete_account_respond(503, array('error' => 'Could not remove all account data; retry deletion'));
}
$deletedArchiveSessions = dost_delete_account_archive($uid);
if ($deletedArchiveSessions === false) {
    error_log('Dost account archive deletion failed.');
    dost_delete_account_respond(503, array('error' => 'Could not remove the account conversation archive; retry deletion'));
}
$authDeletion = dost_account_http_json(
    'POST',
    'https://identitytoolkit.googleapis.com/v1/projects/' . rawurlencode($projectId) . '/accounts:delete',
    array('Authorization: Bearer ' . $serviceToken),
    array('localId' => $uid)
);
if ($authDeletion === false || $authDeletion['status'] !== 200) {
    error_log('Dost account Firebase Authentication deletion failed.');
    dost_delete_account_respond(503, array('error' => 'Could not delete the Firebase account; retry deletion'));
}

dost_delete_account_respond(200, array(
    'deleted' => true,
    'deleted_archive_sessions' => $deletedArchiveSessions
));
