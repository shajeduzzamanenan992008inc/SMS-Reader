# Phase 1 Owner Action Checklist — NexOra-SMS-Reader

**Date:** 2026-12-19  
**Version:** 1.0  
**Purpose:** Exact owner actions required to unblock production deployment

---

## Overview

All code changes for Phase 1 Security Closure are complete and tested (compile-time). **6 production gates remain blocked** — all require owner action with external credentials, deployment permissions, or physical hardware.

---

## ✅ COMPLETED IN CODE (No Owner Action Needed)

| Item | Status | Location |
|------|--------|----------|
| Certificate pinning enforcement | ✅ Done | `Brand.java`, `MainActivity.java` |
| Data retention policy (TTL auto-cleanup) | ✅ Done | `LocalCleanupManager.java` |
| Max retry limit (10), jitter (±25%) | ✅ Done | `SyncWorker.java` |
| Retry cancellation support | ✅ Done | `SyncWorker.java`, `SyncScheduler.java` |
| Battery-aware sync constraints | ✅ Done | `SyncScheduler.java` |
| Data retention TTL config API | ✅ Done | `LocalCleanupManager.java` |
| Periodic retention cleanup worker | ✅ Done | `RetentionCleanupWorker` |
| Regression tests for all fixes | ✅ Done | `BrandPolicyTest`, `Phase24LifecycleAndSyncTest` |

---

## 🔴 BLOCKING GATES — OWNER ACTION REQUIRED

### G1: Certificate Pinning Configuration (SEC-001)
**Status:** ❌ BLOCKED — Release builds fail without this
**Priority:** CRITICAL
**Owner:** Founder/Builder

**Exact Steps:**
1. **Generate release keystore** (if not exists):
   ```bash
   keytool -genkeypair \
     -keystore release.keystore \
     -storepass <your_store_password> \
     -alias nexora-release \
     -keypass <your_key_password> \
     -keyalg RSA \
     -keysize 2048 \
     -validity 10000 \
     -dname "CN=NexOra, O=Omega, C=BD"
   ```

2. **Extract SHA-256 fingerprint:**
   ```bash
   keytool -list -v -keystore release.keystore -alias nexora-release
   ```
   Copy the **SHA256** line (64 hex chars, remove colons, lowercase).

3. **Update Brand.java:**
   Edit `app/src/main/java/com/omega/nexora/Brand.java` line 73:
   ```java
   private static final String CERT = "your_64_char_sha256_here"; // lowercase, no colons
   ```

4. **Verify:** Build release APK — should not throw `RELEASE_CERTIFICATE_NOT_CONFIGURED`.

**Time Estimate:** 10 minutes
**Dependencies:** None

---

### G2: Supabase Migrations Deployment
**Status:** ❌ BLOCKED — Cloud sync non-functional without
**Priority:** CRITICAL
**Owner:** Founder/Builder (requires Supabase project access)

**Exact Steps:**
1. **Create production Supabase project** (or use existing)
2. **Apply migrations 0001-0007 in order:**
   ```bash
   # Option A: Supabase CLI
   supabase db push --project-ref <your-project-ref>
   
   # Option B: Dashboard SQL Editor
   # Copy-paste each migration file content in order:
   # 1. 202611230001_nexora_projects_and_memberships.sql
   # 2. 202611230002_nexora_payments_project_scoped_rls.sql
   # 3. 202611230003_legacy_body_column_quarantine.sql
   # 4. 202611230004_nexora_owner_bootstrap_and_isolation_hardening.sql
   # 5. 202612170005_nexora_one_time_reader_keys_and_batch_sync.sql
   # 6. 202612180006_nexora_schema_init_identity_and_payment_fields.sql
   # 7. 202612180007_nexora_preflight_identity_and_deep_schema.sql
   ```

3. **Verify RLS policies active:** Check each table has `FORCE ROW LEVEL SECURITY` and policies
4. **Create service_role key** for CI PGlite tests (store securely)
5. **Note production Supabase URL** for project configuration

**Time Estimate:** 30 minutes
**Dependencies:** Supabase project access

---

### G3: Release Keystore CI Configuration
**Status:** ❌ BLOCKED — Cannot build signed AAB without
**Priority:** CRITICAL
**Owner:** Founder/Builder (requires CI/CD admin access)

