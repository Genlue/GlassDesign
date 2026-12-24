package com.glassdesign.glass

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure geometric description of one circular arc segment of the unified droplet capsule curve.
 * Angles follow Android screen coordinates: 0° along +x, positive angles clockwise (y-down).
 * All values are plain Kotlin numbers so JVM unit tests never load Android graphics classes.
 */
data class GlassDropletArc(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val startAngleDeg: Float,
    val sweepAngleDeg: Float,
) {
    val startX: Float get() = centerX + radius * cos(startAngleDeg * DEG_TO_RAD)
    val startY: Float get() = centerY + radius * sin(startAngleDeg * DEG_TO_RAD)
    val endX: Float get() = centerX + radius * cos((startAngleDeg + sweepAngleDeg) * DEG_TO_RAD)
    val endY: Float get() = centerY + radius * sin((startAngleDeg + sweepAngleDeg) * DEG_TO_RAD)

    private companion object {
        private const val DEG_TO_RAD = (PI / 180.0).toFloat()
    }
}

/**
 * Four-arc internally tangent droplet capsule (single unified curve algorithm for 1:1 circles and
 * elongated capsules alike; no superellipse vs pure-circle branching in callers).
 */
data class GlassDropletGeometry(
    val width: Float,
    val height: Float,
    val inset: Float,
    val isCircle: Boolean,
    val arcs: List<GlassDropletArc>,
)

private const val DROPLET_EPSILON = 1e-6f
private const val RAD_TO_DEG = (180.0 / PI).toFloat()

private fun Double.normalizePositiveDegrees(): Float {
    val wrapped = this % 360.0
    val positive = if (wrapped < 0.0) wrapped + 360.0 else wrapped
    return positive.toFloat()
}

/**
 * Computes exact circular-capsule geometry aligned 1:1 with Windows (`控件/src/base/droplet.rs` /
 * SwiftUI `Capsule(style: .circular)`):
 * - `Δ <= 1e-6`: exact pure circle of radius `b = min(w, h) / 2` split into four 90° quarter arcs.
 * - `Δ > 1e-6`: **zero side/top/bottom bulge** — straight long edges with exact semicircular end caps
 *   of radius `r = b = min(w, h) / 2` centered at `x = a ± (a - b)` (split into 4 quarter arcs).
 */
