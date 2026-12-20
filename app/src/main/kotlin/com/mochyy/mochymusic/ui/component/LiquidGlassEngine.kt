package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.modules.skin.ActiveGlass
import com.mochyy.mochymusic.utils.LowRamGuard

/**
 * Physically-based Apple iOS 26/27 Liquid Glass v3 optical engine (AGSL / API 33+).
 *
 * Key upgrades in v3:
 * - Ultra-clear low pre-blur (1.8–2.4dp) so underlying artwork, icons & text bend crisply through
 *   the curved glass meniscus instead of turning into flat grey fog.
 * - True 7-wavelength spectral rainbow dispersion (Thin-Film Iridescence + Cauchy RGB/OCB prism
 *   refraction) concentrated on curved glass bevels & the floating active droplet lens.
 * - Live gyroscope tilt (`tilt`) drives directional studio specular arcs and prismatic caustic sweep
 *   as the user tilts the phone, matching Apple iOS 26/27 optical glass response.
 */
object LiquidGlassEngine {

    private const val ModuleId = "dauxanh_liquid_glass_ios27_v3"

    const val AgslSource: String = """
uniform shader content;
uniform float2 size;
uniform float margin;
uniform float radius;
uniform float density;
uniform float quality;
layout(color) uniform half4 chrome;
uniform float4 pill;
uniform float pillShown;
uniform float pillLift;
uniform float2 tilt;
uniform float refractStrength;
uniform float dispersionStrength;
uniform float fresnelStrength;
uniform float lightMode;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

float3 boostVibrancy(float3 c, float sat) {
    float luma = dot(c, float3(0.2126, 0.7152, 0.0722));
    return clamp(mix(float3(luma), c, sat), float3(0.0), float3(1.0));
}

// Smooth 7-band physical rainbow spectrum (red -> orange -> yellow -> green -> cyan -> blue -> violet)
float3 thinFilmSpectrum(float phase) {
    float p = fract(phase);
    float3 c = 0.5 + 0.5 * cos(6.2831853 * (float3(p) + float3(0.00, 0.33, 0.67)));
    return clamp(c, float3(0.0), float3(1.0));
}

half4 main(float2 fragCoord) {
    float2 center = size * 0.5;
    float2 innerSize = max(size - float2(margin * 2.0), float2(2.0));
    float2 halfSize = innerSize * 0.5;
    float r = clamp(radius, 1.0, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - center;

    float d = sdRoundedBox(p, halfSize, r);
    float edgeAlpha = smoothstep(0.85, -0.85, d);
    if (edgeAlpha <= 0.002) {
        return half4(0.0);
    }

    float rStr = clamp(refractStrength, 0.2, 2.2);
    float dStr = clamp(dispersionStrength, 0.0, 2.4);
    float fStr = clamp(fresnelStrength, 0.2, 2.2);
    float2 tiltN = clamp(tilt, float2(-1.0), float2(1.0));

    // Wide G2 convex meniscus bezel matching Apple iOS 26/27 capsule glass curvature
    float innerDist = max(-d, 0.0);
    float band = clamp(min(halfSize.y * 0.98, max(28.0 * density, r * 0.95)), 12.0, 190.0);
    float t = clamp(innerDist / band, 0.0, 1.0);
    float oneMinusT = 1.0 - t;
    float omt2 = oneMinusT * oneMinusT;
    float omt3 = omt2 * oneMinusT;
    float lensH = sqrt(max(1.0 - omt3, 0.001));

    float eps = 1.0;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
    float2 grad = float2(dx, dy);
    float2 n2 = grad / max(length(grad), 0.0001);

    // Analytic derivative of G2 meniscus curve: pronounced edge optical lensing, crystal-flat center
    float slope = (1.5 * omt2 / max(lensH, 0.14)) * 1.65 * rStr;

    // Interactive sliding liquid droplet lens (active tab pill)
    float pillW = max(pill.z - pill.x, 0.0);
    float pillH = max(pill.w - pill.y, 0.0);
    float hasPill = step(2.0, pillW) * step(2.0, pillH) * clamp(pillShown, 0.0, 1.0);

    float pillMask = 0.0;
    float pillRim = 0.0;
    float pillCaustic = 0.0;
    float2 pillN2 = float2(0.0);
    float pillSlope = 0.0;
    float2 pillZoomOffset = float2(0.0);
    float pillEdgeCurve = 0.0;

    if (hasPill > 0.01) {
        float2 pCenter = float2((pill.x + pill.z) * 0.5, (pill.y + pill.w) * 0.5);
        float liftVal = clamp(pillLift, 0.0, 1.0);
        float2 pHalf = float2(pillW * 0.5 * (1.0 + liftVal * 0.12), pillH * 0.5 * (1.0 + liftVal * 0.08));
        float pR = min(pHalf.x, pHalf.y);
        float2 pp = fragCoord - pCenter;
        float dp = sdRoundedBox(pp, pHalf, pR);

        pillMask = smoothstep(1.2, -1.2, dp) * hasPill;
        if (pillMask > 0.004) {
            float pInner = max(-dp, 0.0);
            float pBand = max(min(pHalf.y * 0.96, 24.0 * density), 5.0);
            float pt = clamp(pInner / pBand, 0.0, 1.0);
            float pOmt = 1.0 - pt;
            float pOmt2 = pOmt * pOmt;
            float pLensH = sqrt(max(1.0 - pOmt2 * pOmt, 0.001));

            float pdx = sdRoundedBox(pp + float2(eps, 0.0), pHalf, pR) - sdRoundedBox(pp - float2(eps, 0.0), pHalf, pR);
            float pdy = sdRoundedBox(pp + float2(0.0, eps), pHalf, pR) - sdRoundedBox(pp - float2(0.0, eps), pHalf, pR);
            float2 pGrad = float2(pdx, pdy);
            pillN2 = pGrad / max(length(pGrad), 0.0001);

            pillEdgeCurve = pOmt2;
            pillSlope = (1.5 * pOmt2 / max(pLensH, 0.13)) * (1.88 + 0.62 * liftVal) * rStr;
            pillRim = (1.0 - smoothstep(0.0, 2.2 * density, pInner)) * pillMask;
            float pcd = (pInner - 4.0 * density) / max(3.4 * density, 1.0);
            pillCaustic = exp(-(pcd * pcd)) * pillMask;
            // Real convex droplet magnification pinching rays toward droplet center
            pillZoomOffset = -pp * (0.14 + 0.06 * liftVal) * rStr * pillMask;
        }
    }

    // Fuse capsule surface normal with elevated liquid droplet normal
    float2 totalTilt = n2 * slope + pillN2 * pillSlope * pillMask;
    float3 N = normalize(float3(totalTilt, 1.0));
    float3 I = float3(0.0, 0.0, -1.0);

    float2 maxCoord = max(size - float2(1.0), float2(1.0));
    float curvature = clamp(max(omt2, pillEdgeCurve), 0.0, 1.0);
    float3 refractedRgb;

    // 5-band Cauchy spectral prism refraction on curved bevels & droplet; crisp 1-sample center
    if (curvature > 0.03 || pillMask > 0.02 || quality > 0.5) {
        float thickness = (18.0 + 32.0 * (1.0 - lensH * 0.55) + 18.0 * pillMask) * density * rStr;
        float disp = 0.155 * dStr * (0.35 + 0.65 * curvature);

        float3 rR = refract(I, N, 1.0 / max(1.42 - disp, 1.02));
        float3 rO = refract(I, N, 1.0 / max(1.47 - disp * 0.45, 1.02));
        float3 rG = refract(I, N, 1.0 / 1.52);
        float3 rC = refract(I, N, 1.0 / (1.58 + disp * 0.48));
        float3 rB = refract(I, N, 1.0 / (1.66 + disp));

        float2 baseUv = fragCoord + pillZoomOffset + tiltN * (3.5 * density * curvature);
        float3 sR = float3(content.eval(clamp(baseUv + rR.xy * thickness, float2(1.0), maxCoord)).rgb);
        float3 sG = float3(content.eval(clamp(baseUv + rG.xy * thickness, float2(1.0), maxCoord)).rgb);
        float3 sB = float3(content.eval(clamp(baseUv + rB.xy * thickness, float2(1.0), maxCoord)).rgb);

        if (quality > 0.5 && dStr > 0.12) {
            float3 sO = float3(content.eval(clamp(baseUv + rO.xy * thickness, float2(1.0), maxCoord)).rgb);
            float3 sC = float3(content.eval(clamp(baseUv + rC.xy * thickness, float2(1.0), maxCoord)).rgb);
            refractedRgb = float3(
                sR.r * 0.60 + sO.r * 0.40,
                sG.g * 0.52 + sO.g * 0.24 + sC.g * 0.24,
                sB.b * 0.60 + sC.b * 0.40
            );
        } else {
            refractedRgb = float3(sR.r, sG.g, sB.b);
        }
    } else {
        refractedRgb = float3(content.eval(clamp(fragCoord, float2(1.0), maxCoord)).rgb);
    }

    // Crystal vibrancy boost so underlying colors stay luminous through clear glass
    refractedRgb = boostVibrancy(refractedRgb, mix(1.38, 1.24, lightMode));
    float3 darkTint = float3(float(chrome.r), float(chrome.g), float(chrome.b));
    float3 lightTint = float3(0.985, 0.995, 0.99);
    float3 baseTint = mix(darkTint, lightTint, lightMode);

    // Pure transparent Apple glass body
    float darkMix = mix(0.12, 0.05, omt2);
    float lightMix = mix(0.26, 0.09, omt2);
    float3 glassCol = mix(refractedRgb, baseTint, mix(darkMix, lightMix, lightMode));

    // Floating liquid droplet optical lift
    float dropletGlow = mix(0.11, 0.18, lightMode);
    glassCol = mix(glassCol, clamp(glassCol + float3(dropletGlow), float3(0.0), float3(1.0)), pillMask * 0.88);

    // True 7-band rainbow prismatic refraction along curved meniscus & active droplet rim, reactive to device tilt!
    float cd = (innerDist - 3.2 * density) / max(3.6 * density, 1.0);
    float causticBand = exp(-(cd * cd)) + pillCaustic * 1.15;
    float rimPrism = (1.0 - smoothstep(0.0, 2.4 * density, innerDist)) + pillRim * 1.1;
    float spectrumPhase = (n2.x * 0.42 + n2.y * 0.28) + (p.x / max(size.x, 1.0)) * 0.75 +
        tiltN.x * 0.45 + tiltN.y * 0.30 + pillN2.x * pillMask * 0.35;
    float3 rainbow = thinFilmSpectrum(spectrumPhase);
    float prismWeight = (causticBand * 0.58 + rimPrism * 0.75) * mix(0.32, 0.22, lightMode) * dStr;
    glassCol += rainbow * prismWeight;

    // Schlick Fresnel F(theta) = F0 + (1 - F0)*(1 - cosTheta)^4.2
    float cosTheta = clamp(N.z, 0.0, 1.0);
    float fresnel = 0.04 + 0.96 * pow(max(1.0 - cosTheta, 0.0001), 4.0);

    // Tilt-reactive dual-light studio reflection (Apple top-left key light + bottom-right rim bounce)
    float3 V = float3(0.0, 0.0, 1.0);
    float3 L1 = normalize(float3(-0.36 + tiltN.x * 0.48, -0.80 + tiltN.y * 0.42, 0.44));
    float3 L2 = normalize(float3(0.40 - tiltN.x * 0.35, 0.82 - tiltN.y * 0.32, 0.36));
    float spec1 = pow(max(dot(N, normalize(L1 + V)), 0.0001), 38.0);
    float spec2 = pow(max(dot(N, normalize(L2 + V)), 0.0001), 26.0);

    // Crisp specular hairline around glass perimeter shifting with tilt
    float edgeLine = 1.0 - smoothstep(0.0, 1.5 * density, innerDist);
    float innerSheen = 1.0 - smoothstep(0.0, 13.0 * density, innerDist);
    float diagTopLeft = pow(max(clamp((-n2.x * (0.45 - tiltN.x * 0.3) - n2.y * (0.89 - tiltN.y * 0.25)), 0.0, 1.0), 0.0001), 1.9);
    float diagBotRight = pow(max(clamp((n2.x * (0.42 + tiltN.x * 0.3) + n2.y * (0.90 + tiltN.y * 0.25)), 0.0, 1.0), 0.0001), 2.2);

    // Subtle grounding shadow edge on light mode so transparent glass separates cleanly off pure white pages
    float contactShadow = lightMode * edgeLine * clamp(n2.y, 0.0, 1.0) * 0.14;
    glassCol = max(glassCol - float3(contactShadow), float3(0.0));

    float3 specular = float3(1.0) * (
        fresnel * 0.54 * fStr +
        spec1 * 0.72 * innerSheen * fStr +
        spec2 * 0.40 * innerSheen * fStr +
        edgeLine * (0.68 * diagTopLeft + 0.38 * diagBotRight) * fStr +
        pillRim * 0.68 * fStr
    );

    float3 finalRgb = clamp(glassCol + specular, float3(0.0), float3(1.0));
    float alpha = edgeAlpha * clamp(0.78 + edgeLine * 0.22 + fresnel * 0.14 + pillRim * 0.14, 0.0, 1.0);
    return half4(finalRgb * alpha, alpha);
}
"""

