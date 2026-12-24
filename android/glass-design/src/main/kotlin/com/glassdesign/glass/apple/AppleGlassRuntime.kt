// Adapted from Hyper Apple Glass (AppleGlass-17) by Neoruaa / Glasmio — Apache License 2.0
// Framework: HyperRoundCorners (Apache-2.0) / AppleGlass-17 by Neoruaa (Apache-2.0).
// Only the AGSL optical algorithm and tuned optical constants are ported; no native binaries,
// ELF objects, shell scripts or module assets are redistributed.
package com.glassdesign.glass.apple

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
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
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.CrystalLayerBackdrop
import com.glassdesign.glass.CachedCrystalOutline
import com.glassdesign.glass.computeAppleGlassFieldSpec
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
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

    /** Whether the most recent [RuntimeShader] creation + `setInputShader` binding succeeded. */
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

    /** Number of times the AppleGlass shader paint actually drew pixels into a surface canvas. */
    val renderedWithAppleGlassCount: Long
        get() = renderedSurfaces.get()

    /** Latest draw-pass geometry / bitmap binding snapshot (px) for diagnostics. */
    @Volatile
    var lastFrameDebugInfo: String? = null
        private set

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

    internal fun markAppleGlassRendered(debugInfo: String? = null) {
        renderedSurfaces.incrementAndGet()
        if (debugInfo != null) lastFrameDebugInfo = debugInfo
    }
}

/**
 * Pure Kotlin optical constants shared between the AppleGlass AGSL uniform bindings and JVM tests.
 * Refraction lens band (`refractionLensHeightDp = 12.5`) is decoupled from the narrow specular
 * highlight band (`highlightBandDp = 2.0`), soft halo (`highlightHaloDp = 4.0`), fine rim line
 * (`rimWidthDp = 1.6`) and side thickness darkening (`sideDarkenDepthDp = 2.5`, `colorBias`).
 */
internal object AppleGlassOpticalTuning {
    // Exact 1:1 constants from Hyper Apple Glass (AppleGlass-17) webroot/glass-preview.js.
    const val refractionLensHeightDp: Float = 12.5f
    const val innerAmountDp: Float = 25.0f
    const val outerHeightDp: Float = 16.0f
    const val outerAmountDp: Float = 16.0f
    const val outerOpacity: Float = 0.60f
    const val highlightBandDp: Float = 1.6f
    const val highlightHaloDp: Float = 3.2f
    const val rimWidthDp: Float = 1.15f
    const val rimScale: Float = 0.52f
    const val highlightScale: Float = 0.34f
    const val sideDarkenDepthDp: Float = 2.0f
    const val colorBias: Float = -0.22f
}

/**
 * AppleGlass AGSL shader for direct `Paint.shader` rendering with a `BitmapShader` child bound via
 * `setInputShader("content", bitmapShader)` (TileMode.CLAMP).
 *
 * Coordinate model:
 * - `fragCoord` is component-local px (`[0, size]` px), because the shader is drawn with
 *   `canvas.nativeCanvas.drawPath(outlinePath, paint)` on the component-local `DrawScope` canvas.
 * - Backdrop bitmap pixel coordinate is `fragCoord + uBgOffsetPx` (`uBgOffsetPx` = component top-left
 *   position in root minus backdrop bitmap origin in root, in px). CLAMP tile mode prevents any
 *   out-of-bounds transparent fetch.
 * - `uDropletMode` switches exact 4-arc droplet arc-segment SDF vs exact rounded-box SDF (px).
 */
