# Backend Integration Blockers & Deployment Prerequisites

To preserve strict zero-trust security, clean 3-field UI constraints (`dialog_project.xml`), and non-modification of `NexOra-Database-key-Gen`, this audit documents **real integration blockers** transparently rather than substituting unsafe workarounds (`anon` bypasses, `service_role` keys in APK, or unauthenticated public database writes).

---

## 1. Active Blockers

### Blocker 1 — End-User Sign-In / Authenticated JWT Session UI Not Yet Present
- **Impact**: On a live device where a user enters a Project Name, Supabase Pooler/REST URL, and Reader Key in the 3-field Add Project dialog (`MainActivity.showProjectDialog`), `backendProjectId` and `authToken` are empty (`""`), so `BackendAuthorization` and `ReaderActivation` intentionally fail closed with `ACTIVATION_CONTRACT_BLOCKED` (`err_auth_blocked`).
- **Why Not Bypassed**: Allowing `consume_nexora_reader_key` or `ingest_nexora_payments_batch` for `anon` (unauthenticated) callers, or embedding Supabase `service_role` credentials inside Android APK resources, would violate zero-trust RLS isolation and allow any attacker to enumerate or exhaust Reader Keys and inject fraudulent payments.
- **Resolution Path**: Add authenticated session onboarding (Supabase Auth / Google Sign-In -> user JWT stored in Keystore-backed session manager) prior to `MainActivity.showProjectDialog`, without adding extra fields to the Add Project dialog itself.

### Blocker 2 — `NexOra-Database-key-Gen` Key Hash Provisioning Into `public.nexora_reader_keys`
- **Impact**: Live Supabase environments only recognize Reader Keys whose SHA-256 hash (`encode(digest(convert_to(upper(btrim(key)), 'UTF8'), 'sha256'), 'hex')`) has been inserted into `public.nexora_reader_keys` with `status = 'UNUSED'` for a member's `project_id`. `NexOra-Database-key-Gen` is an external repository and was **not** modified in this task.
- **Resolution Path**: Update the external key-generation admin service (`NexOra-Database-key-Gen`) and deploy `supabase/migrations/202612170005_nexora_one_time_reader_keys_and_batch_sync.sql` against the live Supabase project before end-to-end production testing.

### Blocker 3 — Firebase RTDB Server-Side Atomic One-Time Key Consumption Missing
- **Impact**: `firebase/database.rules.json` intentionally sets `/projects/$projectId/readers/$readerKey/active/.write = false` for mobile clients. While `ReaderActivation.verify` rejects `status = "USED"` / `used = true` keys and `Projects.recordConsumedReaderKey` blocks same-device reuse locally across Project deletions, Firebase RTDB alone (without a Firebase Cloud Function / Admin SDK endpoint) cannot atomically flip `UNUSED -> USED` server-side across Clear Data or uninstall/reinstall.
- **Resolution Path**: Prefer the Supabase backend + migration `0005` (`consume_nexora_reader_key`), OR deploy a dedicated authenticated HTTPS Cloud Function in Firebase to perform an RTDB transaction transitioning `status: "UNUSED" -> "USED"` server-side.

### Blocker 4 — `ALL_ELIGIBLE_SMS` Non-Payment Messages Have No Remote Schema Table
- **Impact**: When the user explicitly consents to `ALL_ELIGIBLE_SMS`, `Sync.ingest` stores redacted general non-payment SMS locally (`OwnershipState.UNASSIGNED`, `SyncLifecycle.UNASSIGNED`) and quarantines OTP/PIN alerts (`SyncLifecycle.BLOCKED`). Neither Supabase `nexora_payments` nor Firebase `/projects/$projectId/payments/$trx` accepts non-financial general SMS rows.
- **Resolution Path**: Keeps non-payment & OTP text strictly offline and device-local unless a dedicated, consented non-payment backend table/endpoint is introduced later.

### Blocker 5 — Live Device, Live Supabase Cloud, & Release Cert Pinning
- **Impact**: No physical Android emulator/hardware (`adb devices` = 0), no live Supabase Cloud URL/JWT in container secrets, and `Brand.CERT` is unpinned (`""`) in debug source.
- **Resolution Path**: Configure `Brand.CERT` SHA-256 and CI signing secrets for release packaging, deploy migrations `0001`–`0005` to staging/production Supabase, and run physical dual-SIM / reboot / Clear-Data QA on real hardware.
