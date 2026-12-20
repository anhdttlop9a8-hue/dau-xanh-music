// a look module's own glass for the nav bar, the wide bar and the mini player: what's under the bar, blurred, then the module's agsl over it (docs/notes/module-glass.md)

package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.constants.BlurQuality
import com.mochyy.mochymusic.modules.skin.ActiveGlass
import kotlin.math.abs
import kotlin.math.ceil

// compiled shaders kept per surface so sheet pill remounts never recompile agsl on the ui thread
internal object ModuleGlassShaderCache {
    private val UniformPattern = Regex("""\buniform\s+\w+\s+(\w+)\b""")
    private val shaders = HashMap<Pair<String, ChromeSurface>, Any>()
    private val uniformsBySource = HashMap<String, Set<String>>()

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun shaderFor(glass: ActiveGlass, surface: ChromeSurface): Any? {
        val src = glass.shaderSource ?: return glass.shader
        val key = src to surface
        return synchronized(shaders) {
            shaders[key] ?: runCatching { createAgslShader(src) }.getOrNull()?.also {
                if (shaders.size >= 12) shaders.clear()
                shaders[key] = it
            }
        }
    }

    fun declaredUniforms(glass: ActiveGlass): Set<String>? {
        val src = glass.shaderSource ?: return null
        return synchronized(uniformsBySource) {
            uniformsBySource[src] ?: UniformPattern.findAll(src).map { it.groupValues[1] }.toHashSet().also {
                if (uniformsBySource.size >= 8) uniformsBySource.clear()
                uniformsBySource[src] = it
            }
        }
    }

    fun clear() {
        synchronized(shaders) { shaders.clear() }
        synchronized(uniformsBySource) { uniformsBySource.clear() }
    }
}