    fun buildActiveGlass(
        lowEnd: Boolean,
        isLightTheme: Boolean,
        refractStrength: Float,
        dispersionStrength: Float,
        fresnelStrength: Float,
    ): ActiveGlass = ActiveGlass(
        moduleId = ModuleId,
        shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createAgslShader(AgslSource) }.getOrNull()
        } else null,
        // Ultra-clear low pre-blur (1.8–2.4dp) so real pixels & rainbow caustics stay razor-sharp!
        blurDp = if (lowEnd) 1.8f else 2.4f,
        marginDp = if (lowEnd) 10f else 15f,
        uniforms = mapOf(
            "refractStrength" to refractStrength.coerceIn(0.2f, 2.2f),
            "dispersionStrength" to dispersionStrength.coerceIn(0.0f, 2.4f),
            "fresnelStrength" to fresnelStrength.coerceIn(0.2f, 2.2f),
            "lightMode" to if (isLightTheme) 1f else 0f,
        ),
        outline = false,
        shadow = true,
        drawsPill = true,
        isNative = true,
        fallback = null,
        shaderSource = AgslSource,
    )
}

/**
 * Refined directional specular + rainbow prism overlay for API 24-32, bottom sheets, dialogs & preview swatches.
 */
@Composable
fun LiquidGlassFallbackOverlay(
    refractStrength: Float,
    dispersionStrength: Float,
    fresnelStrength: Float,
    cornerRadiusFraction: Float = 0.5f,
    isLightTheme: Boolean = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() >= 0.5f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val lowEnd = remember(context) { LowRamGuard.isLowEndDevice(context) }
    val f = fresnelStrength.coerceIn(0.2f, 2.2f)
    val d = dispersionStrength.coerceIn(0.0f, 2.4f)
    val r = refractStrength.coerceIn(0.2f, 2.2f)
    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            drawLiquidGlassOptics(
                cornerRadius = (size.minDimension * cornerRadiusFraction).coerceAtLeast(1f),
                refractStrength = r,
                dispersionStrength = d,
                fresnelStrength = f,
                isLightTheme = isLightTheme,
                lowEnd = lowEnd,
            )
        },
    ) {
        content()
    }
}

