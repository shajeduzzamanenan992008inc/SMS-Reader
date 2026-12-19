# Architecture Gap Analysis — NexOra-SMS-Reader

**Generated:** 2026-12-19 (Phase 0 Forensic Audit)  
**Reference:** REPOSITORY-FORENSIC-AUDIT.md + EXISTING-FEATURE-INVENTORY.md

---

## Executive Summary

The NexOra-SMS-Reader exhibits a **strong, security-first architecture** for its core mission (payment-only SMS processing with project isolation). The codebase is production-ready in terms of local processing, encryption, and synchronization logic. However, significant gaps exist in **observability, user-facing features, data lifecycle management, and production hardening** that prevent full production acceptance without external dependency resolution.

**Overall Architecture Health: B+ (87% Engineering / 65% Production Acceptance)**

---

## 1. Core Architecture Strengths

### 1.1 Security-by-Design (✅ Excellent)
| Principle | Implementation |
|-----------|----------------|
| **Payment-only classification** | Binary reject in `SmsParser` + `SmsRedactor` — no ambiguous middle ground |
| **Single-project ownership** | Deterministic `ProjectRouter` → ASSIGNED/UNASSIGNED/AMBIGUOUS/LEGACY_UNVERIFIED |
| **Encrypted storage** | Room `encrypted_envelope` (AES-256-GCM) + Android Keystore (non-exportable keys) |
| **Credential isolation** | 3 separate encrypted vaults (`project_creds.enc`, `sms_store.enc`, `nexora_auth_session.enc`) |
| **Fail-closed sync** | `BackendAuthorization` blocks on ANY auth gap (missing creds, identity mismatch, schema validation failure) |
| **No raw SMS exfiltration** | `PaymentPayload.assertNoForbiddenKeys()` rejects body/otp/pin/auth_code keys |
| **Certificate pinning** | `Brand.CERT` SHA-256 verification with debug/release diagnostics |
| **HTTPS enforcement** | `Api.validateEndpoint()` rejects non-HTTPS (loopback only in tests) |
| **SQL injection prevention** | Room parameterized queries throughout |
| **Replay protection** | Idempotency keys + `IntegritySeal` SHA-256 |
| **Project isolation** | RLS + SECURITY DEFINER functions (`can_write_nexora_project`) |

### 1.2 Synchronization Engine (✅ Production-Ready)
- **Offline-first:** Room-backed queue with `SYNC_PENDING` lifecycle
- **WorkManager integration:** Network-constrained, exponential backoff, periodic + immediate jobs
- **Idempotency:** `idempotency_key` + unique constraints at Room + PostgreSQL level
- **Batch RPC:** `ingest_nexora_payments_batch` (40-record chunks) with per-record status
- **Reader Key lifecycle:** One-time consumption + recovery nonce + permanent non-reuse
- **8-point cleanup:** `LocalCleanupManager` + `CleanupAuditEntity` audit trail

### 1.3 Database Schema (✅ Additive, Zero-Destructive)
- **7 Migrations:** All additive, no DROP/TRUNCATE/column drops
- **RLS Enforced:** `FORCE ROW LEVEL SECURITY` on all tables
- **Immutability Triggers:** `enforce_nexora_payment_immutability` + `prevent_nexora_reader_key_reactivation`
- **Identity Tracking:** `schema_version`, `database_provider`, canonical project/reader identity
- **Preflight Validation:** `preflight_nexora_reader_key` (read-only) + `inspect_and_init_nexora_schema` (safe init)

---

## 2. Critical Architecture Gaps

### 2.1 Observability & Diagnostics (Module K — 40% Complete)
| Missing Component | Impact | Recommended Approach |
|-------------------|--------|---------------------|
| **Application Health Monitor (K1)** | No holistic health view | Implement `HealthMonitor` aggregating DB, Sync, Auth, Network |
| **Network Diagnostics (K9)** | Only basic connectivity | Add latency, DNS, SSL handshake, endpoint reachability |
| **Diagnostic Report Generation (K18)** | Cannot export support bundle | Implement `DiagnosticReportGenerator` with redaction |
| **Support Bundle (K19)** | No user-assisted debugging | ZIP export with logs, config (redacted), DB stats, crash reports |
| **Read-only Diagnostic Mode (K24)** | No safe inspection mode | Add `DiagnosticActivity` with read-only views |
| **Storage Capacity Monitoring (K14)** | Unbounded growth risk | Monitor Room DB + encrypted files size; alert at thresholds |

