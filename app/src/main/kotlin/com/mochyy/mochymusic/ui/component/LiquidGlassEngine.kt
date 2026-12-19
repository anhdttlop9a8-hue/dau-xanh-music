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
 * Physically-based Apple iOS 26 Liquid Glass optical engine (AGSL / API 33+).
 *
 * Key difference vs generic frosted blur:
 * - Low pre-blur (3.0–4.5dp) keeps artwork, icons & text behind the capsule visibly sharp so
 *   curved Snell refraction & spectral chromatic dispersion bend real pixels instead of flat soup.
 * - Continuous G2 cubic meniscus height field h(t) = sqrt(1 - (1 - t)^3) eliminates harsh bevel seams.
 * - 5-wavelength Cauchy dispersion (R/O/G/C/B) concentrates spectral fringes strictly on high-curvature
 *   rims and the moving droplet lens — crystal-clear flat interior.
 * - Interactive sliding droplet magnifies content (1.12x–1.16x) with elevated Fresnel rim sheen.
 * - Crystal-clear transparency (dark tint 8–14%, light tint 14–24%) + subtle directional specular arcs.
 */
object LiquidGlassEngine {

    private const val ModuleId = "dauxanh_liquid_glass_ios26_v2"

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
    float edgeAlpha = smoothstep(0.85, -0.85, d);
    if (edgeAlpha <= 0.002) {
        return half4(0.0);
    }

    float rStr = clamp(refractStrength, 0.2, 2.2);
    float dStr = clamp(dispersionStrength, 0.0, 2.4);
    float fStr = clamp(fresnelStrength, 0.2, 2.2);

    // Wide G2 convex meniscus bezel matching Apple iOS 26 capsule glass curvature
    float innerDist = max(-d, 0.0);
    float band = clamp(min(halfSize.y * 0.98, max(26.0 * density, r * 0.92)), 12.0, 180.0);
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

    // Analytic derivative of G2 meniscus curve: strong optical bend at bevel, zero kink inward
    float slope = (1.5 * omt2 / max(lensH, 0.16)) * 1.48 * rStr;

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
        float2 pHalf = float2(pillW * 0.5 * (1.0 + liftVal * 0.11), pillH * 0.5 * (1.0 + liftVal * 0.07));
        float pR = min(pHalf.x, pHalf.y);
        float2 pp = fragCoord - pCenter;
        float dp = sdRoundedBox(pp, pHalf, pR);