internal fun DrawScope.drawLiquidGlassOptics(
    cornerRadius: Float,
    refractStrength: Float,
    dispersionStrength: Float,
    fresnelStrength: Float,
    isLightTheme: Boolean,
    lowEnd: Boolean,
) {
    val cr = CornerRadius(cornerRadius, cornerRadius)

    // Delicate top-left softbox glass sheen
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (if (isLightTheme) 0.48f else 0.18f) * fresnelStrength.coerceAtMost(1.3f)),
            0.24f to Color.White.copy(alpha = (0.04f * refractStrength).coerceAtMost(0.10f)),
            0.76f to Color.Transparent,
            1f to Color.White.copy(alpha = (if (isLightTheme) 0.22f else 0.10f) * fresnelStrength.coerceAtMost(1.3f)),
            start = Offset.Zero,
            end = Offset(size.width * 0.65f, size.height),
        ),
        cornerRadius = cr,
    )

    // Asymmetric directional Fresnel rim
    val borderStroke = 1.25.dp.toPx()
    val half = borderStroke / 2f
    val edgeSize = Size((size.width - borderStroke).coerceAtLeast(1f), (size.height - borderStroke).coerceAtLeast(1f))
    val edgeCorner = CornerRadius((cornerRadius - half).coerceAtLeast(0f))
    val bottomEdge = if (isLightTheme) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = (0.45f * fresnelStrength).coerceAtMost(0.75f))
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (0.82f * fresnelStrength).coerceAtMost(0.96f)),
            0.28f to Color.White.copy(alpha = 0.08f),
            0.72f to Color.Transparent,
            1f to bottomEdge,
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        topLeft = Offset(half, half),
        size = edgeSize,
        cornerRadius = edgeCorner,
        style = Stroke(width = borderStroke),
    )

    // True 7-band rainbow prismatic edge highlight (concentrated on diagonal glass bevels)
    if (dispersionStrength > 0.08f && !lowEnd) {
        val alpha = (if (isLightTheme) 0.26f else 0.24f) * dispersionStrength.coerceAtMost(1.6f)
        drawRoundRect(
            brush = Brush.linearGradient(
                0.00f to Color(0xFFFF5F7E).copy(alpha = alpha),
                0.18f to Color(0xFFFFB84D).copy(alpha = alpha * 0.85f),
                0.36f to Color(0xFF52F29D).copy(alpha = alpha * 0.75f),
                0.55f to Color(0xFF4CE4FF).copy(alpha = alpha * 0.90f),
                0.76f to Color(0xFF7B8BFF).copy(alpha = alpha * 0.85f),
                1.00f to Color(0xFFE06BFF).copy(alpha = alpha),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            topLeft = Offset(half, half),
            size = edgeSize,
            cornerRadius = edgeCorner,
            style = Stroke(width = borderStroke * 1.2f),
        )
    }
}

