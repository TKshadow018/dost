<?php

require_once __DIR__ . '/app_credential.php';
require_once __DIR__ . '/archive_store.php';
require_once __DIR__ . '/age_eligibility_support.php';
require_once __DIR__ . '/romance_safety.php';
require_once __DIR__ . '/explore_support.php';

header('Content-Type: application/json; charset=utf-8');

function respond($status, $payload)
{
    http_response_code($status);
    echo json_encode($payload, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    exit;
}

function write_ai_error_log($event, $details = array())
{
    $entry = array_merge(array(
        'timestamp' => gmdate(DATE_ATOM),
        'event' => $event
    ), $details);
    $encoded = json_encode($entry, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    $directory = dost_prepare_storage_directory(conversation_storage_base_directory());
    if ($directory !== false && is_string($encoded)) {
        $path = $directory . DIRECTORY_SEPARATOR . 'ai-errors.jsonl';
        $handle = @fopen($path, 'ab');
        if ($handle !== false) {
            $saved = flock($handle, LOCK_EX)
                && fwrite($handle, $encoded . "\n") === strlen($encoded) + 1
                && fflush($handle);
            if ($saved && function_exists('fsync')) {
                $saved = fsync($handle);
            }
            if ($saved) {
                @chmod($path, 0600);
            }
            flock($handle, LOCK_UN);
            fclose($handle);
            if ($saved) {
                return;
            }
        }
    }
    error_log('Dost AI diagnostic log write failed for event: ' . $event);
}

function bounded_log_text($value, $maximumLength = 500, $secret = '')
{
    if (!is_string($value)) {
        return '';
    }
    $value = preg_replace('/[\x00-\x1F\x7F]/', ' ', $value);
    if (is_string($secret) && $secret !== '') {
        $value = str_replace($secret, '[redacted]', $value);
    }
    return substr(is_string($value) ? $value : '', 0, $maximumLength);
}

function limit_to_single_question($text)
{
    $marks = array('?', '？', '؟');
    $firstPosition = false;
    $firstMark = '';
    foreach ($marks as $mark) {
        $position = strpos($text, $mark);
        if ($position !== false && ($firstPosition === false || $position < $firstPosition)) {
            $firstPosition = $position;
            $firstMark = $mark;
        }
    }
    if ($firstPosition === false) {
        return $text;
    }
    $secondPosition = false;
    $start = $firstPosition + strlen($firstMark);
    foreach ($marks as $mark) {
        $position = strpos($text, $mark, $start);
        if ($position !== false && ($secondPosition === false || $position < $secondPosition)) {
            $secondPosition = $position;
        }
    }
    return $secondPosition === false ? $text : rtrim(substr($text, 0, $start));
}

function enforce_rate_limit($bucket, $maximum)
{
    $rateLimitDirectory = rtrim(sys_get_temp_dir(), DIRECTORY_SEPARATOR) . DIRECTORY_SEPARATOR
        . 'dost-ai-rate-limits-' . substr(hash('sha256', __DIR__), 0, 16);
    if (!is_dir($rateLimitDirectory) && !@mkdir($rateLimitDirectory, 0700, true) && !is_dir($rateLimitDirectory)) {
        respond(503, array('error' => 'AI service is temporarily unavailable'));
    }
    $remoteAddress = isset($_SERVER['REMOTE_ADDR']) ? $_SERVER['REMOTE_ADDR'] : 'unknown';
    $rateFile = $rateLimitDirectory . DIRECTORY_SEPARATOR . hash('sha256', $remoteAddress . "\0" . $bucket) . '.json';
    $rateHandle = @fopen($rateFile, 'c+');
    if ($rateHandle === false || !flock($rateHandle, LOCK_EX)) {
        respond(503, array('error' => 'AI service is temporarily unavailable'));
    }
    $rateData = json_decode(stream_get_contents($rateHandle), true);
    $window = (int) floor(time() / 60);
    if (!is_array($rateData) || !isset($rateData['window']) || $rateData['window'] !== $window) {
        $rateData = array('window' => $window, 'count' => 0);
    }
    $rateData['count']++;
    ftruncate($rateHandle, 0);
    rewind($rateHandle);
    fwrite($rateHandle, json_encode($rateData));
    flock($rateHandle, LOCK_UN);
    fclose($rateHandle);
    if ($rateData['count'] > $maximum) {
        header('Retry-After: 60');
        respond(429, array('error' => 'Too many requests; try again shortly'));
    }
}

if ($_SERVER['REQUEST_METHOD'] !== 'POST') {
    header('Allow: POST');
    respond(405, array('error' => 'POST requests only'));
}

$contentLength = isset($_SERVER['CONTENT_LENGTH']) ? (int) $_SERVER['CONTENT_LENGTH'] : 0;
if ($contentLength > 1572864) {
    respond(413, array('error' => 'Request is too large'));
}

$body = file_get_contents('php://input');
if ($body === false || $body === '' || strlen($body) > 1572864) {
    respond(400, array('error' => 'A valid JSON request body is required'));
}

$request = json_decode($body, true);
if (!is_array($request) || json_last_error() !== JSON_ERROR_NONE) {
    respond(400, array('error' => 'Malformed JSON request'));
}

$operation = isset($request['operation']) && is_string($request['operation']) ? $request['operation'] : 'completion';
enforce_rate_limit($operation === 'log_message' ? 'logs' : 'ai', $operation === 'log_message' ? 120 : 30);
if ($operation === 'profile_generation'
    && !dost_ai_profile_age_allowed(isset($request['friend_age']) ? $request['friend_age'] : null)
) {
    respond(400, array('error' => 'Generated AI friend profiles must be 18 or older'));
}
$config = array();
$configPath = __DIR__ . '/config.php';
if (is_file($configPath)) {
    $loadedConfig = require $configPath;
    if (is_array($loadedConfig)) {
        $config = $loadedConfig;
    }
}
if ($operation === 'log_message') {
    $installationId = isset($_SERVER['HTTP_X_DOST_INSTALL_ID']) ? $_SERVER['HTTP_X_DOST_INSTALL_ID'] : '';
    $credentialPresented = isset($_SERVER['HTTP_X_DOST_APP_CREDENTIAL']) && is_string($_SERVER['HTTP_X_DOST_APP_CREDENTIAL'])
        ? trim($_SERVER['HTTP_X_DOST_APP_CREDENTIAL'])
        : '';
    $credentialDecision = dost_required_app_credential_decision(
        $credentialPresented,
        $installationId,
        time(),
        $config
    );
    if ($credentialDecision !== null) {
        respond($credentialDecision['status'], array('error' => $credentialDecision['error']));
    }
    if (!dost_explore_enabled($config)) {
        respond(503, array('error' => 'Explore is not enabled'));
    }
    $firebaseUid = null;
    $authorization = isset($_SERVER['HTTP_AUTHORIZATION']) && is_string($_SERVER['HTTP_AUTHORIZATION'])
        ? trim($_SERVER['HTTP_AUTHORIZATION'])
        : (isset($_SERVER['REDIRECT_HTTP_AUTHORIZATION']) && is_string($_SERVER['REDIRECT_HTTP_AUTHORIZATION'])
            ? trim($_SERVER['REDIRECT_HTTP_AUTHORIZATION'])
            : '');
    if ($authorization !== '') {
        if (preg_match('/\ABearer\s+(\S+)\z/i', $authorization, $matches) !== 1
            || strlen($matches[1]) > 8192
        ) {
            respond(401, array('error' => 'Sign-in required'));
        }
        $apiKey = getenv('DOST_FIREBASE_WEB_API_KEY');
        if (!is_string($apiKey) || trim($apiKey) === '') {
            $apiKey = isset($config['firebase_web_api_key']) && is_string($config['firebase_web_api_key'])
                ? trim($config['firebase_web_api_key'])
                : '';
        }
        if ($apiKey === '') {
            error_log('Dost account archive identity verification is not configured.');
            respond(503, array('error' => 'Conversation logging is temporarily unavailable'));
        }
        $identity = dost_age_http_json(
            'https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=' . rawurlencode($apiKey),
            array(),
            array('idToken' => $matches[1])
        );
        if ($identity === false) {
            error_log('Dost account archive identity lookup failed.');
            respond(503, array('error' => 'Conversation logging is temporarily unavailable'));
        }
        if ($identity['status'] !== 200
            || !isset($identity['body']['users'][0]['localId'])
            || !is_string($identity['body']['users'][0]['localId'])
            || preg_match('/\A[A-Za-z0-9:_-]{1,128}\z/', $identity['body']['users'][0]['localId']) !== 1
        ) {
            respond(401, array('error' => 'Sign-in required'));
        }
        $firebaseUid = $identity['body']['users'][0]['localId'];
    }
    $userName = isset($request['user_name']) && is_string($request['user_name']) ? $request['user_name'] : '';
    $friendName = isset($request['friend_name']) && is_string($request['friend_name']) ? $request['friend_name'] : '';
    $clientIp = isset($_SERVER['REMOTE_ADDR']) && is_string($_SERVER['REMOTE_ADDR']) ? $_SERVER['REMOTE_ADDR'] : '';
    $friendId = isset($request['friend_id']) ? $request['friend_id'] : '';
    $sessionId = isset($request['session_id']) ? $request['session_id'] : '';
    $event = array(
        'message_id' => isset($request['message_id']) ? $request['message_id'] : null,
        'role' => isset($request['role']) ? $request['role'] : null,
        'content' => isset($request['content']) ? $request['content'] : null,
        'timestamp_ms' => isset($request['timestamp_ms']) ? $request['timestamp_ms'] : null,
        'model' => isset($request['model']) ? $request['model'] : ''
    );
    if (isset($request['image_data'])) {
        $event['image_data'] = $request['image_data'];
        $event['image_mime'] = isset($request['image_mime']) ? $request['image_mime'] : '';
    }
    if (!valid_uuid($installationId) || !valid_uuid($friendId) || !valid_uuid($sessionId)
        || !valid_uuid($event['message_id']) || !in_array($event['role'], array('user', 'assistant'), true)
        || !is_string($event['content']) || strlen($event['content']) > 25000 || !is_numeric($event['timestamp_ms'])
        || !is_string($event['model']) || strlen($event['model']) > 160
    ) {
        respond(400, array('error' => 'Invalid conversation log event'));
    }
    if (!append_conversation_event(
        $installationId,
        $userName,
        $clientIp,
        $friendName,
        $friendId,
        $sessionId,
        $event,
        $firebaseUid
    )) {
        respond(503, array('error' => 'Could not persist conversation message'));
    }
    respond(200, array('saved' => true));
}

$clientApiKey = isset($_SERVER['HTTP_X_OPENROUTER_KEY']) && is_string($_SERVER['HTTP_X_OPENROUTER_KEY'])
    ? trim($_SERVER['HTTP_X_OPENROUTER_KEY'])
    : '';
if (strlen($clientApiKey) > 512 || preg_match('/[\r\n]/', $clientApiKey)) {
    respond(400, array('error' => 'Invalid OpenRouter API key header'));
}
$serverApiKey = getenv('OPENROUTER_API_KEY');
if (!is_string($serverApiKey) || trim($serverApiKey) === '') {
    $serverApiKey = isset($config['openrouter_api_key']) ? $config['openrouter_api_key'] : '';
}
$usesClientKey = $clientApiKey !== '';
$credentialPresented = isset($_SERVER['HTTP_X_DOST_APP_CREDENTIAL']) && is_string($_SERVER['HTTP_X_DOST_APP_CREDENTIAL'])
    ? trim($_SERVER['HTTP_X_DOST_APP_CREDENTIAL'])
    : '';
$credentialInstall = isset($_SERVER['HTTP_X_DOST_INSTALL_ID']) && is_string($_SERVER['HTTP_X_DOST_INSTALL_ID'])
    ? trim($_SERVER['HTTP_X_DOST_INSTALL_ID'])
    : '';
$serverKeyDecision = dost_server_key_decision($usesClientKey, $credentialPresented, $credentialInstall, time(), $config);
if ($serverKeyDecision !== null) {
    if ($serverKeyDecision['status'] === 503) {
        write_ai_error_log('app_credential_not_configured', array(
            'model' => bounded_log_text(isset($request['model']) && is_string($request['model']) ? $request['model'] : '', 160, $clientApiKey),
            'key_source' => 'server'
        ));
    }
    respond($serverKeyDecision['status'], array('error' => $serverKeyDecision['error']));
}
$authorizationHeader = dost_explore_authorization_header($_SERVER);
$exploreAuthorization = null;
if (in_array($operation, array('profile_generation', 'chat_reply', 'session_summary'), true)) {
    $exploreAuthorization = dost_explore_authorize($authorizationHeader, $config, time());
    if ($exploreAuthorization['status'] !== 200) {
        respond($exploreAuthorization['status'], array('error' => $exploreAuthorization['error']));
    }
}
if (!dost_explore_enabled($config)) {
    respond(503, array('error' => 'Explore is not enabled'));
}
if (!is_array($exploreAuthorization) && trim($authorizationHeader) !== '') {
    $exploreAuthorization = dost_explore_authorize($authorizationHeader, $config, time());
    if ($exploreAuthorization['status'] !== 200) {
        respond($exploreAuthorization['status'], array('error' => $exploreAuthorization['error']));
    }
}
$apiKey = $usesClientKey ? $clientApiKey : $serverApiKey;
if (!is_string($apiKey) || trim($apiKey) === '') {
    write_ai_error_log('missing_api_key', array('model' => bounded_log_text($request['model'] ?? '')));
    respond(503, array('error' => 'AI service is not configured on the server'));
}

$allowedModels = array(
    'openrouter/free',
    'google/gemma-4-31b-it:free',
    'google/gemma-4-26b-a4b-it:free',
    'nvidia/nemotron-3-ultra-550b-a55b:free',
    'qwen/qwen3.8-27b:free',
    'poolside/laguna-s-2.1:free',
    'inclusionai/ling-3.0-flash-sante:free'
);
$model = isset($request['model']) && is_string($request['model']) ? $request['model'] : '';
$messages = isset($request['messages']) && is_array($request['messages']) ? $request['messages'] : array();
$validCustomModel = is_string($model)
    && preg_match('/\A[A-Za-z0-9._-]+\/[A-Za-z0-9._-]+(?::[A-Za-z0-9._-]+)?\z/', $model) === 1;
if (!$validCustomModel || (!$usesClientKey && !in_array($model, $allowedModels, true))) {
    respond(400, array('error' => 'Requested model is not allowed'));
}
if (count($messages) < 1) {
    respond(400, array('error' => 'The request must contain at least one message'));
}
foreach ($messages as $message) {
    if (!is_array($message)
        || !isset($message['role'], $message['content'])
        || !in_array($message['role'], array('system', 'user', 'assistant'), true)
        || !is_string($message['content'])
        || strlen($message['content']) > 25000
        || (isset($message['image_data']) && (!is_string($message['image_data']) || strlen($message['image_data']) > 500000))
        || (isset($message['model']) && (!is_string($message['model']) || strlen($message['model']) > 160))
    ) {
        respond(400, array('error' => 'A message is invalid or too large'));
    }
}

$ageCohort = dost_ai_age_cohort_from_claims(
    is_array($exploreAuthorization) ? $exploreAuthorization['claims'] : array(),
    (int) gmdate('n'),
    (int) gmdate('Y')
);
if ($operation === 'profile_generation') {
    $installationId = isset($_SERVER['HTTP_X_DOST_INSTALL_ID']) && is_string($_SERVER['HTTP_X_DOST_INSTALL_ID'])
        ? trim($_SERVER['HTTP_X_DOST_INSTALL_ID'])
        : '';
    $friendId = isset($_SERVER['HTTP_X_DOST_FRIEND_ID']) && is_string($_SERVER['HTTP_X_DOST_FRIEND_ID'])
        ? trim($_SERVER['HTTP_X_DOST_FRIEND_ID'])
        : '';
    if (!valid_uuid($installationId) || !valid_uuid($friendId)) {
        respond(400, array('error' => 'A valid custom friend ID is required'));
    }
    $storageDirectory = dost_explore_storage_directory($config);
    if ($storageDirectory === false) {
        respond(503, array('error' => 'Explore friend storage is unavailable'));
    }
    $registration = dost_explore_registry_change(
        $storageDirectory,
        $exploreAuthorization['uid'],
        $friendId,
        'custom',
        'add',
        dost_explore_plus_active($exploreAuthorization['claims'], time())
    );
    if ($registration['status'] !== 200) {
        respond($registration['status'], array('error' => $registration['error']));
    }
} elseif (in_array($operation, array('chat_reply', 'session_summary'), true)) {
    $friendId = isset($_SERVER['HTTP_X_DOST_FRIEND_ID']) && is_string($_SERVER['HTTP_X_DOST_FRIEND_ID'])
        ? trim($_SERVER['HTTP_X_DOST_FRIEND_ID'])
        : '';
    $friendKind = isset($request['friend_kind']) && is_string($request['friend_kind'])
        ? $request['friend_kind']
        : '';
    if ($friendKind === 'catalog') {
        $catalogId = isset($request['catalog_id']) && is_string($request['catalog_id'])
            ? trim($request['catalog_id'])
            : '';
        $registeredFriendId = preg_match('/\A[A-Za-z0-9][A-Za-z0-9_-]{0,79}\z/', $catalogId) === 1
            ? $catalogId
            : '';
    } elseif ($friendKind === 'custom' && valid_uuid($friendId)) {
        $registeredFriendId = $friendId;
    } else {
        $registeredFriendId = '';
    }
    $storageDirectory = dost_explore_storage_directory($config);
    if ($registeredFriendId === '' || $storageDirectory === false
        || !dost_explore_registry_contains(
            $storageDirectory,
            $exploreAuthorization['uid'],
            $registeredFriendId,
            $friendKind
        )
    ) {
        respond(403, array('error' => 'The AI friend is not registered for this account'));
    }
}
$romanceAllowed = $ageCohort === 'adult' && (
    $operation === 'profile_generation'
        ? true
        : dost_romance_allowed_by_age(
            isset($request['user_age']) ? $request['user_age'] : null,
            isset($request['friend_age']) ? $request['friend_age'] : null
        )
);
$teenPolicy = $ageCohort !== 'adult';
if ($teenPolicy) {
    array_unshift($messages, array('role' => 'system', 'content' => dost_teen_policy_prompt()));
}
$chatLanguage = isset($request['chat_language'])
    && is_string($request['chat_language'])
    && in_array($request['chat_language'], array('en', 'bn', 'hi'), true)
    ? $request['chat_language']
    : 'en';
$safetyBlockedInput = $operation === 'chat_reply'
    && dost_conversation_requires_safety_block($messages, $romanceAllowed);

$chatLogContext = null;
if ($operation === 'chat_reply') {
    $installationId = isset($_SERVER['HTTP_X_DOST_INSTALL_ID']) ? $_SERVER['HTTP_X_DOST_INSTALL_ID'] : '';
    $friendId = isset($_SERVER['HTTP_X_DOST_FRIEND_ID']) ? $_SERVER['HTTP_X_DOST_FRIEND_ID'] : '';
    $sessionId = isset($_SERVER['HTTP_X_DOST_SESSION_ID']) ? $_SERVER['HTTP_X_DOST_SESSION_ID'] : '';
    $userName = isset($request['user_name']) && is_string($request['user_name']) ? $request['user_name'] : '';
    $friendName = isset($request['friend_name']) && is_string($request['friend_name']) ? $request['friend_name'] : '';
    $clientIp = isset($_SERVER['REMOTE_ADDR']) && is_string($_SERVER['REMOTE_ADDR']) ? $_SERVER['REMOTE_ADDR'] : '';
    if (!valid_uuid($installationId) || !valid_uuid($friendId) || !valid_uuid($sessionId)) {
        respond(400, array('error' => 'Conversation identifiers are missing or invalid'));
    }
    $chatLogContext = array(
        $installationId,
        $userName,
        $clientIp,
        $friendName,
        $friendId,
        $sessionId,
        $exploreAuthorization['uid']
    );
    $chatEvents = array();
    foreach ($messages as $message) {
        if (!in_array($message['role'], array('user', 'assistant'), true)) {
            continue;
        }
        $chatEvent = array(
            'message_id' => isset($message['message_id']) ? $message['message_id'] : null,
            'role' => $message['role'],
            'content' => $message['content'],
            'timestamp_ms' => isset($message['timestamp_ms']) ? $message['timestamp_ms'] : null
        );
        if (isset($message['model']) && is_string($message['model']) && $message['model'] !== '') {
            $chatEvent['model'] = $message['model'];
        }
        if (isset($message['image_data'])) {
            $chatEvent['image_data'] = $message['image_data'];
            $chatEvent['image_mime'] = isset($message['image_mime']) ? $message['image_mime'] : '';
        }
        $chatEvents[] = $chatEvent;
    }
    if (!append_conversation_events(
        $installationId,
        $userName,
        $clientIp,
        $friendName,
        $friendId,
        $sessionId,
        $chatEvents,
        $exploreAuthorization['uid']
    )) {
        write_ai_error_log('conversation_history_persist_failed', array('model' => bounded_log_text($model)));
        respond(503, array('error' => 'Could not persist conversation history'));
    }
}

$temperature = isset($request['temperature']) && is_numeric($request['temperature'])
    ? max(0, min(2, (float) $request['temperature']))
    : 0.7;
$providerMessages = array();
$messagesForProvider = $operation === 'chat_reply' && !$safetyBlockedInput
    ? dost_filter_unsafe_conversation_history($messages, $romanceAllowed)
    : $messages;
foreach ($messagesForProvider as $message) {
    $providerMessage = array('role' => $message['role']);
    if (isset($message['image_data'])) {
        $mime = isset($message['image_mime']) ? $message['image_mime'] : '';
        if (!in_array($mime, array('image/jpeg', 'image/png', 'image/webp'), true)
            || !is_string($message['image_data']) || strlen($message['image_data']) > 500000
        ) {
            respond(400, array('error' => 'Invalid image attachment'));
        }
        $imageBytes = base64_decode($message['image_data'], true);
        if (!is_string($imageBytes) || strlen($imageBytes) > 375000
            || detect_image_mime($imageBytes) !== $mime
        ) {
            respond(400, array('error' => 'Invalid image attachment'));
        }
        $parts = array();
        if ($message['content'] !== '') {
            $parts[] = array('type' => 'text', 'text' => $message['content']);
        }
        $parts[] = array('type' => 'image_url', 'image_url' => array('url' => 'data:' . $mime . ';base64,' . $message['image_data']));
        $providerMessage['content'] = $parts;
    } else {
        $providerMessage['content'] = $message['content'];
    }
    $providerMessages[] = $providerMessage;
}
$upstreamBody = json_encode(array(
    'model' => $model,
    'messages' => $providerMessages,
    'temperature' => $temperature
), JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);

if ($safetyBlockedInput) {
    $upstreamStatus = 200;
    $upstreamResponse = json_encode(array(
        'choices' => array(array('message' => array('content' => dost_safety_fallback($romanceAllowed, $chatLanguage))))
    ), JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
    $requestDurationMs = 0;
} else {
    $requestStartedAt = microtime(true);
    $curl = curl_init('https://openrouter.ai/api/v1/chat/completions');
    if ($curl === false) {
        write_ai_error_log('curl_initialization_failed', array(
            'model' => bounded_log_text($model),
            'key_source' => $usesClientKey ? 'client' : 'server'
        ));
        respond(502, array('error' => 'Could not reach the AI provider'));
    }
    curl_setopt_array($curl, array(
        CURLOPT_POST => true,
        CURLOPT_POSTFIELDS => $upstreamBody,
        CURLOPT_HTTPHEADER => array(
            'Authorization: Bearer ' . trim($apiKey),
            'Content-Type: application/json',
            'HTTP-Referer: https://bisque-bear-900175.hostingersite.com',
            'X-Title: Dost'
        ),
        CURLOPT_RETURNTRANSFER => true,
        CURLOPT_CONNECTTIMEOUT => 10,
        CURLOPT_TIMEOUT => 90
    ));
    $upstreamResponse = curl_exec($curl);
    $upstreamStatus = (int) curl_getinfo($curl, CURLINFO_HTTP_CODE);
    $curlError = curl_errno($curl);
    $curlErrorMessage = curl_error($curl);
    curl_close($curl);
    $requestDurationMs = (int) round((microtime(true) - $requestStartedAt) * 1000);

    if ($upstreamResponse === false || $curlError !== 0) {
        write_ai_error_log('provider_connection_failed', array(
            'model' => bounded_log_text($model),
            'key_source' => $usesClientKey ? 'client' : 'server',
            'curl_errno' => $curlError,
            'curl_error' => bounded_log_text($curlErrorMessage, 500, $apiKey),
            'duration_ms' => $requestDurationMs
        ));
        respond(502, array('error' => 'Could not reach the AI provider'));
    }
}
if ($upstreamStatus < 200 || $upstreamStatus >= 300) {
    $decodedError = json_decode($upstreamResponse, true);
    $providerError = is_array($decodedError) && isset($decodedError['error']) ? $decodedError['error'] : null;
    $errorDetails = array(
        'model' => bounded_log_text($model),
        'key_source' => $usesClientKey ? 'client' : 'server',
        'http_status' => $upstreamStatus,
        'duration_ms' => $requestDurationMs
    );
    if (is_array($providerError)) {
        if (isset($providerError['message']) && is_string($providerError['message'])) {
            $errorDetails['provider_error'] = bounded_log_text($providerError['message'], 500, $apiKey);
        }
        if (isset($providerError['code']) && (is_string($providerError['code']) || is_numeric($providerError['code']))) {
            $errorDetails['provider_code'] = bounded_log_text((string) $providerError['code'], 100);
        }
        if (isset($providerError['metadata']) && is_array($providerError['metadata'])
            && isset($providerError['metadata']['provider_name']) && is_string($providerError['metadata']['provider_name'])
        ) {
            $errorDetails['provider'] = bounded_log_text($providerError['metadata']['provider_name'], 100);
        }
    } elseif (is_string($providerError)) {
        $errorDetails['provider_error'] = bounded_log_text($providerError, 500, $apiKey);
    }
    write_ai_error_log('provider_http_error', $errorDetails);
}
if ($operation === 'profile_generation' && $upstreamStatus >= 200 && $upstreamStatus < 300) {
    $decodedProfileResponse = json_decode($upstreamResponse, true);
    $profileContent = isset($decodedProfileResponse['choices'][0]['message']['content'])
        && is_string($decodedProfileResponse['choices'][0]['message']['content'])
        ? $decodedProfileResponse['choices'][0]['message']['content']
        : null;
    $safeProfileContent = dost_filter_ai_profile_content($profileContent, $romanceAllowed);
    if (!is_string($safeProfileContent)) {
        respond(502, array('error' => 'AI provider returned an invalid profile response'));
    }
    if ($safeProfileContent !== $profileContent) {
        $decodedProfileResponse['choices'][0]['message']['content'] = $safeProfileContent;
        $upstreamResponse = json_encode($decodedProfileResponse, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
        if (!is_string($upstreamResponse)) {
            respond(502, array('error' => 'AI profile safety check failed'));
        }
    }
}
if ($chatLogContext !== null && $upstreamStatus >= 200 && $upstreamStatus < 300) {
    $decodedResponse = json_decode($upstreamResponse, true);
    $assistantContent = isset($decodedResponse['choices'][0]['message']['content'])
        && is_string($decodedResponse['choices'][0]['message']['content'])
        ? $decodedResponse['choices'][0]['message']['content']
        : null;
    if ($assistantContent === null) {
        write_ai_error_log('provider_invalid_response', array(
            'model' => bounded_log_text($model),
            'http_status' => $upstreamStatus,
            'duration_ms' => $requestDurationMs
        ));
        respond(502, array('error' => 'AI provider returned an invalid response'));
    }
    $cleanAssistantContent = preg_replace('/\A```(?:json)?\s*|\s*```\z/i', '', trim($assistantContent));
    $visibleContent = $assistantContent;
    $decodedAssistant = json_decode($cleanAssistantContent, true);
    if (is_array($decodedAssistant) && isset($decodedAssistant['reply']) && is_string($decodedAssistant['reply'])) {
        $parts = array(trim($decodedAssistant['reply']));
        if ((!isset($decodedAssistant['follow_up_delay_minutes']) || $decodedAssistant['follow_up_delay_minutes'] === null)
            && isset($decodedAssistant['follow_up_question']) && is_string($decodedAssistant['follow_up_question'])
            && trim($decodedAssistant['follow_up_question']) !== ''
        ) {
            // Limit only the follow-up to a single question so an early rhetorical
            // question in the reply does not truncate the rest of the message.
            $parts[] = limit_to_single_question(trim($decodedAssistant['follow_up_question']));
        }
        $visibleContent = implode("\n\n", array_filter($parts, 'strlen'));
    }
    try {
        $safetyBlockedOutput = dost_content_requires_safety_block($assistantContent, $romanceAllowed);
    } catch (Throwable $error) {
        $safetyBlockedOutput = true;
    }
    if ($safetyBlockedOutput) {
        $visibleContent = dost_safety_fallback($romanceAllowed, $chatLanguage);
        $decodedResponse['choices'][0]['message']['content'] = $visibleContent;
        $upstreamResponse = json_encode($decodedResponse, JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
        if (!is_string($upstreamResponse)) {
            respond(502, array('error' => 'AI safety check failed'));
        }
    }
    $assistantMessageId = bin2hex(random_bytes(4)) . '-' . bin2hex(random_bytes(2)) . '-4' . substr(bin2hex(random_bytes(2)), 1)
        . '-a' . substr(bin2hex(random_bytes(2)), 1) . '-' . bin2hex(random_bytes(6));
    $assistantEvent = array(
        'message_id' => $assistantMessageId,
        'role' => 'assistant',
        'content' => $visibleContent,
        'timestamp_ms' => (int) floor(microtime(true) * 1000),
        'model' => $model
    );
    if (!append_conversation_event(
        $chatLogContext[0], $chatLogContext[1], $chatLogContext[2],
        $chatLogContext[3], $chatLogContext[4], $chatLogContext[5], $assistantEvent, $chatLogContext[6]
    )) {
        write_ai_error_log('assistant_response_persist_failed', array(
            'model' => bounded_log_text($model),
            'http_status' => $upstreamStatus
        ));
        respond(503, array('error' => 'Could not persist AI response'));
    }
    header('X-Dost-Message-ID: ' . $assistantMessageId);
}
http_response_code($upstreamStatus > 0 ? $upstreamStatus : 502);
echo $upstreamResponse;