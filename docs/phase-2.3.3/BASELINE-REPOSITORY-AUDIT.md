# Phase 2.3.3 Baseline Repository Audit

**Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`)  
**Package:** `com.omega.nexora`  
**Founder & Builder:** Shajeduzzaman Enan  
**Audit Method:** Strict read-only inspection of source files, XML layouts, drawables, fonts, 30 locale directories, Gradle configuration, CI workflows, and security scripts prior to Phase 2.3.3 repairs.

---

## 1. Environment, Git & Tooling Snapshot

| Check | Command | Observed Result |
|---|---|---|
| **Git Repository Metadata** | `git branch --show-current; git log -n 3 --oneline; git status --short --ignored` | `fatal: not a git repository` (`.git` is excluded in this AI Studio workspace snapshot; branch/commit history and dirty/untracked Git tracking could not be queried locally) |
| **GitHub CLI (`gh`)** | `which gh` | Not installed (`GITHUB_CI_NOT_VERIFIED` for live remote workflow run status) |
| **Android Emulator** | `which emulator` | Not installed |
| **ADB Device Bridge** | `adb devices` (`/opt/android/sdk/platform-tools/adb`) | Daemon reachable, **0** devices/emulators attached (`List of devices attached` empty -> `DEVICE_VISUAL_QA_NOT_VERIFIED`) |
| **JDK & Android SDK** | Container toolchain | OpenJDK 21 / Java 17 target compatibility, Android SDK 36, Gradle 9.3.1, AGP 9.1.1, Node 20 |
| **Forbidden Reference Dirs** | Workspace root check | `Reference/` and `NexOra-Database-key-Gen/` confirmed absent (also enforced by `scripts/security-gate.sh`) |

---

## 2. Codebase Inventory at Audit Start

| Layer | Count | Notes |
|---|---|---|
| **Production Java Classes** | `37` | `app/src/main/java/com/omega/nexora/*.java` |
| **Unit / Robolectric Test Classes** | `12` (expanded to `13` in Phase 2.3.3) | `app/src/test/java/com/omega/nexora/*.java` (`66` tests at baseline -> `70` tests after Phase 2.3.3) |
| **Layout XML Files** | `8` | `activity_main.xml`, `layout_login.xml`, `page_home.xml`, `page_sms.xml`, `page_settings.xml`, `dialog_project.xml`, `item_project.xml`, `item_sms.xml` |
| **Bundled Font Assets** | `2` | `app/src/main/res/font/orbitron.ttf`, `app/src/main/res/font/inter.ttf` |
| **Anim XML Resources** | `4` | `nexora_enter_fade_slide.xml`, `nexora_exit_fade.xml`, `nexora_dialog_enter.xml`, `nexora_dialog_exit.xml` |
| **Localization Directories** | `30` + default `values/` | `187` canonical translatable keys, `4` plurals blocks, `locales_config.xml` |
| **Design & Engineering Docs** | `82` existing (93 after Phase 2.3.3) | Including `docs/design-system/`, `docs/phase-2.3.2/`, `docs/phase-2.3.3/` |
| **Supabase / Firebase Config** | Checked-in rules & migrations | `firebase/database.rules.json`, `supabase/migrations/*.sql` |

---

## 3. Defects & Documentation Contradictions Identified at Baseline

Inspection of actual Java and XML sources against `docs/phase-2.3.2/*.md` uncovered the following concrete baseline issues:

1. **Per-Frame `LinearGradient` Allocations in `NexoraFooterSvgView.onDraw()` (`app/src/main/java/com/omega/nexora/NexoraFooterSvgView.java`)**: Allocated **5 new `LinearGradient` instances per animated frame** (shield border stroke, wordmark text shader, and 3 wave fill shaders) inside an infinite `15000ms` `ValueAnimator`. *(Fixed in Phase 2.3.3)*
2. **Per-Frame `LinearGradient` Allocation in `BarChartView.onDraw()` (`app/src/main/java/com/omega/nexora/BarChartView.java`)**: Allocated a new `LinearGradient` inside the draw loop for the today active bar on every animation frame. *(Fixed in Phase 2.3.3)*
3. **Per-Frame `Paint` Allocation in `NexoraTypography.canRenderCleanly()` (`app/src/main/java/com/omega/nexora/NexoraTypography.java`)**: Constructed `new Paint()` on every glyph check, including calls inside `RingView.onDraw` and `BarChartView.onDraw`. *(Fixed in Phase 2.3.3 via `ThreadLocal<Paint>`)*
4. **Canvas Subtitle `letterSpacing` Breaking Non-Latin Shaping (`NexoraFooterSvgView.java`)**: Applied `subPaint.setLetterSpacing(0.04f)` across all 30 locales, which can separate Arabic cursive ligatures (`ar`, `ur`, `fa`, `ps`) and Indic conjuncts (`bn`, `hi`, `ta`, etc.). *(Fixed in Phase 2.3.3: `0f` for non-Latin scripts)*
5. **`GlowStyleHelper.styleDialog(AlertDialog)` Typography & Button Gap (`GlowStyleHelper.java`)**: `styleDialog` only applied `bg_glow_dialog` to the dialog window, contradicting `docs/phase-2.3.2/TYPOGRAPHY-AND-FONT-REPORT.md` and `GLOW-EFFECT-IMPLEMENTATION.md`. Dialog titles (`alertTitle`), messages, and positive/negative buttons did not automatically receive `NexoraTypography`, `>= 48dp` button height enforcement, or press feedback. *(Fixed in Phase 2.3.3)*
6. **`NexoraTypography.applyNumericStat` Listener Stacking & Redundant Shader Creation (`NexoraTypography.java`)**: Did not track attached layout listeners via a View tag id. *(Fixed in Phase 2.3.3 via `STAT_LAYOUT_LISTENER` + `tag_stat_layout_listener` + `tag_stat_shader_key`)*
7. **Incomplete Settings Row Press Feedback (`MainActivity.java`)**: Omitted `GlowStyleHelper.attachPressFeedback` on `btnAddProject`, `btnAllPerm`, `btnSyncNow`, `btnClear`, `rowSms`, `rowBattery`, `rowNotif`, `rowKeep`, `rowAuto`, and dynamically inflated project rows in `renderProjects()`. *(Fixed in Phase 2.3.3)*
8. **Small-Screen Header Overflow Risk on Long Localized Greetings (`page_home.xml`, `page_sms.xml`)**: `tvGreeting` lacked `maxLines` / `autoSizeTextType`, and `page_sms.xml` title lacked `maxLines="2"`. *(Fixed in Phase 2.3.3)*
9. **Documentation vs Source Drift**:
   - `docs/phase-2.3.2/GLOW-EFFECT-IMPLEMENTATION.md` referenced non-existent method names (`applyHeroGlow`, `applyButtonGlow`, `applyIconGlow`, `applyGlowDividers`, `attachInputGlow`) and non-existent IDs (`cardOverview`, `cardLoginHero`) while claiming unused `bg_glow_button.xml` was bound on Onboarding/Dashboard buttons. *(Reconciled in Phase 2.3.3)*
   - `README.md` listed stale Java file counts (`33` main / `11` test instead of `37` / `13`) and Flowchart 11 claimed first launch selected `bn-BD` instead of matching system language (`system` -> English fallback). *(Reconciled in Phase 2.3.3)*
   - `about_text` displays `v1.1` while `app/build.gradle` sets `versionCode 1` / `versionName "1.0"` — preserved to avoid unrequested release version bumping and documented as a release metadata item.
