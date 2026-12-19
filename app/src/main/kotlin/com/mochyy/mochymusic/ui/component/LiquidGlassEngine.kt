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
 * Physically-based iOS 26/27 Liquid Glass optical shader (AGSL / API 33+).
 *
 * Mathematical optics pipeline:
 * 1. Capsule SDF (bar) + Interactive Sliding Droplet SDF (active tab pill: `pill`, `pillShown`, `pillLift`)
 * 2. Continuous convex spherical-meniscus height field h(d) = sqrt(1 - (1 - t)^2)
 * 3. Analytic surface normal N from central-difference SDF gradient + optical magnification inside droplet
 * 4. Snell's Law ray refraction (n1 sin θ1 = n2 sin θ2, glass IOR = 1.52)
 * 5. Cauchy chromatic dispersion across RGB wavelengths (IOR_R = 1.49, IOR_G = 1.52, IOR_B = 1.56)
 * 6. Schlick Fresnel reflectance F(θ) = F0 + (1 - F0)(1 - cos θ)^5 (F0 = 0.04)
 * 7. Dual-light softbox + bottom bounce specular reflections + Gaussian caustic rim
 * 8. Full Light / Dark theme optical adaptation (`lightMode` uniform)
 * 9. Low-RAM GPU optimization: flat center slab uses 1 sample; curved rim & moving droplet keep 100% 3-channel dispersion
 */
object LiquidGlassEngine {

    private const val ModuleId = "dauxanh_liquid_glass_ios26"

