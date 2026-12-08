package com.glassdesign

import android.os.Build
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiLocale
import com.glassdesign.ffi.FfiPlayMode
import com.glassdesign.ffi.FfiSelectionMode
import com.glassdesign.ffi.FfiSurfaceKind
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.BottomBarSquircleShape
import com.glassdesign.glass.DeviceTiltState
import com.glassdesign.glass.computeGravityLightDirection
import com.glassdesign.glass.computeVerticalHighlightDirection
import com.glassdesign.icons.SvgIconParser
import com.glassdesign.icons.SvgPrimitive
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.ResolvedGlassTier
import com.glassdesign.theme.resolveGlassTier
import com.glassdesign.tokens.GlassGeneratedTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassDesignTokensTest {

    @Test
    fun generatedTokensMatchCoreParity() {
        assertEquals(GlassGeneratedTokens.VERSION, GlassCoreBridge.version())
        assertEquals("#0a84ff", GlassGeneratedTokens.DEFAULT_ACCENT_HEX)
        assertEquals(8f, GlassGeneratedTokens.Spacing.s4.value, 0.001f)
        assertEquals(9f, GlassGeneratedTokens.Radii.xs.value, 0.001f)
        assertEquals(1.15f, GlassGeneratedTokens.Radii.CORNER_K, 0.001f)
        assertEquals(48f, GlassGeneratedTokens.Metrics.minTouchTarget.value, 0.001f)

        val smooth = GlassCoreBridge.radii(smooth = true)
        val round = GlassCoreBridge.radii(smooth = false)
        assertEquals(1.15, smooth.cornerK, 0.001)
        assertEquals(1.0, round.cornerK, 0.001)
    }

    @Test
    fun fallbackParityMatchesRustContracts() {
        assertEquals(8, GlassCoreBridge.accentPresetsList().size)
        assertTrue(GlassCoreBridge.iconCount() >= 97)
        assertTrue(GlassCoreBridge.allMediaIconKeys().size >= 11)

        val capsuleOptics = GlassCoreBridge.opticsForSurface(FfiSurfaceKind.CAPSULE)
        assertTrue(GlassCoreBridge.computeDisplacementScale(capsuleOptics) > 0.0)

        val bytes = GlassCoreBridge.displacementMap(120.0, 34.0, 17.0, capsuleOptics, 16, 8)
        assertEquals(16 * 8 * 4, bytes.size)

        val calendar = GlassCoreBridge.calendarGrid(2026, 12)
        assertEquals(42, calendar.size)
        assertTrue(GlassCoreBridge.crossesMidnight("22:00", "06:30"))

        val sel = GlassCoreBridge.clickSelection(
            mode = FfiSelectionMode.MULTIPLE,
            selected = listOf("a"),
            anchor = "a",
            id = "c",
            order = listOf("a", "b", "c"),
            toggle = false,
            range = true,
        )
        assertEquals(listOf("a", "b", "c"), sel.selected)

        val merged = GlassCoreBridge.mergeTokens(listOf("Win"), "macOS, Android", 6)
        assertEquals(listOf("Win", "macOS", "Android"), merged)

        assertEquals("02:05", GlassCoreBridge.formatDuration(125_000L))
        assertEquals(GlassGeneratedTokens.MediaIconKey.REPEAT, GlassCoreBridge.playModeIcon(FfiPlayMode.LOOP_LIST))
        assertNotNull(GlassCoreBridge.strings(FfiLocale.EN).confirm)
    }

    @Test
    fun glassTierResolutionDegradesGracefullyAcrossSdkLevels() {
        assertEquals(
            ResolvedGlassTier.FullRefraction,
            resolveGlassTier(GlassEffectsTier.Auto, sdkInt = Build.VERSION_CODES.TIRAMISU, reduceTransparency = false),
        )
        assertEquals(
            ResolvedGlassTier.BlurOnly,
            resolveGlassTier(GlassEffectsTier.Auto, sdkInt = Build.VERSION_CODES.S, reduceTransparency = false),
        )
        assertEquals(
            ResolvedGlassTier.BlurOnly,
            resolveGlassTier(GlassEffectsTier.Blur, sdkInt = Build.VERSION_CODES.TIRAMISU, reduceTransparency = false),
        )
        assertEquals(
            ResolvedGlassTier.SolidFallback,
            resolveGlassTier(GlassEffectsTier.Auto, sdkInt = Build.VERSION_CODES.R, reduceTransparency = false),
        )
        assertEquals(
            ResolvedGlassTier.SolidFallback,
            resolveGlassTier(GlassEffectsTier.Auto, sdkInt = Build.VERSION_CODES.TIRAMISU, reduceTransparency = true),
        )
    }

    @Test
    fun svgParserExtractsSupportedPrimitives() {
        val primitives = SvgIconParser.parseFragment(
            """
            <path d="M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z" />
            <circle cx="12" cy="12" r="4" fill="currentColor" stroke="none" />
            """.trimIndent(),
        )
        assertFalse(primitives.isEmpty())
        assertTrue(primitives.any { it is SvgPrimitive.Path })
        assertTrue(primitives.any { it is SvgPrimitive.Circle && it.fillCurrentColor && it.strokeNone })
    }

    @Test
    fun squircleShapeAndGravityLightProduceValidGeometry() {
        val shape = BottomBarSquircleShape(CornerSize(29.dp), smoothing = 0.6f)
        val copied = shape.copy(all = CornerSize(18.dp))
        assertEquals(shape, BottomBarSquircleShape(CornerSize(29.dp), smoothing = 0.6f))
        assertFalse(shape == copied)
        assertEquals(58f, shape.topStart.toPx(Size(320f, 58f), Density(2f)), 0.001f)

        val flat = computeGravityLightDirection(DeviceTiltState(0f, -1f), extraDegrees = 0f)
        assertEquals(0f, flat.x, 0.001f)
        assertEquals(-1f, flat.y, 0.001f)

        val rotated = computeGravityLightDirection(DeviceTiltState(0f, -1f), extraDegrees = 90f)
        assertEquals(1f, rotated.x, 0.001f)
        assertEquals(0f, rotated.y, 0.001f)

        val verticalNeutral = computeVerticalHighlightDirection(DeviceTiltState(0f, -1f))
        assertEquals(0f, verticalNeutral.x, 0.001f)
        assertEquals(-1f, verticalNeutral.y, 0.001f)

        val verticalTilted = computeVerticalHighlightDirection(DeviceTiltState(1f, 0f))
        assertTrue(verticalTilted.y < -0.95f)
    }
}
