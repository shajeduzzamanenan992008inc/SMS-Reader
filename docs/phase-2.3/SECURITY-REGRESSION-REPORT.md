# Phase 2.3 — Security & Contract Regression Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. Preserved Phase 2.2 Security & Isolation Invariants

| Security Domain | Verification Result | Details |
|---|---|---|
| **Static Security Gate (`bash scripts/security-gate.sh`)** | **PASS (exit 0)** | Verified Java source, manifest permissions, secret hygiene, no raw SMS upload, Keystore encryption, single-project isolation |
| **Security & Signing Node Tests (`node --test ...`)** | **38 / 38 PASS (exit 0)** | `test-security-gate.mjs` (19 tests), `test-verify-release-signing.mjs` (17 tests), `validate-firebase-rules.mjs` (1), `validate-supabase-migrations.mjs` (1) |
| **Firebase RTDB Rules Live Emulator (`bash scripts/run-firebase-emulator-ci.sh`)** | **42 Assertions PASS (exit 0)** | Verified `firebase/database.rules.json` against Firebase CLI `15.38.1` (`firebase-database-emulator-v4.11.2.jar`) on `demo-nexora` |
| **Supabase / PostgreSQL RLS & Immutability (`node scripts/test-supabase-pglite.mjs`)** | **PASS (exit 0)** | Verified on real PostgreSQL `19.0` (`PGlite 0.6.0`) isolated ephemeral instance |
| **JVM & Robolectric Security Suites (`:app:testDebugUnitTest`)** | **38 / 38 Security Tests PASS** | `BrandPolicyTest` (5), `EncryptedStorageAndCredentialsRobolectricTest` (7), `IdentityMigrationTest` (6), `OwnershipAndIsolationTest` (7), `ReaderActivationAndDialogTest` (6), `SmsParserAndPayloadTest` (4), `SyncAuthorizationAndHttpSentinelTest` (3) |
| **3-Field Project Dialog Invariant** | **PRESERVED** | `dialog_project.xml` retains strictly `etPName`, `etPUrl` (`textDirection="ltr"`), and `etPKey` (`textDirection="ltr"`) |
| **Certificate Pinning Fail-Closed** | **PRESERVED** | `Brand.CERT` remains `""` (fails closed in release builds until real signing SHA-256 is injected by owner) |
| **Backend Contracts & Schemas** | **PRESERVED** | `SmsParser`, `PaymentPayload`, `BackendAuthorization`, `ReaderActivation`, `Sync.fmt()` (`Locale.US`), `Ui.money(double)` unchanged; verified invariant under `ar`, `ur`, `fa`, `ps`, `ja`, `hi`, `bn` UI locales |