/** the effect a bar last built from a glass, kept while nothing it depends on changes */
private class GlassEffectCache {
    var glass: ActiveGlass? = null
    var width = -1f
    var height = -1f
    var radiusPx = -1f
    var lensFactor = 1f
    var margin = -1
    var low = false
    var chrome = 0
    var accent = 0
    var pillRect: androidx.compose.ui.geometry.Rect? = null
    var pillShown = 0f
    var pillLift = 0f
    var tiltX = 0f
    var tiltY = 0f
    var kind = -1f
    var density = -1f
    var blur = -1f
    var effect: RenderEffect? = null
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun ModuleChromeGlass(
    state: GlassState,
    glass: ActiveGlass,
    pureBlack: Boolean,
    accentWash: (() -> Color)?,
    surface: ChromeSurface,
    modifier: Modifier = Modifier,
    pill: ((Size) -> ChromePill?)? = null,
    obscured: (() -> Boolean)? = null,
    cornerRadiusPx: (() -> Float)? = null,
    lensFactor: (() -> Float)? = null,
) {
    val density = LocalDensity.current
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary.toArgb()
    val low = LocalBlurQuality.current == BlurQuality.LOW
    // low quality blurs a little less, the shader hears the quality and can skip its own extras
    val blurPx = with(density) { glass.blurDp.dp.toPx() } * (if (low) 0.7f else 1f)
    // the shader may read this far past the bar, and the blur needs room past that so the edge isn't made up
    val margin = ceil(with(density) { glass.marginDp.dp.toPx() } + blurPx * 2f + 2f).toInt()
    val isLightTheme = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val chrome = when {
        isLightTheme -> Color(0xFFF5F8F6)
        pureBlack -> Color.Black
        else -> GlassChromeColor
    }.toArgb()
    var relPosition by remember(state) { mutableStateOf(Offset.Zero) }
    val ownCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val currentObscured by rememberUpdatedState(obscured)
    DisposableEffect(state) {
        val refresh = {
            val coords = ownCoords[0]
            if (coords != null && coords.isAttached && currentObscured?.invoke() != true) {
                val rel = state.relativeOffsetOf(coords)
                if (abs(rel.x - relPosition.x) > 0.5f || abs(rel.y - relPosition.y) > 0.5f) {
                    relPosition = rel
                }
            }
        }
        state.addPositionListener(refresh)
        onDispose { state.removePositionListener(refresh) }
    }
    val cache = remember { GlassEffectCache() }
    // each surface owns a cached RuntimeShader so nav and mini never overwrite each other or recompile on remount
    val shader = remember(glass, surface) { ModuleGlassShaderCache.shaderFor(glass, surface) }
    val declared = remember(glass) { ModuleGlassShaderCache.declaredUniforms(glass) }
    val wantsTilt = remember(declared) { declared == null || "tilt" in declared }
    val tilt = rememberDeviceTilt(maxDegrees = 16f, active = wantsTilt && !low)

    Box(
        modifier = modifier
            .bleed { margin }
            .onGloballyPositioned { coords ->
                ownCoords[0] = coords
                if (currentObscured?.invoke() == true) return@onGloballyPositioned
                val rel = state.relativeOffsetOf(coords)
                if (abs(rel.x - relPosition.x) > 0.5f || abs(rel.y - relPosition.y) > 0.5f) {
                    relPosition = rel
                }
            },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (currentObscured?.invoke() == true) return@graphicsLayer
                    clip = true
                    // read here, so the pill's slide and lift only rebuild the effect while they move and never recompose
                    val lit = if (glass.drawsPill) pill?.invoke(Size(size.width - margin * 2f, size.height - margin * 2f)) else null
                    // Quantize gyro tilt to ~0.25° steps so idle/micro-jitter never rebuilds RenderEffect
                    val qTiltX = if (wantsTilt && !low) ((tilt.rotationY / 16f) * 32f).toInt() / 32f else 0f
                    val qTiltY = if (wantsTilt && !low) ((tilt.rotationX / 16f) * 32f).toInt() / 32f else 0f
                    val innerH = (size.height - margin * 2f).coerceAtLeast(2f)
                    val resolvedRadiusPx = (cornerRadiusPx?.invoke() ?: (innerH * 0.5f)).coerceIn(1f, innerH * 0.5f)
                    val resolvedLens = (lensFactor?.invoke() ?: 1f).coerceIn(0f, 1f)
                    val qLens = (resolvedLens * 20f).toInt() / 20f
                    val qRadius = (resolvedRadiusPx / 2f).toInt() * 2f
                    val sizeChanged = kotlin.math.abs(cache.width - size.width) >= 1f ||
                        kotlin.math.abs(cache.height - size.height) >= (if (qLens <= 0.01f) 3f else 1f)
                    if (cache.effect == null || cache.glass !== glass || sizeChanged ||
                        kotlin.math.abs(cache.radiusPx - qRadius) >= 1f ||
                        kotlin.math.abs(cache.lensFactor - qLens) >= 0.04f ||
                        cache.margin != margin || cache.low != low || cache.chrome != chrome || cache.accent != accent ||
                        cache.pillRect != lit?.rect || cache.pillShown != (lit?.shown ?: 0f) || cache.pillLift != (lit?.lift ?: 0f) ||
                        cache.tiltX != qTiltX || cache.tiltY != qTiltY ||
                        cache.kind != surface.kind || cache.density != density.density || cache.blur != blurPx
                    ) {
                        cache.effect = glassEffect(
                            glass, shader, declared, size, margin.toFloat(), density.density, low, chrome, accent,
                            surface.kind, blurPx, lit, qTiltX, qTiltY, qRadius, qLens,
                        )
                        cache.pillRect = lit?.rect
                        cache.pillShown = lit?.shown ?: 0f
                        cache.pillLift = lit?.lift ?: 0f
                        cache.tiltX = qTiltX
                        cache.tiltY = qTiltY
                        cache.glass = glass
                        cache.width = size.width
                        cache.height = size.height
                        cache.radiusPx = qRadius
                        cache.lensFactor = qLens
                        cache.margin = margin
                        cache.low = low
                        cache.chrome = chrome
                        cache.accent = accent
                        cache.kind = surface.kind
                        cache.density = density.density
                        cache.blur = blurPx
                    }
                    renderEffect = cache.effect
                },
        ) {
            if (currentObscured?.invoke() == true) return@Canvas
            // reading resetGeneration redraws after a discard without churning every normal frame
            state.resetGeneration
            val node = state.renderNode
            if (node == null || !glassNodeHasContent(node)) {
                drawRect(Color(chrome).copy(alpha = if (isLightTheme) 0.82f else 0.78f))
                return@Canvas
            }
            translate(left = -relPosition.x, top = -relPosition.y) {
                drawIntoCanvas { it.nativeCanvas.drawGlassNode(node) }
            }
            // a coloured page's wash goes in under the shader, so the glass bends it like everything else
            val wash = accentWash?.invoke()
            if (wash != null && wash.alpha > 0f) drawRect(wash.copy(alpha = wash.alpha * 0.6f))
        }
    }
}