### 2.2 User-Facing Features (Modules G, J — 0% Complete)
| Missing Module | Impact | Priority |
|----------------|--------|----------|
| **Module G — Notification Center** | Users unaware of sync failures, key revocation, auth expiry | **Critical** — blocks production UX |
| **Module J — Backup/Export/Reporting** | No data portability, compliance gap | **High** — regulatory requirement |

### 2.3 Data Lifecycle Management (Module H13, B23/B24 — Missing)
| Gap | Risk | Solution |
|-----|------|----------|
| **No data retention policy (H13)** | Unbounded local storage growth | Implement TTL-based cleanup for `SYNCED` + `cleaned` records |
| **No reconciliation reports (B23/B24)** | No audit trail for finance | CSV/PDF daily/weekly/monthly reports with redaction |
| **No auto-cleanup of verified records** | Manual only via `Safe Cleanup` | Configurable auto-cleanup after N successful syncs |

### 2.4 Retry & Resilience Hardening (Module E — Partial)
| Missing | Current Behavior | Required |
|---------|------------------|----------|
| **Retry jitter (E5)** | Fixed backoff | Add ±25% jitter to prevent thundering herd |
| **Max retry limits (E6)** | Infinite retries | Configurable max (e.g., 10) then `FAILED` state |
| **Retry cancellation (E7)** | Not possible | Allow user to cancel stuck queue items |
| **Battery-aware sync (E23)** | No constraints | Add `BatteryNotLow` constraint + Doze awareness |
| **Queue prioritization (E21)** | FIFO only | Priority: failed → pending → periodic |

---

## 3. Module-by-Module Gap Analysis

### Module A — Payment Recognition (72%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Parser confidence scoring (A12) | Medium | Medium — add scoring to `SmsParser.Payment` |
| Parser compatibility registry (A14) | Low | Medium — plugin interface for new providers |
| New format compatibility testing (A21) | Medium | Low — extend test matrix |
| Parser rule versioning (A22) | Low | Medium — version metadata in parser |
| Explainability (A24) | Low | High — requires classification reasoning |
| Controlled extension architecture (A25) | Medium | High — SPI for parser plugins |

### Module B — Reconciliation (64%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Missing transaction detection (B13) | Medium | High — requires server-side gap analysis |
| Unmatched transaction report (B21) | Medium | Medium — UI + export |
| Monthly reconciliation reports (B23) | High | Medium — extend `Store.stats()` + report generator |
| Report generation (B24) | High | High — CSV/PDF engine (Module J dependency) |

### Module C — Project Management (64%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Config backup/restore (C10/C11) | High | Medium — encrypted export/import |
| Activity timeline (C13) | Medium | Medium — `ProjectTombstoneEntity` + audit log |
| Per-project sync settings (C18) | Medium | Medium — extend `Project` + WorkManager |
| Per-project notification prefs (C19) | Medium | Low — depends on Module G |
| Usage analytics (C24) | Low | Medium — local aggregation + export |

### Module D — Reader Key/Device (64%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Expiry monitoring (D2) | Medium | Low — background check + notification |
| Renewal flow (D4) | High | High — backend coordination |
| Activation history (D9) | Low | Medium — extend `nexora_reader_keys` audit |
| Device health (D12) | Low | Medium — battery, storage, connectivity |
| Expired key protection (D18) | Medium | Low — proactive expiry check |
| Registration audit (D25) | Low | Low — already in table, needs UI |

### Module E — Offline Sync (72%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Retry jitter (E5) | Low | Low — add `Random` to backoff |
| Max retry limits (E6) | High | Low — config + state transition |
| Retry cancellation (E7) | Medium | Medium — UI + WorkManager cancel |
| Queue prioritization (E21) | Medium | Medium — priority field + comparator |
| Network optimization (E22) | Low | Medium — adaptive batch sizing |
| Battery-aware sync (E23) | High | Low — add constraint |

### Module F — Dashboard/Analytics (64%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Monthly statistics (F4) | Medium | Low — extend `Store.stats()` time buckets |
| Duplicate stats (F10) | Low | Low — already tracked, needs UI |
| Sync performance metrics (F14) | Medium | Medium — timing instrumentation |
| Historical trends >7 days (F15) | Medium | Medium — chart library enhancement |
| Dashboard caching (F24) | Low | Low — `LiveData` + Room observation |
| Accessibility (F25) | Medium | Medium — TalkBack, contrast, scaling |

