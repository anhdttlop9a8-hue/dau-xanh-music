// FrostedGlass.kt

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.mochyy.mochymusic.constants.ChromeGlassStyle
import com.mochyy.mochymusic.constants.ChromeGlassStyleKey
import com.mochyy.mochymusic.constants.DisableBlurKey
import com.mochyy.mochymusic.ui.theme.LookShapes
import com.mochyy.mochymusic.ui.theme.LookTheme
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference

// the floating chrome, the nav bar and the mini player, drawn to the figma with 131313 at 78% over the blurred app, a 2px white hairline at 5% just inside the edge and a faint shadow under it, both bars use what's here so they can't drift apart

/** How much of the chrome colour covers the blurred app. */
private const val FrostTintAlpha = 0.78f

/** The hairline is 2 real pixels on every screen, not 2dp: any thicker and it reads as a border. */
private const val ChromeOutlineWidthPx = 2f
private val ChromeOutlineColor = Color.White.copy(alpha = 0.05f)
private val ChromeOutlineStroke = Stroke(ChromeOutlineWidthPx)

/** Lifts the chrome off a light page without looking like a dark halo on a black one. */
val ChromeShadow = Shadow(radius = 6.3.dp, color = Color.Black.copy(alpha = 0.12f), spread = 2.dp)

/** The lit tab's pill in the nav bar, and the round press behind the mini player's buttons. */
val ChromeHighlightColor: Color get() = if (LookTheme.pureOutline || LookTheme.noGrey) Color.Transparent else Color.White.copy(alpha = 0.1f)

// a faint grain over the glass, a dark blur only has a few shades to work with so without it the glass shows bands, this breaks them up and is too faint to see as grain
private const val FrostGrainAlpha = 0.035f
private const val FrostGrainTileSize = 64

