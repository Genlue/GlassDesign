package com.glassdesign.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.LocalGlassResources
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

private data class CompiledSvgShape(
    val path: Path,
    val fillCurrentColor: Boolean,
    val strokeNone: Boolean,
)

private object SvgIconCache {
    private const val MAX_CUSTOM_CACHE_ENTRIES = 128
    private val cache = ConcurrentHashMap<String, List<CompiledSvgShape>>()
    private val customCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<CompiledSvgShape>>(MAX_CUSTOM_CACHE_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CompiledSvgShape>>?): Boolean {
                return size > MAX_CUSTOM_CACHE_ENTRIES
            }
        },
    )

    fun get(key: String): List<CompiledSvgShape> {
        cache[key]?.let { return it }
        val fragment = GlassCoreBridge.iconPath(key) ?: return emptyList()
        val compiled = compileFragment(fragment)
        cache[key] = compiled
        return compiled
    }

    fun compileCustom(raw: String): List<CompiledSvgShape> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        customCache[trimmed]?.let { return it }
        if (!com.glassdesign.theme.isSafeSvgFragment(trimmed)) return emptyList()
        val fragment = if (trimmed.startsWith("<")) trimmed else """<path d="$trimmed"/>"""
        val compiled = compileFragment(fragment)
        customCache[trimmed] = compiled
        return compiled
    }

    private fun compileFragment(fragment: String): List<CompiledSvgShape> {
        val parsed = SvgIconParser.parseFragment(fragment)
        val compiled = parsed.mapNotNull { primitive ->
            when (primitive) {
                is SvgPrimitive.Path -> {
                    val path = runCatching {
                        PathParser().parsePathString(primitive.d).toPath()
                    }.getOrNull() ?: return@mapNotNull null
                    CompiledSvgShape(path, primitive.fillCurrentColor, primitive.strokeNone)
                }
                is SvgPrimitive.Circle -> {
                    val path = Path().apply {
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                left = primitive.cx - primitive.r,
                                top = primitive.cy - primitive.r,
                                right = primitive.cx + primitive.r,
                                bottom = primitive.cy + primitive.r,
                            ),
                        )
                    }
                    CompiledSvgShape(path, primitive.fillCurrentColor, primitive.strokeNone)
                }
                is SvgPrimitive.Rect -> {
                    val path = Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = primitive.x,
                                top = primitive.y,
                                right = primitive.x + primitive.width,
                                bottom = primitive.y + primitive.height,
                                cornerRadius = CornerRadius(primitive.rx, primitive.ry),
                            ),
                        )
                    }
                    CompiledSvgShape(path, primitive.fillCurrentColor, primitive.strokeNone)
                }
                is SvgPrimitive.Line -> {
                    val path = Path().apply {
                        moveTo(primitive.x1, primitive.y1)
                        lineTo(primitive.x2, primitive.y2)
                    }
                    CompiledSvgShape(path, primitive.fillCurrentColor, primitive.strokeNone)
                }
                is SvgPrimitive.Polyline -> {
                    val path = Path().apply {
                        primitive.points.forEachIndexed { idx, (x, y) ->
                            if (idx == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        if (primitive.closed) close()
                    }
                    CompiledSvgShape(path, primitive.fillCurrentColor, primitive.strokeNone)
                }
            }
        }
        return compiled
    }
}

/**
 * Renders any of GlassDesign's 97 built-in or 11 media icons directly from Rust UniFFI
 * `iconSvgPath(key)` in a 24×24 viewBox with unified `strokeWidth` (`2.0f` default).
 */
@Composable
fun GlassIcon(
    key: String,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    tint: Color = GlassTheme.colors.textPrimary,
    strokeWidth: Float = GlassTheme.optics.iconStrokeWidth,
) {
    val resources = LocalGlassResources.current
    val customRaw = resources.resolveCustomIcon(key)
    val shapes = remember(key, customRaw) {
        if (customRaw != null) {
            SvgIconCache.compileCustom(customRaw).ifEmpty { SvgIconCache.get(key) }
        } else {
            SvgIconCache.get(key)
        }
    }
    val semanticModifier = if (contentDescription != null) {
        modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        modifier
    }

    Canvas(modifier = semanticModifier.size(size)) {
        val scale = minOf(this.size.width, this.size.height) / 24f
        val offsetX = (this.size.width - 24f * scale) * 0.5f
        val offsetY = (this.size.height - 24f * scale) * 0.5f
        val dpScale = (minOf(this.size.width, this.size.height) / (24f * density)).coerceAtLeast(0.25f)
        val effectiveStrokeDp = strokeWidth * dpScale.pow(0.30f)
        val stroke = Stroke(
            width = effectiveStrokeDp / dpScale,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        clipRect {
            drawContext.canvas.save()
            drawContext.canvas.translate(offsetX, offsetY)
            drawContext.canvas.scale(scale, scale)
            for (shape in shapes) {
                if (shape.fillCurrentColor) {
                    drawPath(path = shape.path, color = tint, style = Fill)
                }
                if (!shape.strokeNone) {
                    drawPath(
                        path = shape.path,
                        color = tint,
                        style = stroke,
                    )
                }
            }
            drawContext.canvas.restore()
        }
    }
}