fun computeGlassDropletGeometry(
    width: Float,
    height: Float,
    inset: Float = 0f,
): GlassDropletGeometry {
    if (width <= 0f || height <= 0f) {
        return GlassDropletGeometry(width, height, 0f, isCircle = true, arcs = emptyList())
    }
    val safeInset = inset.coerceAtLeast(0f).coerceAtMost((min(width, height) * 0.5f - 0.5f).coerceAtLeast(0f))
    val innerW = (width - safeInset * 2f).coerceAtLeast(0.1f)
    val innerH = (height - safeInset * 2f).coerceAtLeast(0.1f)
    val horizontal = innerW >= innerH
    val canonicalW = max(innerW, innerH)
    val canonicalH = min(innerW, innerH)

    val a = canonicalW * 0.5f
    val b = canonicalH * 0.5f
    val delta = a - b
    val isCircle = delta <= DROPLET_EPSILON

    // Canonical tuples: (cx, cy, radius, startX, startY, endX, endY)
    data class CanonicalArc(
        val cx: Float,
        val cy: Float,
        val radius: Float,
        val sx: Float,
        val sy: Float,
        val ex: Float,
        val ey: Float,
    )

    val canonical: List<CanonicalArc> = if (isCircle) {
        val cx = canonicalW * 0.5f
        val cy = canonicalH * 0.5f
        val angles = floatArrayOf(-135f, -45f, 45f, 135f)
        List(4) { i ->
            val start = angles[i] * (PI / 180.0)
            val end = (angles[i] + 90f) * (PI / 180.0)
            CanonicalArc(
                cx = cx,
                cy = cy,
                radius = b,
                sx = (cx + b * cos(start)).toFloat(),
                sy = (cy + b * sin(start)).toFloat(),
                ex = (cx + b * cos(end)).toFloat(),
                ey = (cy + b * sin(end)).toFloat(),
            )
        }
    } else {
        // Exact Windows `droplet_spec`: straight top/bottom segments connecting exact semi-circle
        // end caps of radius `b` centered at `(a - delta, b)` and `(a + delta, b)`. Zero bulge.
        val leftCx = a - delta   // == b
        val rightCx = a + delta  // == canonicalW - b
        listOf(
            // Top-left quarter arc: (0, b) -> (b, 0)
            CanonicalArc(leftCx, b, b, 0f, b, leftCx, 0f),
            // Top-right quarter arc: (W-b, 0) -> (W, b)
            CanonicalArc(rightCx, b, b, rightCx, 0f, canonicalW, b),
            // Bottom-right quarter arc: (W, b) -> (W-b, H)
            CanonicalArc(rightCx, b, b, canonicalW, b, rightCx, canonicalH),
            // Bottom-left quarter arc: (b, H) -> (0, b)
            CanonicalArc(leftCx, b, b, leftCx, canonicalH, 0f, b),
        )
    }

    // Map canonical top-left coordinates into final rectangle coordinates. Rotation (-y, x) has
    // determinant +1 so clockwise positive sweep directions are preserved.
    fun mapX(x: Float, y: Float): Float = safeInset + if (horizontal) x else (innerW - y)
    fun mapY(x: Float, y: Float): Float = safeInset + if (horizontal) y else x

    val arcs = canonical.map { c ->
        val cx = mapX(c.cx, c.cy)
        val cy = mapY(c.cx, c.cy)
        val sx = mapX(c.sx, c.sy)
        val sy = mapY(c.sx, c.sy)
        val ex = mapX(c.ex, c.ey)
        val ey = mapY(c.ex, c.ey)
        val startDeg = atan2((sy - cy).toDouble(), (sx - cx).toDouble()) * RAD_TO_DEG
        val sweep = 90f
        GlassDropletArc(
            centerX = cx,
            centerY = cy,
            radius = c.radius,
            startAngleDeg = (startDeg % 360.0).normalizePositiveDegrees(),
            sweepAngleDeg = sweep,
        )
    }
    return GlassDropletGeometry(
        width = width,
        height = height,
        inset = safeInset,
        isCircle = isCircle,
        arcs = arcs,
    )
}

/**
 * Packs the four arc circles for AGSL `uDropletCircle0..3` as `(cx, cy, radius, cosHalfSweep)` (16
 * floats total, local px relative to `[0, width] x [0, height]`) — exact same values used by
 * [Path.addGlassDroplet] / `GlassDropletCapsuleShape`.
 */
fun GlassDropletGeometry.arcCircleUniforms(): FloatArray {
    val out = FloatArray(16)
    for (i in 0 until 4) {
        val arc = arcs.getOrNull(i)
        out[i * 4] = arc?.centerX ?: (width * 0.5f)
        out[i * 4 + 1] = arc?.centerY ?: (height * 0.5f)
        out[i * 4 + 2] = arc?.radius ?: (min(width, height) * 0.5f)
        val halfRad = (arc?.sweepAngleDeg ?: 90f) * (PI / 360.0)
        out[i * 4 + 3] = cos(halfRad).toFloat()
    }
    return out
}

/** Packs `(startX, startY, endX, endY)` per arc for AGSL `uDropletEnds0..3` (16 floats total). */
fun GlassDropletGeometry.arcEndpointUniforms(): FloatArray {
    val out = FloatArray(16)
    for (i in 0 until 4) {
        val arc = arcs.getOrNull(i)
        out[i * 4] = arc?.startX ?: (width * 0.5f)
        out[i * 4 + 1] = arc?.startY ?: (height * 0.5f)
        out[i * 4 + 2] = arc?.endX ?: (width * 0.5f)
        out[i * 4 + 3] = arc?.endY ?: (height * 0.5f)
    }
    return out
}