data class LiquidGlassUiConfig(
    val active: Boolean,
    val lowEnd: Boolean,
    val isLightTheme: Boolean,
    val refractStrength: Float,
    val dispersionStrength: Float,
    val fresnelStrength: Float,
)

/**
 * Resolves live Liquid Glass preference + hardware capability (auto-enabled on strong devices
 * such as Snapdragon 8 / Dimensity 9xxx + RAM > 6GB + API 33+, auto-disabled on low-RAM/weak devices).
 */
@Composable
fun rememberLiquidGlassUiConfig(): LiquidGlassUiConfig {
    val context = LocalContext.current
    val autoCapable = remember(context) { LowRamGuard.supportsLiquidGlass(context) }
    val lowEnd = remember(context) { LowRamGuard.isLowEndDevice(context) }
    val isLightTheme = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() >= 0.5f
    val (modeRaw) = com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.VisualEffectModeKey,
        defaultValue = "",
    )
    val (refract) = com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.LiquidGlassRefractKey,
        defaultValue = 1.0f,
    )
    val (dispersion) = com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.LiquidGlassDispersionKey,
        defaultValue = 1.15f,
    )
    val (fresnel) = com.mochyy.mochymusic.utils.rememberPreference(
        com.mochyy.mochymusic.constants.LiquidGlassFresnelKey,
        defaultValue = 1.0f,
    )
    val active = when (modeRaw) {
        com.mochyy.mochymusic.constants.VisualEffectMode.LIQUID_GLASS.name -> true
        com.mochyy.mochymusic.constants.VisualEffectMode.ORIGINAL.name -> false
        else -> autoCapable
    } && !com.mochyy.mochymusic.ui.theme.LookTheme.noBlur
    return LiquidGlassUiConfig(
        active = active,
        lowEnd = lowEnd,
        isLightTheme = isLightTheme,
        refractStrength = refract.coerceIn(0.2f, 2.2f),
        dispersionStrength = dispersion.coerceIn(0.0f, 2.4f),
        fresnelStrength = fresnel.coerceIn(0.2f, 2.2f),
    )
}

/**
 * Applies iOS 27 Liquid Glass optical sheen + Schlick Fresnel hairline + 7-band rainbow prism bevel
 * to any card, floating pill, search bar, player button, dialog, or bottom sheet on capable devices.
 */
fun Modifier.liquidGlassChrome(
    config: LiquidGlassUiConfig,
    cornerRadiusDp: androidx.compose.ui.unit.Dp = 20.dp,
    intensity: Float = 1f,
): Modifier {
    if (!config.active) return this
    return this.drawWithContent {
        drawContent()
        val cr = cornerRadiusDp.toPx().coerceAtMost(size.minDimension * 0.5f)
        drawLiquidGlassOptics(
            cornerRadius = cr,
            refractStrength = config.refractStrength * intensity,
            dispersionStrength = config.dispersionStrength * intensity,
            fresnelStrength = config.fresnelStrength * intensity,
            isLightTheme = config.isLightTheme,
            lowEnd = config.lowEnd,
        )
    }
}

fun liquidGlassModifier(
    config: LiquidGlassUiConfig,
    cornerRadiusDp: androidx.compose.ui.unit.Dp = 20.dp,
    intensity: Float = 1f,
): Modifier = Modifier.liquidGlassChrome(config, cornerRadiusDp, intensity)
