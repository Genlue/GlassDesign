// Adapted from Hyper Apple Glass (AppleGlass-17) by Neoruaa / Glasmio — Apache License 2.0
// Framework: HyperRoundCorners (Apache-2.0) / AppleGlass-17 by Neoruaa (Apache-2.0).
// Only the AGSL optical algorithm and tuned optical constants are ported; no native binaries,
// ELF objects, shell scripts or module assets are redistributed.
package com.glassdesign.glass.apple

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.CrystalLayerBackdrop
import com.glassdesign.glass.CachedCrystalOutline
import com.glassdesign.glass.arcCircleUniforms
import com.glassdesign.glass.arcEndpointUniforms
import com.glassdesign.glass.computeGlassDropletGeometry
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Read-only diagnostics for instrumented verification that the AppleGlass AGSL shader compiled
 * and actually participated in drawing rather than silently falling back. Never affects rendering.
 */
internal object AppleGlassDiagnostics {
    private val compileFailures = AtomicLong(0L)
    private val drawErrors = AtomicLong(0L)
    private val fallbackDraws = AtomicLong(0L)
    private val renderedSurfaces = AtomicLong(0L)

    /** Whether the most recent [RuntimeShader] + RenderEffect creation succeeded. */
    @Volatile
    var isRuntimeShaderCompiled: Boolean = false
        private set

    /** Last captured compile or uniform/draw exception (including full stack trace / AGSL message). */
    @Volatile
    var lastErrorMessage: String? = null
        private set

    val shaderCompileFailureCount: Long
        get() = compileFailures.get()

    val drawErrorCount: Long
        get() = drawErrors.get()

    val fallbackDrawCount: Long
        get() = fallbackDraws.get()

    /** Most recent early-return / non-AppleGlass fallback reason observed while drawing. */
    @Volatile
    var totalFallbackReason: String? = null
        private set

    /** Number of times the AppleGlass shader layer was drawn into a surface canvas. */
    val renderedWithAppleGlassCount: Long
        get() = renderedSurfaces.get()

    val renderedWithAppleGlass: Boolean
        get() = renderedSurfaces.get() > 0L

    internal fun markShaderCompiled() {
        isRuntimeShaderCompiled = true
    }

    internal fun markShaderCompileFailed(error: Throwable) {
        isRuntimeShaderCompiled = false
        compileFailures.incrementAndGet()
        lastErrorMessage = error.stackTraceToString()
    }

    internal fun markDrawError(stage: String, error: Throwable) {
        drawErrors.incrementAndGet()
        lastErrorMessage = "$stage: ${error.stackTraceToString()}"
    }

    internal fun markFallbackDraw(reason: String) {
        fallbackDraws.incrementAndGet()
        totalFallbackReason = reason
    }

    internal fun markAppleGlassRendered() {
        renderedSurfaces.incrementAndGet()
    }
}

/**
 * Pure Kotlin optical constants shared between the AppleGlass AGSL uniform bindings and JVM tests.
 * Refraction lens band (`refractionLensHeightDp = 12.5`) is intentionally decoupled from the narrow
 * specular highlight band (`highlightBandDp = 2.0`), soft halo (`highlightHaloDp = 4.0`), fine rim
 * line (`rimWidthDp = 1.6`) and side thickness darkening (`sideDarkenDepthDp = 2.5`, `colorBias`).
 */
internal object AppleGlassOpticalTuning {
    const val refractionLensHeightDp: Float = 12.5f
    const val highlightBandDp: Float = 2.0f
    const val highlightHaloDp: Float = 4.0f
    const val rimWidthDp: Float = 1.6f
    const val rimScale: Float = 0.7f
    const val highlightScale: Float = 0.38f
    const val sideDarkenDepthDp: Float = 2.5f
    const val colorBias: Float = -0.22f
}

