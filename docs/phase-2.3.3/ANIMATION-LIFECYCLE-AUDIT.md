# Animation & Lifecycle Safety Audit (Phase 2.3.3)

**Scope:** Every continuous, transitional, and interactive animator across `CosmicBackgroundView`, `NexoraFooterSvgView`, `RingView`, `BarChartView`, `GlowStyleHelper`, `MotionHelper`, and `MainActivity`.

---

## 1. Animator Lifecycle Inventory

| Animator / Animation | Owner | Start Condition | Pause / Cancel Condition | Reduced Motion Behavior |
|---|---|---|---|---|
| **Infinite Cosmic Backdrop (`cosmicAnimator`, 24s)** | `CosmicBackgroundView` | `onAttachedToWindow()` + `onWindowVisibilityChanged(VISIBLE)` when `getVisibility() == VISIBLE` and `!isReducedMotion` | `onDetachedFromWindow()`, `onVisibilityChanged` (not `VISIBLE`), `onWindowVisibilityChanged` (not `VISIBLE`), `Prefs.setReducedMotion(true)` | Calls `stopMotion()`, cancels & nulls animator, renders static frame |
| **Screen Parallax Shift (`parallaxAnimator`, 380ms)** | `CosmicBackgroundView` | `setScreenOffset(...)` when offset delta >= 0.01 and attached | Replaced on next `setScreenOffset()`, cancelled in `stopMotion()` on detach/hide | Snaps `screenParallax = clamped` immediately |
| **Footer Canvas Waves & Orbit (`animator`, 15s)** | `NexoraFooterSvgView` | `onAttachedToWindow()` / visibility visible when `!isReducedMotion` | `onDetachedFromWindow()`, `onVisibilityChanged` / `onWindowVisibilityChanged` (non-visible), `Prefs.setReducedMotion(true)` | Cancels & nulls `animator`, static wave render |
| **Hero Border Glow Pulse (`heroPulseAnim`, 3400ms)** | `MainActivity` + `GlowStyleHelper` | `MainActivity.onResume()` -> `syncAmbientVisuals()` | `MainActivity.onPause()`, `MainActivity.onDestroy()`, `triggerShutdown()`, `Prefs.setReducedMotion(true)` | Restores static `R.drawable.bg_hero`, cancels animator |
| **Online Status Beacon (`beaconAnim`, 1400ms)** | `MainActivity` + `MotionHelper` | `renderHome()` when `online && !wasOnline` | `online == false`, `onPause()`, `onDestroy()`, `triggerShutdown()`, `Prefs.setReducedMotion(true)` | Resets scale `(1f, 1f)` and alpha `1f`, returns `null` |
| **Sync Button Rotation (`syncSpinAnim`, 900ms)** | `MainActivity` + `MotionHelper` | `syncAsync()` start | Sync thread completion callback on UI thread, `onPause()`, `onDestroy()`, `triggerShutdown()` | Resets `rotation = 0f`, skips spin |
| **Startup Splash & Progress (`4000ms` + `280ms`)** | `MotionHelper.playStartupAnimation` | Cold launch (`savedInstanceState == null`) | Completion runnable, `MainActivity.onDestroy()` via `MotionHelper.cancelSequence(...)` (cancels `Handler` callbacks + animators) | Hides `splashOverlay`, sets progress `100`, reveals `footerContainer` immediately |
| **Shutdown Drain (`4000ms` + `140ms`)** | `MotionHelper.playShutdownAnimation` | `triggerShutdown()` (Back on Home/Onboarding or Exit row) | Completion runnable (`finish()`), `MainActivity.onDestroy()` via `MotionHelper.cancelSequence(...)` | Hides footer & finishes immediately without delay |
| **Ring Gauge (`animator`, 420ms)** | `RingView` | `setPercent()` value change when attached | `onDetachedFromWindow()` cancels animator | Snaps `animatedPercent = targetPercent` |
| **Weekly Bar Chart (`animator`, 420ms)** | `BarChartView` | `setData()` array change when attached | `onDetachedFromWindow()` cancels & nulls animator | Snaps `animProgress = 1f` |
| **KPI Numeric Counters (`tag_counter_anim`, 420ms)** | `MotionHelper` | `animateIntCounter` / `animateAmountCounter` when attached and delta != 0 | Prior `ValueAnimator` cancelled via `R.id.tag_counter_anim` on next update | Sets final formatted text directly |
| **Page Reveal & Staggered Rows (200ms–300ms)** | `MotionHelper` | `showPage(..., true)`, `renderProjects()`, `emptyStateContainer` show | Cancels prior `ViewPropertyAnimator` before starting | Snaps `alpha = 1f`, `translationY = 0f`, `scale = 1f` |
| **Tactile Touch Scale (90ms/160ms) & Input Focus Scale** | `GlowStyleHelper` | Touch down/up/cancel; EditText focus change | Returns `false` from `OnTouchListener` (never blocks clicks); skipped when Reduced Motion active | Disabled when `MotionHelper.isReducedMotion(ctx)` is `true` |

---

## 2. Verification Summary

- Checked `MotionHelper.isReducedMotion(Context)`: checks `Prefs.reducedMotion(ctx)` first, then test override, then `Settings.Global.ANIMATOR_DURATION_SCALE <= 0f`.
- Verified `Phase232UiAndAnimationTest.cosmicBackgroundRespectsTouchPassThroughAndReducedMotionToggle` (confirms touch pass-through, background pause/resume, Settings `swReducedMotion` toggle, and destroy cleanup).
- Verified `Phase233AuditTest.footerSvgViewRespectsScriptSafeLetterSpacingAndCleansUpOnDetach` (confirms `NexoraFooterSvgView.isAnimating()` returns `false` after Activity `destroy()`).
- **Zero leaked `ValueAnimator` or `Handler` callbacks** remain active after `onPause`/`onDestroy` or view detach.
