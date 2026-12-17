# Phase 2.3 — Unverified Items & Owner Actions

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. Explicitly Unverified Items (`NOT VERIFIED`)

1. **Emulator / Physical Device Visual QA (`0%` executed in container):**
   - Container environment provides no ADB or Android Emulator. Screenshots, visual text-truncation inspection, dark/light contrast, multi-line chip/button wrapping, and Noto font glyph rendering across all 30 languages remain **`NOT VERIFIED`**.
2. **Real Device Dual-SIM & Broadcast/Service Stress:**
   - Physical Dual-SIM `SubscriptionManager` slot attribution, aggressive OEM battery-killer keep-alive notification behavior (`Xiaomi`/`Oppo`/`Vivo`/`Infinix`/`Samsung`), and Android 13+ system per-app language switcher (`Settings > Apps > App languages`) remain **`NOT VERIFIED`** on live hardware.
3. **TalkBack Runtime Traversal:**
   - Automated DOM & XML `contentDescription` checks passed, but interactive TalkBack screen-reader announcements remain **`NOT VERIFIED`** on device.
4. **Native-Speaker Linguistic Review:**
   - All 30 translations pass structural, placeholder, plural, and non-English leakage automation, but editorial tone and regional banking phrasing for the 28 newly added languages should receive native-speaker review before public Play Store launch.
5. **Signed Release Build (`assembleRelease` / R8):**
   - `compileReleaseJavaWithJavac` succeeded, while `assembleRelease` failed closed as designed (`RELEASE_SIGNING_NOT_CONFIGURED`). R8 shrinking/obfuscation on the final signed APK/AAB has not yet run without production signing credentials.

---

## 2. Owner Actions Required Before Production Release

1. **Run Visual QA on Emulator / Test Devices:** Install `app-debug.apk` via `adb` and inspect all 4 screens, dialogs, and notifications across LTR, RTL (`ar`, `ur`, `fa`, `ps`), CJK, Indic, and SE Asian locales, including large font scales.
2. **Configure Production Release Signing & Certificate Pinning:**
   - Supply `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` via CI secrets/environment variables.
   - Populate `Brand.CERT` in `Brand.java` with the uppercase SHA-256 certificate fingerprint of the official release keystore (never ship with `Brand.CERT = ""` or debug certs).
3. **Verify Live Production Backend Ingestion:** Provision authenticated project-scoped `backendProjectId` and `authToken` session flow against live Firebase RTDB / Supabase deployments (`firebase/database.rules.json` and Supabase SQL migrations).
4. **Repository Sync / GitHub:** Workspace has no `.git` metadata (`NO_GIT_DIR_IN_WORKSPACE`); review, commit, and push finalized Phase 2.3 changes cleanly to the target GitHub repository (`shajeduzzamanenan992008inc/SMS-Reader`).