/**
 * Clean Android AGSL port of the AppleGlass-17 main glass material. Geometry field switches via
 * `uDropletMode` between the exact four-arc droplet arc-segment SDF (4 arcs from
 * `GlassDropletGeometry`, matching `GlassDropletCapsuleShape`) and an exact rounded-box
 * SDF using the component's actual `cornerRadius`. Refraction keeps its `12.5dp` spherical lens band
 * while color highlights use an independent ~2dp narrow band + low-weight <=4dp halo, a ~1.6dp fine
 * rim line, and a <=2.5dp self-color darkening arc (`colorBias = -0.22`).
 *
 * Sampling & LOD strategy:
 * - Bound through `RenderEffect.createRuntimeShaderEffect(shader, "content")` onto a dedicated
 *   [GraphicsLayer] whose recorded content is ONLY the captured background backdrop (never the
 *   glass control's own subtree). Thus `content` is guaranteed to be the background backdrop.
 * - The native 7-level packed mip atlas is replaced by an LOD-weighted blend of a sharp bilinear
 *   fetch and a 16-tap two-ring Gaussian-like blur of the same child shader. No per-frame `Bitmap`
 *   allocation, no RenderScript, and no GPU->CPU readback occur.
 * - Output is straight sRGB clamped to `[0,1]` and returned as premultiplied alpha
 *   (`rgb * coverage, coverage`) so standard SrcOver compositing never outputs signed relative RGB.
 */