// mochy's uniforms first, then the module's own; a name the shader doesn't declare is skipped without throwing exceptions per frame
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun glassEffect(
    glass: ActiveGlass,
    surfaceShader: Any?,
    declared: Set<String>?,
    size: Size,
    margin: Float,
    density: Float,
    low: Boolean,
    chrome: Int,
    accent: Int,
    kind: Float,
    blur: Float,
    pill: ChromePill?,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    cornerRadiusPx: Float = (size.height / 2f - margin).coerceAtLeast(1f),
    lensFactor: Float = 1f,
): RenderEffect {
    val shader = surfaceShader ?: return android.graphics.RenderEffect.createOffsetEffect(0f, 0f).asComposeRenderEffect()
    fun set(name: String, block: () -> Unit) {
        if (declared == null || name in declared) runCatching(block)
    }
    set("size") { shader.setAgslUniform("size", size.width, size.height) }
    set("margin") { shader.setAgslUniform("margin", margin) }
    set("radius") { shader.setAgslUniform("radius", cornerRadiusPx.coerceIn(1f, (size.height / 2f - margin).coerceAtLeast(1f))) }
    set("density") { shader.setAgslUniform("density", density) }
    set("quality") { shader.setAgslUniform("quality", if (low) 0f else 1f) }
    set("chrome") { shader.setAgslColorUniform("chrome", chrome) }
    set("accent") { shader.setAgslColorUniform("accent", accent) }
    set("kind") { shader.setAgslUniform("kind", kind) }
    // the lit tab's pill in the picture's pixels, all zero on a bar without one so another bar's pill never shows through the shared shader
    val rect = pill?.rect?.translate(margin, margin)
    set("pill") { shader.setAgslUniform("pill", rect?.left ?: 0f, rect?.top ?: 0f, rect?.right ?: 0f, rect?.bottom ?: 0f) }
    set("pillShown") { shader.setAgslUniform("pillShown", pill?.shown ?: 0f) }
    set("pillLift") { shader.setAgslUniform("pillLift", pill?.lift ?: 0f) }
    set("tilt") { shader.setAgslUniform("tilt", tiltX, tiltY) }
    glass.uniforms.forEach { (name, value) ->
        val scaled = if (name == "refractStrength" || name == "dispersionStrength") value * lensFactor else value
        set(name) { shader.setAgslUniform(name, scaled) }
    }
    val lens = agslRenderEffect(shader, "content")
    // the blur goes first, then the shader works on the blurred picture
    val effect = if (blur > 0.5f) {
        android.graphics.RenderEffect.createChainEffect(
            lens,
            android.graphics.RenderEffect.createBlurEffect(blur, blur, android.graphics.Shader.TileMode.DECAL),
        )
    } else lens
    return effect.asComposeRenderEffect()
}
