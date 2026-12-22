package com.glassdesign.glass

import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.theme.GlassTheme

/**
 * Structural context guard enforcing Apple Liquid Glass's "No Glass-on-Glass" rule.
 *
 * When a [GlassSurfacePrimitive] or [Modifier.glassEffectPrimitive] is rendered while
 * [LocalInsideGlassSurface] is `true`, it automatically degrades to a crisp flat translucent
 * elevated surface with a hairline stroke instead of stacking double blur/refraction.
 */
val LocalInsideGlassSurface = compositionLocalOf { false }

/**
 * Concentric corner geometry helper (SwiftUI 27 concentric alignment).
 *
 * Strictly returns [CircleShape] when [isCircle] is `true` — never a squircle on 1:1 circles.
 * Otherwise computes `innerRadius = (outerRadius - inset.coerceAtLeast(0.dp)).coerceAtLeast(0.dp)`.
 */
fun concentricGlassShape(
    outerRadius: Dp,
    inset: Dp = 0.dp,
    isCircle: Boolean = false,
): Shape {
    if (isCircle) return CircleShape
    val inner = (outerRadius - inset.coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
    return RoundedCornerShape(inner)
}

/**
 * Isolated API 33+ helper holding [RuntimeShader] and cached [ShaderBrush] so ART on API 26–32
 * never triggers class-verification errors referencing [RuntimeShader].
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LiquidGlassSpecularHolder {
    private val shader = RuntimeShader(AGSL_SOURCE)
    val brush: ShaderBrush = ShaderBrush(shader)

    fun update(
        width: Float,
        height: Float,
        pointerX: Float,
        pointerY: Float,
        pointerActive: Boolean,
        isDark: Boolean,
        intensity: Float,
    ) {
        shader.setFloatUniform("uSize", width, height)
        shader.setFloatUniform("uPointer", pointerX, pointerY)
        shader.setFloatUniform("uPointerActive", if (pointerActive) 1f else 0f)
        shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
        shader.setFloatUniform("uIntensity", intensity.coerceIn(0.3f, 1.4f))
    }

    companion object {
        // Premultiplied-alpha SkSL/AGSL output with safe non-inverted smoothstep edges.
        private const val AGSL_SOURCE = """
            uniform float2 uSize;
            uniform float2 uPointer;
            uniform float uPointerActive;
            uniform float uIsDark;
            uniform float uIntensity;

            half4 main(float2 fragCoord) {
                float2 safeSize = max(uSize, float2(1.0, 1.0));
                float2 uv = fragCoord / safeSize;

                // Subtle top-left Fresnel rim glow (non-inverted smoothstep edges)
                float topEdge = 1.0 - smoothstep(0.0, 0.28, uv.y);
                float leftEdge = 1.0 - smoothstep(0.0, 0.22, uv.x);
                float rim = clamp(topEdge * 0.65 + leftEdge * 0.35, 0.0, 1.0);

                // Interactive pointer-tracking specular bloom
                float2 delta = (fragCoord - uPointer) / max(min(safeSize.x, safeSize.y), 1.0);
                float dist = length(delta);
                float shimmer = exp(-dist * dist * 2.6) * uPointerActive;

                float baseAlpha = (uIsDark > 0.5 ? 0.16 : 0.28) * uIntensity;
                float alpha = clamp(rim * baseAlpha * 0.45 + shimmer * baseAlpha * 0.85, 0.0, 0.42);
                return half4(alpha, alpha, alpha, alpha);
            }
        """
    }
}

/**
 * Grouping container for adjacent floating Liquid Glass controls (mirrors SwiftUI 26/27
 * `GlassEffectContainer`). Inherits enclosing [LocalInsideGlassSurface] state so placing a
 * container inside another glass surface never bypasses the No Glass-on-Glass guard.
 */
@Composable
fun GlassEffectContainer(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = verticalAlignment,
        content = content,
    )
}

/**
 * Adaptive Liquid Glass modifier with:
 * - Structural **No Glass-on-Glass** auto-degradation when nested inside another glass surface
 * - Cached AGSL pointer-tracking specular shimmer on API 33+ (drawn beneath content/border)
 * - Lightweight Compose Brush rim/shimmer fallback on API 26–32
 * - Subtle spring press feedback suppressed when system animator scale is 0 (reduced motion)
 */