**Exact Steps:**
Set these GitHub Actions secrets / CI environment variables:

| Secret Name | Value | Example |
|-------------|-------|---------|
| `KEYSTORE_PATH` | Path to release.keystore in CI | `/home/runner/work/release.keystore` |
| `STORE_PASSWORD` | Keystore store password | `your_store_password` |
| `KEY_ALIAS` | Key alias | `nexora-release` |
| `KEY_PASSWORD` | Key password | `your_key_password` |

**Alternative env var names (also checked):**
- `NEXORA_RELEASE_KEYSTORE` / `KEYSTORE_PATH`
- `NEXORA_RELEASE_STORE_PASSWORD` / `STORE_PASSWORD`
- `NEXORA_RELEASE_KEY_ALIAS` / `KEY_ALIAS`
- `NEXORA_RELEASE_KEY_PASSWORD` / `KEY_PASSWORD`

**Verification:** Run `./gradlew bundleRelease` in CI — should produce signed AAB.

**Time Estimate:** 5 minutes
**Dependencies:** Release keystore file (from G1)

---

### G4: Key-Gen Platform Deployment
**Status:** ❌ BLOCKED — Reader Key activation impossible without
**Priority:** CRITICAL
**Owner:** Founder/Builder (requires server deployment access)

**Exact Steps:**
1. **Deploy reference repository:** https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen
2. **Configure deployment** (Docker, Kubernetes, VM, etc.)
3. **Expose HTTPS endpoint** (e.g., `https://keygen.yourdomain.com/api/v1`)
3. **Update project creation dialog URL** in app to point to deployed Key-Gen
4. **Test end-to-end:** Create project with real Reader Key → verify activation succeeds

**Reference Repository:** https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git (read-only)

**Time Estimate:** 1-2 hours (depends on deployment target)
**Dependencies:** Server infrastructure, domain, TLS certificate

---

### G5: Firebase RTDB Rules Deployment
**Status:** ❌ BLOCKED — RTDB sync path non-functional
**Priority:** HIGH (if using Firebase sync path)
**Owner:** Founder/Builder (requires Firebase project access)

**Exact Steps:**
1. **Install Firebase CLI:** `npm install -g firebase-tools`
2. **Login:** `firebase login`
3. **Select project:** `firebase use <your-project-id>`
4. **Deploy rules:** `firebase deploy --only database`
   - Uses `firebase/database.rules.json` from repo root
5. **Verify:** Check Firebase Console → Realtime Database → Rules tab

**Note:** If Supabase is primary sync path, this can be deferred.

**Time Estimate:** 10 minutes
**Dependencies:** Firebase project access

---

### G6: Physical Dual-SIM QA
**Status:** ❌ BLOCKED — SIM attribution unverified on real hardware
**Priority:** HIGH
**Owner:** Founder/Builder (requires physical device)

**Exact Steps:**
1. **Obtain dual-SIM device** (DSDS or DSDA) — e.g., Pixel 7, Samsung Galaxy S23, Xiaomi 13
2. **Install debug APK:** `./gradlew installDebug`
3. **Test scenarios:**
   - [ ] SIM 1 receives bKash SMS → correct `slot=1` attribution
   - [ ] SIM 2 receives Nagad SMS → correct `slot=2` attribution
   - [ ] Single SIM device → `slot=0` (unknown) handled correctly
   - [ ] Project with `slot=1` only receives SIM 1 SMS
   - [ ] Project with `slot=2` only receives SIM 2 SMS
   - [ ] Project with `slot=0` receives both SIMs
   - [ ] Background execution survives Doze mode (30+ min screen off)
   - [ ] Background execution survives App Standby
   - [ ] Battery optimization exemption works (Xiaomi/Samsung/OEM specific)
   - [ ] Foreground service stays alive (KeepAliveService)
   - [ ] SMS_RECEIVED broadcast received + READ_SMS fallback works
   - [ ] End-to-end: Real payment SMS → Parse → Route → Store → Sync → Server ACK

**Devices to Test (Priority):**
1. Pixel 7/8 (stock Android)
2. Samsung Galaxy S23/24 (One UI)
3. Xiaomi 13/14 (MIUI/HyperOS)
4. Vivo X100 (Funtouch OS)
5. Budget device (for memory/performance)

**Time Estimate:** 2-4 hours
**Dependencies:** Physical device access

---

