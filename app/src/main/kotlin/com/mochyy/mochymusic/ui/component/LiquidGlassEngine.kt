package com.mochyy.mochymusic.ui.component

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.modules.skin.ActiveGlass
import com.mochyy.mochymusic.utils.LowRamGuard

/**
 * Physically-based iOS Liquid Glass optical shader (AGSL / API 33+).
 *
 * Implements:
 * - Rounded-capsule signed distance field (SDF)
 * - Continuous convex meniscus dome height profile h(d)
 * - Analytic surface normal N from SDF gradient
 * - Snell's Law refraction (n1 sin θ1 = n2 sin θ2, glass IOR = 1.52)
 * - Cauchy-style chromatic dispersion (separate RGB indices: 1.49 / 1.52 / 1.56)
 * - Schlick Fresnel reflectance F(θ) = F0 + (1 - F0)(1 - cos θ)^5
 * - Dual-light softbox + bottom bounce specular edge reflections
 * - Subsurface vibrancy boost with legibility-safe tint
 * - Low-end fillrate path: keeps 100% optical rim math while using 1 sample inside the flat center slab
 */
object LiquidGlassEngine {

    private const val ModuleId = "dauxanh_liquid_glass_ios"

    // Strict AGSL (SkSL) source — verified float2/float3/half4/content.eval syntax
    const val AgslSource: String = """
uniform shader content;
uniform float2 size;
uniform float margin;
uniform float radius;
uniform float density;
uniform float quality;
layout(color) uniform half4 chrome;
uniform float refractStrength;
uniform float dispersionStrength;
uniform float fresnelStrength;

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

    float innerDist = max(-d, 0.0);
    float band = clamp(min(halfSize.y * 0.94, max(18.0 * density, r * 0.98)), 8.0, 140.0);
    float t = clamp(innerDist / band, 0.0, 1.0);
    float oneMinusT = 1.0 - t;
    float lensH = sqrt(max(1.0 - oneMinusT * oneMinusT, 0.0));

    // Analytic outward 2D normal from SDF central differences
    float eps = 1.0;
    float dx = sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r);
    float dy = sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r);
    float2 grad = float2(dx, dy);
    float2 n2 = grad / max(length(grad), 0.0001);

    float slope = (oneMinusT / max(lensH, 0.22)) * 0.90 * clamp(refractStrength, 0.1, 2.2);
    float3 N = normalize(float3(n2 * slope, 1.0));
    float3 I = float3(0.0, 0.0, -1.0);

    float2 maxCoord = max(size - float2(1.0), float2(1.0));
    float3 refractedRgb;

    // Smart low-end optimization: flat center uses 1 sample, curved meniscus rim uses full 3-channel RGB dispersion
    float rimActive = step(0.04, oneMinusT);
    if (rimActive > 0.5 || quality > 0.5) {
        float thickness = (8.0 + 18.0 * (1.0 - lensH * 0.65)) * density * clamp(refractStrength, 0.1, 2.2);
        float disp = 0.032 * clamp(dispersionStrength, 0.0, 2.5);
        float etaR = 1.0 / max(1.49 - disp, 1.05);
        float etaG = 1.0 / 1.52;
        float etaB = 1.0 / (1.56 + disp);

        float3 rR = refract(I, N, etaR);
        float3 rG = refract(I, N, etaG);
        float3 rB = refract(I, N, etaB);

        float2 uvR = clamp(fragCoord + rR.xy * thickness, float2(1.0), maxCoord);
        float2 uvG = clamp(fragCoord + rG.xy * thickness, float2(1.0), maxCoord);
        float2 uvB = clamp(fragCoord + rB.xy * thickness, float2(1.0), maxCoord);

        half4 sR = content.eval(uvR);
        half4 sG = content.eval(uvG);
        half4 sB = content.eval(uvB);
        refractedRgb = float3(float(sR.r), float(sG.g), float(sB.b));
    } else {
        float2 uvCenter = clamp(fragCoord, float2(1.0), maxCoord);
        half4 sC = content.eval(uvCenter);
        refractedRgb = float3(float(sC.r), float(sC.g), float(sC.b));
    }

    // Subtle Apple vibrancy boost + translucent dark glass absorption (keeps icons crisp)
    refractedRgb = boostVibrancy(refractedRgb, 1.24);
    float3 baseTint = float3(float(chrome.r), float(chrome.g), float(chrome.b));
    float tintMix = mix(0.42, 0.24, oneMinusT * oneMinusT);
    float3 glassCol = mix(refractedRgb, baseTint, tintMix);

    // Subtle inner lens caustics along curved meniscus (Gaussian bell, zero pow/NaN risk)
    float cd = (innerDist - 6.5 * density) / max(4.5 * density, 1.0);
    float causticBand = exp(-(cd * cd));
    float3 spectral = float3(
        0.92 + 0.08 * n2.x,
        0.95,
        0.92 - 0.08 * n2.x
    );
    glassCol += spectral * causticBand * 0.09 * clamp(dispersionStrength, 0.0, 2.5);

    // Schlick Fresnel reflectance F(theta) = F0 + (1 - F0)*(1 - cosTheta)^5
    float cosTheta = clamp(N.z, 0.0, 1.0);
    float fresnel = 0.04 + 0.96 * pow(max(1.0 - cosTheta, 0.0001), 5.0);
    float fScale = clamp(fresnelStrength, 0.1, 2.2);

    // Dual light model: overhead softbox key + subtle bottom rim bounce (signature iOS Liquid Glass glint)
    float3 V = float3(0.0, 0.0, 1.0);
    float3 L1 = normalize(float3(-0.32, -0.84, 0.44));
    float3 L2 = normalize(float3(0.38, 0.86, 0.34));
    float3 H1 = normalize(L1 + V);
    float3 H2 = normalize(L2 + V);
    float spec1 = pow(max(dot(N, H1), 0.0001), 36.0);
    float spec2 = pow(max(dot(N, H2), 0.0001), 24.0);

    float edgeLine = 1.0 - smoothstep(0.0, 1.8 * density, innerDist);
    float innerSheen = 1.0 - smoothstep(0.0, 9.0 * density, innerDist);
    float topGrazing = clamp((-n2.y) * 0.5 + 0.5, 0.0, 1.0);
    float botGrazing = clamp(n2.y * 0.5 + 0.5, 0.0, 1.0);

    float3 specular = float3(1.0) * (
        fresnel * 0.55 * fScale +
        spec1 * 0.48 * innerSheen * fScale +
        spec2 * 0.28 * innerSheen * fScale +
        edgeLine * (0.34 * topGrazing + 0.22 * botGrazing) * fScale
    );

    float3 finalRgb = clamp(glassCol + specular, float3(0.0), float3(1.0));
    float alpha = edgeAlpha * clamp(0.84 + edgeLine * 0.14 + fresnel * 0.10, 0.0, 1.0);
    return half4(finalRgb * alpha, alpha);
}
"""