### Module G — Notifications (0%) — **ENTIRE MODULE MISSING**
| Required Components | Effort |
|---------------------|--------|
| Notification Channel (Android 8+) | Low |
| `NotificationManager` wrapper | Low |
| Sync success/failure notifications | Low |
| Auth/Key expiry/revocation alerts | Medium |
| Project connection failure alerts | Medium |
| Duplicate/reconciliation alerts | Low |
| Configurable preferences | Medium |
| Notification history UI | Medium |
| Sensitive content masking | Low (reuse `SmsRedactor`) |

### Module H — Security/Privacy (70%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Data retention controls (H13) | High | Medium — TTL config + cleanup job |
| Backup exclusion verification (H24) | Medium | Low — test ADB backup |
| Threat model documentation (H28) | High | Low — create THREAT-MODEL.md |
| Privacy policy (H29) | High | Low — create PRIVACY.md |

### Module I — Multi-SIM/Device (60%)
| Gap | Severity | Effort |
|-----|----------|--------|
| SIM change detection (I5) | Medium | Medium — `SubscriptionManager.OnSubscriptionsChangedListener` |
| Device capability detection (I13) | Low | Low — `PackageManager` feature queries |
| Physical test matrix (I15) | High | High — document device/OS/SIM combos |

### Module J — Backup/Export (0%) — **ENTIRE MODULE MISSING**
| Required Components | Effort |
|---------------------|--------|
| CSV Export (date/project/provider filters) | Medium |
| PDF Reporting (reconciliation, sync failures, reader health) | High |
| Encrypted config backup/restore | Medium |
| Export preview + history | Medium |
| Storage permission handling (Scoped Storage) | Medium |
| CSV injection protection | Low |

### Module K — Diagnostics (40%)
| Gap | Severity | Effort |
|-----|----------|--------|
| App health monitor (K1) | High | Medium |
| Network diagnostics (K9) | Medium | Medium |
| Recovery suggestions (K11) | Medium | Medium |
| Diagnostic report (K18) | High | High |
| Support bundle (K19) | High | High |
| Retry recommendations (K21) | Medium | Medium |
| Read-only diagnostic mode (K24) | Medium | Medium |

### Module L — UX/Accessibility (88%)
| Gap | Severity | Effort |
|-----|----------|--------|
| Privacy mode (L20) | Low | Medium — redact sensitive UI on demand |

---

## 4. Cross-Cutting Architecture Concerns

### 4.1 Dependency Injection
- **Current:** Manual instantiation, `Context` passing, static `CryptoEngine` setters for testing
- **Gap:** No DI framework (Hilt/Koin) — limits testability and modularity
- **Recommendation:** Introduce Hilt for `CryptoEngine`, `Api`, `Sync`, `Projects`, `Store` — aligns with Android best practices

### 4.2 Error Handling & Structured Errors
- **Current:** `HttpError`, `SecurityException`, `IOException`, custom `ReaderActivation.Status`
- **Gap:** No unified error hierarchy; error codes scattered across enums
- **Recommendation:** `NexOraError` sealed class with `ErrorCode`, `UserMessage`, `RecoveryAction`, `IsRetryable`

### 4.3 Configuration Management
- **Current:** `Prefs` (SharedPreferences) + encrypted vaults + hardcoded constants
- **Gap:** No centralized config schema; feature flags scattered
- **Recommendation:** `Config` data class with `@Serializable` + `ConfigProvider` (remote + local)

### 4.4 Logging & Telemetry
- **Current:** Minimal — no structured logging, no crash reporting
- **Gap:** Cannot diagnose production issues without user reports
- **Recommendation:** Structured logging (Timber) + opt-in crash reporting (Firebase Crashlytics or self-hosted)

### 4.5 Modularity & Plugin Architecture
- **Current:** Monolithic app module; parsers, sync, auth tightly coupled
- **Gap:** Cannot add providers or sync targets without code changes
- **Recommendation:** Define `PaymentParser` interface + `SyncAdapter` SPI for future extensibility

---

## 5. External Dependency Impact on Architecture

