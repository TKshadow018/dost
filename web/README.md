# Web root files

Files here are served from the Hostinger document root (`public_html/`), next to `app/api/` (served as `public_html/api/`).

- `.well-known/assetlinks.json` verifies the `https://bisque-bear-900175.hostingersite.com/api/circle_invite.php` App Link (`android:autoVerify="true"` in `AndroidManifest.xml`).
  - It lists two SHA-256 fingerprints: the **Play App Signing key** (`27:04:8A:15:…:E6:DA:32`), which signs installs from Google Play, and the **upload key** (`A6:16:4C:96:…:65:C6`, `CN=tusar.amamin`), which signs locally built AABs/APKs.
  - If the signing key ever changes (Play Console → Test and release → App integrity → App signing), update this file and re-upload it to `public_html/.well-known/`.
  - Serve it as `application/json` over HTTPS with no redirect.
