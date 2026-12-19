# Feature Implementation Roadmap — NexOra-SMS-Reader

**Generated:** 2026-12-19 (Phase 0 Forensic Audit)  
**Based On:** REPOSITORY-FORENSIC-AUDIT.md + EXISTING-FEATURE-INVENTORY.md + ARCHITECTURE-GAP-ANALYSIS.md  
**Methodology:** Dependency-ordered, security-first, production-gate-driven

---

## Roadmap Overview

| Phase | Duration | Focus | Gates |
|-------|----------|-------|-------|
| **Phase 0** | ✅ Complete | Forensic Audit & Baseline | — |
| **Phase 1** | 1-2 weeks | **Production Gates** (Blocking) | Brand.CERT, Supabase migrations, Keystore, Key-Gen, Firebase |
| **Phase 2** | 2-4 weeks | **Observability & User Features** | Notifications, Diagnostics, Data Retention, Export |
| **Phase 3** | 4-8 weeks | **Resilience & Extensibility** | DI, Error hierarchy, Parser SPI, Retry hardening, Logging |
| **Phase 4** | 8-16 weeks | **Advanced Features** | Full export, Reconciliation reports, Config backup, SIM detection |
| **Phase 5** | Ongoing | **Production Hardening** | Physical testing, Crash reporting, Threat model, Compliance |

---

## Phase 1: Production Gates (Priority 0 — Blocking)
**Target:** 1-2 weeks | **Owner:** Founder/Builder | **Dependencies:** None

### 1.1 Certificate Pinning Configuration
- [ ] **Task 1.1.1:** Generate release keystore (if not exists)
  ```bash
  keytool -genkeypair -keystore release.keystore -storepass <pass> -alias nexora-release -keypass <pass> -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=NexOra, O=Omega, C=BD"
  ```
- [ ] **Task 1.1.2:** Extract SHA-256 fingerprint
  ```bash
  keytool -list -v -keystore release.keystore -alias nexora-release
  ```
- [ ] **Task 1.1.3:** Update `Brand.java:71` with SHA-256 (lowercase, no colons)
  ```java
  private static final String CERT = "a1b2c3d4e5f6..."; // 64 hex chars
  ```
- [ ] **Task 1.1.4:** Verify debug builds still pass (`OK_DEBUG`)

### 1.2 Supabase Production Deployment
- [ ] **Task 1.2.1:** Create production Supabase project
- [ ] **Task 1.2.2:** Apply migrations 0001-0007 in order
  ```bash
  # Via Supabase CLI or Dashboard SQL Editor
  supabase db push --project-ref <prod-ref>
  ```
- [ ] **Task 1.2.3:** Verify RLS policies active on all tables
- [ ] **Task 1.2.4:** Create service_role key for CI (PGlite tests)
- [ ] **Task 1.2.5:** Configure `database_provider` = `SUPABASE_REST` on projects

### 1.3 Release Keystore CI Configuration
- [ ] **Task 1.3.1:** Add GitHub Secrets / CI env vars:
  - `KEYSTORE_PATH` (or `NEXORA_RELEASE_KEYSTORE`)
  - `STORE_PASSWORD` (or `NEXORA_RELEASE_STORE_PASSWORD`)
  - `KEY_ALIAS` (or `NEXORA_RELEASE_KEY_ALIAS`)
  - `KEY_PASSWORD` (or `NEXORA_RELEASE_KEY_PASSWORD`)
- [ ] **Task 1.3.2:** Verify `./gradlew bundleRelease` succeeds with signing
- [ ] **Task 1.3.3:** Test `verify-release-signing.sh` on signed bundle

### 1.4 Key-Gen Platform Deployment
- [ ] **Task 1.4.1:** Deploy reference repository: https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen
- [ ] **Task 1.4.2:** Configure Key-Gen base URL in project creation dialog
- [ ] **Task 1.4.3:** Test end-to-end Reader Key activation flow
- [ ] **Task 1.4.4:** Verify preflight RPC (`preflight_nexora_reader_key`) works