/** A small tile of grain, half lighter and half darker pixels, repeated over the glass. Made once. */
private val FrostGrainBrush: ShaderBrush by lazy {
    val random = java.util.Random(0x6A55)
    val pixels = IntArray(FrostGrainTileSize * FrostGrainTileSize) {
        val alpha = random.nextInt(256) shl 24
        if (random.nextBoolean()) alpha or 0xFFFFFF else alpha
    }
    val tile = android.graphics.Bitmap.createBitmap(
        pixels, FrostGrainTileSize, FrostGrainTileSize, android.graphics.Bitmap.Config.ARGB_8888,
    )
    ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

// the frosted glass behind the nav bar and the mini player, the blur reads a margin of the app around the glass becuase it used to repeat the edge row and smear anything bright touching an edge across the whole bar, the parent has to clip it to its shape
@Composable
fun FrostedChromeGlass(
    state: GlassState,
    pureBlack: Boolean,
    accentWash: (() -> Color)?,
    modifier: Modifier = Modifier,
    // which bar this is, so a look's glass shader can draw each one its own way
    surface: ChromeSurface = ChromeSurface.NavBar,
    // the lit tab's pill for a glass that draws it, given the bar's size; read while drawing
    pill: ((Size) -> ChromePill?)? = null,
    // enables live gpu fallback blur on android 10-11 whenever blur is on
    fallbackBlur: Boolean = true,
    // lets chrome bars outside LocalAppContentObscured pause fallback captures behind the open player
    obscured: (() -> Boolean)? = null,
    // actual corner radius in px during morph transitions so glass lens never warps to height/2
    cornerRadiusPx: (() -> Float)? = null,
    // 0f..1f lens strength multiplier (fades smoothly to 0f while dragging/expanding player sheet)
    lensFactor: (() -> Float)? = null,
) {
    if (LookTheme.noBlur) {
        Box(modifier = modifier.fillMaxSize().background(LookTheme.cardFill(Color.Black)))
        return
    }
    val isLightTheme = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val context = androidx.compose.ui.platform.LocalContext.current
    val autoLiquidCapable = remember(context) { com.mochyy.mochymusic.utils.LowRamGuard.supportsLiquidGlass(context) }
    val (visualModeRaw) = rememberPreference(com.mochyy.mochymusic.constants.VisualEffectModeKey, defaultValue = "")
    val (refractStrength) = rememberPreference(com.mochyy.mochymusic.constants.LiquidGlassRefractKey, defaultValue = 1.0f)
    val (dispersionStrength) = rememberPreference(com.mochyy.mochymusic.constants.LiquidGlassDispersionKey, defaultValue = 1.15f)
    val (fresnelStrength) = rememberPreference(com.mochyy.mochymusic.constants.LiquidGlassFresnelKey, defaultValue = 1.0f)
    // Auto-tiering by SoC + RAM + API: strong API 33+ chips get Liquid Glass out of the box; weak/low-RAM auto-disable to prevent lag
    val isLiquidGlass = when (visualModeRaw) {
        com.mochyy.mochymusic.constants.VisualEffectMode.LIQUID_GLASS.name -> true
        com.mochyy.mochymusic.constants.VisualEffectMode.ORIGINAL.name -> false
        else -> autoLiquidCapable
    }
    if (isLiquidGlass) {
        val lowEnd = remember(context) { com.mochyy.mochymusic.utils.LowRamGuard.isLowEndDevice(context) }
        val liquidGlass = remember(lowEnd, isLightTheme, refractStrength, dispersionStrength, fresnelStrength) {
            LiquidGlassEngine.buildActiveGlass(lowEnd, isLightTheme, refractStrength, dispersionStrength, fresnelStrength)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && state.hasBackdropContent) {
            KyantLiquidGlassBackdrop(
                state = state,
                pureBlack = pureBlack,
                isLightTheme = isLightTheme,
                lowEnd = lowEnd,
                refractStrength = refractStrength,
                dispersionStrength = dispersionStrength,
                fresnelStrength = fresnelStrength,
                accentWash = accentWash,
                obscured = obscured,
                cornerRadiusPx = cornerRadiusPx,
                lensFactor = lensFactor,
                pill = pill,
                modifier = modifier,
            )
            return
        }
        // API 24-32 or backdrop not ready yet: live blur base + Light/Dark optical Liquid Glass Fresnel & chromatic rim
        val baseColor = when {
            isLightTheme -> Color(0xFFF6F9F7)
            pureBlack -> Color.Black
            else -> GlassChromeColor
        }
        LiquidGlassFallbackOverlay(
            refractStrength = refractStrength,
            dispersionStrength = dispersionStrength,
            fresnelStrength = fresnelStrength,
            isLightTheme = isLightTheme,
            modifier = modifier,
        ) {
            GlassPillBackground(
                state = state,
                blurRadius = { if (lowEnd) 12f else 18f },
                tint = baseColor.copy(alpha = if (isLightTheme) 0.28f else 0.16f),
                foundationColor = baseColor.copy(alpha = if (isLightTheme) 0.14f else 0.08f),
                accentWash = accentWash,
                tileMode = android.graphics.Shader.TileMode.CLAMP,
                bleed = true,
                fallbackBlur = fallbackBlur,
                obscured = obscured,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }
    val moduleGlass = rememberChromeModuleGlass()
    // if the captured backdrop was discarded, keep mochy's own frosted chrome until a fresh capture lands
    if (moduleGlass != null) {
        if (moduleGlass.isNative && moduleGlass.shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (state.hasBackdropContent) {
                ModuleChromeGlass(
                    state, moduleGlass, pureBlack, accentWash, surface, modifier, pill, obscured,
                    cornerRadiusPx = cornerRadiusPx,
                    lensFactor = lensFactor,
                )
                return
            }
        } else {
            val transpiled = moduleGlass.shader as? TranspiledAgsl
            var showStaticFallback = true
            if (!moduleGlass.isNative && transpiled != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var glFailed by remember(moduleGlass) { mutableStateOf(false) }
                if (!glFailed) {
                    showStaticFallback = false
                    // mount directly on api 29-30 so FallbackModuleChromeGlass registers its own fallback reader instead of thrashing through GlassPillBackground first
                    FallbackModuleChromeGlass(
                        state = state,
                        glass = moduleGlass,
                        transpiled = transpiled,
                        pureBlack = pureBlack,
                        accentWash = accentWash,
                        surface = surface,
                        onFailed = { glFailed = true },
                        modifier = modifier,
                        pill = pill,
                        obscuredOverride = obscured,
                    )
                    return
                }
            }
            if (showStaticFallback) {
                moduleGlass.fallback?.let { staticFallback ->
                    StaticFallbackChromeGlass(staticFallback, pureBlack, accentWash, modifier)
                    return
                }
            }
        }
    }
    val color = when {
        isLightTheme -> Color(0xFFF4F7F5)
        pureBlack -> Color.Black
        else -> GlassChromeColor
    }
    // the grain only matters on the finer, high quality glass
    val grain = LocalBlurQuality.current == com.mochyy.mochymusic.constants.BlurQuality.HIGH
    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            if (grain) drawRect(brush = FrostGrainBrush, alpha = if (isLightTheme) 0.018f else FrostGrainAlpha)
        }
    ) {
        GlassPillBackground(
            state = state,
            blurRadius = { GlassChromeBlurRadius },
            tint = color.copy(alpha = if (isLightTheme) 0.82f else FrostTintAlpha),
            foundationColor = color,
            accentWash = accentWash,
            // Only reaches the margin's outer edge now, too far out to show.
            tileMode = android.graphics.Shader.TileMode.CLAMP,
            bleed = true,
            fallbackBlur = fallbackBlur,
            obscured = obscured,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** the look's glass while the bars draw it, so a bar can leave out the hairline, shadow or pill the glass draws itself; null while they keep mochy's frost */
@Composable
fun rememberIsLiquidGlassMode(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val autoLiquidCapable = remember(context) { com.mochyy.mochymusic.utils.LowRamGuard.supportsLiquidGlass(context) }
    val (visualModeRaw) = rememberPreference(
        com.mochyy.mochymusic.constants.VisualEffectModeKey,
        defaultValue = "",
    )
    return when (visualModeRaw) {
        com.mochyy.mochymusic.constants.VisualEffectMode.LIQUID_GLASS.name -> true
        com.mochyy.mochymusic.constants.VisualEffectMode.ORIGINAL.name -> false
        else -> autoLiquidCapable
    }
}

@Composable
private fun KyantLiquidGlassBackdrop(
    state: GlassState,
    pureBlack: Boolean,
    isLightTheme: Boolean,
    lowEnd: Boolean,
    refractStrength: Float,
    dispersionStrength: Float,
    fresnelStrength: Float,
    accentWash: (() -> Color)?,
    obscured: (() -> Boolean)?,
    cornerRadiusPx: (() -> Float)?,
    lensFactor: (() -> Float)?,
    pill: ((Size) -> ChromePill?)? = null,
    modifier: Modifier = Modifier,
) {
    var relPosition by remember(state) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val ownCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val currentObscured by rememberUpdatedState(obscured)
    val currentWash by rememberUpdatedState(accentWash)
    DisposableEffect(state) {
        val refresh = {
            val coords = ownCoords[0]
            if (coords != null && coords.isAttached && currentObscured?.invoke() != true) {
                val rel = state.relativeOffsetOf(coords)
                if (kotlin.math.abs(rel.x - relPosition.x) > 0.5f || kotlin.math.abs(rel.y - relPosition.y) > 0.5f) {
                    relPosition = rel
                }
            }
        }
        state.addPositionListener(refresh)
        onDispose { state.removePositionListener(refresh) }
    }

    val containerColor = when {
        isLightTheme -> Color(0xFFFAFAFA).copy(alpha = 0.36f)
        pureBlack -> Color.Black.copy(alpha = 0.34f)
        else -> Color(0xFF121212).copy(alpha = 0.36f)
    }

    val canvasBackdrop = rememberCanvasBackdrop {
        if (currentObscured?.invoke() == true) return@rememberCanvasBackdrop
        state.resetGeneration
        val node = state.renderNode
        if (node != null && glassNodeHasContent(node)) {
            translate(left = -relPosition.x, top = -relPosition.y) {
                drawIntoCanvas { it.nativeCanvas.drawGlassNode(node) }
            }
            val wash = currentWash?.invoke()
            if (wash != null && wash.alpha > 0f) drawRect(wash.copy(alpha = wash.alpha * 0.45f))
        } else {
            drawRect(if (isLightTheme) Color(0xFFF4F7F5) else Color(0xFF121815))
        }
    }

    val cachedRadius = remember { floatArrayOf(-1f) }
    val cachedShape = remember { arrayOf<androidx.compose.ui.graphics.Shape>(androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)) }
    val resolveShape: () -> androidx.compose.ui.graphics.Shape = remember(cornerRadiusPx) {
        {
            val px = cornerRadiusPx?.invoke()
            if (px == null) {
                androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
            } else {
                val safe = px.coerceAtLeast(0f)
                if (kotlin.math.abs(cachedRadius[0] - safe) >= 0.5f) {
                    cachedRadius[0] = safe
                    cachedShape[0] = androidx.compose.foundation.shape.AbsoluteRoundedCornerShape(
                        topLeft = safe,
                        topRight = safe,
                        bottomRight = safe,
                        bottomLeft = safe,
                    )
                }
                cachedShape[0]
            }
        }
    }

    val rClamp = refractStrength.coerceIn(0.2f, 2.0f)
    val dClamp = dispersionStrength.coerceIn(0.0f, 2.0f)
    val fClamp = fresnelStrength.coerceIn(0.2f, 1.5f)
    val highlightAlpha = (if (isLightTheme) 0.90f else 0.72f) * fClamp.coerceIn(0.3f, 1.0f)

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                ownCoords[0] = coords
                if (currentObscured?.invoke() == true) return@onGloballyPositioned
                val rel = state.relativeOffsetOf(coords)
                if (kotlin.math.abs(rel.x - relPosition.x) > 0.5f || kotlin.math.abs(rel.y - relPosition.y) > 0.5f) {
                    relPosition = rel
                }
            }
            .drawBackdrop(
                backdrop = canvasBackdrop,
                shape = resolveShape,
                effects = {
                    val lf = (lensFactor?.invoke() ?: 1f).coerceIn(0f, 1f)
                    vibrancy()
                    blur(radius = (if (lowEnd) 5.dp else 7.dp).toPx())
                    if (lf > 0.02f) {
                        lens(
                            refractionHeight = (if (lowEnd) 10.dp else 18.dp).toPx() * rClamp * lf,
                            refractionAmount = (if (lowEnd) 14.dp else 24.dp).toPx() * rClamp * lf,
                            depthEffect = !lowEnd,
                            chromaticAberration = !lowEnd && dClamp > 0.1f,
                        )
                    }
                },
                highlight = {
                    Highlight.Default.copy(
                        alpha = highlightAlpha.coerceIn(0f, 1f),
                    )
                },
                shadow = null,
                onDrawSurface = { drawRect(containerColor) },
            ),
    ) {
        if (pill != null) {
            val currentPill by rememberUpdatedState(pill)
            val pillSurface = if (isLightTheme) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.14f)
            // Sliding active-tab Liquid Glass droplet lens (ported from Kyant0 LiquidBottomTabs pattern)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBackdrop(
                        backdrop = canvasBackdrop,
                        shape = { androidx.compose.foundation.shape.RoundedCornerShape(percent = 50) },
                        effects = {
                            val lit = currentPill(size)
                            val shown = lit?.shown ?: 0f
                            val lift = lit?.lift ?: 0f
                            if (shown > 0.02f) {
                                vibrancy()
                                blur(radius = (if (lowEnd) 3.dp else 5.dp).toPx())
                                lens(
                                    refractionHeight = (if (lowEnd) 6.dp else 10.dp).toPx() * (0.7f + 0.5f * lift) * shown,
                                    refractionAmount = (if (lowEnd) 8.dp else 14.dp).toPx() * (0.7f + 0.5f * lift) * shown,
                                    depthEffect = !lowEnd,
                                    chromaticAberration = !lowEnd && dClamp > 0.1f,
                                )
                            }
                        },
                        highlight = {
                            Highlight.Default.copy(
                                alpha = (highlightAlpha * 0.9f).coerceIn(0f, 1f),
                            )
                        },
                        shadow = null,
                        onDrawSurface = {
                            val lit = currentPill(size)
                            if (lit != null && lit.shown > 0.02f) {
                                val r = (lit.rect.height * 0.5f).coerceAtLeast(1f)
                                drawRoundRect(
                                    color = pillSurface.copy(alpha = pillSurface.alpha * lit.shown),
                                    topLeft = androidx.compose.ui.geometry.Offset(lit.rect.left, lit.rect.top),
                                    size = androidx.compose.ui.geometry.Size(lit.rect.width, lit.rect.height),
                                    cornerRadius = CornerRadius(r, r),
                                )
                            }
                        },
                    ),
            )
        }
    }
}

