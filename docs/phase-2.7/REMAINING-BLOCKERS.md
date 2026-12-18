# Remaining External Blockers — NexOra-SMS-Reader (Post Phase 2.7)

No local compilation, localization, unit-test, lint, static security, or PostgreSQL migration blockers remain in `NexOra-SMS-Reader`. The remaining blockers require external credentials, backend deployment, or physical hardware outside the sandbox:

| # | Blocker | Owner / Environment Action Required | Related Document |
|---|---|---|---|
| **BLK-01** | **Production Release Signing & Certificate Pinning (`Brand.CERT = ""`)** | Provision release upload keystore, populate `Brand.CERT` with release certificate SHA-256 hex, and add GitHub Actions Secrets (`NEXORA_RELEASE_KEYSTORE_*`, `NEXORA_RELEASE_CERT_SHA256`) | `RELEASE-READINESS.md` |
| **BLK-02** | **Key-Gen Server Metadata Gap (`POST /api/v1/reader/activate` & `/api/v1/access/authenticate`)** | Owner review & deployment of proposed `NexOra-Database-key-Gen` patch so `/api/v1/reader/activate` returns `reader_id`, `reader_name`, `key_type`, `key_type_name`, `permissions`, `expires_at` (reference repo left unmodified per mandate) | `READER-API-CONTRACT.md` |
| **BLK-03** | **Live Cloud E2E Acceptance (`Key-Gen` + `Supabase Cloud` + `Firebase`)** | Apply `supabase/migrations/0001`–`0007` on live Supabase Cloud and run live device activation + heartbeat + payment ingest verification | `LIVE-BACKEND-ACCEPTANCE.md` |
| **BLK-04** | **Physical Dual-SIM OEM Hardware QA** | Install signed APK on physical Android hardware (Xiaomi/Oppo/Vivo/Infinix/Samsung), test real `SMS_RECEIVED` dual-SIM routing, battery optimization/autostart survival, and visual 30-language/RTL inspection | `PHYSICAL-DEVICE-QA.md` |
| **BLK-05** | **Remote GitHub Actions CI Re-Run** | Commit and push Phase 2.7 fixes to `main` and confirm remote GitHub Actions `android-ci.yml` passes cleanly | `CI-CD-VERIFICATION.md` |
