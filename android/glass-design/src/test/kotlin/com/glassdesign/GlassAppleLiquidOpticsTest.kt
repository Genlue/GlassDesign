package com.glassdesign

import com.glassdesign.components.GlassBarAutoMinimizationState
import com.glassdesign.components.computeGlassBarAutoMinimization
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.computeGlassDropletGeometry
import com.glassdesign.glass.apple.GlassTransparencyCurves
import com.glassdesign.theme.GlassOpticsRegistry
import com.glassdesign.theme.GlassRuntimeResourceBundle
import com.glassdesign.theme.applyRuntimeOpticsAndTierOverrides
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class GlassAppleLiquidOpticsTest {

    @Test
    fun transparencyCurvesHitControlPointsAndStayMonotonicAndFinite() {
        assertEquals(0.55f, GlassTransparencyCurves.DEFAULT_TRANSPARENCY, 1e-6f)
        for (isDark in listOf(false, true)) {
            for (kind in SurfaceKind.entries) {
                val (c0, cMid, c1) = GlassTransparencyCurves.curveTriple(kind, isDark)
                assertEquals(c0, GlassTransparencyCurves.veilAlpha(kind, 0f, isDark), 1e-5f)
                assertEquals(cMid, GlassTransparencyCurves.veilAlpha(kind, 0.5f, isDark), 1e-5f)
                assertEquals(c1, GlassTransparencyCurves.veilAlpha(kind, 1f, isDark), 1e-5f)

                var prev = GlassTransparencyCurves.veilAlpha(kind, 0f, isDark)
                for (step in 1..100) {
                    val t = step / 100f
                    val value = GlassTransparencyCurves.veilAlpha(kind, t, isDark)
                    assertTrue(value.isFinite())
                    assertTrue(value in 0f..0.95f)
                    assertTrue("curve $kind dark=$isDark must be non-increasing: $value <= $prev", value <= prev + 1e-6f)
                    prev = value
                }
                // Out-of-range and non-finite inputs are clamped/sanitized to finite values.
                assertTrue(GlassTransparencyCurves.veilAlpha(kind, Float.NaN, isDark).isFinite())
                assertEquals(GlassTransparencyCurves.veilAlpha(kind, 0f, isDark), GlassTransparencyCurves.veilAlpha(kind, -5f, isDark), 1e-5f)
                assertEquals(GlassTransparencyCurves.veilAlpha(kind, 1f, isDark), GlassTransparencyCurves.veilAlpha(kind, 5f, isDark), 1e-5f)
            }

            // Readability floors: menu/sheet/panel remain far more veiled at t=1 than capsule/dock.
            val readableFloor = minOf(
                GlassTransparencyCurves.veilAlpha(SurfaceKind.Menu, 1f, isDark),
                GlassTransparencyCurves.veilAlpha(SurfaceKind.Sheet, 1f, isDark),
                GlassTransparencyCurves.veilAlpha(SurfaceKind.Panel, 1f, isDark),
            )
            val capsuleCeiling = GlassTransparencyCurves.veilAlpha(SurfaceKind.Capsule, 1f, isDark)
            val dockCeiling = GlassTransparencyCurves.veilAlpha(SurfaceKind.Dock, 1f, isDark)
            assertTrue(readableFloor > capsuleCeiling)
            assertTrue(readableFloor > dockCeiling)
            assertTrue(readableFloor > 0.2f)

            // Every scenario has its own distinct curve triple (not a single global multiplier).
            val triples = SurfaceKind.entries.map { GlassTransparencyCurves.curveTriple(it, isDark) }.toSet()
            assertEquals(SurfaceKind.entries.size, triples.size)
        }
    }

    @Test
    fun coatingModulationAndOpticsRegistryPreserveGlobalTransparency() {
        val base = GlassTransparencyCurves.veilAlpha(SurfaceKind.Panel, 0.55f, false)
        assertEquals(base, GlassTransparencyCurves.applyCoatingModulation(base, 0.20), 1e-5f)
        for (coating in listOf(Double.NaN, Double.NEGATIVE_INFINITY, -10.0, 0.0, 1.0, 100.0)) {
            val modulated = GlassTransparencyCurves.applyCoatingModulation(base, coating)
            assertTrue(modulated.isFinite())
            assertTrue(modulated in 0f..0.95f)
        }
        assertTrue(GlassTransparencyCurves.applyCoatingModulation(base, 1.0) > base)
        assertTrue(GlassTransparencyCurves.applyCoatingModulation(base, 0.0) < base)

        val registry = GlassOpticsRegistry()
        assertEquals(0.55f, registry.transparency, 1e-6f)
        val changed = registry.copy(transparency = 0.82f)
        assertEquals(0.82f, changed.transparency, 1e-6f)
        assertEquals(0.82f, changed.copy(cornerTrackSmooth = false).transparency, 1e-6f)

        val bundle = GlassRuntimeResourceBundle(
            bundleId = "optics-test",
            version = "1",
            minSdkVersion = "26",
            sha256 = "00",
            opticsOverrides = mapOf("capsule.coating" to 0.6),
        )
        val overridden = applyRuntimeOpticsAndTierOverrides(changed, bundle)
        assertEquals(0.82f, overridden.transparency, 1e-6f)
    }

    @Test
    fun dropletGeometryProducesExactCircleAtOneToOne() {
        for (side in listOf(40f, 100f, 256f)) {
            val g = computeGlassDropletGeometry(side, side)
            assertTrue(g.isCircle)
            assertEquals(4, g.arcs.size)
            val expectedR = side * 0.5f
            for (arc in g.arcs) {
                assertEquals(expectedR, arc.radius, 1e-3f)
                assertEquals(side * 0.5f, arc.centerX, 1e-3f)
                assertEquals(side * 0.5f, arc.centerY, 1e-3f)
                assertEquals(90f, arc.sweepAngleDeg, 1e-3f)
            }
            assertEquals(360f, g.arcs.sumOf { it.sweepAngleDeg.toDouble() }.toFloat(), 1e-3f)
        }
    }

    @Test
    fun dropletGeometryNonSquareHasExactCircularCapsAlignedWithWindows() {
        val sizes = listOf(
            300f to 80f,
            240f to 48f,
            120f to 118f,
            80f to 300f,
            48f to 240f,
        )
        for ((w, h) in sizes) {
            val g = computeGlassDropletGeometry(w, h)
            assertFalse(g.isCircle)
            assertEquals(4, g.arcs.size)
            val b = minOf(w, h) * 0.5f

            for (i in g.arcs.indices) {
                val arc = g.arcs[i]
                assertEquals("Exact semicircle cap radius (Windows parity, zero bulge)", b, arc.radius, 1e-3f)
                assertEquals(90f, arc.sweepAngleDeg, 1e-3f)
                val dx = arc.endX - arc.startX
                val dy = arc.endY - arc.startY
                val chord = sqrt(dx * dx + dy * dy)
                assertTrue("chord $chord must be < 2R ${2f * arc.radius}", chord < 2f * arc.radius)
                assertTrue(chord > 0f)
            }
            // Opposite quarter arcs on each semicircular end cap share exact junction points.
            assertEquals(g.arcs[2].startX, g.arcs[1].endX, 0.05f)
            assertEquals(g.arcs[2].startY, g.arcs[1].endY, 0.05f)
            assertEquals(g.arcs[0].startX, g.arcs[3].endX, 0.05f)
            assertEquals(g.arcs[0].startY, g.arcs[3].endY, 0.05f)
            // Straight long sides have identical cross-axis coordinate (zero arch/bulge).
            if (w >= h) {
                assertEquals(0f, g.arcs[0].endY, 0.05f)
                assertEquals(0f, g.arcs[1].startY, 0.05f)
                assertEquals(h, g.arcs[2].endY, 0.05f)
                assertEquals(h, g.arcs[3].startY, 0.05f)
            } else {
                assertEquals(w, g.arcs[0].endX, 0.05f)
                assertEquals(w, g.arcs[1].startX, 0.05f)
                assertEquals(0f, g.arcs[2].endX, 0.05f)
                assertEquals(0f, g.arcs[3].startX, 0.05f)
            }
        }
    }

    @Test
    fun dropletGeometryVerticalIsRotationOfHorizontal() {
        val w = 100f
        val h = 320f
        val hGeo = computeGlassDropletGeometry(h, w) // 320 x 100 canonical horizontal
        val vGeo = computeGlassDropletGeometry(w, h) // 100 x 320 rotated by (-y, x)
        for (i in 0 until 4) {
            val a = hGeo.arcs[i]
            val b = vGeo.arcs[i]
            assertEquals(w - a.centerY, b.centerX, 1e-3f)
            assertEquals(a.centerX, b.centerY, 1e-3f)
            assertEquals(a.radius, b.radius, 1e-3f)
            assertEquals(a.sweepAngleDeg, b.sweepAngleDeg, 1e-3f)
        }
        val insetCircle = computeGlassDropletGeometry(100f, 100f, inset = 10f)
        assertTrue(insetCircle.isCircle)
        assertEquals(40f, insetCircle.arcs[0].radius, 1e-4f)
        assertEquals(50f, insetCircle.arcs[0].centerX, 1e-4f)
    }

    @Test
    fun builtInScrollMinimizationAccumulatesDownwardAndRestoresUpOrNearTop() {
        val nearTopPx = 48f
        val triggerPx = 56f
        var state = GlassBarAutoMinimizationState()

        // Below nearTop never minimizes regardless of downward travel.
        state = computeGlassBarAutoMinimization(state, 30f, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertFalse(state.minimized)
        state = computeGlassBarAutoMinimization(state, 15f, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertFalse(state.minimized)

        // Beyond nearTop, accumulates until trigger then minimizes.
        state = computeGlassBarAutoMinimization(state, 30f, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertFalse(state.minimized)
        state = computeGlassBarAutoMinimization(state, 30f, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertTrue(state.minimized)

        // Small downward continues without jittering off; upward scroll immediately restores.
        state = computeGlassBarAutoMinimization(state, 4f, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertTrue(state.minimized)
        state = computeGlassBarAutoMinimization(state, -10f, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertFalse(state.minimized)

        // Known ScrollState near top overrides accumulated estimate and restores.
        state = GlassBarAutoMinimizationState(minimized = true, estimatedScrollPx = 500f, downTravelPx = 120f)
        state = computeGlassBarAutoMinimization(
            current = state,
            scrollDeltaY = 12f,
            actualScrollPx = 2f,
            nearTopPx = nearTopPx,
            downTravelTriggerPx = triggerPx,
        )
        assertFalse(state.minimized)

        val unchanged = computeGlassBarAutoMinimization(state, Float.NaN, nearTopPx = nearTopPx, downTravelTriggerPx = triggerPx)
        assertEquals(state, unchanged)
    }
}