internal const val APPLE_GLASS_AGSL: String = """
uniform shader content;
uniform float2 size;
uniform float2 uOriginOffset;
uniform float2 uBgOffsetPx;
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

uniform float materialOpacity;
uniform float4 face;
uniform float4 faceFill;
uniform float luminanceRollOff;

uniform float4 nativeAtlasLensParameters;
uniform float nativeRimScale;
uniform float nativeHighlightScale;
uniform float nativeColorBias;
uniform float uKind; // 0=rect/panel/menu/sheet, 1=capsule/dock/toast, 2=circle, 3=thumb
uniform float uIsDark;

float2 nativeGlassSafeNormal(float2 v) {
    return v / max(length(v), 0.000001);
}

// AppleGlass-17 continuous rounded-rectangle SDF (ported from HyperAppleGlass webroot/glass-preview.js)
float3 nativeGlassRoundedBoxField(float2 localPoint) {
    float2 halfExtent = size * 0.5;
    float r = clamp(cornerRadius, 0.0, min(halfExtent.x, halfExtent.y));
    float2 centered = localPoint - halfExtent;
    // Continuous corner curvature matching AppleGlass-17: expandedRadius = r * 1.5286649
    float expandedRadius = r * 1.5286649465560913;
    float2 curvature = clamp(2.8915570351735034 -
        1.4457785175867517 * (halfExtent * 2.0) / max(expandedRadius, 0.001), 0.0, 1.0);
    float effR = clamp(mix(expandedRadius, r, max(curvature.x, curvature.y)), 0.0, min(halfExtent.x, halfExtent.y));
    float2 q = abs(centered) - (halfExtent - float2(effR));
    float distance = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - effR;
    float2 cornerNormal = (q.x > 0.0 && q.y > 0.0)
        ? nativeGlassSafeNormal(max(q, float2(0.000001)))
        : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 signs = float2(centered.x < 0.0 ? -1.0 : 1.0, centered.y < 0.0 ? -1.0 : 1.0);
    return float3(distance, cornerNormal * signs);
}

// Exact circular-ended capsule SDF (n = 2.0): straight top/bottom + exact semi-circle ends.
float3 nativeGlassCapsuleField(float2 localPoint) {
    float2 halfExtent = size * 0.5;
    float r = min(halfExtent.x, halfExtent.y);
    float2 centered = localPoint - halfExtent;
    float2 q = abs(centered) - float2(max(halfExtent.x - r, 0.0), max(halfExtent.y - r, 0.0));
    float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    float2 n = (q.x > 0.0 && q.y > 0.0)
        ? nativeGlassSafeNormal(q)
        : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 signs = float2(centered.x < 0.0 ? -1.0 : 1.0, centered.y < 0.0 ? -1.0 : 1.0);
    return float3(dist, n * signs);
}

// Exact 1:1 pure circle SDF (zero pinch, balanced 360° optics).
float3 nativeGlassCircleField(float2 localPoint) {
    float2 halfExtent = size * 0.5;
    float r = min(halfExtent.x, halfExtent.y);
    float2 v = localPoint - halfExtent;
    float d = length(v);
    return float3(d - r, d > 0.000001 ? v / d : float2(0.0, -1.0));
}

float3 glassField(float2 p) {
    if (uKind > 1.5 && uKind < 2.5) {
        return nativeGlassCircleField(p);
    }
    if (uDropletMode > 0.5 || uKind > 0.5) {
        return nativeGlassCapsuleField(p);
    }
    return nativeGlassRoundedBoxField(p);
}

float nativeGlassDisplacement(float signedDistance, float inverseHeight, float signedAmount) {
    float u = clamp(-signedDistance * inverseHeight, 0.0, 1.0);
    return signedAmount * (1.0 - clamp(sqrt(u * (2.0 - u)), 0.0, 1.0));
}

// Straight-line 10 child-shader evals (9 blur taps + 1 outer lens tap), no loops.
float3 nativeGlassTap(float2 coord) {
    float4 s = float4(content.eval(coord));
    return s.rgb / max(s.a, 0.001);
}

float3 nativeGlassBlur9(float2 coord, float r) {
    float3 sum = nativeGlassTap(coord) * 0.20;
    sum += nativeGlassTap(coord + float2(r, r)) * 0.08;
    sum += nativeGlassTap(coord + float2(-r, r)) * 0.08;
    sum += nativeGlassTap(coord + float2(r, -r)) * 0.08;
    sum += nativeGlassTap(coord + float2(-r, -r)) * 0.08;
    float a = r * 1.4;
    sum += nativeGlassTap(coord + float2(a, 0.0)) * 0.12;
    sum += nativeGlassTap(coord + float2(-a, 0.0)) * 0.12;
    sum += nativeGlassTap(coord + float2(0.0, a)) * 0.12;
    sum += nativeGlassTap(coord + float2(0.0, -a)) * 0.12;
    return sum;
}

float materialLum(float3 color) { return dot(color, float3(0.2126, 0.7152, 0.0722)); }

float3 appleGlassFaceColor(float3 sampled) {
    if (materialOpacity <= 0.0) return sampled;
    float3 color = sampled;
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
    return mix(sampled, color, materialOpacity);
}

float nativeGlassShapeCoverage(float3 field) {
    float aa = max(abs(field.y) + abs(field.z), 0.0001);
    return clamp(0.5 - field.x / aa, 0.0, 1.0);
}

float nativeHighlightAngular(float alignment, float threshold) {
    return smoothstep(threshold, 1.0, alignment);
}

float nativeGlassNarrowBand(float depth, float width, float scalePx) {
    if (depth < -scalePx || depth > width + scalePx) return 0.0;
    float u = clamp(depth / max(width, 0.0001), 0.0, 1.0);
    float decay = (1.0 - u) * (1.0 - u);
    float outerAa = clamp(depth / max(scalePx * 0.6, 0.3) + 0.5, 0.0, 1.0);
    return decay * outerAa;
}

float nativeGlassSideDarken(float3 field, float scalePx) {
    float depth = -field.x;
    float band = 2.5 * scalePx;
    if (depth < 0.0 || depth >= band) return 0.0;
    float u = depth / max(band, 0.0001);
    float profile = (1.0 - u) * (1.0 - u);
    float outerAa = clamp(depth / max(scalePx * 0.5, 0.25), 0.0, 1.0);
    return profile * mix(0.6, 1.0, outerAa);
}

float nativeGlassRimLine(float signedDistance, float2 gradient, float scalePx) {
    float depth = -signedDistance;
    float width = 1.6 * scalePx;
    if (depth < -scalePx || depth > width + scalePx) return 0.0;
    float profile = nativeGlassNarrowBand(depth, width, scalePx);
    float2 normal = nativeGlassSafeNormal(gradient);
    float angular = smoothstep(0.35, 0.85, abs(normal.y));
    return profile * angular;
}

float nativeAppleHighlightCoverage(float signedDistance, float2 gradient, float scalePx) {
    float depth = -signedDistance;
    if (depth < -scalePx || depth > 5.0 * scalePx) return 0.0;
    float2 normal = nativeGlassSafeNormal(gradient);
    float alignment = dot(normal, float2(0.0, -1.0));
    float narrow = nativeGlassNarrowBand(depth, 2.0 * scalePx, scalePx);
    float halo = nativeGlassNarrowBand(depth, 4.0 * scalePx, scalePx);
    float spread = cos(1.3962634015954636);
    float haloSpread = cos(1.3962634015954636 * 0.75);
    float key = narrow * nativeHighlightAngular(alignment, spread);
    float fill = narrow * nativeHighlightAngular(-alignment, spread);
    float haloKey = halo * nativeHighlightAngular(alignment, haloSpread);
    float haloFill = halo * nativeHighlightAngular(-alignment, haloSpread);
    return clamp(key + fill + 0.10 * (haloKey + haloFill), 0.0, 1.25 * nativeHighlightScale);
}

half4 main(float2 fragCoord) {
    // fragCoord is in padded GPU layer px; subtract uOriginOffset to get component-local [0, size] px.
    float2 p = fragCoord - uOriginOffset;
    float3 field = glassField(p);
    // Euclidean AA coverage (no Manhattan distortion on arcs or pure circles).
    float coverage = clamp(0.5 - field.x, 0.0, 1.0);
    if (coverage <= 0.0001) return half4(0.0);

    float d = field.x;
    float depth = -d;
    float2 n = field.yz;
    float2 bgLocal = fragCoord + uBgOffsetPx;
    bool isCircle = (uKind > 1.5 && uKind < 2.5);
    bool isThumb = (uKind > 2.5);

    // Real AppleGlass-17 dual-ray refraction (inner -25dp + outer bevel +16dp @ 0.60 opacity).
    // Low optical pre-blur (2.5-3.5dp) keeps glass crystal-clear instead of milky frosted blur.
    float innerDisp = nativeGlassDisplacement(d, nativeAtlasLensParameters.x, nativeAtlasLensParameters.y);
    float4 bgSample = float4(content.eval(bgLocal + n * innerDisp));
    float3 baseColor = (bgSample.a > 0.001) ? (bgSample.rgb / bgSample.a) : float3(0.0);

    if (!isThumb) {
        float outerOpacity = 0.60 * clamp((d + pointScale) / max(pointScale, 0.0001), 0.0, 1.0);
        if (outerOpacity > 0.001) {
            float outerDisp = nativeGlassDisplacement(d, nativeAtlasLensParameters.z, nativeAtlasLensParameters.w);
            baseColor = mix(baseColor, nativeGlassTap(bgLocal + n * outerDisp), outerOpacity);
        }
    }

    float3 faceColor = isThumb ? mix(baseColor, faceFill.rgb, faceFill.a * bgSample.a) : appleGlassFaceColor(baseColor);

    // Smooth C1 perimeter edge darkening (aligned with SwiftUI 27 & Windows droplet.rs):
    // - Pure circle Dark: NO side black lines (eliminates vertical-oval pinch illusion).
    // - Pure circle Light: uniform 360° whisper gray hairline.
    // - Capsule/Rect/Thumb: soft side arcs, minimal top/bottom.
    float sideW = smoothstep(0.28, 0.95, abs(n.x));
    float edgeIn = smoothstep(-0.9 * pointScale, 0.2 * pointScale, depth);
    float edgeOut = 1.0 - smoothstep(0.55 * pointScale, 1.65 * pointScale, depth);
    float rimSmooth = edgeIn * edgeOut;
    float edgeAlpha = 0.0;
    if (isCircle) {
        edgeAlpha = (uIsDark > 0.5) ? 0.0 : (rimSmooth * 0.14);
    } else if (isThumb) {
        edgeAlpha = (uIsDark > 0.5) ? (rimSmooth * (0.28 + 0.44 * sideW)) : (rimSmooth * (0.14 + 0.24 * sideW));
    } else if (uIsDark > 0.5) {
        edgeAlpha = rimSmooth * sideW * 0.42;
    } else {
        edgeAlpha = rimSmooth * (0.09 + 0.09 * sideW);
    }
    faceColor = mix(faceColor, float3(0.0), clamp(edgeAlpha, 0.0, 0.85));

    // Smooth C1 edge-hugging specular highlight (top & bottom crescent, or 360° balanced on circle).
    float topBotW = isCircle
        ? (0.48 + 0.52 * smoothstep(0.0, 0.90, abs(n.y)))
        : (isThumb ? smoothstep(0.0, 0.72, abs(n.y)) : smoothstep(0.0, 0.85, abs(n.y)));
    float hlAlpha = 0.0;
    if (isThumb) {
        float hlIn = smoothstep(-0.6 * pointScale, 0.28 * pointScale, depth);
        float hlDecay = exp(-max(depth - 0.28 * pointScale, 0.0) / (1.35 * pointScale));
        float peak = (uIsDark > 0.5) ? 0.68 : 0.76;
        hlAlpha = hlIn * peak * hlDecay * topBotW;
    } else if (uIsDark > 0.5) {
        float hlIn = smoothstep(-0.8 * pointScale, 0.25 * pointScale, depth);
        float hlDecay = exp(-max(depth - 0.25 * pointScale, 0.0) / (1.05 * pointScale));
        float peak = isCircle ? 0.24 : 0.28;
        hlAlpha = hlIn * peak * hlDecay * topBotW;
    } else {
        float hlIn = smoothstep(0.25 * pointScale, 1.15 * pointScale, depth);
        float hlDecay = exp(-max(depth - 1.15 * pointScale, 0.0) / (0.85 * pointScale));
        hlAlpha = hlIn * 0.48 * hlDecay * topBotW;
    }
    faceColor = mix(faceColor, float3(1.0), clamp(hlAlpha, 0.0, 0.88));

    float outAlpha = isThumb
        ? clamp(max(bgSample.a, max(faceFill.a, max(edgeAlpha, hlAlpha))), 0.0, 1.0)
        : 1.0;
    // Where Thumb has empty backdrop (bgSample.a == 0), tint with whisper veil/rim/specular only.
    if (isThumb && bgSample.a <= 0.001) {
        float3 glassTint = mix(faceFill.rgb, float3(0.0), clamp(edgeAlpha, 0.0, 0.85));
        glassTint = mix(glassTint, float3(1.0), clamp(hlAlpha, 0.0, 0.88));
        faceColor = glassTint;
    }
    float alpha = clamp(coverage * outAlpha, 0.0, 1.0);
    half3 premul = half3(faceColor) * half(alpha);
    return half4(premul, half(alpha));
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class AppleGlassShaderInstance private constructor(
    private val runtimeShader: RuntimeShader,
    val paint: Paint,
    private var seedBitmap: Bitmap?,
) {
    private var boundBitmap: Bitmap? = null
    private var boundRevision: Long = -1L
    private var bitmapShader: BitmapShader? = null

    companion object {
        private const val INPUT_SHADER_NAME: String = "content"

        fun createOrNull(): AppleGlassShaderInstance? {
            val result = runCatching {
                val shader = RuntimeShader(APPLE_GLASS_AGSL)
                // Seed opaque 2x2 CLAMP BitmapShader so setInputShader("content", ...) is verified now.
                val seed = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(android.graphics.Color.WHITE)
                }
                val seedShader = BitmapShader(seed, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                shader.setInputShader(INPUT_SHADER_NAME, seedShader)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
                AppleGlassShaderInstance(shader, paint, seed)
            }
            result.onSuccess {
                AppleGlassDiagnostics.markShaderCompiled()
            }.onFailure { error ->
                AppleGlassDiagnostics.markShaderCompileFailed(error)
            }
            return result.getOrNull()
        }
    }

    /** Binds the captured backdrop Bitmap as child shader `"content"` with TileMode.CLAMP.
     *  Recreates [BitmapShader] whenever [revision] changes so HWUI re-uploads updated pixels
     *  even when the underlying software [Bitmap] buffer is reused across frames. */
    fun bindBackdropBitmap(bitmap: Bitmap, revision: Long): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        if (bitmap !== boundBitmap || revision != boundRevision || bitmapShader == null) {
            val bs = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            bitmapShader = bs
            boundBitmap = bitmap
            boundRevision = revision
            runtimeShader.setInputShader(INPUT_SHADER_NAME, bs)
        } else {
            runtimeShader.setInputShader(INPUT_SHADER_NAME, bitmapShader!!)
        }
        return true
    }

    fun createRenderEffect(blurRadiusPx: Float = 0f): android.graphics.RenderEffect {
        val shaderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(runtimeShader, INPUT_SHADER_NAME)
        return if (blurRadiusPx > 0.5f) {
            val blurEffect = android.graphics.RenderEffect.createBlurEffect(
                blurRadiusPx,
                blurRadiusPx,
                Shader.TileMode.CLAMP,
            )
            android.graphics.RenderEffect.createChainEffect(shaderEffect, blurEffect)
        } else {
            shaderEffect
        }
    }

    fun updateUniforms(
        widthPx: Float,
        heightPx: Float,
        originOffsetXPx: Float = 0f,
        originOffsetYPx: Float = 0f,
        bgOffsetXPx: Float,
        bgOffsetYPx: Float,
        cornerRadiusPx: Float,
        density: Float,
        isDark: Boolean,
        veilAlpha: Float,
        veilColor: Color,
        dropletMode: Boolean,
        kindCode: Float = if (dropletMode) 1f else 0f,
    ) {
        val shader = runtimeShader
        val spec = computeAppleGlassFieldSpec(
            widthPx = widthPx,
            heightPx = heightPx,
            paddingPx = 0f,
            cornerRadiusPx = cornerRadiusPx,
            dropletMode = dropletMode,
        )
        shader.setFloatUniform("size", spec.widthPx, spec.heightPx)
        shader.setFloatUniform("uOriginOffset", originOffsetXPx, originOffsetYPx)
        shader.setFloatUniform("uBgOffsetPx", bgOffsetXPx, bgOffsetYPx)
        shader.setFloatUniform("cornerRadius", spec.cornerRadiusPx)
        val d = density.coerceAtLeast(0.5f)
        shader.setFloatUniform("pointScale", d)
        shader.setFloatUniform("uDropletMode", spec.dropletMode)
        shader.setFloatUniform("uKind", kindCode)
        shader.setFloatUniform("uIsDark", if (isDark) 1.0f else 0.0f)
        if (dropletMode) {
            val c = spec.dropletCircles
            val e = spec.dropletEnds
            shader.setFloatUniform("uDropletCircle0", c[0], c[1], c[2], c[3])
            shader.setFloatUniform("uDropletCircle1", c[4], c[5], c[6], c[7])
            shader.setFloatUniform("uDropletCircle2", c[8], c[9], c[10], c[11])
            shader.setFloatUniform("uDropletCircle3", c[12], c[13], c[14], c[15])
            shader.setFloatUniform("uDropletEnds0", e[0], e[1], e[2], e[3])
            shader.setFloatUniform("uDropletEnds1", e[4], e[5], e[6], e[7])
            shader.setFloatUniform("uDropletEnds2", e[8], e[9], e[10], e[11])
            shader.setFloatUniform("uDropletEnds3", e[12], e[13], e[14], e[15])
        }
        val isThumb = kindCode > 2.5f
        val halfHPx = (min(spec.widthPx, spec.heightPx) * 0.5f).coerceAtLeast(1f)
        // Exact AppleGlass-17 refraction lens parameters (12.5dp inner @ -25dp, 16dp outer @ +16dp).
        // Thumb stays bounded (< halfH) so slider tracks/ticks never fold or tear.
        val innerH = if (isThumb) (halfHPx * 0.72f) else (AppleGlassOpticalTuning.refractionLensHeightDp * d)
        val innerAmt = if (isThumb) {
            -(halfHPx * 0.46f).coerceIn(2.5f * d, 4.2f * d)
        } else {
            -(AppleGlassOpticalTuning.innerAmountDp * d).coerceAtMost(halfHPx * 1.15f)
        }
        shader.setFloatUniform(
            "nativeAtlasLensParameters",
            1f / innerH.coerceAtLeast(1f),
            innerAmt,
            1f / (AppleGlassOpticalTuning.outerHeightDp * d),
            AppleGlassOpticalTuning.outerAmountDp * d,
        )
        shader.setFloatUniform("materialOpacity", 1.0f)
        // Exact AppleGlass-17 face grading from webroot/glass-preview.js:
        // Dark:  sat=1.30, lift=0.125, gain=1.125, rollOff=0.40
        // Light: sat=1.20, lift=0.400, gain=1.030, rollOff=0.00
        shader.setFloatUniform(
            "face",
            if (isDark) 1.30f else 1.20f,
            if (isDark) 0.125f else 0.400f,
            if (isDark) 1.125f else 1.030f,
            1.0f,
        )
        shader.setFloatUniform("faceFill", veilColor.red, veilColor.green, veilColor.blue, veilAlpha.coerceIn(0f, 0.96f))
        shader.setFloatUniform("luminanceRollOff", if (isDark) 0.40f else 0.0f)
        shader.setFloatUniform("nativeRimScale", AppleGlassOpticalTuning.rimScale)
        shader.setFloatUniform("nativeHighlightScale", AppleGlassOpticalTuning.highlightScale)
        shader.setFloatUniform("nativeColorBias", AppleGlassOpticalTuning.colorBias)
    }
}

/**
 * API 33+ AppleGlass material modifier backed by a live GPU [GraphicsLayer] +
 * `RenderEffect.createRuntimeShaderEffect(APPLE_GLASS_AGSL, "content")`.
 *
 * Unlike software `Bitmap` snapshots, this references `crystalBackdrop.graphicsLayer` directly
 * on the RenderThread (zero CPU copy, zero frozen scroll ghosts, 60/120Hz live refraction for
 * `verticalScroll`, page switches, and held `GlassSlider` thumbs).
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
    kindCode: Float = if (capsuleCorner) 1f else 0f,
): Modifier = composed {
    val outlineCache = remember { CachedCrystalOutline() }
    val contentLayer = rememberGraphicsLayer()
    val density = LocalDensity.current
    var selfCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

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
            }
        }
        .drawWithContent {
            val instance = shaderInstance
            val dstCoords = selfCoords

            if (size.width <= 1f || size.height <= 1f) {
                AppleGlassDiagnostics.markFallbackDraw("size too small: ${size.width}x${size.height}")
                drawContent()
                return@drawWithContent
            }

            outlineCache.ensure(shape, size, layoutDirection, this)
            val outline = outlineCache.outline
            val outlinePath = outlineCache.path
            val cornerPx = if (capsuleCorner) {
                min(size.width, size.height) * 0.5f
            } else when (outline) {
                is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                else -> with(density) { fallbackCornerRadius.toPx() }
            }

            val canSampleGpu = dstCoords != null && dstCoords.isAttached &&
                crystalBackdrop.layerCoordinates?.isAttached == true &&
                !crystalBackdrop.isRecording

            val drewShader = if (canSampleGpu) {
                try {
                    val isThumb = kindCode > 2.5f
                    val isSheet = kindCode < 0.5f && min(size.width, size.height) > 120f * density.density
                    // Full 26dp margin so AppleGlass-17's -25dp refraction displacement samples real backdrop pixels.
                    val padPx = ceil((if (isThumb) 8f else 26f) * density.density).coerceAtLeast(4f)
                    val paddedSize = IntSize(
                        width = (size.width + padPx * 2f).roundToInt().coerceAtLeast(2),
                        height = (size.height + padPx * 2f).roundToInt().coerceAtLeast(2),
                    )
                    val drawDensity = this
                    contentLayer.clip = false
                    contentLayer.record(paddedSize) {
                        val prevDensity = drawContext.density
                        drawContext.density = drawDensity
                        try {
                            if (!isThumb) {
                                drawRect(edgeFillColor)
                            }
                            with(crystalBackdrop) {
                                drawSourceAt(dstCoords, padPx)
                            }
                        } finally {
                            drawContext.density = prevDensity
                        }
                    }

                    val isCircleShape = (capsuleCorner && kotlin.math.abs(size.width - size.height) <= 1.5f)
                    val resolvedKind = if (isThumb) 3f else if (isCircleShape || kindCode in 1.5f..2.5f) 2f else kindCode
                    instance.updateUniforms(
                        widthPx = size.width,
                        heightPx = size.height,
                        originOffsetXPx = padPx,
                        originOffsetYPx = padPx,
                        bgOffsetXPx = 0f,
                        bgOffsetYPx = 0f,
                        cornerRadiusPx = cornerPx,
                        density = density.density,
                        isDark = isDark,
                        veilAlpha = veilAlpha,
                        veilColor = veilColor,
                        dropletMode = capsuleCorner,
                        kindCode = resolvedKind,
                    )
                    // Crisp AppleGlass-17 optical blur (NOT heavy 8.5dp milky frosted blur!):
                    // Capsules/tab bar: 2.6dp crystal clarity; Panels/sheets: 4.2dp legible glass; Thumb: 0f razor sharp.
                    val hwBlurPx = when {
                        isThumb -> 0f
                        isSheet -> 4.2f * density.density
                        else -> 2.6f * density.density
                    }
                    contentLayer.renderEffect = instance.createRenderEffect(hwBlurPx).asComposeRenderEffect()
                    clipPath(outlinePath) {
                        translate(left = -padPx, top = -padPx) {
                            drawLayer(contentLayer)
                        }
                    }
                    AppleGlassDiagnostics.markAppleGlassRendered(
                        "mode=GpuRenderEffect sizePx=${size.width}x${size.height} " +
                            "padPx=$padPx droplet=$capsuleCorner cornerPx=$cornerPx kind=$resolvedKind",
                    )
                    true
                } catch (error: Throwable) {
                    AppleGlassDiagnostics.markDrawError("gpuRenderEffectDraw", error)
                    false
                }
            } else {
                false
            }

            if (!drewShader) {
                AppleGlassDiagnostics.markFallbackDraw("awaiting live GPU backdrop layer or dstCoords")
                clipPath(outlinePath) {
                    drawRect(edgeFillColor.copy(alpha = 0.45f))
                    drawRect(veilColor.copy(alpha = veilAlpha))
                }
            }
            // No duplicate flat white Compose Stroke here: AGSL shader renders the exact rim & specular arcs.
            drawContent()
        }
}