### 1.5 Firebase RTDB Rules Deployment
- [ ] **Task 1.5.1:** Deploy `firebase/database.rules.json` to production project
- [ ] **Task 1.5.2:** Verify emulator tests pass against production rules
- [ ] **Task 1.5.3:** Test RTDB sync path (if used alongside Supabase)

### 1.6 Phase 1 Exit Criteria
- [ ] Release build succeeds with certificate pinning active
- [ ] Supabase migrations 0001-0007 deployed and verified
- [ ] Release keystore signing works in CI
- [ ] Key-Gen Platform deployed and Reader Key activation tested
- [ ] Firebase rules deployed
- [ ] All CI checks pass (security gate, tests, lint, release verification)

---

## Phase 2: Observability & User Features (Priority 1)
**Target:** 2-4 weeks | **Owner:** Founder/Builder | **Dependencies:** Phase 1 complete

### 2.1 Module G — Notification Center (New Module)
**Estimated:** 1 week | **Files:** ~8 new classes + resources

#### 2.1.1 Core Infrastructure
- [ ] `NotificationChannelManager` — Create channels (Sync, Auth, Security, System)
- [ ] `NotificationDispatcher` — Wrapper around `NotificationManagerCompat`
- [ ] `NotificationPreferences` — SharedPreferences-backed user settings
- [ ] `NotificationHistoryRepository` — Room entity for notification log

#### 2.1.2 Notification Types
- [ ] **Sync Notifications:** Success, Failure, Retry Scheduled, Offline/Online
- [ ] **Auth Notifications:** Session Expiring, Expired, Refresh Failed, Signed Out
- [ ] **Key Notifications:** Expiring (30/7/1 days), Revoked, Consumed
- [ ] **Project Notifications:** Connection Lost, Restored, Deactivated, Schema Mismatch
- [ ] **Security Notifications:** Tamper Detected, Integrity Failure, Unknown Key
- [ ] **System Notifications:** Battery Optimization Disabled, Permission Revoked

#### 2.1.3 UI Integration
- [ ] Notification history screen (Settings → Notifications)
- [ ] Per-type toggle switches in preferences
- [ ] Sensitive content masking (reuse `SmsRedactor.redactPreview()`)
- [ ] Action buttons: "Retry Sync", "Open Settings", "View Details"

### 2.2 Module K — Diagnostics & Self-Healing (Partial Implementation)
**Estimated:** 1-2 weeks | **Files:** ~10 new classes

#### 2.2.1 Health Monitor (K1, K3, K4)
- [ ] `HealthMonitor` — Aggregates DB, Sync, Auth, Network health
- [ ] `HealthStatus` enum: HEALTHY, DEGRADED, CRITICAL, UNKNOWN
- [ ] Periodic health check (WorkManager, 30 min interval)
- [ ] Health change callbacks → NotificationDispatcher

#### 2.2.2 Network Diagnostics (K9)
- [ ] `NetworkDiagnostics` — Latency, DNS, SSL handshake, endpoint reachability
- [ ] `ConnectivityTestResult` data class
- [ ] Integration with HealthMonitor

#### 2.2.3 Diagnostic Report Generator (K18)
- [ ] `DiagnosticReportGenerator` — Collects: logs, config (redacted), DB stats, health, versions
- [ ] `SupportBundle` — ZIP export with `DiagnosticReport`, `Store.stats()`, `Projects.all()`, crash logs
- [ ] `SupportBundleActivity` — UI to generate/share bundle
- [ ] Redaction: `SupabasePoolerConfig.scrubSecrets()` + `SmsRedactor`

#### 2.2.4 Read-only Diagnostic Mode (K24)
- [ ] `DiagnosticActivity` — Read-only views of all diagnostic data
- [ ] Intent filter for `android.intent.action.VIEW` with custom scheme
- [ ] No write operations allowed in this mode

### 2.3 Module H13 — Data Retention Policy
**Estimated:** 3 days | **Files:** 2-3 new classes

- [ ] `RetentionPolicy` — Config: `syncedTtlDays`, `cleanedTtlDays`, `failedTtlDays`, `maxTotalRecords`
- [ ] `RetentionCleanupWorker` — WorkManager periodic (daily) cleanup job
- [ ] `RetentionPolicyPreferences` — User-configurable (advanced settings)
- [ ] Integration with `Store` + `LocalCleanupManager`
- [ ] Safety: Never delete `PENDING`, `SYNCING`, `RETRY_REQUIRED`, `AMBIGUOUS`, `UNASSIGNED` records

