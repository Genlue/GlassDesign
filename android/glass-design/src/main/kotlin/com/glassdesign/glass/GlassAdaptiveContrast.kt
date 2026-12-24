package com.glassdesign.glass

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import com.glassdesign.theme.GlassTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.pow

/**
 * Adaptive foreground color computed from the luminance of content directly beneath a floating
 * Liquid Glass capsule/dock (`Color.Unspecified` when outside an adaptive capsule scope).
 */
val LocalAdaptiveGlassContentColor = compositionLocalOf { Color.Unspecified }

/**
 * Monotonic scroll/layout signal published by `GlassFrameworkApp` so capsules re-sample their
 * underlying backdrop only when content actually moves (zero idle CPU polling).
 */
val LocalGlassBackdropEpoch = compositionLocalOf { 0L }

internal object AdaptiveGlassColors {
    val OnDarkBackdrop = Color(0xFFF5F5F7)
    val OnLightBackdrop = Color(0xFF141416)
}

internal fun srgbToLinear(c: Float): Double {
    val v = c.toDouble().coerceIn(0.0, 1.0)
    return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
}

internal fun relativeLuminance(r: Float, g: Float, b: Float): Double =
    0.2126 * srgbToLinear(r) + 0.7152 * srgbToLinear(g) + 0.0722 * srgbToLinear(b)

/**
 * Hysteresis classifier matching Windows `svg_lens.rs`:
 * - Returns `true` when underlying backdrop is dark (foreground should invert to crisp white).
 * - Returns `false` when underlying backdrop is light (foreground should invert to crisp dark).
 */
internal fun classifyDarkBackdrop(currentDarkBg: Boolean?, luminance: Double): Boolean = when (currentDarkBg) {
    true -> luminance <= 0.56
    false -> luminance < 0.42
    null -> luminance < 0.50
}

/**
 * Samples the live GPU [CrystalLayerBackdrop] directly beneath [targetCoords] and smoothly
 * adapts the capsule's foreground color (white over dark content, dark over light content)
 * without switching the app theme or capsule material style.
 */
@Composable
fun rememberAdaptiveGlassContentColor(
    backdrop: CrystalLayerBackdrop?,
    targetCoords: LayoutCoordinates?,
    fallback: Color = GlassTheme.colors.textPrimary,
): Color {
    val epoch = LocalGlassBackdropEpoch.current
    val isDarkTheme = GlassTheme.colors.isDark
    var darkBg by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(backdrop, targetCoords, epoch, isDarkTheme) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || backdrop == null || targetCoords == null) {
            return@LaunchedEffect
        }
        // Coalesce rapid scroll ticks and let a theme change commit its new frame before readback.
        delay(if (epoch > 0L) 160L else 80L)
        val srcCoords = backdrop.layerCoordinates ?: return@LaunchedEffect
        if (!srcCoords.isAttached || !targetCoords.isAttached) return@LaunchedEffect
        val w = targetCoords.size.width
        val h = targetCoords.size.height
        if (w <= 4 || h <= 4) return@LaunchedEffect

        val posInLayer = try {
            srcCoords.localPositionOf(targetCoords, androidx.compose.ui.geometry.Offset.Zero)
        } catch (_: Exception) {
            return@LaunchedEffect
        }
        val layerW = srcCoords.size.width.coerceAtLeast(1)
        val layerH = srcCoords.size.height.coerceAtLeast(1)

        val img = try {
            backdrop.graphicsLayer.toImageBitmap()
        } catch (_: Throwable) {
            return@LaunchedEffect
        }

        val lum = withContext(Dispatchers.Default) {
            try {
                val bmpW = img.width
                val bmpH = img.height
                if (bmpW <= 0 || bmpH <= 0) return@withContext null
                val scaleX = bmpW.toFloat() / layerW.toFloat()
                val scaleY = bmpH.toFloat() / layerH.toFloat()
                val map = img.toPixelMap()
                val xs = floatArrayOf(0.20f, 0.35f, 0.50f, 0.65f, 0.80f)
                val ys = floatArrayOf(0.25f, 0.50f, 0.75f)
                var sum = 0.0
                var count = 0
                for (fx in xs) {
                    val px = ((posInLayer.x + w * fx) * scaleX).toInt().coerceIn(0, bmpW - 1)
                    for (fy in ys) {
                        val py = ((posInLayer.y + h * fy) * scaleY).toInt().coerceIn(0, bmpH - 1)
                        val c = map[px, py]
                        sum += relativeLuminance(c.red, c.green, c.blue)
                        count++
                    }
                }
                if (count > 0) sum / count else null
            } catch (_: Throwable) {
                null
            }
        }

        if (lum != null) {
            darkBg = classifyDarkBackdrop(darkBg, lum)
        }
    }

    val target = when (darkBg) {
        true -> AdaptiveGlassColors.OnDarkBackdrop
        false -> AdaptiveGlassColors.OnLightBackdrop
        null -> fallback
    }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 220),
        label = "adaptiveGlassContentColor",
    )
    return animated
}
