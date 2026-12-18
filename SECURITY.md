# Security Policy — NexOra-SMS-Reader

## Supported Versions

| Version | Supported |
| ------- | --------- |
| `1.1` (Phase 2.7 — Universal Reader Key & Encrypted Vault) | Supported |
| `1.0` | Unsupported (upgrade to `1.1`) |

## Security Architecture Summary

NexOra-SMS-Reader (`com.omega.nexora`) enforces fail-closed security controls across SMS ingestion, local persistence, authentication, and network transport:

- **Payment-Only SMS Filtering**: Strictly captures supported mobile payment notifications (`bKash`, `Nagad`, `Rocket`) and rejects OTPs, PINs, login codes, personal messages, and unclassified SMS prior to storage or network sync (`SmsRedactor`, `SmsScopePolicy`). Raw SMS body text is never transmitted in outbound API payloads and is scrubbed locally after verified synchronization (`LocalCleanupManager`).
- **Encrypted Local Vaults**: SMS payment records (`sms_store.enc`), project credentials (`project_creds.enc` including `deviceCredential`, `keyPlatformUrl`, `authToken`, `dbUrl`, `keyFingerprint`), Supabase sessions (`supabase_auth_v1.enc`), and Room SQLite encrypted payloads (`NexoraDatabase`) are sealed with Android Keystore AES-256-GCM AEAD + integrity verification.
- **Universal Key & Reader Authentication**: All Reader Key activations (`/api/v1/reader/activate`), heartbeats (`/api/v1/reader/heartbeat`), status checks (`/api/v1/reader/status`), and Universal Key authentications (`/api/v1/access/authenticate`) operate strictly over HTTPS (with cleartext traffic disabled in `AndroidManifest.xml`), treat server permissions and device bindings as authoritative, and revoke local credentials fail-closed on `401`/`403` (`INSTALLATION_REVOKED`, `UNAUTHORIZED`, `PROJECT_ARCHIVED`, `PROJECT_EXPIRED`).
- **Zero Embedded Privileged Secrets**: No `service_role` keys, private keys, or signing keystores are embedded or tracked in the application source tree, enforced on every build by `scripts/security-gate.sh`.

## Reporting a Vulnerability

Please do **not** open public GitHub issues for sensitive security vulnerabilities, credential leaks, or bypasses.

- **Contact**: Report security issues directly to the repository owner and builder, **Shajeduzzaman Enan**, via GitHub Security Advisories (`https://github.com/shajeduzzamanenan992008inc/SMS-Reader/security/advisories/new`).
- **Response Timeline**: Initial acknowledgment within 72 hours, triage and severity assessment within 7 days, and coordinated remediation release upon verification.
- **Required Details**: Include the affected app version/commit SHA, reproduction steps, impact assessment, and any relevant redacted logs (never include live Reader Keys, `device_credential` tokens, Supabase tokens, or raw SMS messages).
