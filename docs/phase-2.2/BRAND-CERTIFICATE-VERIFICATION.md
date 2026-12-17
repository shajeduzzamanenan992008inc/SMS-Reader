# BRAND CERTIFICATE VERIFICATION REPORT

- **Status Summary:**
  - **Implemented:** `Brand.java` strict release pin format validation, debug signing certificate rejection on release builds, expanded `Brand.IntegrityStatus` diagnostics, localized UI alerts in `MainActivity.java` (`values`, `values-en`, `values-bn`).
  - **Locally verified:** `BrandPolicyTest` unit tests verified all policy states (`OK_DEBUG`, `OK_RELEASE_PINNED`, `RELEASE_CERTIFICATE_NOT_CONFIGURED`, `INVALID_CERTIFICATE_CONFIGURATION`, `DEBUG_CERTIFICATE_ON_RELEASE`, `TAMPERED_CERTIFICATE`).
  - **Owner action required:** After generating/obtaining the real production release upload certificate SHA-256, update `Brand.CERT` from `""` to the lowercase 64-hex SHA-256 digest before Play Store/production release.
  - **Blocked / Not verified:** Live release binary certificate match cannot run until `Brand.CERT` is populated and built with the owner's production release keystore.

## 1. Enforced States & Codes (`com.omega.nexora.Brand`)

| IntegrityState | Error Code | Behavior |
|---|---|---|
| `OK_DEBUG` | — | Permitted on debuggable debug builds (`FLAG_DEBUGGABLE != 0`) |
| `OK_RELEASE_PINNED` | — | Permitted on non-debuggable release builds when `Brand.CERT` is valid 64-hex non-debug SHA-256 matching actual signer |
| `RELEASE_CERTIFICATE_NOT_CONFIGURED` | `RELEASE_CERTIFICATE_NOT_CONFIGURED` | Current default (`CERT = ""`) — fails closed on release builds; prevents silent bypass |
| `INVALID_CERTIFICATE_CONFIGURATION` | `INVALID_CERTIFICATE_CONFIGURATION` | Fails closed if `CERT` is malformed (not 64 hex chars), placeholder text, or equals `KNOWN_DEBUG_CERT_SHA256` |
| `DEBUG_CERTIFICATE_ON_RELEASE` | `DEBUG_CERTIFICATE_ON_RELEASE` | Fails closed if release APK is signed with `CN=Android Debug` DN or `KNOWN_DEBUG_CERT_SHA256` |
| `TAMPERED_CERTIFICATE` | — | Fails closed if release signer certificate differs from `Brand.CERT` |
| `TAMPERED_CREDIT` | — | Fails closed if official credit line/signature digest check fails |

## 2. Explicit Fail-Closed Guarantees

- No fake, placeholder, or debug certificate was inserted into `Brand.CERT`.
- Debug keystore SHA-256 (`3938601903479982d86ea8b5b3b94c13ee0df3e96bd63ab3ea4ee4c885a3113c`) is explicitly blacklisted from release pin acceptance.
