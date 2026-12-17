# Phase 2.3.2 Background Effects Report

**Repository:** `shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`)  
**Package:** `com.omega.nexora`  

---

## 1. Unified Background Engine (`CosmicBackgroundView.java`)

`CosmicBackgroundView` sits behind all screens inside `activity_main.xml` (`R.id.cosmicBackground`), backed by `bg_cosmic_scrim.xml` to ensure optimal text contrast across every card and overlay.

### Layered Cosmic Visual Pipeline (`onDraw`)
1. **Slow-Moving Cosmic Gradient**: `LinearGradient` (`#060913` -> `#0D1426` in Dark mode; `#EEF5FA` -> `#DFEEF7` in Light mode) drawn at zero per-frame allocations.
2. **Soft Radial Light Orbs**: Three cached `RadialGradient` shaders (`#00E5FF` electric cyan, `#4D7CFF` neon blue, `#9B5CFF` purple accent) translated smoothly across orbital paths without re-allocating shader objects during animation frames.
3. **Subtle Moving Perspective Grid**: Crisp `0.75dp` geometric coordinate lines translating gently across the backdrop and shifting subtly with navigation parallax.
4. **Ambient Energy Waves**: Dual sine-wave paths (`Path.reset()` reused per frame) glowing in electric cyan and aqua (`#00FFD1`).
5. **Twinkling Cosmic Stars**: 18 fixed-seed star nodes modulating alpha gently (`0.42`–`1.0`) out of phase to avoid distracting screen flashing.
6. **Floating Micro-Particles**: 10 upward-drifting cyan, aqua, and blue luminous particles with soft fade-in/fade-out edges.
7. **Screen-Change Parallax**: `CosmicBackgroundView.setScreenOffset(float)` transitions smoothly over `380ms` (`0.0f` Onboarding/Home -> `0.5f` Transactions -> `1.0f` Settings).

---

## 2. Touch Pass-Through & Readability Guarantees

- `setClickable(false)` and `setFocusable(false)` initialized at construction.
- `setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO)` prevents TalkBack noise.
- `onTouchEvent(MotionEvent)` explicitly returns `false` so zero gestures, scrolls, or taps are ever intercepted.
- `bg_cosmic_scrim.xml` applies a translucent protective vignette above `CosmicBackgroundView` and below interactive content so foreground typography retains high WCAG readability in both Dark and Light modes.

---

## 3. Lifecycle & Performance Discipline

- Shaders are built only inside `rebuildShaders(w, h)` on `onSizeChanged` or theme changes (`isDark != cachedDark`), never inside `onDraw()`.
- Animation runs via a single 24-second `ValueAnimator` (`LinearInterpolator`) paused automatically when `onWindowVisibilityChanged(GONE)`, `onVisibilityChanged`, `onDetachedFromWindow()`, or Reduced Motion activates.
- Verified by `Phase232UiAndAnimationTest.cosmicBackgroundRespectsTouchPassThroughAndReducedMotionToggle`.