        pillMask = smoothstep(1.2, -1.2, dp) * hasPill;
        if (pillMask > 0.004) {
            float pInner = max(-dp, 0.0);
            float pBand = max(min(pHalf.y * 0.96, 22.0 * density), 5.0);
            float pt = clamp(pInner / pBand, 0.0, 1.0);
            float pOmt = 1.0 - pt;
            float pOmt2 = pOmt * pOmt;
            float pLensH = sqrt(max(1.0 - pOmt2 * pOmt, 0.001));

            float pdx = sdRoundedBox(pp + float2(eps, 0.0), pHalf, pR) - sdRoundedBox(pp - float2(eps, 0.0), pHalf, pR);
            float pdy = sdRoundedBox(pp + float2(0.0, eps), pHalf, pR) - sdRoundedBox(pp - float2(0.0, eps), pHalf, pR);
            float2 pGrad = float2(pdx, pdy);
            pillN2 = pGrad / max(length(pGrad), 0.0001);

            pillEdgeCurve = pOmt2;
            pillSlope = (1.5 * pOmt2 / max(pLensH, 0.14)) * (1.72 + 0.55 * liftVal) * rStr;
            pillRim = (1.0 - smoothstep(0.0, 2.0 * density, pInner)) * pillMask;
            float pcd = (pInner - 4.5 * density) / max(3.6 * density, 1.0);
            pillCaustic = exp(-(pcd * pcd)) * pillMask;
            // Real convex droplet magnification pinching rays gently toward lens center
            pillZoomOffset = -pp * (0.11 + 0.05 * liftVal) * rStr * pillMask;
        }
    }

    // Fuse bar surface normal with elevated liquid droplet normal
    float2 totalTilt = n2 * slope + pillN2 * pillSlope * pillMask;
    float3 N = normalize(float3(totalTilt, 1.0));
    float3 I = float3(0.0, 0.0, -1.0);

    float2 maxCoord = max(size - float2(1.0), float2(1.0));
    float curvature = clamp(max(omt2, pillEdgeCurve), 0.0, 1.0);
    float3 refractedRgb;

    // 5-band Cauchy spectral dispersion along curved rims & droplet; sharp 1-sample flat center
    if (curvature > 0.04 || pillMask > 0.02 || quality > 0.5) {
        float thickness = (14.0 + 26.0 * (1.0 - lensH * 0.52) + 16.0 * pillMask) * density * rStr;
        float disp = 0.055 * dStr * (0.42 + 0.58 * curvature);

        float3 rR = refract(I, N, 1.0 / max(1.46 - disp, 1.03));
        float3 rO = refract(I, N, 1.0 / max(1.49 - disp * 0.45, 1.03));
        float3 rG = refract(I, N, 1.0 / 1.52);
        float3 rC = refract(I, N, 1.0 / (1.55 + disp * 0.50));
        float3 rB = refract(I, N, 1.0 / (1.60 + disp));

        float2 baseUv = fragCoord + pillZoomOffset;
        float3 sR = float3(content.eval(clamp(baseUv + rR.xy * thickness, float2(1.0), maxCoord)).rgb);
        float3 sG = float3(content.eval(clamp(baseUv + rG.xy * thickness, float2(1.0), maxCoord)).rgb);
        float3 sB = float3(content.eval(clamp(baseUv + rB.xy * thickness, float2(1.0), maxCoord)).rgb);

        if (quality > 0.5 && dStr > 0.15) {
            float3 sO = float3(content.eval(clamp(baseUv + rO.xy * thickness, float2(1.0), maxCoord)).rgb);
            float3 sC = float3(content.eval(clamp(baseUv + rC.xy * thickness, float2(1.0), maxCoord)).rgb);
            refractedRgb = float3(
                sR.r * 0.62 + sO.r * 0.38,
                sG.g * 0.56 + sO.g * 0.22 + sC.g * 0.22,
                sB.b * 0.62 + sC.b * 0.38
            );
        } else {
            refractedRgb = float3(sR.r, sG.g, sB.b);
        }
    } else {
        refractedRgb = float3(content.eval(clamp(fragCoord, float2(1.0), maxCoord)).rgb);
    }

    // Crystal vibrancy lift — keeps colors crisp and luminous through clear glass
    refractedRgb = boostVibrancy(refractedRgb, mix(1.36, 1.24, lightMode));
    float3 darkTint = float3(float(chrome.r), float(chrome.g), float(chrome.b));
    float3 lightTint = float3(0.97, 0.99, 0.98);
    float3 baseTint = mix(darkTint, lightTint, lightMode);

    // Truly transparent Apple glass body (no muddy gray sticker wash!)
    float darkMix = mix(0.14, 0.06, omt2);
    float lightMix = mix(0.24, 0.10, omt2);
    float3 glassCol = mix(refractedRgb, baseTint, mix(darkMix, lightMix, lightMode));

    // Gentle lens brightening inside active tab droplet so it visibly floats like a bead of water
    float dropletGlow = mix(0.10, 0.16, lightMode);
    glassCol = mix(glassCol, clamp(glassCol + float3(dropletGlow), float3(0.0), float3(1.0)), pillMask * 0.90);

    // Subtle spectral prism caustic ONLY along curved glass meniscus (not painted RGB stripes!)
    float cd = (innerDist - 5.2 * density) / max(4.0 * density, 1.0);
    float causticBand = exp(-(cd * cd)) + pillCaustic * 0.85;
    float prismPhase = n2.x * 0.85 + n2.y * 0.35 + pillN2.x * pillMask * 0.7;
    float3 spectral = float3(
        0.5 + 0.5 * clamp(prismPhase, -1.0, 1.0),
        0.55 + 0.25 * (1.0 - abs(prismPhase)),
        0.5 - 0.5 * clamp(prismPhase, -1.0, 1.0)
    );
    glassCol += spectral * causticBand * mix(0.14, 0.09, lightMode) * dStr;

    // Schlick Fresnel F(theta) = F0 + (1 - F0)*(1 - cosTheta)^5
    float cosTheta = clamp(N.z, 0.0, 1.0);
    float fresnel = 0.04 + 0.96 * pow(max(1.0 - cosTheta, 0.0001), 4.2);

    // Asymmetric dual-light studio reflection (Apple top-left key light + delicate bottom-right bounce)
    float3 V = float3(0.0, 0.0, 1.0);
    float3 L1 = normalize(float3(-0.38, -0.82, 0.42));
    float3 L2 = normalize(float3(0.42, 0.84, 0.34));
    float spec1 = pow(max(dot(N, normalize(L1 + V)), 0.0001), 42.0);
    float spec2 = pow(max(dot(N, normalize(L2 + V)), 0.0001), 28.0);

    // Razor-sharp 1.3dp directional specular hairline fading naturally on vertical sides
    float edgeLine = 1.0 - smoothstep(0.0, 1.45 * density, innerDist);
    float innerSheen = 1.0 - smoothstep(0.0, 12.0 * density, innerDist);
    float diagTopLeft = pow(max(clamp((-n2.x * 0.45 - n2.y * 0.89), 0.0, 1.0), 0.0001), 2.0);
    float diagBotRight = pow(max(clamp((n2.x * 0.42 + n2.y * 0.90), 0.0, 1.0), 0.0001), 2.4);

    // Crisp contact shadow rim on light mode so transparent glass separates cleanly off white pages
    float contactShadow = lightMode * edgeLine * clamp(n2.y, 0.0, 1.0) * 0.16;
    glassCol = max(glassCol - float3(contactShadow), float3(0.0));

    float3 specular = float3(1.0) * (
        fresnel * 0.56 * fStr +
        spec1 * 0.68 * innerSheen * fStr +
        spec2 * 0.38 * innerSheen * fStr +
        edgeLine * (0.64 * diagTopLeft + 0.36 * diagBotRight) * fStr +
        pillRim * 0.62 * fStr
    );

    float3 finalRgb = clamp(glassCol + specular, float3(0.0), float3(1.0));
    // Soft organic capsule alpha
    float alpha = edgeAlpha * clamp(0.76 + edgeLine * 0.24 + fresnel * 0.14 + pillRim * 0.14, 0.0, 1.0);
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
        // Crystal-clear low pre-blur (3.0–4.5dp) so real pixels visibly refract & bend through glass!
        blurDp = if (lowEnd) 3.0f else 4.5f,
        marginDp = if (lowEnd) 10f else 14f,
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
 * Refined directional specular overlay for API 24-32, bottom sheets, dialogs & preview swatches.
 * Avoids flat painted rainbow outlines so fallback glass feels natural and translucent.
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

    // Delicate top-left softbox sheen fading quickly into clear crystal interior
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (if (isLightTheme) 0.44f else 0.16f) * fresnelStrength.coerceAtMost(1.3f)),
            0.22f to Color.White.copy(alpha = (0.04f * refractStrength).coerceAtMost(0.10f)),
            0.78f to Color.Transparent,
            1f to Color.White.copy(alpha = (if (isLightTheme) 0.18f else 0.09f) * fresnelStrength.coerceAtMost(1.3f)),
            start = Offset.Zero,
            end = Offset(size.width * 0.65f, size.height),
        ),
        cornerRadius = cr,
    )

    // Asymmetric directional Fresnel rim (bright top-left & subtle bottom-right arc, fades near vertical sides)
    val borderStroke = 1.15.dp.toPx()
    val half = borderStroke / 2f
    val edgeSize = Size((size.width - borderStroke).coerceAtLeast(1f), (size.height - borderStroke).coerceAtLeast(1f))
    val edgeCorner = CornerRadius((cornerRadius - half).coerceAtLeast(0f))
    val bottomEdge = if (isLightTheme) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = (0.42f * fresnelStrength).coerceAtMost(0.72f))
    drawRoundRect(
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = (0.78f * fresnelStrength).coerceAtMost(0.95f)),
            0.28f to Color.White.copy(alpha = 0.06f),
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

    // Subtle localized dispersion shimmer only when enabled (directional, never a flat full box outline)
    if (dispersionStrength > 0.1f && !lowEnd) {
        val alpha = (if (isLightTheme) 0.11f else 0.09f) * dispersionStrength.coerceAtMost(1.6f)
        drawRoundRect(
            brush = Brush.horizontalGradient(
                0f to Color(0xFFFF7A90).copy(alpha = alpha),
                0.28f to Color.Transparent,
                0.72f to Color.Transparent,
                1f to Color(0xFF5CE1FF).copy(alpha = alpha),
            ),
            topLeft = Offset(half, half),
            size = edgeSize,
            cornerRadius = edgeCorner,
            style = Stroke(width = borderStroke * 1.1f),
        )
    }
}
