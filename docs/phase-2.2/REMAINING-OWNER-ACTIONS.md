# REMAINING OWNER ACTIONS BEFORE PRODUCTION RELEASE

NexOra-SMS-Reader is **NOT production-release ready** until the repository owner completes the following external infrastructure, signing, and verification actions:

1. **Provision Real Upload Keystore & Configure GitHub Secrets:**
   - Generate or locate your real Google Play upload keystore (`upload-keystore.jks`).
   - Add GitHub repository Actions secrets in `shajeduzzamanenan992008inc/SMS-Reader`:
     - `ANDROID_UPLOAD_KEYSTORE_BASE64`
     - `ANDROID_UPLOAD_STORE_PASSWORD`
     - `ANDROID_UPLOAD_KEY_ALIAS`
     - `ANDROID_UPLOAD_KEY_PASSWORD`
2. **Pin Production Signing Certificate in `Brand.java`:**
   - Extract the SHA-256 certificate fingerprint (64 lowercase hex chars, no colons) from the production upload/signing certificate.
   - Replace `private static final String CERT = "";` in `app/src/main/java/com/omega/nexora/Brand.java` with that production SHA-256 before building a production release.
3. **Deploy Authenticated Project-Scoped Backend & Activation Service:**
   - Deploy Firebase RTDB rules (`firebase/database.rules.json`) and/or Supabase schema (`supabase/migrations/`) in your production backend project.
   - Implement trusted backend authentication (Firebase Auth ID token / Google Sign-In / Admin owner provisioning via `firebase/bootstrap/provisionProjectOwner.mjs`) that issues `backendProjectId` + `authToken` to authorized reader sessions. Until deployed, reader activation fails closed with `ACTIVATION_CONTRACT_BLOCKED` and sync fails closed with `SYNC_AUTHORIZATION_BLOCKED`.
4. **Push Local Workspace to GitHub & Re-Run CI / Release Workflows:**
   - Commit and push the verified local workspace changes (`docs/`, `app/`, `firebase/`, `supabase/`, `scripts/`, `.github/`) from an authorized Git checkout to `shajeduzzamanenan992008inc/SMS-Reader` `main`.
   - Re-run **Android CI** and **Android Signed Release Build** and inspect real run logs (remote run `50025679343` could not be retrieved from the container).
5. **Physical Dual-SIM Hardware & Play Console Pre-Launch QA:**
   - Test incoming bKash / Nagad / Rocket SMS attribution on real Dual-SIM devices (SIM 1, SIM 2, OEM background/autostart policies across Xiaomi/Oppo/Vivo/Samsung/Infinix), verify Bengali/English UI rendering visually, and run Google Play internal test track checks.
