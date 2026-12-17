# Phase 2 Single-Project SMS Ownership

## Problem Resolved
Prior behavior in `Sync.java`, `Sms.java`, and `Project.java` routed one incoming SMS to every matching project (`Sms.targets`), allowed unknown SIM attribution (`slot == 0`) to match SIM-specific projects, and copied transactions and `used`/`usedBy` flags across projects.

## Single-Owner Model Implemented
1. **`Sms.OwnershipState` (`Sms.java`):**
   - `ASSIGNED`: Exactly one matching eligible active project (`ownerProjectId` required non-empty; invariant fails closed to `LEGACY_UNVERIFIED` if empty).
   - `UNASSIGNED`: Zero matching eligible projects; blocked from upload queue.
   - `AMBIGUOUS`: Two or more matching eligible projects (`candidateCount >= 2`); blocked from upload queue until resolved.
   - `LEGACY_UNVERIFIED`: Legacy records migrated from multi-target `targets`, legacy cross-blocked state (`3`), or unverified pending state (`0`); blocked from upload queue.
2. **Deterministic Router (`ProjectRouter.java`):**
   - `ProjectRouter.route(provider, smsSlot, projects)` grants `ASSIGNED` if and only if `matches.size() == 1`.
3. **Strict SIM Isolation (`Project.accepts()`):**
   - Replaced `if (slot != 0 && smsSlot != 0 && smsSlot != slot) return false;` with `if (slot != 0 && smsSlot != slot) return false;`. Unknown SIM (`0`) never matches SIM 1 (`1`) or SIM 2 (`2`) projects.
4. **Queue Gate (`Sms.canEnterUploadQueue()`):**
   - Returns `true` only when `isPayment() && ownershipState == ASSIGNED && !ownerProjectId.isEmpty() && syncState == SYNC_PENDING`.

## Verification Status

- **Implemented:** `Sms.java`, `ProjectRouter.java`, `Project.java`, `Sync.java`, `SmsAdapter.java`, `MainActivity.java`.
- **Locally tested:** `OwnershipAndIsolationTest` (7/7), `SyncAuthorizationAndHttpSentinelTest` (3/3), `EncryptedStorageAndCredentialsRobolectricTest` (7/7).
- **GitHub CI verified:** Pending remote CI run.
- **Backend emulator verified:** Firebase RTDB Emulator & PGlite PostgreSQL project-scoped uniqueness & RLS verified.
- **Production verified:** Not verified.
- **Physical device verified:** Not verified on dual-SIM handset hardware.
- **Owner action required:** Verify Dual-SIM `SubscriptionManager` slot attribution across physical target handsets; resolve any `LEGACY_UNVERIFIED` or `AMBIGUOUS` local records cleanly.
