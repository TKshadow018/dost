<?php

/**
 * Copy this file to config.php on the server only, and only if Hostinger
 * cannot provide the same values as environment variables. Do not commit
 * config.php. .htaccess denies direct HTTP access to it.
 *
 * Prefer environment variables for server values. Never put a Firebase service
 * account key, a Cloudflare TURN key secret, or a coturn shared secret in this
 * file under the public web root, or in the repository. Leave the Cloudflare
 * values empty to fall back to coturn, or to STUN-only if coturn is also unset.
 */
return array(
    'openrouter_api_key' => 'REPLACE_WITH_SERVER_OPENROUTER_KEY',
    'app_credential_secret' => 'REPLACE_WITH_RANDOM_SECRET_AT_LEAST_16_CHARS',
    'firebase_project_id' => 'REPLACE_WITH_FIREBASE_PROJECT_ID',
    'firebase_web_api_key' => 'REPLACE_WITH_FIREBASE_WEB_API_KEY',
    'google_web_client_id' => 'REPLACE_WITH_GOOGLE_WEB_CLIENT_ID',
    'firebase_service_account_path' => '/home/ACCOUNT/private/firebase-service-account.json',
    'premium_service_account_path' => '/home/ACCOUNT/private/firebase-service-account.json',
    'play_package_name' => 'com.snigtus.dost',
    'premium_enabled' => 'false',
    'explore_enabled' => 'false',
    'explore_storage_directory' => '/home/ACCOUNT/private/dost-explore',
    'intro_premium_enabled' => 'false',
    'plan_explore_plus_enabled' => 'false',
    'plan_cipher_enabled' => 'false',
    'plan_shield_enabled' => 'false',
    'premium_purchase_map_dir' => '/home/ACCOUNT/private/premium-purchases',
    'play_rtdn_audience' => '',
    'play_rtdn_service_account_email' => '',
    'intro_premium_days' => '90',
    'intro_premium_launch_at' => '',
    // Optional debug-build People testing; keep disabled unless you explicitly add tester UIDs.
    // 'age_eligibility_test_mode' => false,
    // 'age_eligibility_test_uids' => array(),
    'cloudflare_turn_key_id' => '',
    'cloudflare_turn_api_token' => ''
);