fun Modifier.glassEffectPrimitive(
    kind: SurfaceKind = SurfaceKind.Panel,
    shape: Shape = RoundedCornerShape(16.dp),
    interactive: Boolean = false,
    tint: Color? = null,
): Modifier = composed {
    val isNested = LocalInsideGlassSurface.current
    val colors = GlassTheme.colors
    val optics = GlassTheme.optics.opticsFor(kind)
    val intensity = GlassTheme.optics.glassIntensity
    val context = LocalContext.current

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    var pointerPos by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (interactive && isPressed && !isNested && !reduceMotion) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "glassPrimitiveScale",
    )

    // Nested glass auto-degrades to crisp flat translucent surface (no glass-on-glass).
    if (isNested) {
        val nestedBg = tint?.copy(alpha = if (colors.isDark) 0.16f else 0.12f)
            ?: colors.surfaceControl
        return@composed this
            .clip(shape)
            .background(nestedBg, shape)
            .border(0.75.dp, colors.lineSoft, shape)
    }

    val baseAlpha = (if (colors.isDark) 0.46f else 0.68f) * intensity.coerceIn(0.35f, 1.35f)
    val baseFill = colors.glassRgb.copy(alpha = baseAlpha.coerceIn(0.18f, 0.88f))
    val tintOverlay = tint?.copy(alpha = if (colors.isDark) 0.18f else 0.14f)
    val strokeColor = colors.lineHighlight.copy(alpha = optics.strokeAlpha.toFloat().coerceIn(0.22f, 0.85f))

    val specularHolder: Any? = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { LiquidGlassSpecularHolder() }.getOrNull()
        } else {
            null
        }
    }

    val pointerModifier = if (interactive) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val first = event.changes.firstOrNull()
                    if (first != null) {
                        pointerPos = first.position
                        isPressed = first.pressed
                    } else {
                        isPressed = false
                    }
                }
            }
        }
    } else {
        Modifier
    }

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .background(baseFill, shape)
        .then(if (tintOverlay != null) Modifier.background(tintOverlay, shape) else Modifier)
        .then(pointerModifier)
        .drawWithContent {
            // Paint specular rim & shimmer beneath foreground content and border.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && specularHolder is LiquidGlassSpecularHolder) {
                specularHolder.update(
                    width = size.width,
                    height = size.height,
                    pointerX = pointerPos.x,
                    pointerY = pointerPos.y,
                    pointerActive = interactive && isPressed && !reduceMotion,
                    isDark = colors.isDark,
                    intensity = intensity,
                )
                drawRect(brush = specularHolder.brush)
            } else {
                val rimAlpha = (if (colors.isDark) 0.10f else 0.22f) * intensity.coerceIn(0.3f, 1.4f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = rimAlpha),
                        0.32f to Color.Transparent,
                    ),
                )
                if (interactive && isPressed && !reduceMotion) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = rimAlpha * 1.15f),
                                Color.Transparent,
                            ),
                            center = pointerPos,
                            radius = (size.minDimension * 0.75f).coerceAtLeast(32f),
                        ),
                    )
                }
            }
            drawContent()
        }
        .border(0.75.dp, strokeColor, shape)
}

/**
 * Composable wrapper that renders a Liquid Glass surface and sets [LocalInsideGlassSurface] = `true`
 * for all descendants so nested glass surfaces automatically degrade.
 */
@Composable
fun GlassSurfacePrimitive(
    modifier: Modifier = Modifier,
    kind: SurfaceKind = SurfaceKind.Panel,
    shape: Shape = RoundedCornerShape(16.dp),
    interactive: Boolean = false,
    tint: Color? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.glassEffectPrimitive(
            kind = kind,
            shape = shape,
            interactive = interactive,
            tint = tint,
        ),
        contentAlignment = contentAlignment,
    ) {
        CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            content()
        }
    }
}

/**
 * Merges adjacent controls into a single continuous Liquid Glass capsule without internal seams
 * (mirrors SwiftUI 26/27 `.glassEffectUnion`). Applies glass to the outer Row *before* setting
 * [LocalInsideGlassSurface] = `true` for its children.
 */
@Composable
fun GlassUnion(
    modifier: Modifier = Modifier,
    kind: SurfaceKind = SurfaceKind.Capsule,
    shape: Shape = CircleShape,
    tint: Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.glassEffectPrimitive(
            kind = kind,
            shape = shape,
            interactive = false,
            tint = tint,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            content()
        }
    }
}

/** Scroll-edge visual separation style (mirrors SwiftUI 26/27 `ScrollEdgeEffectStyle`). */
enum class GlassScrollEdgeStyle {
    Soft,
    Hard,
    Automatic,
}

/** Which edge renders the scroll-edge veil. */
enum class GlassScrollEdgePosition {
    Top,
    Bottom,
}

/**
 * Optical scroll-edge veil rendered beneath floating toolbars or tab bars so scrolling content
 * never clutters floating Liquid Glass chrome.
 */
@Composable
fun GlassScrollEdgeEffect(
    modifier: Modifier = Modifier,
    style: GlassScrollEdgeStyle = GlassScrollEdgeStyle.Soft,
    position: GlassScrollEdgePosition = GlassScrollEdgePosition.Top,
    height: Dp = 44.dp,
) {
    val colors = GlassTheme.colors
    val base = colors.surfaceWindow
    val brush = when (style) {
        GlassScrollEdgeStyle.Hard -> {
            val topAlpha = 0.92f
            val stopAlpha = 0.0f
            if (position == GlassScrollEdgePosition.Top) {
                Brush.verticalGradient(
                    0f to base.copy(alpha = topAlpha),
                    0.72f to base.copy(alpha = 0.65f),
                    1f to base.copy(alpha = stopAlpha),
                )
            } else {
                Brush.verticalGradient(
                    0f to base.copy(alpha = stopAlpha),
                    0.28f to base.copy(alpha = 0.65f),
                    1f to base.copy(alpha = topAlpha),
                )
            }
        }
        GlassScrollEdgeStyle.Soft, GlassScrollEdgeStyle.Automatic -> {
            if (position == GlassScrollEdgePosition.Top) {
                Brush.verticalGradient(
                    0f to base.copy(alpha = 0.86f),
                    0.55f to base.copy(alpha = 0.36f),
                    1f to Color.Transparent,
                )
            } else {
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.45f to base.copy(alpha = 0.36f),
                    1f to base.copy(alpha = 0.86f),
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(brush),
    )
}