@Composable
internal fun rememberChromeModuleGlass(): com.mochyy.mochymusic.modules.skin.ActiveGlass? {
    val (blurOff) = rememberPreference(DisableBlurKey, defaultValue = false)
    if (blurOff || LookTheme.noBlur) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    val autoLiquidCapable = remember(context) { com.mochyy.mochymusic.utils.LowRamGuard.supportsLiquidGlass(context) }
    val (visualModeRaw) = rememberPreference(
        com.mochyy.mochymusic.constants.VisualEffectModeKey,
        defaultValue = "",
    )
    val useLiquid = when (visualModeRaw) {
        com.mochyy.mochymusic.constants.VisualEffectMode.LIQUID_GLASS.name -> true
        com.mochyy.mochymusic.constants.VisualEffectMode.ORIGINAL.name -> false
        else -> autoLiquidCapable
    }
    if (useLiquid && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val lowEnd = remember(context) { com.mochyy.mochymusic.utils.LowRamGuard.isLowEndDevice(context) }
        val isLightTheme = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() >= 0.5f
        val (refractStrength) = rememberPreference(com.mochyy.mochymusic.constants.LiquidGlassRefractKey, defaultValue = 1.0f)
        val (dispersionStrength) = rememberPreference(com.mochyy.mochymusic.constants.LiquidGlassDispersionKey, defaultValue = 1.15f)
        val (fresnelStrength) = rememberPreference(com.mochyy.mochymusic.constants.LiquidGlassFresnelKey, defaultValue = 1.0f)
        return remember(lowEnd, isLightTheme, refractStrength, dispersionStrength, fresnelStrength) {
            LiquidGlassEngine.buildActiveGlass(lowEnd, isLightTheme, refractStrength, dispersionStrength, fresnelStrength)
        }
    }
    // android 13+ runs native agsl, 10-12 runs the gles 3.0 fallback, and 7-9 uses an optional static fallback; blur off keeps plain chrome
    val (style) = rememberEnumPreference(ChromeGlassStyleKey, defaultValue = ChromeGlassStyle.FROSTED)
    val glass = com.mochyy.mochymusic.modules.skin.ActiveSkin.glass ?: return null
    if (style != ChromeGlassStyle.MODULE) return null
    val liveSupported = when {
        glass.isNative -> glass.shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        else -> glass.shader is TranspiledAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
    return glass.takeIf { liveSupported || it.fallback != null }
}

/** the bars that share the chrome glass; [kind] is the number a look's glass shader gets for each */
enum class ChromeSurface(val kind: Float) { NavBar(0f), MiniPlayer(1f), WideBar(2f) }

// the chrome's hairline round a rounded rect kept just inside it so the parent's clip can't shave half of it off, alpha fades it for the mini player as it opens
fun DrawScope.drawChromeOutline(
    topLeft: Offset,
    size: Size,
    cornerRadius: Float,
    alpha: Float = 1f,
) {
    // a theme that draws things as lines puts its own line round the bars, square when its corners are
    val line = LookTheme.line?.takeIf { LookTheme.outline > 0.dp }
    val width = if (line != null) LookTheme.outline.toPx() else ChromeOutlineWidthPx
    val half = width / 2f
    drawRoundRect(
        color = line ?: ChromeOutlineColor,
        topLeft = Offset(topLeft.x + half, topLeft.y + half),
        size = Size(size.width - width, size.height - width),
        cornerRadius = CornerRadius(if (LookShapes.square) 0f else (cornerRadius - half).coerceAtLeast(0f)),
        style = if (line != null) Stroke(width) else ChromeOutlineStroke,
        alpha = alpha,
    )
}
