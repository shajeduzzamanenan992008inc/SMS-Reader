# Project Isolation Report — NexOra-SMS-Reader

---

## 1. Single-Project Ownership Enforcement (`ProjectRouter`)

Every parsed payment enters `ProjectRouter.route(provider, smsSlot, eligibleProjects)`:
- Filters out inactive or deleted (`Projects.isDeleted`) projects.
- Checks `p.accepts(provider, smsSlot)`:
  - Provider filter (`p.methods`) must match (`""` = all, otherwise comma-separated subset).
  - SIM slot isolation: SIM-specific projects (`slot == 1` or `slot == 2`) **strictly reject unknown SIM attribution** (`smsSlot == 0`), preventing cross-SIM leakage on dual-SIM handsets.
- **Deterministic Routing Outcomes**:
  - `candidates == 1` -> **`ASSIGNED`** (`ownerProjectId = candidate.id`) -> eligible for scoped upload queue.
  - `candidates == 0` -> **`UNASSIGNED`** -> never uploaded (`canEnterUploadQueue() == false`).
  - `candidates > 1` -> **`AMBIGUOUS`** -> held locally (`canEnterUploadQueue() == false`), never duplicated or guessed across multiple projects.

---

## 2. Upload & Cross-Project Quarantine Boundaries
- **Independent Sync Loop (`Sync.flushLocked`)**: Evaluates `BackendAuthorization.evaluate(p)` and calls `syncAuthorizedProject(ctx, p, snapshot)` independently per project—an error, missing token, or revocation on Project A cannot halt Project B, and records owned by Project A (`s.isAssignedTo(p.id)`) are structurally excluded from Project B's snapshot filter & batch builder.
- **Defensive Cross-Project Guards**: Both `Api.putProjectScopedPayment()` and `Api.putProjectScopedBatchSupabase()` plus `Sms.markUploadedForOwner()` / `markRetryRequiredForOwner()` throw `SecurityException` on any `ownerProjectId` mismatch.
- **Project Deletion Quarantine**: `Projects.remove()` records a permanent tombstone in both `SharedPreferences` (`deleted_project_tombstones_v1`) and Room (`ProjectTombstoneEntity`), marks queued records `SyncLifecycle.DELETED_PROJECT` (`SYNC_AUTH_BLOCKED`), and cancels queued `WorkManager` jobs via `SyncScheduler.cancelProjectWork()`, preventing zombie uploads if deletion races an active sync worker.
