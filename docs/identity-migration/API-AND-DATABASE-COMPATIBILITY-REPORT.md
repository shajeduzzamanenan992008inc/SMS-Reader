# API and Database Compatibility Report

The identity migration changed no external API or database contract.

## Unchanged Contracts Reviewed

- Firebase RTDB paths in `Api.java` / `Sync.java`:
  - `readers/{key}/active`
  - `readers/{key}/lastSeen`
  - `sms_inbox/{trx}` (conditional PUT with `If-Match: null_etag`)
  - `sms_inbox/{trx}/used` and `sms_inbox/{trx}/usedBy`
- Upload JSON payload keys: `method`, `amount`, `sender`, `time`, `receivedAt`, `used`, `trx`.
- Reader Key validation flow and key format.
- Local storage contracts: `sms_store.json`, JSON fields of `Sms` (`id`, `address`, `body`, `time`, `method`, `trx`, `amount`, `from`, `slot`, `targets`) and `Project` (`id`, `name`, `dbUrl`, `key`, `slot`, `methods`, `active`, `lastOk`, `lastError`).
- Security checks in `Sync.java`: Reader active check, cross-project duplicate blocking, no raw SMS body upload.
- Firebase rules: `firebase/database.rules.json` untouched except none needed (no identity string inside).
- Supabase migrations: filenames and SQL identifiers untouched. Comments `OMEGA NEXORA` → `NexOra` only.
- `scripts/validate-supabase-migrations.mjs`: passed — `ALL SUPABASE MIGRATION INVARIANTS & 14 POLICY TESTS PASSED (STATIC/SIMULATED)` (exit 0).
- `scripts/validate-firebase-rules.mjs`: passed — `ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED` (exit 0).

## Internal Identifier Changes

| Identifier | Old | New | Compatibility Note |
| --- | --- | --- | --- |
| Android applicationId / namespace | `com.ishan.sms` | `com.omega.nexora` | Required by the task. New app install; old package private data cannot be read by the new package. |
| SharedPreferences file | `ishan_sms` | `nexora_sms` | Same rationale as above. |
| Notification channel id | `ishan_sms` | `nexora_sms` | Cosmetic channel recreation; no backend impact. |
| Brand AES salt/credit | `ISHAN::...` / `Powered by Ishan` | `NEXORA::...` / `Powered by Shajeduzzaman Enan` | Re-encrypted for the new package name. Integrity check and optional cert pinning preserved. |

## Risk

No API endpoint, Firebase node, JSON key, SQL schema, table/column, function or RLS policy was renamed.
