# Reader Key Strict One-Time Lifecycle

**Core Contract:** A Reader Key is consumed **at most once** during initial Project creation/activation, permanently marked `USED` on the backend, and never required again across app restarts, offline queueing, or automatic sync.

---

## 1. Operation Matrix

| Operation | Reader Key Required? | Local Behavior | Backend Behavior |
|---|---|---|---|
| **First Project creation / activation** | **YES** | Validates key format (`[A-Za-z0-9_-]{4,64}`), checks local consumed fingerprint ledger, attaches persisted `pending_activation_nonces_v1` proof, calls `activateOneTimeProject`. | Supabase `consume_nexora_reader_key(p_reader_key, p_device_id, p_recovery_proof)` atomically transitions `UNUSED -> USED` inside PostgreSQL transaction. |
| **Application close / process kill / restart** | **NO** | `Projects.all(ctx)` restores Project from `projects_meta_v2` + AES-256-GCM `project_creds.enc` (`authToken`, `backendProjectId`, `keyFingerprint`, `activationNonce`). | No re-consumption call is made. |
| **SMS reception & offline storage** | **NO** | `SmsReceiver` -> `Sync.handle` / `Sync.ingest` persists encrypted SMS in Room + `sms_store.enc`. | N/A (works completely offline). |
| **Automatic / Manual Sync (`SyncWorker` / `Sync.flush`)** | **NO** | Uses project-scoped `authToken` + `backendProjectId`; never includes raw Reader Key in payment payloads (`ingest_nexora_payments_batch`). | Verifies `can_write_nexora_project(p_project_id)` & `active = true` without touching Reader Key. |
| **Project details / edit / deletion** | **NO** | Deleting a project writes local + Room tombstones, cancels WorkManager jobs, quarantines queued SMS (`DELETED_PROJECT`), and best-effort calls `deactivate_nexora_project`. | `deactivate_nexora_project` sets `active = false, deleted_at = now()`, revokes device installation, and **never** resets `nexora_reader_keys.status`. |
| **Reinstall / Clear Data + same Reader Key** | **NEW KEY REQUIRED** | Local state is wiped, so request hits backend. | `consume_nexora_reader_key` finds `status = 'USED'` with mismatched device/proof -> raises `23505 READER_KEY_ALREADY_USED` -> Android fails closed (`KEY_ALREADY_USED`). |

---

## 2. Atomic Consumption & Lost-Response Recovery

Implemented in `supabase/migrations/202612170005_nexora_one_time_reader_keys_and_batch_sync.sql`:

1. **Zero Client Table Writes**: `public.nexora_reader_keys` revokes all privileges from `PUBLIC` and `anon`, grants only `SELECT` (RLS-scoped to project members) to `authenticated`, and grants zero `INSERT`/`UPDATE`/`DELETE` table privileges.
2. **Atomic Conditional Transition**:
   ```sql
   UPDATE public.nexora_reader_keys k
   SET status = 'USED', consumed_at = now(), consumed_by_user_id = v_uid,
       consumed_device_id = v_clean_dev, recovery_proof_hash = v_proof_hash
   FROM public.nexora_projects p
   WHERE k.key_hash = v_key_hash
     AND k.status = 'UNUSED'
     AND k.project_id = p.id
     AND p.active = true AND p.deleted_at IS NULL
     AND public.can_write_nexora_project(k.project_id)
   RETURNING k.* INTO v_consumed;
   ```
   Under PostgreSQL row-level locking, two concurrent calls racing on the same `UNUSED` key cannot both match `status = 'UNUSED'`: one commits `USED`, and the second observes `USED` and throws `23505 READER_KEY_ALREADY_USED`.
3. **Pre-Consumption Errors Preserve `UNUSED`**: Format errors (`22023`), missing keys (`P0002`), permission denials (`42501`), or inactive targets (`PROJECT_INACTIVE_OR_DELETED`) exit without modifying `k.status`.
4. **Trigger Immutability**: `trg_nexora_reader_keys_no_reactivation` (`prevent_nexora_reader_key_reactivation()`) raises SQLSTATE `42501` on any attempt to revert `USED`/`REVOKED -> UNUSED` or mutate `consumed_at`, `consumed_by_user_id`, `consumed_device_id`, `key_hash`, or `project_id`.
5. **Idempotent Lost-Response Recovery**:
   - Before network transmission, `ReaderActivation` creates or loads a persistent nonce from `Projects.getOrCreatePendingActivationNonce(ctx, endpoint, keyFingerprint)`.
   - If the HTTP connection drops (`IOException`) or returns a transient `5xx`/`408`/`429`, the pending nonce stays persisted on device (`pending_activation_nonces_v1`), even across app restart.
   - On retry, `consume_nexora_reader_key` matches `consumed_by_user_id = auth.uid() AND consumed_device_id = p_device_id AND recovery_proof_hash = sha256(p_recovery_proof)` and returns `(activated=true, recovered=true)` **without** allowing a different user, device, or deleted project to reuse the key.
   - Once `activated=true` is received (or permanent rejection `409`/`404`/`REVOKED`/`PROJECT_INACTIVE` occurs), `Projects.clearPendingActivationNonce(...)` removes the pending nonce so deleted projects can never replay recovery.

---

## 3. Plaintext Key Minimization

- For Supabase Pooler/REST projects, `Project.key` is cleared (`""`) upon encrypted storage; only `keyFingerprint` (`sha256Hex`), masked `keyPrefix`, `backendProjectId`, `authToken`, and `activationNonce` are persisted inside AES-256-GCM encrypted `project_creds.enc` (`Projects.java`).
- `consume_nexora_reader_key` hashes `p_reader_key` with SHA-256 before table lookup so raw keys are never stored in `nexora_reader_keys`.
- Wait/Blockers for **Firebase RTDB** and **live end-user login token provisioning** are documented candidly in [`BACKEND-INTEGRATION-BLOCKERS.md`](./BACKEND-INTEGRATION-BLOCKERS.md).