### 2.4 Module J1/J2 — CSV/PDF Export (Core)
**Estimated:** 1 week | **Files:** 5-6 new classes

#### 2.4.1 CSV Export (J1)
- [ ] `CsvExporter` — Streaming CSV writer (OpenCSV or custom)
- [ ] Filters: Date range, Project, Provider, Status (Synced/Pending/Failed), Source (SMS/Manual)
- [ ] Columns: TrxID, Method, Direction, Amount, Currency, Sender, Receiver, Account, Time, Status, Project, Source, SIM, Balance, TransactionType
- [ ] CSV injection protection: prefix `=`, `+`, `-`, `@` with `'`
- [ ] Scoped Storage: `MediaStore` + `DocumentFile` for Android 10+
- [ ] Progress notification + share intent on completion

#### 2.4.2 PDF Reporting (J2)
- [ ] `PdfReportGenerator` — Using `android.graphics.pdf.PdfDocument`
- [ ] Report types: Reconciliation, Sync Failures, Reader Health, Project Summary
- [ ] Layout: Header (app branding), Filters applied, Summary table, Detail rows, Footer (generation time, record count)
- [ ] Safe redaction: `SmsRedactor` for any sensitive fields
- [ ] Large report pagination (50 rows/page)

#### 2.4.3 Export UI
- [ ] Export screen (Settings → Export & Reports)
- [ ] Filter dialog with date pickers, multi-select chips
- [ ] Progress notification with cancel action
- [ ] Export history list with re-generation option

### 2.5 Phase 2 Exit Criteria
- [ ] Notification Center fully functional (all 7 types, history, preferences)
- [ ] Health Monitor reports DB/Sync/Auth/Network status
- [ ] Diagnostic reports generate and share correctly (redacted)
- [ ] Support bundle creates valid ZIP with all required data
- [ ] Data retention policy enforced (configurable, safe)
- [ ] CSV export works with all filters, scoped storage compliant
- [ ] PDF reports generate for all 4 report types
- [ ] All new code covered by Robolectric tests

---

## Phase 3: Resilience & Extensibility (Priority 2)
**Target:** 4-8 weeks | **Owner:** Founder/Builder | **Dependencies:** Phase 2 complete

### 3.1 Dependency Injection (Hilt)
**Estimated:** 1 week
- [ ] Add Hilt Gradle plugin + dependencies
- [ ] `@HiltAndroidApp` Application class
- [ ] Modules: `CryptoEngineModule`, `ApiModule`, `SyncModule`, `RepositoryModule`
- [ ] `@Inject` constructors for: `Sync`, `Projects`, `Store`, `Api`, `ReaderActivation`, `SupabaseAuthManager`
- [ ] Remove static `setCryptoEngineForTesting` — use `@ReplaceWith` in tests
- [ ] Update all test classes to use Hilt test runner

### 3.2 Unified Error Hierarchy
**Estimated:** 3 days
- [ ] `NexOraError` sealed interface with subtypes:
  - `NetworkError` (HTTP code, retryable, retryAfterSeconds)
  - `AuthError` (code: REAUTH_REQUIRED, PERMISSION_DENIED, TOKEN_EXPIRED)
  - `ValidationError` (field, message)
  - `SecurityError` (code: TAMPERED, PINNING_FAILED, INTEGRITY_FAILED)
  - `SyncError` (code: CONFLICT, DUPLICATE, SERVER_UNAVAILABLE)
  - `ParsingError` (rawMessage, reason)
  - `ConfigurationError` (missingField, invalidFormat)
- [ ] `UserMessageProvider` — Maps error → user-facing string (localized)
- [ ] `RecoveryAction` enum: RETRY, REAUTH, OPEN_SETTINGS, CONTACT_SUPPORT, NONE
- [ ] Update all throw sites to use `NexOraError` subtypes
- [ ] Update UI error handling to show `RecoveryAction` buttons

