# Owner Action Checklist — NexOra-SMS-Reader (External Production Gates)

Every code, test, security, database migration, localization, and R8 compilation check inside `SMS-Reader` is complete. Complete these external owner steps to move from `IMPLEMENTATION COMPLETE — EXTERNAL ACCEPTANCE PENDING` to **Live 100% Production Sign-Off**:

1. **Pin Production Release Certificate (`Brand.CERT`) & Upload Keystore**:
   - Generate or locate the NexOra release upload keystore (`upload` alias).
   - Extract SHA-256 fingerprint (`keytool -list -v`) and set it in `app/src/main/java/com/omega/nexora/Brand.java` (`CERT`).
   - Add GitHub Actions secrets (`KEYSTORE_B64`, `KEY_ALIAS`, `STORE_PASSWORD`, `KEY_PASSWORD`) and wire release signing in `app/build.gradle` before running `.github/workflows/android-release.yml`.
2. **Deploy Backend Migrations & Rules**:
   - Apply Supabase migrations `0001`–`0007` (`supabase/migrations/`) to production Supabase project.
   - Deploy `firebase/database.rules.json` if using Firebase RTDB projects.
3. **Optional `NexOra-Database-key-Gen` Upstream Patch (Owner Approval Required)**:
   - Update `NexOra-Database-key-Gen` `backend/services/project_service.py` `activate_reader` / `reader_status` to optionally store and return `reader_name` so custom reader labels display natively without `"Not configured on server"`.
4. **Execute Live E2E & Remote GitHub Actions CI**:
   - Commit & push `SMS-Reader` `main` to GitHub and verify green `android-ci.yml` + `android-release.yml` runs.
   - Verify live `/api/v1/reader/activate`, `/api/v1/access/authenticate`, `/api/v1/reader/heartbeat`, `/api/v1/reader/status`, and Supabase batch sync against live hosted endpoints.
5. **Run Physical Dual-SIM Hardware QA**:
   - Complete the protocol in `docs/phase-2.8/PHYSICAL-DEVICE-ACCEPTANCE.md` on target OEM devices.
