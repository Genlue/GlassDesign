package com.glassdesign.glass

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.rememberSystemReduceMotion

/**
 * Structural context guard enforcing Apple Liquid Glass's "No Glass-on-Glass" rule.
 *
 * Honored by [GlassSurfacePrimitive], [Modifier.glassEffectPrimitive], [Modifier.glassSurface],
 * [GlassPanel], and [GlassCapsule]: nested glass degrades to a thin translucent tint + hairline.
 */
val LocalInsideGlassSurface = compositionLocalOf { false }

/**
 * Concentric corner geometry helper (SwiftUI 27 concentric alignment).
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
 * Liquid Glass primitive modifier backed by the real Backdrop [glassSurface] pipeline
 * (`vibrancy`/`saturate` + `blur` + `lens` refraction + specular/dark-rim highlights + low coating
 * from `glassRgb` in the 0.16–0.38 range).
 *
 * - Nested inside another glass surface (`LocalInsideGlassSurface == true`): degrades to a thin
 *   translucent tint + hairline border with no backdrop blur/refraction and honors `tint`.
 * - `GlassEffectsTier.Solid` / reduced transparency: [glassSurface] renders its opaque fallback.
 * - `shape == null` selects shape from [kind]: capsule for Capsule/Dock/Toast/Thumb, continuous
 *   rounded rectangle for Panel/Sheet/Menu/Chrome.
 */
fun Modifier.glassEffectPrimitive(
    kind: SurfaceKind = SurfaceKind.Panel,
    shape: Shape? = null,
    interactive: Boolean = false,
    tint: Color? = null,
): Modifier = composed {
    val isNested = LocalInsideGlassSurface.current
    val colors = GlassTheme.colors
    val reduceMotion = rememberSystemReduceMotion()
    val resolvedShape = shape ?: if (kind.defaultUsesCapsule()) {
        glassCapsuleShape()
    } else {
        glassShape(radius = kind.defaultCornerRadius())
    }

    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (interactive && isPressed && !isNested && !reduceMotion) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "glassPrimitiveScale",
    )
    val pressGlow by animateFloatAsState(
        targetValue = if (interactive && isPressed && !isNested) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "glassPrimitivePressGlow",
    )

    if (isNested) {
        val nestedBg = tint?.copy(alpha = if (colors.isDark) 0.14f else 0.12f)
            ?: colors.surfaceControl.copy(alpha = if (colors.isDark) 0.16f else 0.14f)
        return@composed this
            .clip(resolvedShape)
            .background(nestedBg, resolvedShape)
            .border(0.5.dp, colors.lineSoft, resolvedShape)
    }

    val pointerModifier = if (interactive) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull()
                    isPressed = change?.pressed == true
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
        .glassSurface(
            surface = kind,
            shape = resolvedShape,
            tint = tint,
            elevationShadow = kind in setOf(
                SurfaceKind.Panel,
                SurfaceKind.Menu,
                SurfaceKind.Sheet,
                SurfaceKind.Dock,
                SurfaceKind.Toast,
            ),
        )
        .then(pointerModifier)
        .then(
            if (pressGlow > 0.01f) {
                Modifier.border(1.dp, colors.accent.copy(alpha = 0.28f * pressGlow), resolvedShape)
            } else {
                Modifier
            },
        )
}

@Composable
fun GlassSurfacePrimitive(
    modifier: Modifier = Modifier,
    kind: SurfaceKind = SurfaceKind.Panel,
    shape: Shape? = null,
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

@Composable
fun GlassUnion(
    modifier: Modifier = Modifier,
    kind: SurfaceKind = SurfaceKind.Capsule,
    shape: Shape? = null,
    tint: Color? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val resolvedShape = shape ?: if (kind.defaultUsesCapsule()) {
        glassCapsuleShape()
    } else {
        RoundedCornerShape(percent = 50)
    }
    Row(
        modifier = modifier.glassEffectPrimitive(
            kind = kind,
            shape = resolvedShape,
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

enum class GlassScrollEdgeStyle {
    Soft,
    Hard,
    Automatic,
}

enum class GlassScrollEdgePosition {
    Top,
    Bottom,
}

/** Derives `GlassScrollEdgeEffect` visibility for `Automatic` style from a [ScrollState]. */
@Composable
fun rememberGlassScrollEdgeVisible(
    scrollState: ScrollState,
    threshold: Int = 24,
): Boolean {
    return scrollState.value > threshold
}

@Composable
fun GlassScrollEdgeEffect(
    modifier: Modifier = Modifier,
    style: GlassScrollEdgeStyle = GlassScrollEdgeStyle.Soft,
    position: GlassScrollEdgePosition = GlassScrollEdgePosition.Top,
    height: Dp = 44.dp,
    visible: Boolean = true,
) {
    if (!visible && style == GlassScrollEdgeStyle.Automatic) return
    val colors = GlassTheme.colors
    val base = colors.surfaceWindow
    val effectiveSoft = style == GlassScrollEdgeStyle.Soft || style == GlassScrollEdgeStyle.Automatic
    val stops: Array<Pair<Float, Color>> = if (effectiveSoft) {
        if (position == GlassScrollEdgePosition.Top) {
            arrayOf(
                0f to base.copy(alpha = 0.56f),
                0.45f to base.copy(alpha = 0.24f),
                0.78f to base.copy(alpha = 0.07f),
                1f to Color.Transparent,
            )
        } else {
            arrayOf(
                0f to Color.Transparent,
                0.22f to base.copy(alpha = 0.07f),
                0.55f to base.copy(alpha = 0.24f),
                1f to base.copy(alpha = 0.56f),
            )
        }
    } else {
        if (position == GlassScrollEdgePosition.Top) {
            arrayOf(
                0f to base.copy(alpha = 0.94f),
                0.75f to base.copy(alpha = 0.78f),
                0.94f to base.copy(alpha = 0.36f),
                1f to base.copy(alpha = 0f),
            )
        } else {
            arrayOf(
                0f to base.copy(alpha = 0f),
                0.06f to base.copy(alpha = 0.36f),
                0.25f to base.copy(alpha = 0.78f),
                1f to base.copy(alpha = 0.94f),
            )
        }
    }
    val brush = Brush.verticalGradient(colorStops = stops.map { it.first to it.second }.toTypedArray())
    val blurRadius = if (effectiveSoft) 10.dp else 4.dp
    val fadeAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy),
        label = "scrollEdgeFade",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .alpha(fadeAlpha),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(blurRadius) else Modifier)
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .background(brush),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .background(brush),
        )
    }
}