### 3.3 Parser SPI (PaymentParser Interface)
**Estimated:** 1 week
- [ ] `PaymentParser` interface:
  ```kotlin
  interface PaymentParser {
      val providerId: String
      val displayName: String
      fun detectProvider(address: String): Boolean
      fun parse(body: String): ParsedPayment?
      fun isValidForQueue(parsed: ParsedPayment): Boolean
  }
  ```
- [ ] `ParserRegistry` — `ServiceLoader` or Hilt multibinding
- [ ] Refactor `SmsParser` → `DefaultPaymentParser` implementing interface
- [ ] `ProviderParser` data class for registry metadata
- [ ] Tests: Registry loads parsers, detection works, unknown provider → null

### 3.4 SyncAdapter SPI (Future Sync Targets)
**Estimated:** 1 week
- [ ] `SyncAdapter` interface:
  ```kotlin
  interface SyncAdapter {
      val targetId: String
      val displayName: String
      fun canSync(project: Project): Boolean
      fun sync(project: Project, records: List<Sms>): SyncResult
      fun verifyIdentity(project: Project): IdentityVerificationResult
  }
  ```
- [ ] `SupabaseSyncAdapter` — Current Supabase implementation
- [ ] `FirebaseSyncAdapter` — Current Firebase implementation (if used)
- [ ] `SyncAdapterRegistry` — Project configuration selects adapter

### 3.5 Retry Hardening (Module E)
**Estimated:** 1 week
- [ ] **Retry Jitter (E5):** `Random.nextLong(min, max)` on backoff
- [ ] **Max Retry Limits (E6):** Config `maxRetries` (default 10) → `FAILED` state
- [ ] **Retry Cancellation (E7):** `SyncWorker` checks `WorkManager.getWorkInfoById()` for CANCELLED
- [ ] **Battery-aware Sync (E23):** Add `Constraints.Builder().setRequiresBatteryNotLow(true)`
- [ ] **Queue Prioritization (E21):** Priority field on `Sms` (FAILED > RETRY_REQUIRED > PENDING > PERIODIC)

### 3.6 Structured Logging & Crash Reporting
**Estimated:** 1 week
- [ ] Add Timber dependency
- [ ] `NexOraTree` — Redacts sensitive data via `SupabasePoolerConfig.scrubSecrets()`
- [ ] Log levels: DEBUG (dev), INFO (prod), WARN, ERROR
- [ ] Add Firebase Crashlytics (or self-hosted Sentry)
- [ ] `CrashlyticsTree` — Reports to Crashlytics with user ID (hashed)
- [ ] Opt-in/out in Settings → Privacy

### 3.7 Phase 3 Exit Criteria
- [ ] Hilt DI integrated; all major components injected
- [ ] Unified `NexOraError` hierarchy used throughout codebase
- [ ] `PaymentParser` SPI works; `DefaultPaymentParser` registered
- [ ] `SyncAdapter` SPI works; Supabase/Firebase adapters registered
- [ ] Retry jitter + limits + cancellation + battery-aware + prioritization functional
- [ ] Structured logging active; Crashlytics reports crashes
- [ ] All new code covered by tests (unit + integration)

---

## Phase 4: Advanced Features (Priority 3)
**Target:** 8-16 weeks | **Owner:** Founder/Builder | **Dependencies:** Phase 3 complete

### 4.1 Module J — Full Export & Reporting
**Estimated:** 2-3 weeks
- [ ] **J3/J4/J5** — Date/Project/Provider filtered reports (extend CSV/PDF filters)
- [ ] **J6** — Reconciliation reports (daily/weekly/monthly PDF with charts)
- [ ] **J7** — Sync failure reports (PDF with error categorization)
- [ ] **J8** — Reader health reports (PDF with key status, device list, heartbeat history)
- [ ] **J9/J10/J11** — Encrypted project config backup/restore (AES-256-GCM + Keystore)
- [ ] **J12/J13** — Export preview + history (Room entity `ExportHistory`)
- [ ] **J14** — Safe report redaction (integrate `SmsRedactor`)
- [ ] **J15** — Large report pagination (streaming PDF generation)
- [ ] **J16** — Report generation progress (WorkManager + notification)
- [ ] **J17** — Storage permission handling (Scoped Storage, `MediaStore`)
- [ ] **J18** — CSV injection protection (already in Phase 2)
- [ ] **J19** — Export access control (owner-only)
- [ ] **J20** — Backup compatibility versioning (schema version in export)

