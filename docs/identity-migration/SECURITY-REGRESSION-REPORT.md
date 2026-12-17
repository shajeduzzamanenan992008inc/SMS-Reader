# Security Regression Report

## Preserved Security Controls

- `AndroidManifest.xml`: `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, `BROADCAST_SMS` permission on `SmsReceiver`, non-exported boot receiver and keep-alive service, foreground service type `specialUse` with subtype `sms_listener`.
- Permissions were not widened or removed. Added only `<uses-feature android:name="android.hardware.telephony" android:required="false" />` to fix two lint errors about telephony permissions on ChromeOS.
- `Api.java` still requires HTTPS-style base URLs (validated in `MainActivity.normalizeUrl`: must start with `https://`).
- Only parsed payment fields are uploaded (`Sync.syncProject`), never `Sms.body`.
- Reader active check before uploads (`Api.isReaderActive`), fail-closed on inactive key (`KeyDisabled`).
- Cross-project duplicate protection in `Sync.crossBlock`.
- `Brand.java` integrity: AES-256-CBC encrypted credit, key bound to package name, SHA-256 verification, optional certificate pinning (`CERT`), and app tamper shutdown (`MainActivity.tamper`). New encrypted blob verified by unit test: decrypts only with `com.omega.nexora`; old package produces no valid credit.
- No secrets, keystores, Reader Keys or `.env` files were added to the repository.
- `Reference/` and `NexOra-Database-key-Gen` were not touched.

## Tests Run

| Check | Command | Exit | Evidence |
| --- | --- | --- | --- |
| Brand/parser regression (JUnit) | `:app:testDebugUnitTest` | 0 | `TEST-com.omega.nexora.IdentityMigrationTest.xml`: 6 tests, 0 failures, 0 errors |
| Supabase migration invariants | `node scripts/validate-supabase-migrations.mjs` | 0 | `ALL SUPABASE MIGRATION INVARIANTS & 14 POLICY TESTS PASSED` |
| Firebase rules validation | `node scripts/validate-firebase-rules.mjs` | 0 | `ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED` |
| Security gate | `bash scripts/security-gate.sh --skip-git` | 2 | Fails: missing `com/omega/nexora/core/network` path from stale Kotlin tree. Not relaxed. |
| Security gate tests | `node scripts/test-security-gate.mjs` | 1 | Fails against the same stale gate layout. |
| Release-signing verifier tests | `node scripts/test-verify-release-signing.mjs` | 1 | Fails on Windows because the script spawns `apksigner` without `.bat`; environment/tooling issue. |

## Conclusion

Application security behavior and privacy contracts are intact. The static security gate scripts cannot validate this tree because they target a different, larger project layout; this is documented as an unresolved blocker rather than bypassed.