    fun buildActiveGlass(
        lowEnd: Boolean,
        refractStrength: Float,
        dispersionStrength: Float,
        fresnelStrength: Float,
    ): ActiveGlass = ActiveGlass(
        moduleId = ModuleId,
        shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { createAgslShader(AgslSource) }.getOrNull()
        } else null,
        // Keep full optical shader fidelity on low-RAM phones while lightening Gaussian blur radius
        blurDp = if (lowEnd) 11f else 18f,
        marginDp = if (lowEnd) 6f else 10f,
        uniforms = mapOf(
            "refractStrength" to refractStrength.coerceIn(0.2f, 2.0f),
            "dispersionStrength" to dispersionStrength.coerceIn(0.0f, 2.2f),
            "fresnelStrength" to fresnelStrength.coerceIn(0.2f, 2.0f),
        ),
        outline = false,
        shadow = true,
        drawsPill = false,
        isNative = true,
        fallback = null,
        shaderSource = AgslSource,
    )
}

/**
 * High-craft GPU Canvas overlay for Android 7–12 (API 24–32) or when backdrop isn't recorded yet:
 * draws Fresnel directional sheen, subtle RGB chromatic dispersion rim lines, and crisp glass meniscus bevel.
 */
@Composable
fun LiquidGlassFallbackOverlay(
    refractStrength: Float,
    dispersionStrength: Float,
    fresnelStrength: Float,
    cornerRadiusFraction: Float = 0.5f,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val lowEnd = remember(context) { LowRamGuard.isLowEndDevice(context) }
    val f = fresnelStrength.coerceIn(0.2f, 2.0f)
    val d = dispersionStrength.coerceIn(0.0f, 2.2f)
    val r = refractStrength.coerceIn(0.2f, 2.0f)
    Box(
        modifier = modifier.drawWithContent {
            drawContent()
            drawLiquidGlassOptics(
                cornerRadius = (size.minDimension * cornerRadiusFraction).coerceAtLeast(1f),
                refractStrength = r,
                dispersionStrength = d,
                fresnelStrength = f,
                lowEnd = lowEnd,
            )
        },
    ) {
        content()
    }
}