internal const val APPLE_GLASS_AGSL: String = """
uniform shader content;
uniform float2 size;
uniform float2 contentOffset;
uniform float cornerRadius;
uniform float pointScale;
uniform float uDropletMode;
uniform float4 uDropletCircle0;
uniform float4 uDropletCircle1;
uniform float4 uDropletCircle2;
uniform float4 uDropletCircle3;
uniform float4 uDropletEnds0;
uniform float4 uDropletEnds1;
uniform float4 uDropletEnds2;
uniform float4 uDropletEnds3;
uniform float2 nativeAtlasRadii;
uniform float3 nativeAtlasBlurParameters;
uniform float4 nativeAtlasLensParameters;
uniform float3 nativeAtlasFillWeights;
uniform float nativeAtlasOuterOpacity;

uniform float materialOpacity;
uniform float4 face;
uniform float4 faceFill;
uniform float luminanceRollOff;

uniform float nativeRimScale;
uniform float nativeHighlightScale;
uniform float nativeRingScale;
uniform float nativeColorBias;
uniform float nativeEdgeAlpha;
uniform float2 nativeTopHighlight;

uniform float4 nativeVibrantRow0;
uniform float4 nativeVibrantRow1;
uniform float4 nativeVibrantRow2;
uniform float4 nativeVibrantRow3;
uniform float4 nativeVibrantBias;
uniform float2 nativeVibrantClamp;

float2 nativeGlassSafeNormal(float2 v) {
    return v / max(length(v), 0.000001);
}

// Exact rounded-rectangle SDF in component-local [0, size] coordinates for panel/menu/sheet/chrome.
float3 nativeGlassRoundedBoxField(float2 localPoint) {
    float2 halfExtent = size * 0.5;
    float r = clamp(cornerRadius, 0.0, min(halfExtent.x, halfExtent.y));
    float2 centered = localPoint - halfExtent;
    float2 q = abs(centered) - (halfExtent - float2(r));
    float distance = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    float2 cornerNormal = (q.x > 0.0 && q.y > 0.0)
        ? nativeGlassSafeNormal(max(q, float2(0.000001)))
        : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 signs = float2(centered.x < 0.0 ? -1.0 : 1.0, centered.y < 0.0 ? -1.0 : 1.0);
    return float3(distance, cornerNormal * signs);
}

// Exact distance to one bounded circular arc segment: (signedDist, outwardNx, outwardNy, dist).
// circle = (cx, cy, r, cosHalfSweep), se = (startX, startY, endX, endY) from Kotlin droplet geometry.
float4 nativeGlassDropletArc(float2 p, float4 circle, float4 se) {
    float r = max(circle.z, 0.0001);
    float2 u0 = (se.xy - circle.xy) / r;
    float2 u1 = (se.zw - circle.xy) / r;
    float2 bis = u0 + u1;
    bis = bis / max(length(bis), 0.000001);
    float cosHalf = circle.w;
    float2 v = p - circle.xy;
    float lenV = length(v);
    float2 u = lenV > 0.000001 ? v / lenV : bis;
    float2 q = (u.x * bis.x + u.y * bis.y) >= cosHalf
        ? circle.xy + u * r
        : (dot(p - se.xy, p - se.xy) <= dot(p - se.zw, p - se.zw) ? se.xy : se.zw);
    float2 n = (q - circle.xy) / r;
    float2 diff = p - q;
    float dist = length(diff);
    float signedD = dot(diff, n) >= 0.0 ? dist : -dist;
    return float4(signedD, n.x, n.y, dist);
}

float3 nativeGlassDropletField(float2 localPoint) {
    float4 c0 = nativeGlassDropletArc(localPoint, uDropletCircle0, uDropletEnds0);
    float4 c1 = nativeGlassDropletArc(localPoint, uDropletCircle1, uDropletEnds1);
    float4 c2 = nativeGlassDropletArc(localPoint, uDropletCircle2, uDropletEnds2);
    float4 c3 = nativeGlassDropletArc(localPoint, uDropletCircle3, uDropletEnds3);
    float4 best = c0;
    if (c1.w < best.w) best = c1;
    if (c2.w < best.w) best = c2;
    if (c3.w < best.w) best = c3;
    return float3(best.x, best.y, best.z);
}

float3 glassField(float2 p) {
    if (uDropletMode > 0.5) {
        return nativeGlassDropletField(p);
    }
    return nativeGlassRoundedBoxField(p);
}

// LOD is the effective blur radius expressed in dp; nativeGlassSample mixes sharp and blurred taps.
float nativeGlassLod(float radiusPx) {
    return max(radiusPx / max(pointScale, 0.00001), 0.0);
}

float4 nativeAtlasStraight(float2 coord) {
    float4 s = float4(content.eval(coord));
    return float4(s.rgb / max(s.a, 0.000001), 1.0);
}

float4 nativeAtlasSample(float2 coordinate, float lod) {
    float4 sharp = nativeAtlasStraight(coordinate);
    float w = smoothstep(0.5, 7.0, clamp(lod, 0.0, 10.0));
    if (w <= 0.001) return sharp;
    float radius = clamp(lod, 0.0, 10.0) * pointScale * 0.85;
    float3 blurred = sharp.rgb * 2.0;
    for (int i = 0; i < 8; ++i) {
        float a = float(i) * 0.7853981633974483 + 0.39269908169872414;
        float2 dir = float2(cos(a), sin(a));
        blurred += nativeAtlasStraight(coordinate + dir * (radius * 0.5)).rgb;
        blurred += nativeAtlasStraight(coordinate + dir * radius).rgb;
    }
    blurred /= 18.0;
    return float4(mix(sharp.rgb, blurred, w), 1.0);
}

float nativeGlassDisplacement(float signedDistance, float inverseHeight, float signedAmount) {
    float u = clamp(-signedDistance * inverseHeight, 0.0, 1.0);
    return signedAmount * (1.0 - clamp(sqrt(u * (2.0 - u)), 0.0, 1.0));
}

float nativeGlassRefractionWeight(float signedDistance, float threshold0, float threshold1, float opacity) {
    float width = threshold1 - threshold0;
    float progress = width != 0.0 ? clamp((signedDistance - threshold0) / width, 0.0, 1.0)
        : step(threshold1, signedDistance);
    return opacity * progress;
}

float3 nativeAtlasFlush(float3 color) {
    return float3(abs(color.r) < 0.000001 ? 0.0 : color.r,
        abs(color.g) < 0.000001 ? 0.0 : color.g, abs(color.b) < 0.000001 ? 0.0 : color.b);
}

float nativeAtlasBlurOpacity(float distance) {
    float d = distance / max(pointScale, 0.00001);
    return d < -1.0 ? mix(nativeAtlasBlurParameters.y, nativeAtlasBlurParameters.z,
        clamp((d - nativeAtlasBlurParameters.x) / max(-1.0 - nativeAtlasBlurParameters.x, 0.00001), 0.0, 1.0))
        : (d < 0.0 ? mix(nativeAtlasBlurParameters.z, 0.5, d + 1.0) : 1.0);
}

float3 nativeAtlasRayAddress(float2 coordinate, float3 field, bool outer) {
    float inverseHeight = outer ? nativeAtlasLensParameters.z : nativeAtlasLensParameters.x;
    float amount = outer ? nativeAtlasLensParameters.w : nativeAtlasLensParameters.y;
    float displacement = nativeGlassDisplacement(field.x, inverseHeight, amount);
    float lod = nativeGlassLod(nativeAtlasRadii.x * nativeAtlasBlurOpacity(field.x + displacement));
    return float3(coordinate + field.yz * displacement, lod);
}

float4 nativeAtlasFiltered(float2 coordinate, float3 field) {
    bool hasFill = nativeAtlasRadii.y > 0.0 &&
        (nativeAtlasFillWeights.x > 0.0 || nativeAtlasFillWeights.y > 0.0 || nativeAtlasFillWeights.z > 0.0);
    float outerOpacity = nativeAtlasOuterOpacity > 0.0
        ? nativeGlassRefractionWeight(field.x, -pointScale, 0.0, nativeAtlasOuterOpacity) : 0.0;
    float fillLod = hasFill ? nativeGlassLod(nativeAtlasRadii.y) : 0.0;
    float4 inner = float4(0.0), outer = float4(0.0), fillPair = float4(0.0);
    for (int ray = 0; ray < 4; ++ray) {
        float3 address;
        if (ray == 0) {
            address = nativeAtlasRayAddress(coordinate, field, false);
        } else if (ray == 3) {
            if (outerOpacity <= 0.0) break;
            address = nativeAtlasRayAddress(coordinate, field, true);
        } else {
            if (!hasFill) continue;
            float offset = fillLod * pointScale * 0.25;
            address = float3(ray == 1 ? coordinate - offset : coordinate + offset, fillLod);
        }
        float4 sampleValue = nativeAtlasSample(address.xy, address.z);
        if (ray == 0) inner = sampleValue;
        else if (ray == 1) fillPair = sampleValue;
        else if (ray == 2) fillPair = (fillPair + sampleValue) * 0.5;
        else outer = sampleValue;
    }
    float3 color = nativeAtlasFlush(inner.rgb);
    if (hasFill) {
        float3 fill = nativeAtlasFlush(fillPair.rgb);
        color = nativeAtlasFillWeights.x * min(color, fill) + nativeAtlasFillWeights.y * max(color, fill)
            + (1.0 - nativeAtlasFillWeights.x - nativeAtlasFillWeights.y) * color;
        color = mix(color, fill, nativeAtlasFillWeights.z);
    }
    float4 result = float4(color, 1.0);
    if (outerOpacity > 0.0) {
        outer.rgb = nativeAtlasFlush(outer.rgb);
        result = mix(result, outer, outerOpacity);
    }
    return result;
}

float materialLum(float3 color) { return dot(color, float3(0.2126, 0.7152, 0.0722)); }

float4 endpointNavigationMaterialFaceRaw(float4 sampled) {
    if (materialOpacity <= 0.0) return sampled;
    float3 color = sampled.rgb;
    if (face.w > 0.5) {
        float luminance = materialLum(color);
        if (luminanceRollOff > 0.0) {
            float gain = clamp(1.0 - luminance * luminanceRollOff, 0.0, 1.0);
            color = mix(float3(luminance * gain), color * gain, 1.0 + 0.3 * (1.0 - gain));
            luminance = materialLum(color);
        }
        color = (luminance * (face.z - face.y) + face.y) + (color - luminance) * face.x;
        color = mix(color, faceFill.rgb, faceFill.a);
    }
    return float4(color, sampled.a);
}

float4 nativeCompletionFaceForAppearance(float4 sampled) {
    float4 result = sampled;
    if (materialOpacity > 0.0) result = mix(result, endpointNavigationMaterialFaceRaw(result), materialOpacity);
    return result;
}

float nativeGaussianTail(float value) {
    float x = clamp(value, -2.0, 2.0);
    float q = x * x;
    return (((0.00295448 * q - 0.03445430) * q + 0.168213) * q - 0.560546) * x + 0.5;
}

float nativeHighlightAngular(float alignment, float threshold) {
    return smoothstep(threshold, 1.0, alignment);
}

float nativeGlassShapeCoverage(float3 field, float shapeAlpha) {
    float aa = max(abs(field.y) + abs(field.z), 0.0001);
    return clamp(0.5 - field.x / aa, 0.0, 1.0) * shapeAlpha;
}

// Smooth self-color thickness darkening that fades to exact 0 within 2.5dp of the droplet edge.
float nativeGlassSideDarken(float3 field, float scalePx, float bandDp) {
    float depth = -field.x;
    float band = bandDp * scalePx;
    if (depth < 0.0 || depth >= band) return 0.0;
    float u = depth / max(band, 0.0001);
    float profile = (1.0 - u) * (1.0 - u);
    float outerAa = clamp(depth / max(scalePx * 0.5, 0.25), 0.0, 1.0);
    return profile * mix(0.6, 1.0, outerAa);
}

float nativeGlassRingCoverage(float shiftedDistance, float coverage, float density, float clear) {
    float a = shiftedDistance / (5.0 * density) * 0.7071067811865476;
    float b = (shiftedDistance + 4.0 * density) / (5.0 * density) * 0.7071067811865476;
    return clamp(nativeGaussianTail(a) - nativeGaussianTail(b), 0.0, 1.0)
        * (0.10 * nativeRingScale) * (1.0 - clear) * coverage;
}

// Narrow squared-decay band reaching exact 0 at `width` (with ~0.6px outer AA ramp).
float nativeGlassNarrowBand(float depth, float width, float scalePx) {
    if (depth < -scalePx || depth > width + scalePx) return 0.0;
    float u = clamp(depth / max(width, 0.0001), 0.0, 1.0);
    float decay = (1.0 - u) * (1.0 - u);
    float outerAa = clamp(depth / max(scalePx * 0.6, 0.3) + 0.5, 0.0, 1.0);
    return decay * outerAa;
}

float nativeGlassRimLine(float signedDistance, float2 gradient, float scalePx, float rimWidthDp) {
    float depth = -signedDistance;
    float width = rimWidthDp * scalePx;
    if (depth < -scalePx || depth > width + scalePx) return 0.0;
    float profile = nativeGlassNarrowBand(depth, width, scalePx);
    float2 normal = nativeGlassSafeNormal(gradient);
    float verticalAlign = abs(normal.y);
    float angular = smoothstep(0.35, 0.85, verticalAlign);
    return profile * angular;
}

float nativeCasdfHighlightCoverage(float signedDistance, float2 gradient,
    float scalePx, float angle, float curvature, float bandDp, float haloDp) {
    float depth = -signedDistance;
    if (depth < -scalePx || depth > haloDp * scalePx + scalePx) return 0.0;
    float2 normal = nativeGlassSafeNormal(gradient);
    float alignment = dot(normal, float2(sin(angle), -cos(angle)));
    // Narrow specular band (~2dp) decoupled from the 12.5dp refraction lens band.
    float narrow = nativeGlassNarrowBand(depth, bandDp * scalePx, scalePx);
    // Low-weight soft halo strictly within 4dp (never a 12dp white band).
    float halo = nativeGlassNarrowBand(depth, haloDp * scalePx, scalePx);
    float spread = cos(1.3962634015954636);
    float haloSpread = cos(1.3962634015954636 * 0.75);
    float key = narrow * nativeHighlightAngular(alignment, spread);
    float fill = narrow * nativeHighlightAngular(-alignment, spread);
    float haloKey = halo * nativeHighlightAngular(alignment, haloSpread);
    float haloFill = halo * nativeHighlightAngular(-alignment, haloSpread);
    return clamp(key + fill + 0.10 * (haloKey + haloFill), 0.0, 1.25 * nativeHighlightScale);
}

float4 nativeGlassBackgroundCompletion(float4 coveredFace, float3 original, float3 originalFace,
    float keyFill, float faceOpacity, float colorBias) {
    float weight = clamp(keyFill, 0.0, 1.0);
    if (weight <= 0.000001) return coveredFace;
    float alpha = coveredFace.a;
    float3 color = coveredFace.rgb;
    if (alpha < 1.0) {
        float3 corrected = colorBias < 0.0 ? min(originalFace, original) : max(originalFace, original);
        float3 completion = mix(original, corrected, faceOpacity * weight);
        color += (1.0 - alpha) * completion;
    }
    // Pure scalar multiply on own RGB preserves hue (no black/hue-shifted line).
    color *= clamp(1.0 + colorBias * weight, 0.0, 1.0);
    float extendedAlpha = alpha + (1.0 - alpha) * weight;
    if (alpha < 1.0) color -= (1.0 - extendedAlpha) * original;
    return float4(color, extendedAlpha);
}

float4 nativeVibrantColorMatrix(float4 mask, float4 sampledBackdrop) {
    float4 inputColor = float4(sampledBackdrop.rgb / max(sampledBackdrop.a, 0.000001), sampledBackdrop.a);
    float4 transformed = float4(dot(nativeVibrantRow0, inputColor), dot(nativeVibrantRow1, inputColor),
        dot(nativeVibrantRow2, inputColor), dot(nativeVibrantRow3, inputColor)) + nativeVibrantBias;
    float matrixAlpha = clamp(transformed.a, 0.0, 1.0);
    float4 result = float4(transformed.rgb * matrixAlpha, matrixAlpha) * mask.a;
    if (nativeVibrantClamp.x > 0.0) {
        float3 straight = result.rgb / max(result.a, 0.000001);
        if (nativeVibrantClamp.y > 0.0) {
            float maximum = max(max(straight.r, straight.g), straight.b);
            if (maximum > nativeVibrantClamp.x) straight *= nativeVibrantClamp.x / maximum;
        } else {
            straight = clamp(straight, float3(-0.75), float3(nativeVibrantClamp.x));
        }
        result.rgb = straight * result.a;
    }
    return result;
}

float4 nativeCompletionAppearance(float4 filtered, float3 original,
    float key, float ring, float highlightMask, float rimLine) {
    float4 faceResult = nativeCompletionFaceForAppearance(filtered);
    float4 covered = faceResult;
    covered.rgb *= 1.0 - ring;
    covered.a = 1.0;
    float3 originalFace = key > 0.000001
        ? nativeCompletionFaceForAppearance(float4(original, 1.0)).rgb
        : float3(0.0);
    float4 completed = nativeGlassBackgroundCompletion(covered, original, originalFace, key, 1.0, nativeColorBias);
    if (highlightMask > 0.0) {
        float specular = clamp(highlightMask, 0.0, 1.0);
        float4 actual = float4(completed.rgb, 1.0);
        float4 light = nativeVibrantColorMatrix(float4(0.0, 0.0, 0.0, specular * 0.75), actual);
        completed = light + completed * (1.0 - light.a);
    }
    if (rimLine > 0.0) {
        // Fine additive bright rim strictly confined to the outermost ~1.6dp profile.
        float rc = clamp(rimLine, 0.0, 1.0);
        float rim = (rc * rc * 0.42 + rc * rc * rc * rc * 0.12) * nativeRimScale;
        completed.rgb += rim * completed.a;
    }
    return completed;
}

half4 main(float2 coordinate) {
    float2 p = coordinate - contentOffset;
    float3 field = glassField(p);
    float coverage = nativeGlassShapeCoverage(field, 1.0);
    if (coverage <= 0.0) return half4(0.0);

    float ring = 0.0;
    if (field.x >= -36.0 * pointScale && nativeEdgeAlpha > 0.0) {
        float3 shifted = glassField(p - float2(0.0, 8.0 * pointScale));
        ring = nativeGlassRingCoverage(shifted.x, 1.0, pointScale, 0.0) * nativeEdgeAlpha;
    }

    float key = field.x >= -2.5 * pointScale - 1.0 && nativeEdgeAlpha > 0.0
        ? nativeGlassSideDarken(field, pointScale, 2.5) * nativeEdgeAlpha
        : 0.0;

    float4 filtered = nativeAtlasFiltered(coordinate, field);
    float highlightMask = nativeTopHighlight.x > 0.0 && -field.x < 4.0 * pointScale + 1.0
        ? nativeCasdfHighlightCoverage(field.x, field.yz, pointScale,
            nativeTopHighlight.y, 0.75, 2.0, 4.0) * nativeTopHighlight.x : 0.0;
    float rimLine = nativeGlassRimLine(field.x, field.yz, pointScale, 1.6);
    float4 originalSample = float4(content.eval(coordinate));
    float3 original = nativeAtlasFlush(originalSample.rgb / max(originalSample.a, 0.000001));

    float4 completed = nativeCompletionAppearance(filtered, original, key, ring, highlightMask, rimLine);
    float3 straightRgb = clamp(completed.rgb / max(completed.a, 0.000001), 0.0, 1.0);
    half3 premultiplied = half3(straightRgb) * half(coverage);
    return half4(premultiplied, half(coverage));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class AppleGlassShaderInstance private constructor(
    private val runtimeShader: RuntimeShader,
    val renderEffect: androidx.compose.ui.graphics.RenderEffect,
) {
    private var cachedDropletWidth: Float = -1f
    private var cachedDropletHeight: Float = -1f
    private var cachedDropletCircles: FloatArray = FloatArray(16)
    private var cachedDropletEnds: FloatArray = FloatArray(16)
    companion object {
        fun createOrNull(): AppleGlassShaderInstance? {
            val result = runCatching {
                val shader = RuntimeShader(APPLE_GLASS_AGSL)
                val effect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                    .asComposeRenderEffect()
                AppleGlassShaderInstance(shader, effect)
            }
            result.onSuccess {
                AppleGlassDiagnostics.markShaderCompiled()
            }.onFailure { error ->
                AppleGlassDiagnostics.markShaderCompileFailed(error)
            }
            return result.getOrNull()
        }
    }

    fun updateUniforms(
        widthPx: Float,
        heightPx: Float,
        paddingPx: Float,
        cornerRadiusPx: Float,
        density: Float,
        isDark: Boolean,
        veilAlpha: Float,
        veilColor: Color,
        dropletMode: Boolean,
    ) {
        val shader = runtimeShader
        shader.setFloatUniform("size", widthPx, heightPx)
        shader.setFloatUniform("contentOffset", paddingPx, paddingPx)
        shader.setFloatUniform("cornerRadius", cornerRadiusPx.coerceIn(0f, min(widthPx, heightPx) * 0.5f))
        val d = density.coerceAtLeast(0.5f)
        shader.setFloatUniform("pointScale", d)
        shader.setFloatUniform("uDropletMode", if (dropletMode) 1f else 0f)
        if (dropletMode) {
            if (cachedDropletWidth != widthPx || cachedDropletHeight != heightPx) {
                val g = computeGlassDropletGeometry(widthPx, heightPx)
                cachedDropletCircles = g.arcCircleUniforms()
                cachedDropletEnds = g.arcEndpointUniforms()
                cachedDropletWidth = widthPx
                cachedDropletHeight = heightPx
            }
            val c = cachedDropletCircles
            val e = cachedDropletEnds
            shader.setFloatUniform("uDropletCircle0", c[0], c[1], c[2], c[3])
            shader.setFloatUniform("uDropletCircle1", c[4], c[5], c[6], c[7])
            shader.setFloatUniform("uDropletCircle2", c[8], c[9], c[10], c[11])
            shader.setFloatUniform("uDropletCircle3", c[12], c[13], c[14], c[15])
            shader.setFloatUniform("uDropletEnds0", e[0], e[1], e[2], e[3])
            shader.setFloatUniform("uDropletEnds1", e[4], e[5], e[6], e[7])
            shader.setFloatUniform("uDropletEnds2", e[8], e[9], e[10], e[11])
            shader.setFloatUniform("uDropletEnds3", e[12], e[13], e[14], e[15])
        }
        shader.setFloatUniform("nativeAtlasRadii", 5f * density, 8f * density)
        shader.setFloatUniform("nativeAtlasBlurParameters", -25f, 0f, 0f)
        shader.setFloatUniform(
            "nativeAtlasLensParameters",
            1f / (AppleGlassOpticalTuning.refractionLensHeightDp * d),
            -25f * d,
            1f / (16f * d),
            16f * d,
        )
        shader.setFloatUniform(
            "nativeAtlasFillWeights",
            if (isDark) 0.9f else 0.0f,
            if (isDark) 0.0f else 0.9f,
            0.5f,
        )
        shader.setFloatUniform("nativeAtlasOuterOpacity", 0.6f)
        shader.setFloatUniform("materialOpacity", 1.0f)
        shader.setFloatUniform(
            "face",
            if (isDark) 1.3f else 1.2f,
            if (isDark) 0.125f else 0.4f,
            if (isDark) 1.125f else 1.03f,
            1.0f,
        )
        shader.setFloatUniform("faceFill", veilColor.red, veilColor.green, veilColor.blue, veilAlpha.coerceIn(0f, 0.95f))
        shader.setFloatUniform("luminanceRollOff", if (isDark) 0.4f else 0.0f)
        shader.setFloatUniform("nativeRimScale", AppleGlassOpticalTuning.rimScale)
        shader.setFloatUniform("nativeHighlightScale", AppleGlassOpticalTuning.highlightScale)
        shader.setFloatUniform("nativeRingScale", 0.22f)
        // Negative colorBias scales own RGB down (hue preserved), fading out within 2.5dp.
        shader.setFloatUniform("nativeColorBias", AppleGlassOpticalTuning.colorBias)
        shader.setFloatUniform("nativeEdgeAlpha", 1.0f)
        shader.setFloatUniform("nativeTopHighlight", 1.0f, 0.0f)
        shader.setFloatUniform("nativeVibrantRow0", 1.1201999187f, -0.1894000024f, -0.0189999994f, 0.0f)
        shader.setFloatUniform("nativeVibrantRow1", -0.0562999994f, 0.9870999455f, -0.0190999992f, 0.0f)
        shader.setFloatUniform("nativeVibrantRow2", -0.0562999994f, -0.1893000007f, 1.1574000120f, 0.0f)
        shader.setFloatUniform("nativeVibrantRow3", 0.0f, 0.0f, 0.0f, 1.0f)
        shader.setFloatUniform("nativeVibrantBias", 0.1471000016f, 0.1471000016f, 0.1471000016f, 0.0f)
        shader.setFloatUniform("nativeVibrantClamp", 1.2f, 0.0f)
    }
}

/**
 * API 33+ AppleGlass material modifier rendering into a backdrop-only [GraphicsLayer]. The private
 * [AppleGlassShaderInstance] is per-surface so uniform updates never collide across glass controls.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun Modifier.appleGlassSurface(
    shaderInstance: AppleGlassShaderInstance,
    shape: Shape,
    crystalBackdrop: CrystalLayerBackdrop,
    isDark: Boolean,
    veilAlpha: Float,
    veilColor: Color,
    capsuleCorner: Boolean,
    fallbackCornerRadius: Dp,
    elevationShadow: Boolean,
    shadowElevation: Dp,
    shadowColor: Color,
    edgeFillColor: Color,
): Modifier = composed {
    val glassLayer = rememberGraphicsLayer()
    val outlineCache = remember { CachedCrystalOutline() }
    val density = LocalDensity.current
    var selfCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var positionInRoot by remember { mutableStateOf(Offset.Zero) }

    val shadowModifier = if (elevationShadow && shadowElevation > 0.dp) {
        Modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            clip = false,
            ambientColor = shadowColor,
            spotColor = shadowColor,
        )
    } else {
        Modifier
    }

    this
        .then(shadowModifier)
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                selfCoords = coords
                positionInRoot = coords.positionInRoot()
            }
        }
        .drawWithContent {
            @Suppress("UNUSED_EXPRESSION")
            positionInRoot
            val instance = shaderInstance
            val dstCoords = selfCoords
            if (size.width <= 1f || size.height <= 1f || dstCoords == null || !dstCoords.isAttached) {
                AppleGlassDiagnostics.markFallbackDraw(
                    "appleGlassSurface skipped layer draw: size=${size.width}x${size.height}, " +
                        "dstAttached=${dstCoords?.isAttached}",
                )
                drawContent()
                return@drawWithContent
            }

            val padPx = with(density) { 28.dp.toPx() }
            val paddedWidth = (size.width + padPx * 2f).roundToInt().coerceAtLeast(1)
            val paddedHeight = (size.height + padPx * 2f).roundToInt().coerceAtLeast(1)
            val paddedIntSize = IntSize(paddedWidth, paddedHeight)

            outlineCache.ensure(shape, size, layoutDirection, this)
            val outline = outlineCache.outline
            val outlinePath = outlineCache.path
            val cornerPx = if (capsuleCorner) {
                min(size.width, size.height) * 0.5f
            } else when (outline) {
                is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                else -> with(density) { fallbackCornerRadius.toPx() }
            }

            val drawDensity = this
            glassLayer.record(paddedIntSize) {
                val prevDensity = drawContext.density
                drawContext.density = drawDensity
                try {
                    drawRect(edgeFillColor)
                    with(crystalBackdrop) {
                        drawSourceAt(dstCoords, padPx)
                    }
                } finally {
                    drawContext.density = prevDensity
                }
            }

            try {
                instance.updateUniforms(
                    widthPx = size.width,
                    heightPx = size.height,
                    paddingPx = padPx,
                    cornerRadiusPx = cornerPx,
                    density = density.density,
                    isDark = isDark,
                    veilAlpha = veilAlpha,
                    veilColor = veilColor,
                    dropletMode = capsuleCorner,
                )
            } catch (error: Throwable) {
                AppleGlassDiagnostics.markDrawError("updateUniforms", error)
                throw error
            }
            glassLayer.renderEffect = instance.renderEffect

            clipPath(outlinePath) {
                translate(-padPx, -padPx) {
                    drawLayer(glassLayer)
                }
            }
            AppleGlassDiagnostics.markAppleGlassRendered()
            drawContent()
        }
}
