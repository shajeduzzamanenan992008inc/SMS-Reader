# Phase 2 Brand and Certificate Integrity

## Behavior Implemented in `Brand.java`
- Preserves the encrypted footer attribution (`"Powered by Shajeduzzaman Enan"`) bound to `applicationId = "com.omega.nexora"`.
- Introduces `Brand.IntegrityStatus`:
  - `OK_DEBUG`: `FLAG_DEBUGGABLE` is set and attribution decrypts/matches expected SHA-256 hash.
  - `OK_RELEASE_PINNED`: Non-debuggable build where `CERT` matches the APK signing certificate SHA-256 digest.
  - `RELEASE_CERTIFICATE_NOT_CONFIGURED` (`Brand.CODE_RELEASE_CERT_MISSING`): Non-debuggable build where `CERT` is empty (`""`).
  - `TAMPERED_CREDIT`: Attribution text fails decryption or SHA-256 check.
  - `TAMPERED_CERTIFICATE`: Non-debuggable build where signing certificate SHA-256 mismatches configured `CERT`.
- `Brand.isReleasePinningActive()` returns `false` while `CERT = ""`.
- `Sync.flush()` checks `Brand.status(ctx)` before syncing and fails closed on `RELEASE_CERTIFICATE_NOT_CONFIGURED` rather than claiming release certificate pinning is active.
- Debug builds remain runnable for development and verification (`OK_DEBUG`).

**Explicit Declaration:** No synthetic or guessed production certificate SHA-256 was placed in `Brand.CERT`. Release certificate pinning currently reports **`RELEASE_CERTIFICATE_NOT_CONFIGURED`**.

## Verification Status

- **Implemented:** `Brand.java`, `Sync.java`, `MainActivity.java`.
- **Locally tested:** `BrandPolicyTest` (3/3) and `IdentityMigrationTest` (6/6) verify `isReleasePinningActive() == false`, `RELEASE_CERTIFICATE_NOT_CONFIGURED` on non-debuggable builds with empty `CERT`, debug allowance (`OK_DEBUG`), and exact SHA-256 pinning enforcement when configured.
- **GitHub CI verified:** Pending remote CI run.
- **Backend emulator verified:** Not applicable.
- **Production verified:** Blocked by design until production upload/release signing SHA-256 is configured.
- **Physical device verified:** Not verified on device.
- **Owner action required:** Before publishing a production release, derive the genuine release signing certificate SHA-256 from your Play App Signing / upload certificate and populate `Brand.CERT`.
