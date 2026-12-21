# UI_INDEX — Locked Component Registry (Read-Only)

Read this file instead of scanning UI/shader sources. Reuse these exact symbols; never rewrite them unless explicitly asked.

## Android (Jetpack Compose)

### Theme & Semantic Color Tokens
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/theme/LookTheme.kt`
  - `LookTheme.systemIsDark` — reactive Light/Dark flag synced by `MochyTheme`
  - `LookTheme.primaryInk` / `LookTheme.secondaryInk` — text & icon ink (never hardcode `Color.White` / `Color.Black`)
  - `LookTheme.pageBackground` / `LookTheme.sheetBackground` / `LookTheme.cardSurface`
  - `LookTheme.rowSurface` / `LookTheme.rowSelectedSurface` / `LookTheme.dividerLine`
  - `LookTheme.cardFill(color)` / `LookTheme.placeholderFill(fallback)` / `Modifier.lookFill(color, shape)`
  - `LookTheme.accent` / `LookTheme.line` / `LookTheme.border`
  - Motion helpers: `applyLookTransition(progress)`, `lookFade(alpha)`, `FlickerEnter`, `FlickerExit`

### Liquid Glass & Surface Optics
- **Libraries:** `io.github.kyant0:backdrop:1.0.6` (`com.kyant.backdrop.*`) + `io.coil-kt.coil3:coil-gif:3.3.0` (`AnimatedImageDecoder` / `GifDecoder` registered in `App.kt`)
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/FrostedGlass.kt`
  - `FrostedChromeGlass(..., pill, cornerRadiusPx, lensFactor)` — routes BOTH `pill == null` (MiniPlayer / WideBar) AND `pill != null` (NavBar + sliding droplet lens) through `KyantLiquidGlassBackdrop` (`rememberCanvasBackdrop` + `drawBackdrop` + `vibrancy` + `blur` + `lens` + `Highlight.Default`) on API 33+
  - `rememberIsLiquidGlassMode()` / `DrawScope.drawChromeOutline(...)`
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/PlayerProgressSlider.kt`
  - Liquid Glass droplet thumb (inspired by Kyant0 `LiquidSlider.kt`) expanding on scrub
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/ModuleGlass.kt`
  - `ModuleChromeGlass(..., cornerRadiusPx, lensFactor)` — kept for third-party look skins; respects actual morph `cornerRadiusPx`
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/LiquidGlassEngine.kt`
  - `rememberLiquidGlassUiConfig(): LiquidGlassUiConfig` — hardware-gated config
  - `Modifier.liquidGlassChrome(config, cornerRadiusDp = 20.dp, intensity = 1f)`
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/GlassKit.kt`
  - `Modifier.glassRoot(state, isActive)` / `Modifier.damageBoundary()`
  - `GlassPillBackground(...)` / `ProgressiveGlassBackground(...)`
  - `rememberChromeAccentWash()` / `rememberProgressiveBlur()`

### Avatar Frames (16-Frame Animated WebP Assets + Listening-Hour Unlock)
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/AvatarFrames.kt` + `app/src/main/res/drawable-nodpi/frame_*.webp` (16 seamless frames @ 75ms/frame, `coil-gif:3.3.0`, see `CREDITS_FRAMES.md`)
  - `AvatarFrameTier` (`requiredHours`: `0, 1, 5, 15, 30, 60, 100, 160, 250, 360, 500`, `drawableRes`)
  - `FramedAvatar(...)` — plays animated WebP via Coil `AsyncImage` over `0.75 * size` avatar circle
  - `ProfileEditDialog(..., totalListenMs, isAdmin)` — enforces hour unlock progression (admin unlocks all)

### Sheets & Motion Components
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/component/PopupSheet.kt`
  - `PopupSheetHost(...)` — shared bottom/popup sheet with adaptive `LocalContentColor`
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/LiveMusicWaveVisualizer.kt`
  - `LiveMusicWaveVisualizer(...)` — 24-bar audio visualizer with treble tilt compensation
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/MorphingCover.kt`
  - Player morphing album cover & collapse transition
- `app/src/main/kotlin/com/mochyy/mochymusic/ui/player/MorphingSongInfo.kt`
  - Morphing track metadata block

## Web / Desktop (`dauxanh-rust/web/`)
- `dauxanh-rust/web/styles.css` — locked Liquid Glass Studio design tokens, titlebar, prism rim, ambient orbs
- `dauxanh-rust/web/index.html` — SVG icon definitions & shell markup
- `dauxanh-rust/web/app.js` — player state, IPC, keyboard shortcuts
- `dauxanh-rust/web/frames.js` — avatar frames
- `dauxanh-rust/web/story.js` — lyric share card renderer
- `dauxanh-rust/web/visualizer.js` — live audio wave canvas
