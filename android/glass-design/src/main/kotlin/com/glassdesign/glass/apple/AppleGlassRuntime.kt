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
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.CrystalLayerBackdrop
import com.glassdesign.glass.CachedCrystalOutline
import com.glassdesign.glass.computeAppleGlassBgOffsetPx
import com.glassdesign.glass.computeAppleGlassFieldSpec
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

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
    const val refractionLensHeightDp: Float = 12.5f
    const val highlightBandDp: Float = 2.0f
    const val highlightHaloDp: Float = 4.0f
    const val rimWidthDp: Float = 1.6f
    const val rimScale: Float = 0.7f
    const val highlightScale: Float = 0.42f
    const val sideDarkenDepthDp: Float = 2.5f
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

float2 nativeGlassSafeNormal(float2 v) {
    return v / max(length(v), 0.000001);
}

// Exact rounded-rectangle SDF in component-local [0, size] px for panel/menu/sheet/chrome.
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
    // fragCoord is component-local px (drawn directly with Paint on component canvas).
    float2 p = fragCoord;
    float3 field = glassField(p);
    float coverage = nativeGlassShapeCoverage(field);
    if (coverage <= 0.0001) return half4(0.0);

    float d = field.x;
    float2 n = field.yz;
    float2 bgLocal = fragCoord + uBgOffsetPx;
    float innerDisp = nativeGlassDisplacement(d, nativeAtlasLensParameters.x, nativeAtlasLensParameters.y);
    float3 baseColor = nativeGlassBlur9(bgLocal + n * innerDisp, 5.5 * pointScale);

    float outerBand = pointScale;
    if (-d < outerBand + pointScale) {
        float outerDisp = nativeGlassDisplacement(d, nativeAtlasLensParameters.z, nativeAtlasLensParameters.w);
        float outerW = clamp(-d / max(outerBand, 0.0001), 0.0, 1.0) * 0.35;
        baseColor = mix(baseColor, nativeGlassTap(bgLocal + n * outerDisp), outerW);
    }

    float3 faceColor = appleGlassFaceColor(baseColor);
    faceColor *= clamp(1.0 + nativeColorBias * nativeGlassSideDarken(field, pointScale), 0.0, 1.0);
    float hl = nativeAppleHighlightCoverage(d, n, pointScale);
    faceColor = mix(faceColor, float3(1.0), clamp(hl * 0.5, 0.0, 0.42));
    faceColor = clamp(faceColor + float3(nativeGlassRimLine(d, n, pointScale) * 0.32 * nativeRimScale), 0.0, 1.0);

    float alpha = clamp(coverage, 0.0, 1.0);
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

    /** Binds the captured backdrop Bitmap as child shader `"content"` with TileMode.CLAMP. */
    fun bindBackdropBitmap(bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        if (bitmap !== boundBitmap || bitmapShader == null) {
            val bs = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            bitmapShader = bs
            boundBitmap = bitmap
            runtimeShader.setInputShader(INPUT_SHADER_NAME, bs)
        } else {
            runtimeShader.setInputShader(INPUT_SHADER_NAME, bitmapShader!!)
        }
        return true
    }

    fun updateUniforms(
        widthPx: Float,
        heightPx: Float,
        bgOffsetXPx: Float,
        bgOffsetYPx: Float,
        cornerRadiusPx: Float,
        density: Float,
        isDark: Boolean,
        veilAlpha: Float,
        veilColor: Color,
        dropletMode: Boolean,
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
        shader.setFloatUniform("uBgOffsetPx", bgOffsetXPx, bgOffsetYPx)
        shader.setFloatUniform("cornerRadius", spec.cornerRadiusPx)
        val d = density.coerceAtLeast(0.5f)
        shader.setFloatUniform("pointScale", d)
        shader.setFloatUniform("uDropletMode", spec.dropletMode)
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
        shader.setFloatUniform(
            "nativeAtlasLensParameters",
            1f / (AppleGlassOpticalTuning.refractionLensHeightDp * d),
            -25f * d,
            1f / (16f * d),
            16f * d,
        )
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
        shader.setFloatUniform("nativeColorBias", AppleGlassOpticalTuning.colorBias)
    }
}

/**
 * API 33+ AppleGlass material modifier using direct `Paint` + `RuntimeShader` + `BitmapShader`
 * (`TileMode.CLAMP`) drawn into the component-local canvas via `drawPath` BEFORE `drawContent()`.
 * Draw order: elevation shadow (outer modifier) -> AppleGlass shader bottom -> outline hairline ->
 * component content (`drawContent()`, e.g. text/children) drawn on top of glass.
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
            // Request software Bitmap snapshot from CrystalLayerBackdrop source draw pass and
            // subscribe this draw scope to capture completion so it redraws once bitmap lands.
            crystalBackdrop.bitmapRequested = true
            val bmpVersion = crystalBackdrop.bitmapCaptureVersion
            @Suppress("UNUSED_EXPRESSION")
            bmpVersion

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

            val bmp = crystalBackdrop.bitmapSnapshot
            val drewShader = if (bmp != null && dstCoords != null && dstCoords.isAttached) {
                try {
                    if (instance.bindBackdropBitmap(bmp)) {
                        val rootPos = dstCoords.positionInRoot()
                        val origin = crystalBackdrop.bitmapOriginInRoot
                        val bgOff = computeAppleGlassBgOffsetPx(rootPos.x, rootPos.y, origin.x, origin.y)
                        instance.updateUniforms(
                            widthPx = size.width,
                            heightPx = size.height,
                            bgOffsetXPx = bgOff[0],
                            bgOffsetYPx = bgOff[1],
                            cornerRadiusPx = cornerPx,
                            density = density.density,
                            isDark = isDark,
                            veilAlpha = veilAlpha,
                            veilColor = veilColor,
                            dropletMode = capsuleCorner,
                        )
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawPath(outlineCache.androidPath, instance.paint)
                        }
                        AppleGlassDiagnostics.markAppleGlassRendered(
                            "mode=PaintPath sizePx=${size.width}x${size.height} " +
                                "bgBmp=${bmp.width}x${bmp.height} bgOffset=(${bgOff[0]},${bgOff[1]}) " +
                                "droplet=$capsuleCorner cornerPx=$cornerPx",
                        )
                        true
                    } else {
                        false
                    }
                } catch (error: Throwable) {
                    AppleGlassDiagnostics.markDrawError("paintShaderDraw", error)
                    throw error
                }
            } else {
                false
            }

            if (!drewShader) {
                // Temporary soft tint only while first backdrop Bitmap snapshot is being captured.
                AppleGlassDiagnostics.markFallbackDraw("awaiting backdrop bitmap snapshot or dstCoords")
                clipPath(outlinePath) {
                    drawRect(edgeFillColor.copy(alpha = 0.45f))
                    drawRect(veilColor.copy(alpha = veilAlpha))
                }
            }
            drawOutline(
                outline = outline,
                color = Color.White.copy(alpha = if (isDark) 0.28f else 0.38f),
                style = Stroke(width = (0.8.dp).toPx()),
            )
            drawContent()
        }
}
