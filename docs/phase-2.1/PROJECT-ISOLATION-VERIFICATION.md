# Phase 2.1 — Strict Single-Project Ownership & Cross-Project Isolation Verification

## 1. Local Implementation Verified
- **Single-Owner Model (`Sms.java` & `ProjectRouter.java`):**
  - `Sms.targets` multi-project list has been eliminated and replaced with `OwnershipState` (`ASSIGNED`, `UNASSIGNED`, `AMBIGUOUS`, `LEGACY_UNVERIFIED`), `ownerProjectId`, and `candidateCount`.
  - `ProjectRouter.route(method, slot, projects)`:
    - `1` active eligible project match -> `ASSIGNED` with exact `ownerProjectId`.
    - `0` matches -> `UNASSIGNED` (never queued).
    - `> 1` matches -> `AMBIGUOUS` (never queued, prevents accidental multi-project fanout).
- **Strict SIM Filtering (`Project.accepts`):**
  - `if (slot != 0 && smsSlot != slot) return false;`
  - Unknown SIM attribution (`smsSlot == 0`) **never** matches SIM-specific (`slot == 1` or `slot == 2`) projects (`security-gate.sh` enforces absence of `slot != 0 && smsSlot != 0`).
- **Zero Cross-Project Side Effects (`Sync.java` & `Store.java` & `Api.java`):**
  - `crossBlock()`, `"other-project"`, and `/sms_inbox/` active writes are completely removed.
  - `Sync.syncAuthorizedProject(ctx, p, snapshot)` uploads **only** SMS where `s.isAssignedTo(p.id) && s.canEnterUploadQueue()`.
  - `Store.updateForOwner(ctx, smsId, p.id, ...)` rejects cross-project mutations if `ownerProjectId` does not match `p.id`.
  - `used` status reconciliation queries strictly `projects/{backendProjectId}/payments/{trx}/used` and updates only the owning SMS record.

## 2. Local Automated & Emulator Test Evidence
- **`OwnershipAndIsolationTest` (7/7 passed):**
  - Proves 1 match -> `ASSIGNED`, 0 -> `UNASSIGNED`, >=2 -> `AMBIGUOUS`.
  - Proves `smsSlot == 0` fails closed for SIM-1 and SIM-2 projects.
  - Proves legacy multi-target SMS records migrate strictly to `LEGACY_UNVERIFIED` without guessing owners.
  - Proves `Store.updateForOwner` blocks cross-project mutations.
- **`SyncAuthorizationAndHttpSentinelTest` (3/3 passed):** HTTP sentinel proves authorized `alpha` sync emits zero writes targeting `beta`, zero `beta` SMS leaks, and leaves `beta` SMS untouched.
- **Firebase RTDB Emulator (`run-firebase-emulator-ci.sh`, 33 assertions) & PGlite PostgreSQL 19.0 (`test-supabase-pglite.mjs`):** Enforce server-side single-project scoping, immutable `payments`, and `quarantined` status separation.

## 3. Verification Boundaries
- **Verified locally:** Unit/Robolectric isolation tests, HTTP sentinel tests, Firebase RTDB emulator rules, PostgreSQL RLS/constraints.
- **Not verified here:** Dual-SIM hardware slot extraction (`SubscriptionManager` behavior varies by physical OEM firmware; `SimSlot.java` unit/physical SIM hardware behavior cannot be tested without real SIM cards).