private fun DrawScope.drawLiquidGlassOptics(
    cornerRadius: Float,
    refractStrength: Float,
    dispersionStrength: Float,
    fresnelStrength: Float,
    lowEnd: Boolean,
) {
    val cr = CornerRadius(cornerRadius, cornerRadius)
    // Soft meniscus subsurface sheen (top softbox + lower bounce)
    drawRoundRect(
        brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = (0.16f * fresnelStrength).coerceAtMost(0.32f)),
            0.22f to Color.White.copy(alpha = (0.04f * refractStrength).coerceAtMost(0.10f)),
            0.78f to Color.Transparent,
            1f to Color.White.copy(alpha = (0.11f * fresnelStrength).coerceAtMost(0.24f)),
        ),
        cornerRadius = cr,
    )

    // Subtle RGB chromatic dispersion edge lines (Cauchy splitting illusion along curved rim)
    if (dispersionStrength > 0.05f && !lowEnd) {
        val dispAlpha = (0.14f * dispersionStrength).coerceAtMost(0.26f)
        val inset = 1.6f
        drawRoundRect(
            color = Color(0xFFFF6E7F).copy(alpha = dispAlpha),
            topLeft = Offset(inset, inset * 0.5f),
            size = Size((size.width - inset * 2f).coerceAtLeast(1f), (size.height - inset).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((cornerRadius - inset).coerceAtLeast(0f)),
            style = Stroke(width = 1.4f),
        )
        drawRoundRect(
            color = Color(0xFF6EF5FF).copy(alpha = dispAlpha),
            topLeft = Offset(inset * 0.5f, inset),
            size = Size((size.width - inset).coerceAtLeast(1f), (size.height - inset * 2f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius((cornerRadius - inset).coerceAtLeast(0f)),
            style = Stroke(width = 1.4f),
        )
    }

    // Crisp Fresnel specular glass rim
    val borderStroke = 1.3.dp.toPx()
    val half = borderStroke / 2f
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (0.58f * fresnelStrength).coerceAtMost(0.88f)),
            0.35f to Color.White.copy(alpha = (0.16f * fresnelStrength).coerceAtMost(0.32f)),
            0.70f to Color.White.copy(alpha = (0.10f * fresnelStrength).coerceAtMost(0.22f)),
            1f to Color.White.copy(alpha = (0.44f * fresnelStrength).coerceAtMost(0.76f)),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        topLeft = Offset(half, half),
        size = Size((size.width - borderStroke).coerceAtLeast(1f), (size.height - borderStroke).coerceAtLeast(1f)),
        cornerRadius = CornerRadius((cornerRadius - half).coerceAtLeast(0f)),
        style = Stroke(width = borderStroke),
    )
}
