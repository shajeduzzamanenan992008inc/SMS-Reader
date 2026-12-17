# Physical Device & Android Emulator Visual QA Checklist (Phase 2.3.3)

**Current Visual Pixel QA Status:** **`DEVICE_VISUAL_QA_NOT_VERIFIED`**  
**Reason:** No physical Android device or running Android Emulator is attached in this headless container (`adb devices` returns an empty device list; `emulator` binary is absent).

Install `app/build/outputs/apk/debug/app-debug.apk` on a physical Android phone and/or Android Emulator (320dp compact width + 411dp standard width, Android 10/13/15/16) and execute every check below.

---

## 1. Visual, Glow & Background Verification (Dark & Light Themes)
- [ ] **Cold Startup Splash (4s):** Shield emblem pulses smoothly, progress bar sweeps `0% -> 100%`, `footerContainer` stays hidden during splash, and fades smoothly into `CosmicBackgroundView`.
- [ ] **CosmicBackgroundView:** Confirm gradient depth (`#060913 -> #0D1426` dark; soft ice mist light), smooth moving grid, ambient waves, twinkling stars, and subtle screen-change parallax shift when switching Home (`0.0`), Transactions (`0.5`), and Settings (`1.0`).
- [ ] **Touch Pass-Through:** Verify every button, ScrollView, ChipGroup, RecyclerView row, and TextInput works without touch blocking over `CosmicBackgroundView`.
- [ ] **Light/Dark Theme Readability:** Switch `Settings -> Appearance -> Theme` across `Dark`, `Light`, and `System Default`; confirm high text contrast on hero card, KPI cards, search box, chips, permission pills, and dialogs (`bg_glow_dialog`).
- [ ] **Tactile Press & Focus Glow:** Verify subtle scale press feedback on Onboarding CTA, Sync pill, Language pills, Settings rows, dynamic project rows, transaction rows, and AlertDialog buttons; verify cyan focus ring on Search & Project inputs.

## 2. Language, RTL & Script Rendering (Sampling Across All 30 Locales)
- [ ] **All 4 Language Entry Points:** Tap `btnLangLogin` (Onboarding), `btnLangHome` (Dashboard), `btnLangSms` (Transactions), and `rowLanguage` (Settings); verify all `>= 48dp` and filterable across 31 entries (`System Default` + 30 languages).
- [ ] **Compact 320dp Width Check:** Switch to verbose locales (`de`, `ru`, `ta`, `bn`) and verify `tvGreeting` wraps neatly (max 2 lines) without clipping `btnLangHome` or `btnSync`.
- [ ] **RTL Mirroring (`ar`, `ur`, `fa`, `ps`):** Verify bottom navigation, headers, cards, `BarChartView` day columns (reversed right-to-left), chevrons, and dialogs mirror properly while `TrxID`, amounts (`৳ 1,250.00`), DB URLs, and Reader Keys stay crisp LTR.
- [ ] **Non-Latin Typography & Footer Shaping:** Verify no tofu (`□`) appears anywhere in `bn`, `hi`, `ar`, `ur`, `zh-CN`, `zh-TW`, `ja`, `ko`, `ta`, `th`; verify `NexoraFooterSvgView` subtitle shows clean cursive ligatures in Arabic/Urdu and clean conjuncts in Bengali/Hindi.

## 3. Accessibility, Lifecycle & Shutdown
- [ ] **Reduce Motion (`Settings -> Appearance -> Reduce Motion`):** Toggle ON -> verify `CosmicBackgroundView`, `NexoraFooterSvgView`, hero border pulse, and status beacon freeze immediately, survive Activity recreation, and skip splash/shutdown delays.
- [ ] **Background/Pause Battery Check:** Press Home button and monitor `adb shell dumpsys gfxinfo com.omega.nexora` / profiler -> confirm background animators pause cleanly.
- [ ] **Exit / Graceful Shutdown (`btnShutdown`):** Tap `Exit App` -> confirm `NexoraFooterSvgView` hides *before* the 4-second shutdown drain runs and finishes the Activity cleanly.

## 4. Real Hardware SMS & Dual-SIM Checks (Physical Telephony Device Only)
- [ ] Grant `RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`, and `POST_NOTIFICATIONS`; disable battery optimization.
- [ ] Send test bKash/Nagad/Rocket credit SMS and OTP SMS on SIM 1 / SIM 2 -> verify credit SMS appears encrypted in Transactions while OTP/debit/promotional SMS is ignored cleanly.