| Dependency | Architecture Impact | Resolution Required |
|------------|-------------------|---------------------|
| **Brand.CERT** | Certificate pinning inactive | Set SHA-256 in `Brand.java:71` |
| **Supabase Migrations 0001-0007** | Cloud sync non-functional | Deploy to production Supabase project |
| **Release Keystore** | Cannot build signed bundle | Configure CI env vars |
| **Key-Gen Platform** | Reader Key activation fails | Deploy reference repo + configure URL |
| **Firebase RTDB Rules** | RTDB sync non-functional | Deploy `firebase/database.rules.json` |
| **Physical Dual-SIM Testing** | SIM attribution unverified | Test matrix on real devices |

---

## 6. Technical Debt Inventory

| Debt Item | Location | Severity | Remediation |
|-----------|----------|----------|-------------|
| Hardcoded provider list | `SmsParser.VALID_PROVIDERS` | Medium | Parser SPI |
| No DI framework | Entire codebase | Medium | Hilt |
| Fixed retry backoff | `SyncScheduler`, `SyncWorker` | Low | Config + jitter |
| No max retry limit | `SyncWorker` | High | Config + state machine |
| Scattered error codes | Multiple enums | Medium | Unified `NexOraError` |
| No structured logging | All classes | Medium | Timber + Crashlytics |
| Single app module | `app/` | Low | Feature modules (long-term) |
| Test-only loopback | `Api.isAllowLoopbackForTesting()` | Low | Remove or gate |

---

## 7. Scalability Assessment

| Dimension | Current Limit | Architecture Support | Notes |
|-----------|---------------|---------------------|-------|
| **Projects per device** | Unlimited (Room) | ✅ | Indexed by `project_id` |
| **Transactions per project** | ~100K (SQLite) | ✅ | Pagination + indexes |
| **Concurrent sync jobs** | 1 global + N project | ⚠️ | WorkManager serializes; consider per-project workers |
| **Batch size** | 40 records | ✅ | Configurable constant |
| **Languages** | 30 + RTL | ✅ | `LocaleManager` extensible |
| **Providers** | 3 hardcoded | ❌ | Parser SPI needed |
| **Sync targets** | Supabase + Firebase | ⚠️ | `SyncAdapter` SPI needed |

---

## 8. Recommended Architecture Evolution

### Phase 1: Production Gates (0-2 weeks)
- [ ] Configure `Brand.CERT`
- [ ] Deploy Supabase migrations
- [ ] Configure release keystore
- [ ] Deploy Key-Gen Platform
- [ ] Deploy Firebase rules

### Phase 2: Observability & User Features (2-6 weeks)
- [ ] Module G: Notification Center
- [ ] Module K1/K9/K18/K19: Health Monitor + Diagnostics + Support Bundle
- [ ] Module H13: Data Retention Policy
- [ ] Module J1/J2: CSV/PDF Export

### Phase 3: Resilience & Extensibility (6-12 weeks)
- [ ] Hilt DI integration
- [ ] Unified `NexOraError` hierarchy
- [ ] `PaymentParser` SPI + `SyncAdapter` SPI
- [ ] Structured logging + crash reporting
- [ ] Retry jitter + limits + cancellation
- [ ] Battery-aware sync constraints

### Phase 4: Advanced Features (12+ weeks)
- [ ] Module J full: PDF reports, encrypted backup/restore
- [ ] Module B23/B24: Reconciliation reports
- [ ] Module C10/C11: Config backup/restore
- [ ] Module I5: SIM change detection
- [ ] Physical device test matrix documentation

---

## 9. Risk Register

| Risk | Likelihood | Impact | Mitigation |
|------|------------|--------|------------|
| **Brand.CERT not set** | Certain (current) | Release build fails pinning | Set before any release build |
| **Supabase migrations not deployed** | Certain | Cloud sync completely broken | Deploy as Phase 1 gate |
| **Infinite retry loop** | High (no max retry) | Battery drain, API quota exhaustion | Add max retry config (Phase 3) |
| **No notification system** | Certain | Users unaware of critical failures | Module G (Phase 2) |
| **Unbounded local storage** | Medium (no retention) | Device storage exhaustion | Data retention policy (Phase 2) |
| **Key-Gen Platform unavailable** | Certain (not deployed) | Reader Key activation impossible | Deploy reference repo (Phase 1) |
| **No crash reporting** | High | Production issues invisible | Add Crashlytics (Phase 3) |
| **Single point of failure: `Sync` singleton** | Medium | Contention under load | Per-project workers (Phase 3) |

---

**Analysis Complete:** 2026-12-19  
**Next Review:** After Phase 1 gates pass