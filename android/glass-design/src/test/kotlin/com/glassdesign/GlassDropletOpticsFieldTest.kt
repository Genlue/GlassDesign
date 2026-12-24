package com.glassdesign

import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.appleGlassLocalPoint
import com.glassdesign.glass.computeAppleGlassBgOffsetPx
import com.glassdesign.glass.computeAppleGlassFieldSpec
import com.glassdesign.glass.arcCircleUniforms
import com.glassdesign.glass.arcEndpointUniforms
import com.glassdesign.glass.computeGlassDropletGeometry
import com.glassdesign.glass.dropletArcSignedDistance
import com.glassdesign.glass.apple.APPLE_GLASS_AGSL
import com.glassdesign.glass.apple.AppleGlassOpticalTuning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GlassDropletOpticsFieldTest {

    @Test
    fun dropletCircleUniformsMatchGeometryArcs() {
        for ((w, h) in listOf(64f to 64f, 300f to 80f, 80f to 300f, 112f to 34f)) {
            val g = computeGlassDropletGeometry(w, h)
            val circles = g.arcCircleUniforms()
            val ends = g.arcEndpointUniforms()
            assertEquals(16, circles.size)
            assertEquals(16, ends.size)
            for (i in 0 until 4) {
                val arc = g.arcs[i]
                assertEquals(arc.centerX, circles[i * 4], 1e-4f)
                assertEquals(arc.centerY, circles[i * 4 + 1], 1e-4f)
                assertEquals(arc.radius, circles[i * 4 + 2], 1e-4f)
                assertEquals(arc.startX, ends[i * 4], 1e-4f)
                assertEquals(arc.startY, ends[i * 4 + 1], 1e-4f)
                assertEquals(arc.endX, ends[i * 4 + 2], 1e-4f)
                assertEquals(arc.endY, ends[i * 4 + 3], 1e-4f)
            }
        }
    }

    @Test
    fun dropletSdfIsExactOnOneToOneCircle() {
        val side = 100f
        val g = computeGlassDropletGeometry(side, side)
        val c = g.arcCircleUniforms()
        val e = g.arcEndpointUniforms()
        for (deg in 0 until 360 step 5) {
            val rad = deg * PI / 180.0
            val x = 50f + 50f * cos(rad).toFloat()
            val y = 50f + 50f * sin(rad).toFloat()
            val sd = dropletArcSignedDistance(x, y, c, e)
            assertEquals("circle boundary sd at deg=$deg", 0f, sd[0], 1e-3f)
            // Outward normal aligns with radial direction.
            assertEquals(cos(rad).toFloat(), sd[1], 1e-3f)
            assertEquals(sin(rad).toFloat(), sd[2], 1e-3f)
            // A point pushed 4px outward has sd = +4.
            val outSd = dropletArcSignedDistance(
                50f + 54f * cos(rad).toFloat(),
                50f + 54f * sin(rad).toFloat(),
                c,
                e,
            )
            assertEquals(4f, outSd[0], 1e-3f)
        }
        assertEquals(-50f, dropletArcSignedDistance(50f, 50f, c, e)[0], 1e-3f)
        assertEquals(50f, dropletArcSignedDistance(150f, 50f, c, e)[0], 1e-3f)
    }

    @Test
    fun dropletSdfZeroOnAllFourArcsAndContinuousAtTangentJunctions() {
        val sizes = listOf(300f to 80f, 112f to 34f, 56f to 34f, 80f to 300f, 48f to 240f, 120f to 118f)
        for ((w, h) in sizes) {
            val g = computeGlassDropletGeometry(w, h)
            val c = g.arcCircleUniforms()
            val e = g.arcEndpointUniforms()
            for (arc in g.arcs) {
                for (step in 0..20) {
                    val t = step / 20.0
                    val angleDeg = arc.startAngleDeg + arc.sweepAngleDeg * t
                    val rad = angleDeg * PI / 180.0
                    val px = (arc.centerX + arc.radius * cos(rad)).toFloat()
                    val py = (arc.centerY + arc.radius * sin(rad)).toFloat()
                    val field = dropletArcSignedDistance(px, py, c, e)
                    assertEquals("on-arc sd ($w x $h, angle=$angleDeg)", 0f, field[0], 0.02f)
                    assertTrue("finite normal", field[1].isFinite() && field[2].isFinite())
                    assertEquals(1f, sqrt(field[1] * field[1] + field[2] * field[2]), 1e-3f)
                    // Normal points away from this arc's circle center.
                    val expectedNx = (px - arc.centerX) / arc.radius
                    val expectedNy = (py - arc.centerY) / arc.radius
                    assertEquals(expectedNx, field[1], 2e-3f)
                    assertEquals(expectedNy, field[2], 2e-3f)
                }
                // Junctions where two quarter arcs share an endpoint (circle: all 4; capsule: left/right cap centers)
                // must have matching G1 unit normals. Straight-edge junctions (top/bottom horizontal edges)
                // share vertical normal (0, ±1) along the straight Windows Capsule(style: .circular) sides.
                val next = g.arcs[(g.arcs.indexOf(arc) + 1) % 4]
                val endField = dropletArcSignedDistance(arc.endX, arc.endY, c, e)
                assertEquals(0f, endField[0], 0.02f)
                val sameJunction = kotlin.math.abs(arc.endX - next.startX) < 0.05f &&
                    kotlin.math.abs(arc.endY - next.startY) < 0.05f
                if (sameJunction) {
                    val nextExpectedNx = (arc.endX - next.centerX) / next.radius
                    val nextExpectedNy = (arc.endY - next.centerY) / next.radius
                    assertEquals(nextExpectedNx, endField[1], 2e-3f)
                    assertEquals(nextExpectedNy, endField[2], 2e-3f)
                } else {
                    val endNx = (arc.endX - arc.centerX) / arc.radius
                    val endNy = (arc.endY - arc.centerY) / arc.radius
                    val startNx = (next.startX - next.centerX) / next.radius
                    val startNy = (next.startY - next.centerY) / next.radius
                    assertEquals("Straight-edge tangent normal X matches", endNx, startNx, 2e-3f)
                    assertEquals("Straight-edge tangent normal Y matches", endNy, startNy, 2e-3f)
                }
            }
            val centerField = dropletArcSignedDistance(w * 0.5f, h * 0.5f, c, e)
            assertTrue("center must be inside (negative sd)", centerField[0] < -minOf(w, h) * 0.3f)
        }
    }

    @Test
    fun dropletMatchesWindowsCircularCapsuleExactSpec() {
        // Exact parity with Windows `控件/src/base/droplet.rs` (`Capsule(style: .circular)`):
        // straight long edges + exact semi-circle end caps of radius `b = min(w, h) / 2`, zero bulge.
        for ((w, h) in listOf(300f to 80f, 112f to 34f, 80f to 300f)) {
            val g = computeGlassDropletGeometry(w, h)
            val expectedR = minOf(w, h) * 0.5f
            assertFalse(g.isCircle)
            assertEquals(4, g.arcs.size)
            for (arc in g.arcs) {
                assertEquals("Exact semicircle cap radius (zero bulge)", expectedR, arc.radius, 1e-4f)
                assertEquals("Quarter-arc sweep", 90f, arc.sweepAngleDeg, 1e-4f)
            }
        }
    }

    @Test
    fun agslUsesDropletUniformModeAndDecoupledNarrowHighlightProfiles() {
        val agsl = APPLE_GLASS_AGSL
        assertTrue(agsl.contains("uniform float uDropletMode;"))
        assertTrue(agsl.contains("uniform float uKind;"))
        assertTrue(agsl.contains("uniform float uIsDark;"))
        assertTrue(agsl.contains("nativeGlassCapsuleField"))
        assertTrue(agsl.contains("nativeGlassCircleField"))
        assertTrue(agsl.contains("nativeGlassRoundedBoxField"))
        assertTrue(agsl.contains("uDropletMode > 0.5"))
        for (i in 0..3) {
            assertTrue(agsl.contains("uDropletCircle$i"))
            assertTrue(agsl.contains("uDropletEnds$i"))
        }
        assertFalse("Legacy wide 12dp diffuse highlight multiplier removed", agsl.contains("height * 12.0"))
        assertFalse("Legacy G2 rounded field must no longer drive droplet highlight", agsl.contains("nativeGlassRoundedField"))

        assertEquals(12.5f, AppleGlassOpticalTuning.refractionLensHeightDp, 1e-5f)
        assertEquals(1.6f, AppleGlassOpticalTuning.highlightBandDp, 1e-5f)
        assertEquals(3.2f, AppleGlassOpticalTuning.highlightHaloDp, 1e-5f)
        assertEquals(1.15f, AppleGlassOpticalTuning.rimWidthDp, 1e-5f)
        assertEquals(2.0f, AppleGlassOpticalTuning.sideDarkenDepthDp, 1e-5f)
        assertTrue(AppleGlassOpticalTuning.colorBias in -0.24f..-0.20f)
        assertTrue("Refraction band stays wider than highlight band", AppleGlassOpticalTuning.refractionLensHeightDp > AppleGlassOpticalTuning.highlightBandDp)
        assertTrue(AppleGlassOpticalTuning.rimWidthDp <= 1.6f)

        // Capsule-family surfaces map to droplet mode 1; rect-family surfaces map to mode 0.
        for (kind in listOf(SurfaceKind.Capsule, SurfaceKind.Dock, SurfaceKind.Toast, SurfaceKind.Thumb)) {
            assertTrue(kind.defaultUsesCapsule())
        }
        for (kind in listOf(SurfaceKind.Panel, SurfaceKind.Menu, SurfaceKind.Sheet, SurfaceKind.Chrome)) {
            assertFalse(kind.defaultUsesCapsule())
        }
    }

    @Test
    fun agslUniformNamesBoundInShaderAreAllPresentInSourceAndNoRemovedUniformsBound() {
        val agsl = APPLE_GLASS_AGSL
        assertFalse(agsl.contains("vec2"))
        assertFalse(agsl.contains("vec3"))
        assertFalse(agsl.contains("vec4"))
        // Uniforms that were removed from binding must also be absent or unreferenced so
        // RuntimeShader never fails on SkSL dead-code-stripped uniforms.
        assertFalse(agsl.contains("nativeArcSpread"))
        assertFalse(agsl.contains("nativeKeyThreshold"))
        assertFalse(agsl.contains("nativeGlassStrokeKeyFill"))
        // Fragment shader must stay lean: straight-line evals, no nested eval loops (<=12 eval sites).
        val evalSites = Regex("content\\.eval\\(").findAll(agsl).count()
        assertTrue("Too many content.eval call sites ($evalSites)", evalSites in 1..12)
        assertFalse("No loops allowed around content.eval in lean AGSL", agsl.contains("for ("))
    }

    @Test
    fun fieldSpecUniformsAreInPxWithConsistentOriginAtFractionalDensity() {
        val density = 2.625f
        val widthPx = 120f * density  // 315px (must be px, NOT 120dp!)
        val heightPx = 34f * density  // 89.25px
        val padPx = 28f * density     // 73.5px
        val spec = computeAppleGlassFieldSpec(
            widthPx = widthPx,
            heightPx = heightPx,
            paddingPx = padPx,
            cornerRadiusPx = heightPx * 0.5f,
            dropletMode = true,
        )
        assertEquals(315f, spec.widthPx, 1e-3f)
        assertEquals(heightPx, spec.heightPx, 1e-3f)
        assertEquals(padPx, spec.originPxX, 1e-5f)
        assertEquals(padPx, spec.originPxY, 1e-5f)
        assertEquals(1f, spec.dropletMode, 1e-6f)

        for (i in 0 until 4) {
            val cx = spec.dropletCircles[i * 4]
            val cy = spec.dropletCircles[i * 4 + 1]
            val r = spec.dropletCircles[i * 4 + 2]
            assertTrue("circle $i cx finite", cx.isFinite() && cy.isFinite())
            assertTrue("circle radius must be px, not dp-scaled wrongly", r > heightPx * 0.3f)
            // Arc boundary endpoints must be in local component px bounds [0, widthPx]x[0, heightPx].
            val sx = spec.dropletEnds[i * 4]
            val sy = spec.dropletEnds[i * 4 + 1]
            assertTrue("arc start ($sx, $sy) must be in local component px bounds", sx in -0.1f..(widthPx + 0.1f) && sy in -0.1f..(heightPx + 0.1f))
        }

        // Shader main: p = coordinate(fragCoord) - contentOffset(originPx).
        // A point at component center maps from padded fragCoord -> local center -> negative sd -> coverage 1.
        val centerFrag = appleGlassLocalPoint(
            spec.originPxX + spec.widthPx * 0.5f,
            spec.originPxY + spec.heightPx * 0.5f,
            spec.originPxX,
            spec.originPxY,
        )
        assertEquals(widthPx * 0.5f, centerFrag[0], 1e-4f)
        assertEquals(heightPx * 0.5f, centerFrag[1], 1e-4f)
        val sdCenter = dropletArcSignedDistance(centerFrag[0], centerFrag[1], spec.dropletCircles, spec.dropletEnds)[0]
        assertTrue("Component center must be inside (negative sd): $sdCenter", sdCenter < -20f)
        val coverageCenter = (0.5f - sdCenter).coerceIn(0f, 1f)
        assertEquals(1f, coverageCenter, 1e-5f)

        // Points in the outer padding ring (outside component) must have positive sd (outside).
        val padLocal = appleGlassLocalPoint(1f, 1f, spec.originPxX, spec.originPxY)
        val sdPad = dropletArcSignedDistance(padLocal[0], padLocal[1], spec.dropletCircles, spec.dropletEnds)[0]
        assertTrue("Outer padding ring must be outside droplet: sd=$sdPad", sdPad > 20f)

        // Rounded-rect mode passes actual corner radius in px.
        val rectSpec = computeAppleGlassFieldSpec(
            widthPx = 300f * density,
            heightPx = 172f * density,
            paddingPx = padPx,
            cornerRadiusPx = 16f * density,
            dropletMode = false,
        )
        assertEquals(0f, rectSpec.dropletMode, 1e-6f)
        assertEquals(42f, rectSpec.cornerRadiusPx, 1e-4f)
        assertEquals(300f * density, rectSpec.widthPx, 1e-3f)
    }

    @Test
    fun bgOffsetUniformMapsComponentLocalFragCoordToExactBitmapPixels() {
        // Shader declares `uniform shader content;` which matches setInputShader("content", ...).
        assertTrue(APPLE_GLASS_AGSL.contains("uniform shader content;"))
        assertTrue(APPLE_GLASS_AGSL.contains("uBgOffsetPx"))

        val bitmapW = 1080f
        val bitmapH = 2400f
        val bitmapOriginRootX = 0f
        val bitmapOriginRootY = 0f
        // Component top-left in root px (density 2.625: x=300px, y=600px, size 315x89.25px).
        val compRootX = 300f
        val compRootY = 600f
        val bgOff = computeAppleGlassBgOffsetPx(compRootX, compRootY, bitmapOriginRootX, bitmapOriginRootY)
        assertEquals(300f, bgOff[0], 1e-5f)
        assertEquals(600f, bgOff[1], 1e-5f)

        // fragCoord = local center (157.5, 44.625) -> bitmap sample coord = bgOffset + fragCoord.
        val sampleX = bgOff[0] + 157.5f
        val sampleY = bgOff[1] + 44.625f
        assertEquals(457.5f, sampleX, 1e-4f)
        assertEquals(644.625f, sampleY, 1e-4f)
        assertTrue(sampleX in 0f..bitmapW && sampleY in 0f..bitmapH)

        // Non-zero bitmap origin (e.g. scrolled backdrop origin at root y=-120px) shifts offset 1:1.
        val shifted = computeAppleGlassBgOffsetPx(compRootX, compRootY, 10f, -120f)
        assertEquals(290f, shifted[0], 1e-4f)
        assertEquals(720f, shifted[1], 1e-4f)
    }
}
