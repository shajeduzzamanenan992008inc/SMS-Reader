# Animation Specification — NexOra-SMS-Reader

All runtime UI motion is governed by `MotionHelper.java`, XML transitions under `app/src/main/res/anim/`, and custom Canvas animators in `RingView.java` and `BarChartView.java`.

## 1. Signature Motion Curve

- **Interpolator**: `PathInterpolator(0.16f, 1.0f, 0.3f, 1.0f)` (`cubic-bezier(0.16, 1, 0.3, 1)`), extracted directly from the `keySplines` easing in `assets/app-preview.svg`.
- **Character**: Fast initial acceleration with smooth, unhurried deceleration; zero rubber-band overshoot on operational data surfaces.

## 2. Motion Choreography Table

| Component | Implementation | Timing / Curve | Trigger & Lifecycle Safety |
|---|---|---|---|
| **Cold-Start Splash Overlay** | `MotionHelper.playSplashDismiss(splashOverlay, splashEmblem)` | `260ms` emblem scale (`0.92 -> 1.0`), `380ms` hold, `220ms` alpha fade-out (`1 -> 0`) -> `View.GONE` | Cold launch (`savedInstanceState == null`); overlay is `clickable="false"`, `focusable="false"` so touches are never blocked |
| **Tab / Screen Reveal** | `MotionHelper.animatePageReveal(view)` | `200ms` fade (`0.05 -> 1.0`) + `8dp` vertical slide (`8dp -> 0dp`), `easeOutExpo()` | Bottom navigation switch or login->main transition; cancels prior animation before restart |
| **Onboarding Emblem Pop** | `MotionHelper.animateEmblemPop(ivLoginLogo)` | `300ms` scale (`0.90 -> 1.0`) + alpha (`0 -> 1`), `easeOutExpo()` | First appearance of onboarding screen |
| **Project Row Entrance** | `MotionHelper.animateRowEntrance(row, index)` | `220ms` slide (`6dp -> 0dp`) + fade, `28ms` stagger per row capped at index `6` | When `projectList` re-renders after project signature changes |
| **Online Status Beacon Pulse** | `MotionHelper.startBeaconPulse(dotStatus)` | `1400ms` infinite loop: scale `1.0 -> 1.35 -> 1.0`, alpha `1.0 -> 0.55 -> 1.0` | Started only when `online == true`; cancelled deterministically in `onPause()` and on offline transition via `stopBeaconPulse()` |
| **Usage Rate Ring** | `RingView.setPercent(v)` (`ValueAnimator`) | `420ms` sweep interpolation with Cyan->Mint->Gold `SweepGradient`, `easeOutExpo()` | When percentage changes while attached to window; cancelled in `onDetachedFromWindow()` |
| **7-Day Volume Chart** | `BarChartView.setData(v, l)` (`ValueAnimator`) | `420ms` vertical bar growth (`0.25 -> 1.0`), `easeOutExpo()` | When weekly dataset changes while attached; cancelled in `onDetachedFromWindow()` |
| **Dialog Enter / Exit** | `anim/nexora_dialog_enter.xml`, `anim/nexora_dialog_exit.xml` | `180ms` scale (`0.95 -> 1.0`) + fade in; `140ms` scale (`1.0 -> 0.96`) + fade out | Material 3 AlertDialogs (`NxDialogAnimation`) |
| **Verification Loading** | `pbVerifying` in `dialog_project.xml` | Indeterminate cyan `ProgressBar` | Shown during async `ReaderActivation.verify(...)` network gate; hidden on completion/error |
| **Empty Inbox State** | `emptyStateContainer` in `page_sms.xml` | `MotionHelper.animatePageReveal(emptyStateContainer)` | Shown when filtered transaction list is empty |

## 3. Reduced Motion Support

`MotionHelper.isReducedMotion(Context)` checks `Settings.Global.ANIMATOR_DURATION_SCALE <= 0f` (with a deterministic `setReducedMotionForTesting(Boolean)` hook for JVM tests):
- Splash overlay transitions straight to `View.GONE` (`alpha = 0f`).
- Tab reveals, row entrances, and emblem pops snap cleanly to `alpha = 1f`, `translationY = 0f`, `scale = 1f`.
- `startBeaconPulse()` returns `null` and leaves the status dot static (`scale = 1f`, `alpha = 1f`).
- `RingView` and `BarChartView` jump directly to final target percent / full bar height without allocating `ValueAnimator` frames.
