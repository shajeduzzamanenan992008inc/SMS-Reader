# Offline Storage, Automatic Sync & 8-Point Cleanup Verification

**Relevant Classes:** `Store.java`, `NexoraDatabase.java`, `SyncScheduler.java`, `SyncWorker.java`, `KeepAliveService.java`, `BootReceiver.java`, `LocalCleanupManager.java`, `Phase24LifecycleAndSyncTest.java`

---

## 1. Durable Offline-First Queue & Background Continuity

- Accepted payment transactions persist immediately to AES-256-GCM encrypted `sms_store.enc` and Room (`NexoraDatabase` v3 `sms_records`) with unique TrxID/provider deduplication and `SYNC_PENDING` / `SYNCING` / `RETRY_REQUIRED` / `FAILED` / `SYNCED` state tracking.
- **WorkManager + Network Constraint (`SyncScheduler` / `SyncWorker`):** Schedules network-connected `OneTimeWorkRequest` & periodic retries so offline payments automatically flush upon connectivity restoration or process restart.
- **Boot & Foreground Continuity (`BootReceiver` / `KeepAliveService`):** When keep-alive is enabled and at least one active project exists, `BootReceiver` restarts foreground monitoring after device reboot.

---

## 2. App Closure vs. Project Deletion

- Closing the app or OS process termination preserves active projects, encrypted credentials, offline pending queue, and sync cursor.
- Explicit Project Deletion records tombstones (`ProjectTombstoneEntity`), isolates/quarantines orphaned SMS records, wipes project credentials, and cleans remote/local scope cleanly without touching Android's system SMS Inbox.

---

## 3. Verified Payload Cleanup & Audit

- **`LocalCleanupManager` (8-Point Safe Cleanup):** Clears ONLY temporary local raw SMS payload strings on records that have already achieved server-confirmed `SYNCED` status, preserving structured financial records, offline history, remote records, and system SMS Inbox, and writes `CleanupAuditEntity` audit entries.
- Verified by `Phase24LifecycleAndSyncTest` (`5/5` passed) and `Phase25GapClosureTest` (`4/4` passed).
