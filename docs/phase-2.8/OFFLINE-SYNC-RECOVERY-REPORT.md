# Offline Sync & Recovery Report — NexOra-SMS-Reader

---

## 1. Offline-First Architecture & Survivability

| Lifecycle Scenario | Mechanism in Source Code | Verified Outcome |
|---|---|---|
| **Offline Capture** | `SmsReceiver` + `SmsInbox` persist via `Store.add()` -> dual-backed AES-256-GCM (`sms_store.enc`) & Room `NexoraDatabase` v3 (`SmsEntity`) before attempting network I/O | `0` lost accepted payments when offline (`Phase24LifecycleAndSyncTest`, `Phase28ProductionCertificationTest`) |
| **Network Reconnect / Background Sync** | `SyncScheduler` schedules `WorkManager` `SyncWorker` with `NetworkType.CONNECTED` constraints + periodic fallback; `KeepAliveService` runs foreground `ContentObserver` + 20s sync flush | Automatic flush upon connectivity restoration |
| **Phone Reboot / App Restart** | `BootReceiver` (`BOOT_COMPLETED`) re-arms `KeepAliveService` & `SyncScheduler` when projects exist; `Projects.load()` restores encrypted `project_creds.enc` cleanly | Verified across simulated cache clears (`Projects.resetCacheForTesting()`) |
| **Interrupted Batch / Lost Ack** | Every record carries deterministic SHA-256 `idempotencyKey`. Missing acks set `SyncLifecycle.RETRY_REQUIRED`; replay re-transmits identical `idempotencyKey`, and backend `DUPLICATE_SYNCED` marks `SYNC_UPLOADED` and runs raw-body cleanup | Verified (`Phase28ProductionCertificationTest.offlineQueueRetryIdempotencyDeletionQuarantineAndMultilingualRtl`) |
| **Interrupted One-Time Key Activation** | Pending recovery UUID (`pending_activation_nonces_v1`) persists across HTTP `504`/socket drops and replays identically (`p_recovery_proof`), recovering `activated=true, recovered=true` cleanly | Verified (`Phase28ProductionCertificationTest.concurrentActivationAndLostResponseNonceRecovery`) |
| **Project Deletion vs App Close** | Closing the app leaves projects & encrypted queues intact; deleting a project permanently quarantines items (`DELETED_PROJECT`) and preserves `consumed_reader_key_hashes_v1` | Verified |

---

## 2. Recovery Boundary Notes
- `WorkManager` immediate constraints and `Store` durability are verified in Robolectric JVM tests. Multi-hour OEM Doze / vendor battery-killer testing (`Xiaomi`/`Infinix`/`Tecno`/`Samsung` background restrictions) requires physical-device acceptance QA (`PHYSICAL-DEVICE-ACCEPTANCE.md`).