### 4.2 Module B23/B24 — Reconciliation Reports
**Estimated:** 1-2 weeks
- [ ] Daily reconciliation report (auto-generated, PDF)
- [ ] Weekly reconciliation report (with trend charts)
- [ ] Monthly reconciliation report (with provider/project breakdown)
- [ ] Scheduled generation (WorkManager, configurable time)
- [ ] Notification on completion (Module G integration)
- [ ] Export history + re-generation

### 4.3 Module C10/C11 — Project Config Backup/Restore
**Estimated:** 1-2 weeks
- [ ] **Encrypted Backup:** Export `Projects.all()` → JSON → AES-256-GCM encrypt → file
- [ ] **Restore:** Decrypt → validate schema → import with conflict resolution
- [ ] **Conflict Resolution:** Skip / Overwrite / Merge (user choice)
- [ ] **Validation:** Schema version check, credential format, duplicate detection
- [ ] **UI:** Settings → Backup & Restore → Generate Backup / Restore from File

### 4.4 Module I5 — SIM Change Detection
**Estimated:** 1 week
- [ ] `SubscriptionManager.OnSubscriptionsChangedListener` registration
- [ ] `SimChangeReceiver` — BroadcastReceiver for `ACTION_SUBSCRIPTION_CHANGED`
- [ ] Update `SimSlot` attribution logic on SIM change
- [ ] Notification: "SIM configuration changed — reviewing project SIM filters"
- [ ] Settings screen: Show current SIM slots + subscription IDs

### 4.5 Module C16 — Project Capability Detection
**Estimated:** 1 week
- [ ] `CapabilityDetector` — Queries: `schema_version`, `database_provider`, table existence, RPC availability
- [ ] `ProjectCapability` data class: `supportsBatchSync`, `supportsPreflight`, `supportsIdentityVerify`, `supportsDebitCredits`, `supportsManualEntries`
- [ ] UI: Settings → Project → Capabilities badge
- [ ] SyncScheduler: Skip incompatible RPCs based on capabilities

### 4.6 Module L20 — Privacy Mode
**Estimated:** 3 days
- [ ] `PrivacyModeManager` — Toggle in Settings → Privacy
- [ ] When enabled: Mask amounts, TrxIDs, sender/receiver in UI (show ••••)
- [ ] Secure detail view: Require biometric/auth to reveal
- [ ] Export/Reports: Auto-redact when privacy mode on
- [ ] Notification content: Mask sensitive fields

### 4.7 Phase 4 Exit Criteria
- [ ] Full CSV/PDF export with all filters, pagination, scoped storage
- [ ] 4 report types generate correctly with charts
- [ ] Reconciliation reports auto-generate on schedule
- [ ] Encrypted project config backup/restore works end-to-end
- [ ] SIM change detection triggers appropriate actions
- [ ] Project capability detection accurately reflects backend features
- [ ] Privacy mode masks sensitive data across app
- [ ] All new features tested (unit + integration + UI)

---

## Phase 5: Production Hardening (Ongoing)
**Target:** Continuous | **Owner:** Founder/Builder

### 5.1 Physical Device Testing Matrix
- [ ] Document test matrix: Device × Android Version × SIM Config × OEM
- [ ] Test on: Pixel (stock), Samsung (One UI), Xiaomi (MIUI), Vivo (Funtouch), Oppo (ColorOS), Realme
- [ ] Test: Single SIM, Dual SIM (DSDS/DSDA), eSIM + Physical
- [ ] Test: Background execution, Doze, App Standby, Battery Optimization
- [ ] Test: SMS_RECEIVED broadcast + READ_SMS fallback
- [ ] Record: Pass/Fail, Screenshots, Logs per device