    // Strict AGSL (SkSL) source — verified float2/float3/half4/content.eval/premultiplied alpha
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

half4 main(float2 fragCoord) {
    float2 center = size * 0.5;
    float2 innerSize = max(size - float2(margin * 2.0), float2(2.0));
    float2 halfSize = innerSize * 0.5;
    float r = clamp(radius, 1.0, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - center;

    float d = sdRoundedBox(p, halfSize, r);
    float edgeAlpha = smoothstep(0.9, -0.9, d);
    if (edgeAlpha <= 0.002) {
        return half4(0.0);
    }

    float rStr = clamp(refractStrength, 0.2, 2.2);
    float dStr = clamp(dispersionStrength, 0.0, 2.4);
    float fStr = clamp(fresnelStrength, 0.2, 2.2);

    // Outer glass bar meniscus height & normal
    float innerDist = max(-d, 0.0);
    float band = clamp(min(halfSize.y * 0.96, max(20.0 * density, r)), 10.0, 150.0);
    float t = clamp(innerDist / band, 0.0, 1.0);
    float oneMinusT = 1.0 - t;
    float lensH = sqrt(max(1.0 - oneMinusT * oneMinusT, 0.0));

    float eps = 1.0;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
    float2 grad = float2(dx, dy);
    float2 n2 = grad / max(length(grad), 0.0001);

    // Non-linear meniscus slope: crisp optical bend at glass rim, smooth lens curve inward
    float slope = (oneMinusT / max(lensH, 0.19)) * 1.15 * rStr;

    // Interactive iOS 26 sliding liquid droplet lens (active tab pill)
    float pillW = max(pill.z - pill.x, 0.0);
    float pillH = max(pill.w - pill.y, 0.0);
    float hasPill = step(2.0, pillW) * step(2.0, pillH) * clamp(pillShown, 0.0, 1.0);

    float pillMask = 0.0;
    float pillRim = 0.0;
    float2 pillN2 = float2(0.0);
    float pillSlope = 0.0;
    float2 pillZoomOffset = float2(0.0);

    if (hasPill > 0.01) {
        float2 pCenter = float2((pill.x + pill.z) * 0.5, (pill.y + pill.w) * 0.5);
        float liftExpand = 1.0 + clamp(pillLift, 0.0, 1.0) * 0.10;
        float2 pHalf = float2(pillW * 0.5 * liftExpand, pillH * 0.5 * (1.0 + clamp(pillLift, 0.0, 1.0) * 0.06));
        float pR = min(pHalf.x, pHalf.y);
        float2 pp = fragCoord - pCenter;
        float dp = sdRoundedBox(pp, pHalf, pR);

        pillMask = smoothstep(1.2, -1.2, dp) * hasPill;
        if (pillMask > 0.005) {
            float pInner = max(-dp, 0.0);
            float pBand = max(min(pHalf.y * 0.92, 16.0 * density), 4.0);
            float pt = clamp(pInner / pBand, 0.0, 1.0);
            float pOneMinus = 1.0 - pt;
            float pLensH = sqrt(max(1.0 - pOneMinus * pOneMinus, 0.0));

            float pdx = sdRoundedBox(pp + float2(eps, 0.0), pHalf, pR) - sdRoundedBox(pp - float2(eps, 0.0), pHalf, pR);
            float pdy = sdRoundedBox(pp + float2(0.0, eps), pHalf, pR) - sdRoundedBox(pp - float2(0.0, eps), pHalf, pR);
            float2 pGrad = float2(pdx, pdy);
            pillN2 = pGrad / max(length(pGrad), 0.0001);

            pillSlope = (pOneMinus / max(pLensH, 0.16)) * (1.45 + 0.45 * clamp(pillLift, 0.0, 1.0)) * rStr;
            pillRim = (1.0 - smoothstep(0.0, 2.2 * density, pInner)) * pillMask;
            // Subtle real magnifying-lens pinch toward droplet center
            pillZoomOffset = -pp * (0.065 + 0.045 * clamp(pillLift, 0.0, 1.0)) * rStr * pillMask;
        }
    }

    // Fuse bar surface normal with elevated liquid droplet normal
    float2 totalTilt = n2 * slope + pillN2 * pillSlope * pillMask;
    float3 N = normalize(float3(totalTilt, 1.0));
    float3 I = float3(0.0, 0.0, -1.0);

    float2 maxCoord = max(size - float2(1.0), float2(1.0));
    float3 refractedRgb;

    // Low-end fillrate path: 3-channel Cauchy RGB dispersion on curved rim + moving droplet, 1-sample on flat center
    float needsDispersion = max(step(0.03, oneMinusT), step(0.02, pillMask));
    if (needsDispersion > 0.5 || quality > 0.5) {
        float thickness = (10.0 + 22.0 * (1.0 - lensH * 0.58) + 12.0 * pillMask) * density * rStr;
        float disp = 0.038 * dStr;
        float etaR = 1.0 / max(1.49 - disp, 1.04);
        float etaG = 1.0 / 1.52;
        float etaB = 1.0 / (1.56 + disp);

        float3 rR = refract(I, N, etaR);
        float3 rG = refract(I, N, etaG);
        float3 rB = refract(I, N, etaB);

        float2 baseUv = fragCoord + pillZoomOffset;
        float2 uvR = clamp(baseUv + rR.xy * thickness, float2(1.0), maxCoord);
        float2 uvG = clamp(baseUv + rG.xy * thickness, float2(1.0), maxCoord);
        float2 uvB = clamp(baseUv + rB.xy * thickness, float2(1.0), maxCoord);

        half4 sR = content.eval(uvR);
        half4 sG = content.eval(uvG);
        half4 sB = content.eval(uvB);
        refractedRgb = float3(float(sR.r), float(sG.g), float(sB.b));
    } else {
        float2 uvCenter = clamp(fragCoord, float2(1.0), maxCoord);
        half4 sC = content.eval(uvCenter);
        refractedRgb = float3(float(sC.r), float(sC.g), float(sC.b));
    }

    // Crystal-clear Apple vibrancy boost + Light/Dark adaptive glass tint
    refractedRgb = boostVibrancy(refractedRgb, mix(1.30, 1.18, lightMode));
    float3 darkGlass = float3(float(chrome.r), float(chrome.g), float(chrome.b));
    float3 lightGlass = float3(0.96, 0.98, 0.97);
    float3 baseTint = mix(darkGlass, lightGlass, lightMode);

    // Keep glass genuinely transparent so curved refraction & magnification shine through
    float darkMix = mix(0.28, 0.14, oneMinusT * oneMinusT);
    float lightMix = mix(0.46, 0.24, oneMinusT * oneMinusT);
    float tintMix = mix(darkMix, lightMix, lightMode);
    float3 glassCol = mix(refractedRgb, baseTint, tintMix);

    // Active droplet brightening / subtle tinted optical lift
    float3 dropletLift = mix(float3(1.0), float3(0.92, 1.0, 0.96), 0.35);
    glassCol = mix(glassCol, clamp(glassCol + dropletLift * mix(0.11, 0.18, lightMode), float3(0.0), float3(1.0)), pillMask * 0.85);

    // Gaussian inner lens caustics along curved meniscus
    float cd = (innerDist - 6.0 * density) / max(4.2 * density, 1.0);
    float causticBand = exp(-(cd * cd));
    float3 spectral = float3(
        0.95 + 0.10 * n2.x,
        0.98,
        0.95 - 0.10 * n2.x
    );
    glassCol += spectral * causticBand * mix(0.11, 0.08, lightMode) * dStr;

    // Schlick Fresnel F(theta) = F0 + (1 - F0) * (1 - cosTheta)^5
    float cosTheta = clamp(N.z, 0.0, 1.0);
    float fresnel = 0.04 + 0.96 * pow(max(1.0 - cosTheta, 0.0001), 5.0);

    // Dual-light studio reflection model: cool overhead softbox + warm grazing lower bounce
    float3 V = float3(0.0, 0.0, 1.0);
    float3 L1 = normalize(float3(-0.30, -0.85, 0.43));
    float3 L2 = normalize(float3(0.36, 0.86, 0.35));
    float3 H1 = normalize(L1 + V);
    float3 H2 = normalize(L2 + V);
    float spec1 = pow(max(dot(N, H1), 0.0001), 32.0);
    float spec2 = pow(max(dot(N, H2), 0.0001), 22.0);

    float edgeLine = 1.0 - smoothstep(0.0, 1.9 * density, innerDist);
    float innerSheen = 1.0 - smoothstep(0.0, 10.5 * density, innerDist);
    float topGrazing = clamp((-n2.y) * 0.5 + 0.5, 0.0, 1.0);
    float botGrazing = clamp(n2.y * 0.5 + 0.5, 0.0, 1.0);

    // Light mode adds subtle cool bottom rim depth so glass stands out crisply against white pages
    float lightDepthShadow = lightMode * edgeLine * botGrazing * 0.14;
    glassCol = max(glassCol - float3(lightDepthShadow), float3(0.0));

    float specBoost = mix(1.0, 1.18, lightMode);
    float3 specular = float3(1.0) * (
        fresnel * 0.62 * fStr +
        spec1 * 0.54 * innerSheen * fStr * specBoost +
        spec2 * 0.30 * innerSheen * fStr +
        edgeLine * (0.44 * topGrazing + 0.24 * botGrazing * (1.0 - lightMode * 0.45)) * fStr +
        pillRim * 0.52 * fStr
    );

    float3 finalRgb = clamp(glassCol + specular, float3(0.0), float3(1.0));
    float alpha = edgeAlpha * clamp(0.86 + edgeLine * 0.14 + fresnel * 0.08 + pillRim * 0.08, 0.0, 1.0);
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
        // Keep 100% optical shader math on low-end devices while dialing Gaussian pre-blur slightly lighter
        blurDp = if (lowEnd) 10f else 16f,
        marginDp = if (lowEnd) 8f else 12f,
        uniforms = mapOf(
            "refractStrength" to refractStrength.coerceIn(0.2f, 2.2f),
            "dispersionStrength" to dispersionStrength.coerceIn(0.0f, 2.4f),
            "fresnelStrength" to fresnelStrength.coerceIn(0.2f, 2.2f),
            "lightMode" to if (isLightTheme) 1f else 0f,
        ),
        outline = false,
        shadow = true,
        // Critical: hands active tab sliding pill geometry straight into our AGSL droplet shader
        drawsPill = true,
        isNative = true,
        fallback = null,
        shaderSource = AgslSource,
    )
}

/**
 * Light/Dark adaptive GPU Canvas Liquid Glass overlay for Android 7-12 (API 24-32),
 * bottom sheets, dialogs, and live preview swatches.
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
    val topSpecAlpha = if (isLightTheme) (0.55f * fresnelStrength).coerceAtMost(0.82f) else (0.20f * fresnelStrength).coerceAtMost(0.38f)
    val botBounceAlpha = if (isLightTheme) (0.22f * fresnelStrength).coerceAtMost(0.36f) else (0.14f * fresnelStrength).coerceAtMost(0.28f)

    // Meniscus studio softbox top reflection + subtle lower caustic bounce
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = topSpecAlpha),
            0.24f to Color.White.copy(alpha = (0.05f * refractStrength).coerceAtMost(0.14f)),
            0.76f to Color.Transparent,
            1f to Color.White.copy(alpha = botBounceAlpha),
        ),
        cornerRadius = cr,
    )

    // Cauchy RGB prismatic dispersion rim hairlines
    if (dispersionStrength > 0.05f && !lowEnd) {
        val dispAlpha = (if (isLightTheme) 0.22f else 0.16f) * dispersionStrength
        val clampedDisp = dispAlpha.coerceAtMost(0.32f)
        val inset = 1.6f
        drawRoundRect(
            color = Color(0xFFFF6B81).copy(alpha = clampedDisp),
            topLeft = Offset(inset, inset * 0.5f),
            size = Size((size.width - inset * 2f).coerceAtLeast(1f), (size.height - inset).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((cornerRadius - inset).coerceAtLeast(0f)),
            style = Stroke(width = 1.5f),
        )
        drawRoundRect(
            color = Color(0xFF4BE8FF).copy(alpha = clampedDisp),
            topLeft = Offset(inset * 0.5f, inset),
            size = Size((size.width - inset).coerceAtLeast(1f), (size.height - inset * 2f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((cornerRadius - inset).coerceAtLeast(0f)),
            style = Stroke(width = 1.5f),
        )
    }

    // Crisp Fresnel rim border (luminous specular white top-left + depth hairline bottom-right on light mode)
    val borderStroke = 1.35.dp.toPx()
    val half = borderStroke / 2f
    val bottomEdgeColor = if (isLightTheme) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = (0.48f * fresnelStrength).coerceAtMost(0.80f))
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (0.76f * fresnelStrength).coerceAtMost(0.95f)),
            0.38f to Color.White.copy(alpha = (0.20f * fresnelStrength).coerceAtMost(0.38f)),
            0.72f to Color.White.copy(alpha = (0.12f * fresnelStrength).coerceAtMost(0.24f)),
            1f to bottomEdgeColor,
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        topLeft = Offset(half, half),
        size = Size((size.width - borderStroke).coerceAtLeast(1f), (size.height - borderStroke).coerceAtLeast(1f)),
        cornerRadius = CornerRadius((cornerRadius - half).coerceAtLeast(0f)),
        style = Stroke(width = borderStroke),
    )
}
