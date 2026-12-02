# Web root files

Files here are served from the Hostinger document root (`public_html/`), next to `app/api/` (served as `public_html/api/`).

- `.well-known/assetlinks.json` verifies the `https://bisque-bear-900175.hostingersite.com/api/circle_invite.php` App Link (`android:autoVerify="true"` in `AndroidManifest.xml`).
  - The listed fingerprint is the **upload key** (`CN=tusar.amamin`, from the signed 1.0.5 AAB).
  - Play-distributed installs are re-signed with the **Play App Signing key**. Add that SHA-256 from Play Console → Test and release → App integrity → App signing, or links from Play installs still open in the browser.
  - Serve it as `application/json` over HTTPS with no redirect.
