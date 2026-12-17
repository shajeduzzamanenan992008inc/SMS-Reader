# Phase 2.1 — Remaining Owner Actions

Before shipping production releases or publishing to GitHub `main`, the repository owner (Shajeduzzaman Enan) must complete the following out-of-band actions:

1. **Sync Workspace Changes to GitHub `main` (`shajeduzzamanenan992008inc/SMS-Reader`):**
   - Review all locally updated Java, resource, script, workflow, Firebase, Supabase, and documentation files (`docs/phase-2/`, `docs/phase-2.1/`, `docs/multilingual/`).
   - Ensure `.env`, keystores (`*.jks`, `*.keystore`), `google-services.json`, `Reference/`, and `NexOra-Database-key-Gen/` remain **excluded** via `.gitignore`.
   - Commit and push to `main` so GitHub reflects Phase 2 + Phase 2.1 + Multilingual.

2. **Configure Production Release Certificate Pinning (`Brand.java`):**
   - Compute the lowercase SHA-256 hex fingerprint (no colons) of your real production upload/release signing certificate.
   - Set `private static final String CERT = "<sha256>";` in `app/src/main/java/com/omega/nexora/Brand.java`.
   - Until `CERT` is set, non-debuggable release builds fail closed intentionally with `RELEASE_CERTIFICATE_NOT_CONFIGURED`.

3. **Configure GitHub Actions Release Signing Secrets:**
   - Provide your upload keystore (base64), keystore password, key alias, and key password in GitHub Repository Secrets so `.github/workflows/android-release.yml` can sign release AAB/APK builds and verify them using `scripts/verify-release-signing.sh` without `--allow-debug`.

4. **Deploy & Provision Production Backend Contracts:**
   - Deploy `firebase/` RTDB rules and `supabase/` SQL migrations to your live Firebase / Supabase projects.
   - Issue authenticated project-scoped tokens/IDs (`backendProjectId` + `authToken`) per merchant/reader. Until a project carries authenticated scoped credentials, uploads fail closed cleanly with `SYNC_AUTHORIZATION_BLOCKED`.

5. **Physical Dual-SIM Hardware QA:**
   - Install a release-signed build on physical OEM Android hardware (Xiaomi/Samsung/Oppo/Infinix/Vivo) to verify Dual-SIM slot attribution (`SimSlot`), background battery/autostart survival (`KeepAliveService`), Bengali SMS delivery from real MFS shortcodes (`bKash`, `Nagad`, `16216`), and Bengali font rendering on OEM skins.
