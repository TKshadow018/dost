<?php

require_once __DIR__ . '/people_call_support.php';

header('Content-Type: application/json; charset=utf-8');

if (PHP_SAPI === 'cli' || ($_SERVER['REQUEST_METHOD'] ?? '') !== 'POST') {
    dost_call_respond(404, array('error' => 'Not found'));
}
$idToken = dost_call_bearer_token();
if ($idToken === '') {
    dost_call_respond(401, array('error' => 'Sign-in required'));
}
$settings = dost_call_ice_settings();
if ($settings === false) {
    error_log('Dost call ICE service is not configured.');
    dost_call_respond(503, array('error' => 'Calling is not configured'));
}
$authorization = dost_call_authenticate_user($settings, $idToken, 'shared_ice_servers', 20);
if ($authorization['status'] !== 200) {
    dost_call_respond($authorization['status'], array('error' => $authorization['message']));
}
$issued = dost_call_issue_ice_servers($settings, $authorization['uid'], time());
if ($issued === false) {
    $turnState = dost_call_cloudflare_turn_settings_state($settings);
    error_log($turnState === 'configured'
        ? 'Dost call Cloudflare TURN credential request failed.'
        : 'Dost call TURN configuration is invalid.');
    dost_call_respond(503, array('error' => 'Calling is unavailable'));
}
dost_call_respond(200, $issued);
