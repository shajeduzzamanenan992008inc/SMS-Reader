# Project Isolation & Deletion Lifecycle

**Core Guarantees:**
1. Every payment SMS belongs to **at most one** Project (`OwnershipState.ASSIGNED`).
2. Cross-project reads, writes, mutations, or deletions fail closed with `SecurityException` on Android and SQLSTATE `42501` under PostgreSQL RLS.
3. Deleting a Project stops its sync work, quarantines its unsynced queue, leaves sibling Projects untouched, and **never** restores its consumed one-time Reader Key.

---

## 1. Deterministic Single-Owner Routing (`ProjectRouter.java`)

Given an incoming credit SMS `(provider, simSlot)` and active non-deleted Projects:

- Each `Project.accepts(provider, smsSlot)` enforces:
  1. `p.active == true` and `!Projects.isDeleted(ctx, p.id)`
  2. Payment method matches (`p.methods` empty or comma-list contains `provider`)
  3. SIM slot matches: **If `p.slot != 0` (SIM-1 or SIM-2 bound), unknown SIM attribution (`smsSlot == 0`) is strictly rejected** (prevents silent leakage across dual-SIM setups).
- **Routing Outcome**:
  - `candidates.size() == 1`: `OwnershipState.ASSIGNED`, `ownerProjectId = sole.id`, `candidateCount = 1`.
  - `candidates.size() > 1`: `OwnershipState.AMBIGUOUS`, `ownerProjectId = ""`, `candidateCount = N` — quarantined in UI (`state_ambiguous`), **never** uploaded.
  - `candidates.isEmpty()`: `OwnershipState.UNASSIGNED`, `ownerProjectId = ""`, `candidateCount = 0` — **never** uploaded.

---

## 2. Project Deletion Cascade & Tombstones

When a user confirms deletion (`MainActivity.confirmDelete(p)` -> `Projects.remove(ctx, p.id)`):

1. **Immediate Local Tombstone (`Projects.markDeletedInternal`)**: Adds `p.id` to `deleted_project_tombstones_v1` in `Prefs` *before* removing the project or firing observers.
2. **Encrypted Store & Room Quarantine (`Store.quarantineDeletedProject`)**:
   - Upserts `ProjectTombstoneEntity(projectId, deletedAt, reason="PROJECT_DELETED")` into Room `deleted_project_tombstones`.
   - Transitions every SMS owned by `p.id` that is in `SYNC_PENDING` or `RECEIVED`/`PENDING`/`SYNCING`/`RETRY_REQUIRED` to `SyncLifecycle.DELETED_PROJECT` (`syncState = SYNC_AUTH_BLOCKED`).
   - Excluded permanently from `Sms.canEnterUploadQueue()`.
3. **WorkManager Cancellation (`SyncScheduler.cancelProjectWork`)**:
   - Cancels `uniqueProjectWorkName(p.id)` and `cancelAllWorkByTag(projectTag(p.id))`.
   - Cancels global/periodic queues only if zero active Projects remain (`!Projects.hasAny(ctx)`).
4. **Mid-Flight Sync Interruption (`Sync.java`)**:
   - `Sync.flushLocked`, `Sync.syncAuthorizedProject`, and `Sync.syncSupabaseProjectBatch` re-check `Projects.isDeleted(ctx, p.id)` before and after network requests; if deleted concurrently, `Store.quarantineDeletedProject` runs immediately and remaining sibling Projects in `flushLocked` continue unharmed.
5. **Consumed Reader Key Preservation & Optional Remote Deactivation**:
   - `Projects.recordConsumedReaderKey` remains intact in `consumed_reader_key_hashes_v1` locally.
   - `MainActivity.confirmDelete` dispatches a background best-effort daemon call to `deactivate_nexora_project(p_project_id)` for authenticated Supabase projects, setting `active = false, deleted_at = now()`, revoking installations, and leaving `nexora_reader_keys.status = 'USED'` permanently immutable.

---

## 3. Sibling Project Isolation Enforcement

- `Store.updateForOwner`, `Store.updateBatchForOwner`, `Store.deleteForOwner`, `Sms.markSyncingForOwner`, `Sms.markUploadedForOwner`, `Sms.markUsedForOwner`, `Sms.markRetryRequiredForOwner`, `Sms.markFailedForOwner`, and `Api.putProjectScopedPayment` / `putProjectScopedBatchSupabase` all verify `s.isAssignedTo(projectId)` and throw `SecurityException` on any cross-project mismatch.
- In PostgreSQL (`supabase/migrations/202611230001..202612170005`), `FORCE ROW LEVEL SECURITY`, `uq_nexora_payments_project_method_trx`, `uq_nexora_payments_project_idempotency`, and `enforce_nexora_payment_immutability` guarantee the same `trx` can exist independently in Project A and Project B while cross-project `SELECT`/`INSERT`/`UPDATE`/`DELETE` and `project_id` reassignment fail with SQLSTATE `42501`.