### 5.2 End-to-End Live Transaction Verification
- [ ] Send real bKash/Nagad/Rocket payment SMS to test device
- [ ] Verify: Parse → Route → Store → Sync → Server ACK → Cleanup
- [ ] Verify: Duplicate rejection, Ambiguous routing, Failed retry
- [ ] Verify: Reader Key activation (Key-Gen + Supabase)
- [ ] Verify: Project deactivation → installation revocation

### 5.3 Threat Model Documentation (H28)
- [ ] Create `docs/THREAT-MODEL.md` using STRIDE methodology
- [ ] Assets: Payment data, Credentials, Keys, User identity
- [ ] Threat actors: Malicious app, Network attacker, Physical access, Insider
- [ ] Mitigations: Map to implemented controls (H1-H30)
- [ ] Residual risks: Document accepted risks

### 5.4 Privacy Policy Alignment (H29)
- [ ] Create `docs/PRIVACY.md` / `PRIVACY_POLICY.html`
- [ ] Data collected: Payment SMS (local only), Project config (encrypted), Auth tokens (encrypted)
- [ ] Data shared: Supabase (payment records), Key-Gen (Reader Key), Firebase (optional)
- [ ] Data retained: Local (configurable TTL), Server (project policy)
- [ ] User rights: Access, Delete, Export, Rectification
- [ ] Contact: Founder email

### 5.5 Compliance & Security Audits
- [ ] Google Play Data Safety form completion
- [ ] GDPR readiness (if EU users)
- [ ] PCI-DSS scope assessment (payment data handling)
- [ ] Dependency vulnerability scan (OWASP Dependency Check in CI)
- [ ] Penetration test (annual, third-party)

### 5.6 Performance Optimization
- [ ] APK size analysis (Analyze → APK Analyzer)
- [ ] Startup time measurement (Macrobenchmark)
- [ ] Database query optimization (Room `@RawQuery` + indexes)
- [ ] Memory leak detection (LeakCanary in debug)
- [ ] Battery historian analysis (24hr background run)

---

## Cross-Phase Dependency Graph

```
Phase 1 (Gates)
    │
    ├──→ Phase 2 (Observability + User Features)
    │       │
    │       ├──→ Phase 3 (Resilience + Extensibility)
    │       │       │
    │       │       ├──→ Phase 4 (Advanced Features)
    │       │       │
    │       │       └──→ Phase 5 (Production Hardening) ◄────┐
    │       │                                               │
    │       └──→ Phase 5 (Production Hardening) ────────────┘
    │
    └──→ Phase 5 (Production Hardening) ◄──────────────────┘
```

**Key Parallelizable Work:**
- Phase 2 tasks (Notifications, Diagnostics, Retention, Export) can proceed in parallel
- Phase 3 tasks (DI, Errors, SPIs, Retry, Logging) can proceed in parallel after Phase 2
- Phase 4 tasks largely independent; can parallelize across team members

---

## Resource Allocation (Single Developer)

| Phase | Duration | Focus | Daily Time |
|-------|----------|-------|------------|
| Phase 1 | 1-2 weeks | Production Gates | 4-6 hrs |
| Phase 2 | 2-4 weeks | Observability + User Features | 3-4 hrs |
| Phase 3 | 4-8 weeks | Resilience + Extensibility | 3-4 hrs |
| Phase 4 | 8-16 weeks | Advanced Features | 2-3 hrs |
| Phase 5 | Ongoing | Production Hardening | 1-2 hrs |

**Milestone Reviews:** End of each phase — run full test suite, security gate, lint, build verification

---

## Risk Mitigation

| Risk | Phase | Mitigation |
|------|-------|------------|
| Key-Gen Platform deployment delays | 1 | Mock Key-Gen for Phase 2-3 development |
| Supabase migration conflicts | 1 | Test on staging project first |
| Hilt migration breaks tests | 3 | Incremental migration; keep test helpers |
| SPI design changes break sync | 3 | Comprehensive contract tests first |
| Physical device access limited | 5 | Prioritize Pixel + Samsung + one budget device |
| Scope creep in Phase 4 | 4 | Strict feature freeze; defer to Phase 5 |

---

**Roadmap Version:** 1.0 (2026-12-19)  
**Next Review:** After Phase 1 completion  
**Owner:** Shajeduzzaman Enan