# Performance, Allocation & Rendering Audit (Phase 2.3.3)

**Scope:** Custom View `onDraw()` allocation hotspots, RecyclerView/List rendering efficiency, UI thread responsiveness, and low-end device readiness.

---

## 1. Per-Frame Allocation Hotspots Found & Repaired

| File & Method | Baseline Defect | Phase 2.3.3 Fix | Allocation Impact |
|---|---|---|---|
| **`NexoraFooterSvgView.onDraw()`** | Allocated **5 `LinearGradient` objects per frame** (shield border stroke, wordmark text shader, and 3 wave fill gradients) at ~60fps inside a 15-second infinite `ValueAnimator`. | Added `rebuildShadersIfNeeded(w, h, d)` caching `shieldStrokeShader`, `titleShader`, `waveShaderCyan`, `waveShaderMint`, `waveShaderGold` keyed by `(w, h, colorCyan, colorMint, colorGold)`. | **5 -> 0 shader allocations per frame** |
| **`BarChartView.onDraw()`** | Allocated `new LinearGradient(...)` inside the bar drawing loop for column `n - 1` on every animation frame. | Cached `activeBarShader` spanning `[topSpace, bottom]`, rebuilt only when height or active theme colors change. | **1 -> 0 shader allocations per frame** |
| **`NexoraTypography.canRenderCleanly()`** | Constructed `new Paint()` on every invocation, including per-frame/per-draw calls inside `RingView.onDraw()` and `BarChartView.onDraw()`. | Replaced with `ThreadLocal<Paint> PROBE_PAINT`. | **Zero per-frame `Paint` allocations** |
| **`NexoraTypography.applyNumericStat()`** | Allocated a new lambda listener per call and recomputed `LinearGradient` unconditionally when width was known. | Introduced static singleton `STAT_LAYOUT_LISTENER` deduplicated via `R.id.tag_stat_layout_listener`, plus `R.id.tag_stat_shader_key` (`(width << 1) | dark`) so identical re-layouts reuse the existing `LinearGradient` (`assertSame` verified in `Phase233AuditTest`). | **Zero redundant listener/shader allocations** |

---

## 2. Already-Clean Custom Renderers Confirmed

- **`CosmicBackgroundView`**: Caches background `LinearGradient` and 3 `RadialGradient` orb shaders inside `rebuildShaders(w, h)`; reuses preallocated `Paint`s and `wavePath`; uses Canvas translation rather than recreating shaders during movement; runs grid and wave loops with fixed small iteration counts (`WAVE_STEPS = 24`, `18` stars, `10` particles).
- **`RingView`**: Caches `SweepGradient` only when `w != cachedW || h != cachedH`; reuses `RectF` and 4 `Paint`s.
- **`MainActivity` Background Work**: Network sync (`Sync.flush`), inbox scanning, and `ReaderActivation.verify` execute strictly on worker threads; local `renderList()` and `renderProjects()` short-circuit immediately on signature equality (`lastListSig`, `lastProjSig`) to avoid spurious `RecyclerView` re-binds or View inflation during the 3-second UI refresh loop.
- **Zero-Frame Overdraw Reduction**: `CosmicBackgroundView` uses opaque gradient fill without stacked redundant background drawables behind it, and pauses its choreographer ticks immediately when backgrounded or when Reduced Motion is enabled.

---

## 3. Low-End & Thermal Optimization Summary

- All bundled fonts (`orbitron.ttf`, `inter.ttf`) are decoded once into static `Typeface` caches (`NexoraTypography.ensureLoaded`).
- Users on low-end or battery-sensitive devices can enable **Reduce Motion** (`Settings -> Appearance -> Reduce Motion`) to halt all infinite `CosmicBackgroundView`, `NexoraFooterSvgView`, `heroPulseAnim`, and beacon loops immediately with persisted preference across restarts.
- **Limitation**: Exact GPU `gfxinfo` frame timing (`<= 16.6ms` P95) and physical-device scroll smoothness remain unmeasured here due to lack of an attached hardware/emulator target (`DEVICE_VISUAL_QA_NOT_VERIFIED`).
