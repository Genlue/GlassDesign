package com.glassdesign.glass.apple

import com.glassdesign.glass.SurfaceKind

/**
 * Global liquid-glass transparency (`0f` = fully tinted / most opaque, `1f` = ultra-clear) mapped
 * through per-surface piecewise-linear veil alpha curves. Shared math and curve table with Windows.
 *
 * Curve form: `c(t) = c0 + m1*t + (m2 - m1)*max(0, t - 0.5)` where `m1 = 2*(cMid - c0)` and
 * `m2 = 2*(c1 - cMid)`, interpolating `(0, c0)`, `(0.5, cMid)` and `(1, c1)` exactly.
 */
object GlassTransparencyCurves {
    const val DEFAULT_TRANSPARENCY: Float = 0.55f
    const val MAX_VEIL_ALPHA: Float = 0.95f

    /** Reference coating optics value at which runtime coating modulation is neutral (1.0x). */
    private const val REFERENCE_COATING = 0.20

    private data class CurvePoints(val c0: Float, val cMid: Float, val c1: Float)

    private val lightCurves: Map<SurfaceKind, CurvePoints> = mapOf(
        SurfaceKind.Menu to CurvePoints(0.86f, 0.56f, 0.42f),
        SurfaceKind.Sheet to CurvePoints(0.90f, 0.62f, 0.46f),
        SurfaceKind.Panel to CurvePoints(0.80f, 0.42f, 0.30f),
        SurfaceKind.Chrome to CurvePoints(0.68f, 0.24f, 0.10f),
        SurfaceKind.Toast to CurvePoints(0.78f, 0.38f, 0.24f),
        SurfaceKind.Dock to CurvePoints(0.60f, 0.17f, 0.05f),
        SurfaceKind.Capsule to CurvePoints(0.52f, 0.14f, 0.03f),
        SurfaceKind.Thumb to CurvePoints(0.48f, 0.14f, 0.03f),
    )

    private val darkCurves: Map<SurfaceKind, CurvePoints> = mapOf(
        SurfaceKind.Menu to CurvePoints(0.88f, 0.58f, 0.44f),
        SurfaceKind.Sheet to CurvePoints(0.90f, 0.64f, 0.50f),
        SurfaceKind.Panel to CurvePoints(0.82f, 0.46f, 0.34f),
        SurfaceKind.Chrome to CurvePoints(0.72f, 0.28f, 0.14f),
        SurfaceKind.Toast to CurvePoints(0.80f, 0.40f, 0.26f),
        SurfaceKind.Dock to CurvePoints(0.64f, 0.20f, 0.08f),
        SurfaceKind.Capsule to CurvePoints(0.58f, 0.16f, 0.05f),
        SurfaceKind.Thumb to CurvePoints(0.54f, 0.18f, 0.05f),
    )

    /** Exposes `(c0, cMid, c1)` for tests and diagnostics. */
    fun curveTriple(kind: SurfaceKind, isDark: Boolean): Triple<Float, Float, Float> {
        val c = (if (isDark) darkCurves else lightCurves)[kind] ?: lightCurves.getValue(SurfaceKind.Panel)
        return Triple(c.c0, c.cMid, c.c1)
    }

    fun veilAlpha(kind: SurfaceKind, transparency: Float, isDark: Boolean): Float {
        val (c0, cMid, c1) = curveTriple(kind, isDark)
        val t = if (transparency.isFinite()) transparency.coerceIn(0f, 1f) else DEFAULT_TRANSPARENCY
        val m1 = 2f * (cMid - c0)
        val m2 = 2f * (c1 - cMid)
        val value = c0 + m1 * t + (m2 - m1) * maxOf(0f, t - 0.5f)
        return value.coerceIn(0f, MAX_VEIL_ALPHA)
    }

    /**
     * Gently modulates a curve-computed veil alpha by runtime bundle `optics.coating` relative to the
     * reference coating (`0.20`), clamping to `[0, 0.95]` so remote bundles never break legibility.
     */
    fun applyCoatingModulation(veilAlpha: Float, coatingOptics: Double): Float {
        val base = if (veilAlpha.isFinite()) veilAlpha else 0f
        val safeCoating = if (coatingOptics.isFinite()) coatingOptics.coerceIn(0.0, 1.0) else REFERENCE_COATING
        val factor = ((0.85 + 0.3 * safeCoating) / (0.85 + 0.3 * REFERENCE_COATING)).toFloat()
        return (base * factor).coerceIn(0f, MAX_VEIL_ALPHA)
    }
}