/**
 * Pure Kotlin mirror of AGSL `nativeGlassDropletField` (negative inside, positive outside, px) using
 * exact arc-segment distance (radial projection inside angular span, nearest endpoint otherwise).
 * Returns `FloatArray(3)` = `[signedDistance, normalX, normalY]` with outward unit normal.
 */
fun dropletArcSignedDistance(
    localX: Float,
    localY: Float,
    circleUniforms: FloatArray,
    endpointUniforms: FloatArray,
): FloatArray {
    var bestDist = Float.MAX_VALUE
    var bestSd = 0f
    var bestNx = 0f
    var bestNy = -1f
    for (i in 0 until 4) {
        val cx = circleUniforms[i * 4]
        val cy = circleUniforms[i * 4 + 1]
        val r = circleUniforms[i * 4 + 2].coerceAtLeast(0.0001f)
        val cosHalf = circleUniforms[i * 4 + 3]
        val sx = endpointUniforms[i * 4]
        val sy = endpointUniforms[i * 4 + 1]
        val ex = endpointUniforms[i * 4 + 2]
        val ey = endpointUniforms[i * 4 + 3]

        val u0x = (sx - cx) / r
        val u0y = (sy - cy) / r
        val u1x = (ex - cx) / r
        val u1y = (ey - cy) / r
        var bx = u0x + u1x
        var by = u0y + u1y
        val bLen = sqrt(bx * bx + by * by).coerceAtLeast(1e-6f)
        bx /= bLen
        by /= bLen

        val vx = localX - cx
        val vy = localY - cy
        val lenV = sqrt(vx * vx + vy * vy)
        val ux = if (lenV > 1e-6f) vx / lenV else bx
        val uy = if (lenV > 1e-6f) vy / lenV else by

        val qx: Float
        val qy: Float
        if (ux * bx + uy * by >= cosHalf) {
            qx = cx + ux * r
            qy = cy + uy * r
        } else {
            val dsx = localX - sx
            val dsy = localY - sy
            val dex = localX - ex
            val dey = localY - ey
            if (dsx * dsx + dsy * dsy <= dex * dex + dey * dey) {
                qx = sx
                qy = sy
            } else {
                qx = ex
                qy = ey
            }
        }
        val nx = (qx - cx) / r
        val ny = (qy - cy) / r
        val dx = localX - qx
        val dy = localY - qy
        val dist = sqrt(dx * dx + dy * dy)
        if (dist < bestDist) {
            bestDist = dist
            bestSd = if (dx * nx + dy * ny >= 0f) dist else -dist
            bestNx = nx
            bestNy = ny
        }
    }
    return floatArrayOf(bestSd, bestNx, bestNy)
}

/**
 * Immutable, unit-verified uniform bundle for AppleGlass AGSL geometry (all lengths in **px**).
 * `originPx` is where local component `(0,0)` sits inside the shader coordinate space
 * (`fragCoord = local + originPx`, i.e. `paddedLayer` coordinates with `originPx = padPx`).
 */
data class AppleGlassFieldSpec(
    val widthPx: Float,
    val heightPx: Float,
    val originPxX: Float,
    val originPxY: Float,
    val cornerRadiusPx: Float,
    val dropletMode: Float,
    val dropletCircles: FloatArray,
    val dropletEnds: FloatArray,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is AppleGlassFieldSpec &&
            widthPx == other.widthPx && heightPx == other.heightPx &&
            originPxX == other.originPxX && originPxY == other.originPxY &&
            cornerRadiusPx == other.cornerRadiusPx && dropletMode == other.dropletMode &&
            dropletCircles.contentEquals(other.dropletCircles) &&
            dropletEnds.contentEquals(other.dropletEnds))

    override fun hashCode(): Int {
        var h = widthPx.toBits()
        h = h * 31 + heightPx.toBits()
        h = h * 31 + dropletCircles.contentHashCode()
        h = h * 31 + dropletEnds.contentHashCode()
        return h
    }
}