## 🟡 DEFERRED (Phase 2/3 — Can Complete After Gates)

| Item | Phase | Description |
|------|-------|-------------|
| Module G: Notification Center | Phase 2 | Security event notifications (SEC-002) |
| Module K1/K18/K19: Diagnostics/Support Bundle | Phase 2 | Health monitor, diagnostic reports, support bundle |
| Crashlytics + Timber Logging | Phase 3 | Production crash reporting (SEC-005) |
| Module J: CSV/PDF Export | Phase 2 | Data portability, compliance |
| Module K1/K18/K19: Full Diagnostics | Phase 3 | Health monitor, diagnostic reports |
| Threat Model Documentation | Phase 5 | STRIDE analysis document |
| Privacy Policy | Phase 5 | Legal compliance |
| ADB Backup Verification | Phase 5 | Test `allowBackup=false` on device |

---

## Quick Reference: All Secrets Needed

| Secret | Source | Used By |
|--------|--------|---------|
| `KEYSTORE_PATH` | Release keystore file | CI signing |
| `STORE_PASSWORD` | Keystore creation | CI signing |
| `KEY_ALIAS` | Keystore creation | CI signing |
| `KEY_PASSWORD` | Keystore creation | CI signing |
| Supabase Service Role Key | Supabase Dashboard → Settings → API | CI PGlite tests |
| Firebase Project ID | Firebase Console | Firebase rules deploy |
| Key-Gen Platform URL | Your deployment | App project creation dialog |

---

## Execution Order Recommendation

```
Week 1 (Parallel):
├── G1: Certificate Pinning (10 min)          ← START HERE
├── G2: Supabase Migrations (30 min)          ← PARALLEL
├── G3: Release Keystore CI (5 min)           ← PARALLEL
├── G4: Key-Gen Deploy (1-2 hr)               ← PARALLEL
└── G5: Firebase Rules (10 min)               ← PARALLEL

Week 2:
└── G6: Physical Dual-SIM QA (2-4 hr)

Week 3 (After Gates Cleared):
├── Module G: Notification Center
├── Module K: Diagnostics/Support Bundle
└── Crashlytics Integration

Week 4:
├── Physical Dual-SIM QA (if not done)
├── End-to-End Live Transaction Verification
├── Compliance (Data Safety, Privacy Policy, Threat Model)
└── Staged Rollout Preparation
```

---

## Verification Commands

After completing each gate, verify:

```bash
# G1: Verify cert pinning
./gradlew assembleRelease
# Should NOT throw RELEASE_CERTIFICATE_NOT_CONFIGURED

# G2: Verify Supabase
curl -H "apikey: <service_role>" https://<project>.supabase.co/rest/v1/nexora_projects
# Should return 200 with RLS enforced

# G3: Verify CI signing
# Check GitHub Actions: "Verify Release Java Compilation & R8 Shrinking" passes

# G4: Verify Key-Gen
curl -X POST https://keygen.yourdomain.com/api/v1/reader/activate \
  -H "Content-Type: application/json" \
  -d '{"project_name":"Test","supabase_url":"https://...","reader_key":"TEST-KEY","device_id":"test"}'
# Should return 200 with project_id

# G5: Verify Firebase
# Firebase Console → Realtime Database → Rules → Shows your rules

# G6: Verify on device
# adb logcat | grep -E "slot|SimSlot|SyncWorker|SmsReceiver"
```

---

## Escalation Contacts

| Issue | Contact |
|-------|---------|
| Supabase deployment | Supabase Support / Dashboard |
| Firebase deployment | Firebase Support / Console |
| CI/CD secrets | GitHub Actions Settings / Repository Secrets |
| Key-Gen deployment | Reference repo README / DevOps |
| Physical device access | Founder/Builder |

---

## Sign-Off

| Gate | Completed | Date | Verified By |
|------|-----------|------|-------------|
| G1: Certificate Pinning | ☐ | | |
| G2: Supabase Migrations | ☐ | | |
| G3: Release Keystore | ☐ | | |
| G4: Key-Gen Platform | ☐ | | |
| G5: Firebase Rules | ☐ | | |
| G6: Physical Dual-SIM QA | ☐ | | |

**All gates must be ✅ before production release.**

---

**Checklist Version:** 1.0 (2026-12-19)  
**Next Review:** After G1-G3 completed