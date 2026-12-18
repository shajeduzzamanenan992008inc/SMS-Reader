# Offline-First SMS Storage & Encryption Architecture

**Design Guarantee:** Incoming SMS messages are captured, encrypted, deduplicated, and stored persistently on-device via Room + AES-256-GCM before any network attempt. No SMS is dropped due to offline connectivity, app closure, process kill, or reboot.

---

## 1. Dual-Layer Encrypted Persistence

`Store.java` coordinates two synchronized storage planes backed by the same `CryptoEngine` (`AndroidKeyStoreCipher` using Android Keystore AES-256-GCM in production; `EphemeralTestEngine` in JVM Robolectric tests):

| Layer | File / Schema | Role |
|---|---|---|
| **Room Relational Queue (`NexoraDatabase`, version `1`)** | `sms_records` & `deleted_project_tombstones` tables (`app/schemas/com.omega.nexora.NexoraDatabase/1.json`) | Unbounded capacity queue (removes legacy 50-item cap), indexed lookups by `sync_state`, `lifecycle_state`, `owner_project_id`, `trx`, and unique `idempotency_key`. Sensitive fields (`address`, `body`, `from`) are stored inside AES-256-GCM authenticated ciphertext (`encrypted_envelope`, AAD `nexora:room_sms_row:v1`). |
| **Authenticated Vault File (`sms_store.enc`)** | `files/sms_store.enc` (written via `.tmp` + `fsync` + atomic rename + read-back verification) | Whole-store AES-256-GCM seal (`nexora:sms_store:v2`). If tampered/corrupted, `Store.isIntegrityFailed()` flips `true` and blocks sync uploads rather than failing open to plaintext. If `sms_store.enc` is missing while Room rows exist, `Store.load` transparently reconstructs it from Room's encrypted envelopes. |

- **Legacy Plaintext Migration**: If legacy `sms_store.json` exists without `sms_store.enc`, `Store.load` migrates and verifies records into `sms_store.enc` + Room, then deletes `sms_store.json`.
- **Zero Cleartext Backups**: `AndroidManifest.xml` enforces `android:allowBackup="false"`.

---

## 2. Deterministic Idempotency & Deduplication

- Every `Sms` calculates a deterministic SHA-256 `idempotencyKey` (`Sms.computeIdempotencyKey`):
  - **Payment SMS (`!trx.isEmpty()`)**: `sha256(ownerProjectId + "|" + method.toLowerCase(US) + "|" + trx.trim() + "|" + format("%.2f", amount) + "|" + time)`
  - **General Non-Payment SMS**: `sha256(ownerProjectId + "|" + address + "|" + time + "|" + sha256Short(body))`
- `Store.add` deduplicates both by `trx` (for payment credits) and `idempotencyKey` (plus 120-second same-sender/body window for non-Trx alerts), preventing duplicate capture between live `SmsReceiver` broadcasts and `SmsInbox` periodic catch-up scans.
- `NexoraDatabase` enforces `CREATE UNIQUE INDEX index_sms_records_idempotency_key ON sms_records(idempotency_key)`.

---

## 3. Explicit Offline-First Lifecycle State Machine

`Sms.SyncLifecycle` tracks every message unambiguously:

| Lifecycle State | Meaning | Enters Upload Queue? |
|---|---|---|
| `RECEIVED` | Initial intake prior to queue dispatch | YES (via `SYNC_PENDING`) |
| `PENDING` | Assigned to 1 valid `ownerProjectId` (`OwnershipState.ASSIGNED`) awaiting network/sync | **YES** |
| `SYNCING` | Claimed by active `Sync.syncAuthorizedProject` / batch RPC in flight | Transient |
| `SYNCED` | Uploaded and acknowledged by backend (`SYNC_UPLOADED` or `SYNC_USED`) | **NO** |
| `RETRY_REQUIRED` | Transient `IOException` / `5xx` / missing partial batch ack; retained locally with incremented `retryCount` | **YES** |
| `FAILED` | Terminal server rejection (`INVALID_RECORD`, `FORBIDDEN_FIELD`, HTTP `400`/`404`/`422`) | **NO** |
| `BLOCKED` | OTP/PIN/Auth message (`CAT_SENSITIVE_BLOCKED`) or auth-blocked | **NO** |
| `UNASSIGNED` | Non-payment general SMS (`CAT_GENERAL_ELIGIBLE`) or no matching project | **NO** |
| `AMBIGUOUS` | `> 1` matching project (`AMBIGUOUS`) or unverified multi-target legacy record (`LEGACY_UNVERIFIED`) | **NO** |
| `DELETED_PROJECT` | Quarantined by `Store.quarantineDeletedProject` when owning project is deleted | **NO** |

Live counters are surfaced on the Home dashboard (`tvDbStatsSummary`, `tvDbStatsQueue`) backed directly by `Store.stats(ctx)`.