fun computeAppleGlassFieldSpec(
    widthPx: Float,
    heightPx: Float,
    paddingPx: Float,
    cornerRadiusPx: Float,
    dropletMode: Boolean,
): AppleGlassFieldSpec {
    val halfMin = min(widthPx, heightPx) * 0.5f
    val corner = cornerRadiusPx.coerceIn(0f, halfMin)
    if (!dropletMode) {
        return AppleGlassFieldSpec(
            widthPx = widthPx,
            heightPx = heightPx,
            originPxX = paddingPx,
            originPxY = paddingPx,
            cornerRadiusPx = corner,
            dropletMode = 0f,
            dropletCircles = FloatArray(16),
            dropletEnds = FloatArray(16),
        )
    }
    val g = computeGlassDropletGeometry(widthPx, heightPx)
    return AppleGlassFieldSpec(
        widthPx = widthPx,
        heightPx = heightPx,
        originPxX = paddingPx,
        originPxY = paddingPx,
        cornerRadiusPx = corner,
        dropletMode = 1f,
        dropletCircles = g.arcCircleUniforms(),
        dropletEnds = g.arcEndpointUniforms(),
    )
}

/** Maps shader `fragCoord` to component-local coordinates: `p = fragCoord - originPx`. */
fun appleGlassLocalPoint(fragCoordX: Float, fragCoordY: Float, originPxX: Float, originPxY: Float): FloatArray =
    floatArrayOf(fragCoordX - originPxX, fragCoordY - originPxY)

/**
 * Computes `uBgOffsetPx` (px) for `Paint` + `BitmapShader` AppleGlass rendering:
 * `fragCoord` is component-local px, so bitmap sample coord is `fragCoord + uBgOffsetPx`.
 * `componentRoot` and `bitmapOriginRoot` are both in root px.
 */
fun computeAppleGlassBgOffsetPx(
    componentRootX: Float,
    componentRootY: Float,
    bitmapOriginRootX: Float,
    bitmapOriginRootY: Float,
): FloatArray = floatArrayOf(componentRootX - bitmapOriginRootX, componentRootY - bitmapOriginRootY)

/** Appends the exact Windows-parity circular capsule curve (`Capsule(style: .circular)`) to this [Path]. */
fun Path.addGlassDroplet(
    width: Float,
    height: Float,
    inset: Float = 0f,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
) {
    if (width <= 0f || height <= 0f) return
    val safeInset = inset.coerceAtLeast(0f).coerceAtMost((min(width, height) * 0.5f - 0.5f).coerceAtLeast(0f))
    val innerW = (width - safeInset * 2f).coerceAtLeast(0.1f)
    val innerH = (height - safeInset * 2f).coerceAtLeast(0.1f)
    val r = min(innerW, innerH) * 0.5f
    addRoundRect(
        RoundRect(
            left = offsetX + safeInset,
            top = offsetY + safeInset,
            right = offsetX + safeInset + innerW,
            bottom = offsetY + safeInset + innerH,
            cornerRadius = CornerRadius(r, r),
        ),
    )
}

/**
 * Single public capsule [Shape] for GlassDesign liquid glass, matching Windows (`droplet.rs` /
 * SwiftUI `Capsule(style: .circular)`) 1:1: straight long edges + exact semicircular end caps
 * (`r = min(w, h) / 2`), and an exact pure circle when `W == H`. Zero side/edge bulge.
 */
data class GlassDropletCapsuleShape(
    val inset: Dp = 0.dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) return Outline.Generic(Path())
        val safeInset = with(density) { inset.toPx() }
            .coerceAtLeast(0f)
            .coerceAtMost((min(size.width, size.height) * 0.5f - 0.5f).coerceAtLeast(0f))
        val innerW = (size.width - safeInset * 2f).coerceAtLeast(0.1f)
        val innerH = (size.height - safeInset * 2f).coerceAtLeast(0.1f)
        val r = min(innerW, innerH) * 0.5f
        return Outline.Rounded(
            RoundRect(
                left = safeInset,
                top = safeInset,
                right = safeInset + innerW,
                bottom = safeInset + innerH,
                cornerRadius = CornerRadius(r, r),
            ),
        )
    }
}
