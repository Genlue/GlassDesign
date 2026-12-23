package com.glassdesign

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.glassdesign.glass.GlassBackdropStage
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.apple.AppleGlassDiagnostics
import com.glassdesign.glass.apple.GlassTransparencyCurves
import com.glassdesign.glass.glassSurface
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassOpticsRegistry
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ThemeMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppleGlassInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUpManualClock() {
        // Disable autoAdvance so no Compose waitForIdle/advanceUntilIdle loop can hang forever.
        composeRule.mainClock.autoAdvance = false
    }

    @After
    fun tearDownManualClock() {
        composeRule.mainClock.autoAdvance = true
    }

    private data class Baseline(
        val renderedCount: Long,
        val compileFailures: Long,
        val drawErrors: Long,
    )

    private fun baseline(): Baseline = AppleGlassDiagnostics.let {
        Baseline(
            renderedCount = it.renderedWithAppleGlassCount,
            compileFailures = it.shaderCompileFailureCount,
            drawErrors = it.drawErrorCount,
        )
    }

    private fun assertAppleGlassActive(since: Baseline) {
        assertTrue(
            "AppleGlass FullRefraction branch requires API 33+ (got API ${Build.VERSION.SDK_INT})",
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        )
        assertTrue(
            "AppleGlass AGSL RuntimeShader failed to compile (or fell back). " +
                "compileFailures=${AppleGlassDiagnostics.shaderCompileFailureCount} (was ${since.compileFailures})\n" +
                "lastError:\n${AppleGlassDiagnostics.lastErrorMessage}",
            AppleGlassDiagnostics.isRuntimeShaderCompiled &&
                AppleGlassDiagnostics.shaderCompileFailureCount == since.compileFailures,
        )
        assertEquals(
            "AppleGlass uniform update threw an exception: ${AppleGlassDiagnostics.lastErrorMessage}",
            since.drawErrors,
            AppleGlassDiagnostics.drawErrorCount,
        )
        assertEquals(
            "Unexpected AppleGlass runtime error: ${AppleGlassDiagnostics.lastErrorMessage}",
            null,
            AppleGlassDiagnostics.lastErrorMessage,
        )
        assertTrue(
            "AppleGlass shader layer never participated in drawWithContent! " +
                "renderedCount=${AppleGlassDiagnostics.renderedWithAppleGlassCount} (was ${since.renderedCount}), " +
                "fallbackDraws=${AppleGlassDiagnostics.fallbackDrawCount}, " +
                "fallbackReason=${AppleGlassDiagnostics.totalFallbackReason}, " +
                "lastError=${AppleGlassDiagnostics.lastErrorMessage}",
            AppleGlassDiagnostics.renderedWithAppleGlassCount > since.renderedCount,
        )
        Log.i(
            TAG,
            "AppleGlass verified: compiled=${AppleGlassDiagnostics.isRuntimeShaderCompiled}, " +
                "drawnDelta=${AppleGlassDiagnostics.renderedWithAppleGlassCount - since.renderedCount}, " +
                "frameDebug=${AppleGlassDiagnostics.lastFrameDebugInfo}",
        )
    }

    /**
     * Bounded frame pump: advances Compose mainClock a fixed number of frames and gives RenderThread
     * a short real-time window to rasterize. NEVER calls composeRule.waitForIdle()/runOnIdle().
     */
    private fun pumpBounded(frames: Int = 5, frameMs: Long = 64L) {
        repeat(frames.coerceIn(1, 16)) {
            composeRule.mainClock.advanceTimeBy(frameMs)
            SystemClock.sleep(40L)
        }
    }

    private fun runOnMainSync(action: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
    }

    @Test
    fun appleGlassRuntimeShaderCompilesAndRendersFullRefraction() {
        Log.i(TAG, "TEST_START appleGlassRuntimeShaderCompilesAndRendersFullRefraction")
        try {
            assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            val before = baseline()
            assertGlassMatchesBackdropPixelDiff(darkTheme = false)
            assertAppleGlassActive(before)
        } finally {
            Log.i(TAG, "TEST_END appleGlassRuntimeShaderCompilesAndRendersFullRefraction")
        }
    }

    @Test
    fun appleGlassDarkPixelDiffRendersVisibleGlass() {
        Log.i(TAG, "TEST_START appleGlassDarkPixelDiffRendersVisibleGlass")
        try {
            assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            val before = baseline()
            assertGlassMatchesBackdropPixelDiff(darkTheme = true)
            assertAppleGlassActive(before)
        } finally {
            Log.i(TAG, "TEST_END appleGlassDarkPixelDiffRendersVisibleGlass")
        }
    }

    private data class GlassTargetSpec(
        val key: String,
        val width: Dp,
        val height: Dp,
        val surface: SurfaceKind,
        val shape: Shape? = null,
    )

    private val pixelDiffTargets: List<GlassTargetSpec> = listOf(
        GlassTargetSpec("capsule", 236.dp, 56.dp, SurfaceKind.Capsule),
        GlassTargetSpec("panel", 272.dp, 88.dp, SurfaceKind.Panel),
        GlassTargetSpec("menu", 216.dp, 72.dp, SurfaceKind.Menu),
        GlassTargetSpec("toast", 196.dp, 44.dp, SurfaceKind.Toast),
        GlassTargetSpec("thumb", 56.dp, 56.dp, SurfaceKind.Thumb),
        GlassTargetSpec("circle", 64.dp, 64.dp, SurfaceKind.Capsule, CircleShape),
        GlassTargetSpec("droplet112", 112.dp, 34.dp, SurfaceKind.Capsule),
        GlassTargetSpec("droplet180", 180.dp, 34.dp, SurfaceKind.Capsule),
    )

    /**
     * Compares exact same (x,y) root coordinates with glass off vs glass on. If the glass shader
     * outputs alpha=0 / fails GPU program build / draws offscreen, interior diff stays ~0 and fails.
     */
    private fun assertGlassMatchesBackdropPixelDiff(darkTheme: Boolean) {
        val glassOn = mutableStateOf(false)
        val boundsMap = mutableStateMapOf<String, Rect>()

        composeRule.setContent {
            GlassTheme(
                themeMode = if (darkTheme) ThemeMode.Dark else ThemeMode.Light,
                effectsTier = GlassEffectsTier.Auto,
                reduceTransparency = false,
            ) {
                GlassBackdropStage(
                    showAmbientOrbs = false,
                    backgroundContent = { SpecimenBackdrop(darkTheme = darkTheme, highContrastGrid = true) },
                    overlayContent = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(13.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                pixelDiffTargets.forEach { target ->
                                    val enabled = glassOn.value
                                    Box(
                                        modifier = Modifier
                                            .size(target.width, target.height)
                                            .then(
                                                if (enabled) {
                                                    Modifier.glassSurface(
                                                        surface = target.surface,
                                                        shape = target.shape,
                                                        elevationShadow = false,
                                                        effectsTierOverride = GlassEffectsTier.Auto,
                                                    )
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .onGloballyPositioned { coords ->
                                                boundsMap[target.key] = coords.boundsInRoot()
                                            },
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }

        runOnMainSync { glassOn.value = false }
        pumpBounded(frames = 6, frameMs = 64L)
        val baseImg = composeRule.onRoot().captureToImage()
        val baseBounds = HashMap(boundsMap)

        runOnMainSync { glassOn.value = true }
        pumpBounded(frames = 8, frameMs = 64L)

        var lastFailure: String? = null
        for (attempt in 1..3) {
            val glassImg = composeRule.onRoot().captureToImage()
            val glassBounds = HashMap(boundsMap)
            val baseBmp = baseImg.asArgb8888()
            val glassBmp = glassImg.asArgb8888()
            try {
                evaluatePixelDiff(baseBmp, glassBmp, baseBounds, glassBounds, darkTheme)
                Log.i(TAG, "Pixel-diff gate PASSED for darkTheme=$darkTheme on attempt=$attempt")
                return
            } catch (e: AssertionError) {
                lastFailure = e.message
                Log.w(TAG, "Pixel-diff gate attempt=$attempt failed (dark=$darkTheme): ${e.message}")
                pumpBounded(frames = 4, frameMs = 64L)
            }
        }
        throw AssertionError("AppleGlass pixel-diff gate failed for darkTheme=$darkTheme: $lastFailure")
    }

    private fun ImageBitmap.asArgb8888(): Bitmap {
        val raw = asAndroidBitmap()
        return if (raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw
        } else {
            raw
        }
    }

    private fun evaluatePixelDiff(
        baseBmp: Bitmap,
        glassBmp: Bitmap,
        baseBounds: Map<String, Rect>,
        glassBounds: Map<String, Rect>,
        darkTheme: Boolean,
    ) {
        assertEquals("Bitmap dimensions changed between captures", baseBmp.width, glassBmp.width)
        assertEquals("Bitmap dimensions changed between captures", baseBmp.height, glassBmp.height)
        val allRects = mutableListOf<Rect>()

        for (target in pixelDiffTargets) {
            val r0 = baseBounds[target.key]
            val r1 = glassBounds[target.key]
            assertTrue("Missing bounds for ${target.key}: base=$r0 glass=$r1", r0 != null && r1 != null)
            r0!!
            r1!!
            assertTrue(
                "Layout shifted for ${target.key}: base=$r0 glass=$r1",
                abs(r0.left - r1.left) < 1.5f && abs(r0.top - r1.top) < 1.5f &&
                    abs(r0.right - r1.right) < 1.5f && abs(r0.bottom - r1.bottom) < 1.5f,
            )
            allRects.add(r1)

            val inset = minOf(r1.width, r1.height) * 0.22f
            val left = maxOf(0, (r1.left + inset).roundToInt()).coerceAtMost(baseBmp.width - 1)
            val right = maxOf(left + 1, (r1.right - inset).roundToInt()).coerceAtMost(baseBmp.width)
            val top = maxOf(0, (r1.top + inset).roundToInt()).coerceAtMost(baseBmp.height - 1)
            val bottom = maxOf(top + 1, (r1.bottom - inset).roundToInt()).coerceAtMost(baseBmp.height)
            assertTrue("Interior sample rect degenerate for ${target.key}: [$left,$top,$right,$bottom]", right - left >= 6 && bottom - top >= 6)

            var count = 0L
            var sumAbsDiff = 0.0
            var changedCount = 0L
            var sumLum = 0.0
            var y = top
            while (y < bottom) {
                var x = left
                while (x < right) {
                    val c0 = baseBmp.getPixel(x, y)
                    val c1 = glassBmp.getPixel(x, y)
                    val dr = abs(((c1 shr 16) and 0xFF) - ((c0 shr 16) and 0xFF))
                    val dg = abs(((c1 shr 8) and 0xFF) - ((c0 shr 8) and 0xFF))
                    val db = abs((c1 and 0xFF) - (c0 and 0xFF))
                    val meanCh = (dr + dg + db) / 3.0
                    sumAbsDiff += meanCh
                    if (maxOf(dr, dg, db) >= 10) changedCount++
                    sumLum += 0.2126 * ((c1 shr 16) and 0xFF) + 0.7152 * ((c1 shr 8) and 0xFF) + 0.0722 * (c1 and 0xFF)
                    count++
                    x += 2
                }
                y += 2
            }
            val meanAbsDiff = sumAbsDiff / count
            val changedFrac = changedCount.toDouble() / count
            val meanLum = sumLum / count
            Log.i(
                TAG,
                "PIXEL_DIFF target=${target.key} dark=$darkTheme meanAbsDiff=%.3f changedFrac=%.3f meanLum=%.1f".format(
                    meanAbsDiff, changedFrac, meanLum,
                ),
            )
            assertTrue(
                ("Glass interior for ${target.key} (dark=$darkTheme) is TRANSPARENT/unchanged: " +
                    "meanAbsDiff=%.3f (expected > 4.0), changedFrac=%.3f (expected > 0.35). " +
                    "frameDebug=${AppleGlassDiagnostics.lastFrameDebugInfo} lastError=${AppleGlassDiagnostics.lastErrorMessage}").format(
                    meanAbsDiff, changedFrac,
                ),
                meanAbsDiff > 4.0 && changedFrac > 0.35,
            )
            assertTrue(
                "Glass interior mean luminance abnormal for ${target.key}: meanLum=$meanLum",
                meanLum in 10.0..247.0,
            )
        }

        // Exterior pixels (>= margin away from every glass rect) must remain unchanged.
        val marginPx = 12f * (baseBmp.width / 360f).coerceAtLeast(1f)
        var extCount = 0L
        var extSumDiff = 0.0
        var y = 0
        while (y < baseBmp.height) {
            var x = 0
            while (x < baseBmp.width) {
                val outsideAll = allRects.all { r ->
                    x < r.left - marginPx || x > r.right + marginPx || y < r.top - marginPx || y > r.bottom + marginPx
                }
                if (outsideAll) {
                    val c0 = baseBmp.getPixel(x, y)
                    val c1 = glassBmp.getPixel(x, y)
                    val dr = abs(((c1 shr 16) and 0xFF) - ((c0 shr 16) and 0xFF))
                    val dg = abs(((c1 shr 8) and 0xFF) - ((c0 shr 8) and 0xFF))
                    val db = abs((c1 and 0xFF) - (c0 and 0xFF))
                    extSumDiff += (dr + dg + db) / 3.0
                    extCount++
                }
                x += 6
            }
            y += 6
        }
        val extMean = if (extCount > 0) extSumDiff / extCount else 0.0
        Log.i(TAG, "PIXEL_DIFF exterior dark=$darkTheme meanAbsDiff=%.4f samples=$extCount".format(extMean))
        assertTrue("Glass polluted exterior wallpaper (meanAbsDiff=$extMean)", extMean < 1.5)
    }

    @Test
    fun exportAppleGlassLightSnapshot() {
        Log.i(TAG, "TEST_START exportAppleGlassLightSnapshot")
        try {
            assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            val before = baseline()
            composeRule.setContent {
                GlassTheme(themeMode = ThemeMode.Light, effectsTier = GlassEffectsTier.Auto, reduceTransparency = false) {
                    GlassBackdropStage(
                        showAmbientOrbs = false,
                        backgroundContent = { SpecimenBackdrop() },
                        overlayContent = { ShowcaseOverlay(title = "AppleGlass · Light") },
                    )
                }
            }
            assertHealthyAndExport(before, "android-appleglass-light.png")
        } finally {
            Log.i(TAG, "TEST_END exportAppleGlassLightSnapshot")
        }
    }

    @Test
    fun exportAppleGlassDarkSnapshot() {
        Log.i(TAG, "TEST_START exportAppleGlassDarkSnapshot")
        try {
            assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            val before = baseline()
            composeRule.setContent {
                GlassTheme(themeMode = ThemeMode.Dark, effectsTier = GlassEffectsTier.Auto, reduceTransparency = false) {
                    GlassBackdropStage(
                        showAmbientOrbs = false,
                        backgroundContent = { SpecimenBackdrop(darkTheme = true) },
                        overlayContent = { ShowcaseOverlay(title = "AppleGlass · Dark") },
                    )
                }
            }
            assertHealthyAndExport(before, "android-appleglass-dark.png")
        } finally {
            Log.i(TAG, "TEST_END exportAppleGlassDarkSnapshot")
        }
    }

    @Test
    fun exportAppleGlassTransparencySnapshot() {
        Log.i(TAG, "TEST_START exportAppleGlassTransparencySnapshot")
        try {
            assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            val before = baseline()
            val transparencies = listOf(0.0f, 0.55f, 1.0f)
        composeRule.setContent {
            GlassTheme(themeMode = ThemeMode.Light, effectsTier = GlassEffectsTier.Auto, reduceTransparency = false) {
                GlassBackdropStage(
                    showAmbientOrbs = false,
                    backgroundContent = { SpecimenBackdrop(highContrastGrid = true) },
                    overlayContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 56.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            SpecimenLabel("AppleGlass Transparency (Menu veil curve)")
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                transparencies.forEach { t ->
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val veil = GlassTransparencyCurves.veilAlpha(
                                            kind = SurfaceKind.Menu,
                                            transparency = t,
                                            isDark = false,
                                        )
                                        SpecimenLabel("t=%.2f\nveil=%.2f".format(t, veil))
                                        GlassTheme(
                                            themeMode = ThemeMode.Light,
                                            effectsTier = GlassEffectsTier.Auto,
                                            opticsRegistry = GlassOpticsRegistry.default().copy(transparency = t),
                                            reduceTransparency = false,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 106.dp, height = 230.dp)
                                                    .glassSurface(
                                                        surface = SurfaceKind.Menu,
                                                        shape = RoundedCornerShape(26.dp),
                                                        elevationShadow = false,
                                                        effectsTierOverride = GlassEffectsTier.Auto,
                                                    ),
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            SpecimenLabel("0.00 = tinted   ·   1.00 = ultra clear")
                        }
                    },
                )
            }
        }
            assertHealthyAndExport(before, "android-appleglass-transparency.png")
        } finally {
            Log.i(TAG, "TEST_END exportAppleGlassTransparencySnapshot")
        }
    }

    @Test
    fun exportDropletShapesSnapshot() {
        Log.i(TAG, "TEST_START exportDropletShapesSnapshot")
        try {
            assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            val before = baseline()
        composeRule.setContent {
            GlassTheme(themeMode = ThemeMode.Light, effectsTier = GlassEffectsTier.Auto, reduceTransparency = false) {
                GlassBackdropStage(
                    showAmbientOrbs = false,
                    backgroundContent = { SpecimenBackdrop(highContrastGrid = true) },
                    overlayContent = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 56.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            SpecimenLabel("Droplet contour specimens")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .glassSurface(
                                            surface = SurfaceKind.Capsule,
                                            shape = CircleShape,
                                            effectsTierOverride = GlassEffectsTier.Auto,
                                        ),
                                )
                                Spacer(Modifier.width(14.dp))
                                SpecimenLabel("Circle 64×64")
                            }
                            listOf(
                                Triple("56×34", 56.dp, 34.dp),
                                Triple("112×34", 112.dp, 34.dp),
                                Triple("180×34", 180.dp, 34.dp),
                            ).forEach { (label, w, h) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .width(w)
                                            .height(h)
                                            .glassSurface(
                                                surface = SurfaceKind.Capsule,
                                                effectsTierOverride = GlassEffectsTier.Auto,
                                            ),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    SpecimenLabel(label)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = 236.dp, height = 56.dp)
                                    .glassSurface(
                                        surface = SurfaceKind.Capsule,
                                        effectsTierOverride = GlassEffectsTier.Auto,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "GlassDropletCapsule",
                                    color = GlassTheme.colors.textPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    },
                )
            }
        }
            assertHealthyAndExport(before, "android-droplet-shapes.png")
        } finally {
            Log.i(TAG, "TEST_END exportDropletShapesSnapshot")
        }
    }

    private fun assertHealthyAndExport(before: Baseline, fileName: String) {
        pumpBounded(frames = 10, frameMs = 64L)
        val image = composeRule.onRoot().captureToImage()
        val raw = image.asAndroidBitmap()
        val bitmap = if (raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw
        } else {
            raw
        }

        // Write PNG to internal AND external snapshot dirs BEFORE any assertion so that even on
        // assertion failure the CI can pull the exact failure-scene PNG for visual inspection.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, SNAPSHOT_DIR).apply {
            mkdirs()
        }
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Bitmap.compress failed for $fileName" }
            stream.flush()
        }
        var externalBytes = -1L
        runCatching {
            context.getExternalFilesDir(null)?.let { extRoot ->
                val extDir = File(extRoot, SNAPSHOT_DIR).apply { mkdirs() }
                val extFile = File(extDir, fileName)
                FileOutputStream(extFile).use { stream ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                    stream.flush()
                }
                externalBytes = extFile.length()
            }
        }.onFailure { err ->
            Log.w(TAG, "External snapshot write skipped: ${err.message}")
        }
        Log.i(
            TAG,
            "APPLEGLASS_SNAPSHOT_SAVED name=${outFile.name} bytes=${outFile.length()} externalBytes=$externalBytes",
        )

        // Assertions AFTER PNG is safely on disk.
        assertAppleGlassActive(before)
        assertNonBlankBitmap(bitmap, fileName)
        assertTrue(
            "Snapshot ${outFile.absolutePath} too small (${outFile.length()} bytes <= 8192)",
            outFile.length() > 8192L,
        )
    }

    private fun assertNonBlankBitmap(bitmap: Bitmap, name: String) {
        val stepX = (bitmap.width / 80).coerceAtLeast(1)
        val stepY = (bitmap.height / 160).coerceAtLeast(1)
        var count = 0
        var sum = 0.0
        var sumSq = 0.0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
                sum += lum
                sumSq += lum * lum
                count++
                x += stepX
            }
            y += stepY
        }
        val mean = sum / count
        val variance = sumSq / count - mean * mean
        assertTrue("$name looks like a blank solid frame: luminanceVariance=$variance", variance > 16.0)
    }

    @Composable
    private fun ShowcaseOverlay(title: String) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 26.dp, vertical = 52.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.Start,
        ) {
            SpecimenLabel(title)
            Box(
                modifier = Modifier
                    .size(width = 268.dp, height = 58.dp)
                    .glassSurface(surface = SurfaceKind.Capsule, effectsTierOverride = GlassEffectsTier.Auto),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Liquid Glass Capsule",
                    color = GlassTheme.colors.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Column(
                modifier = Modifier
                    .size(width = 300.dp, height = 168.dp)
                    .glassSurface(surface = SurfaceKind.Panel, effectsTierOverride = GlassEffectsTier.Auto)
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                Text("AppleGlass Panel", color = GlassTheme.colors.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Spherical lens refraction · 5.5dp blur", color = GlassTheme.colors.textSecondary, fontSize = 13.sp)
                Text("Narrow specular rim highlights", color = GlassTheme.colors.textSecondary, fontSize = 13.sp)
            }
            Column(
                modifier = Modifier
                    .size(width = 236.dp, height = 132.dp)
                    .glassSurface(surface = SurfaceKind.Menu, effectsTierOverride = GlassEffectsTier.Auto)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
            ) {
                Text("Menu Item A", color = GlassTheme.colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("Menu Item B", color = GlassTheme.colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("Menu Item C", color = GlassTheme.colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .glassSurface(surface = SurfaceKind.Thumb, effectsTierOverride = GlassEffectsTier.Auto),
                )
                Box(
                    modifier = Modifier
                        .size(width = 164.dp, height = 44.dp)
                        .glassSurface(surface = SurfaceKind.Toast, effectsTierOverride = GlassEffectsTier.Auto),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Toast pill", color = GlassTheme.colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    @Composable
    private fun SpecimenLabel(text: String) {
        Text(
            text,
            color = Color(0xFFF8FAFC),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .background(Color(0xCC172033), RoundedCornerShape(9.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }

    /**
     * Soft blue-purple-pink gradient with subtle tiles, warm pastel accents, crisp white/yellow
     * diagonal stripes and fine grid lines — pretty AND rich in structure so lens refraction and
     * blur are visually obvious without fluorescent circles obscuring labels.
     */
    @Composable
    private fun SpecimenBackdrop(
        darkTheme: Boolean = false,
        highContrastGrid: Boolean = false,
        modifier: Modifier = Modifier,
    ) {
        val gradientColors = if (darkTheme) {
            listOf(Color(0xFF1B2A4A), Color(0xFF3A2E6E), Color(0xFF5C2E6E), Color(0xFF233B5C))
        } else {
            listOf(Color(0xFF4E8FE8), Color(0xFF7A6CF0), Color(0xFFB06DE6), Color(0xFFEE93B4))
        }
        val stripeA = Color.White.copy(alpha = if (darkTheme) 0.34f else 0.56f)
        val stripeB = Color(0xFFFFD166).copy(alpha = if (darkTheme) 0.32f else 0.62f)
        val tileA = Color.White.copy(alpha = if (darkTheme) 0.07f else 0.13f)
        val tileB = Color(0xFF38BDF8).copy(alpha = if (darkTheme) 0.09f else 0.14f)
        val gridColor = Color(if (darkTheme) 0x2BFFFFFF else 0x26101828)

        Canvas(modifier = modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = gradientColors,
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            // Soft pastel blobs near corners/edges for lens refraction depth cues.
            drawCircle(
                color = Color(0x33FFD166),
                radius = size.width * 0.24f,
                center = Offset(size.width * 0.16f, size.height * 0.16f),
            )
            drawCircle(
                color = Color(0x332DD4BF),
                radius = size.width * 0.22f,
                center = Offset(size.width * 0.86f, size.height * 0.78f),
            )
            drawCircle(
                color = Color(0x2BFFFFFF),
                radius = size.width * 0.18f,
                center = Offset(size.width * 0.82f, size.height * 0.30f),
            )

            // Medium-scale subtle checker tiles.
            val cell = (if (highContrastGrid) 22.dp else 26.dp).toPx()
            var row = 0
            var y = 0f
            while (y < size.height) {
                var col = 0
                var x = 0f
                while (x < size.width) {
                    if ((row + col) % 2 == 0) {
                        drawRect(
                            color = if ((row + col) % 4 == 0) tileA else tileB,
                            topLeft = Offset(x, y),
                            size = Size(cell, cell),
                        )
                    }
                    col++
                    x += cell
                }
                row++
                y += cell
            }

            // Crisp diagonal white/yellow stripes (high contrast edges for blur/refraction).
            val stripeSpacing = (if (highContrastGrid) 26.dp else 34.dp).toPx()
            val stripeWidth = 2.6.dp.toPx()
            var sx = -size.height * 0.35f
            var stripeIdx = 0
            while (sx < size.width + size.height * 0.35f) {
                drawLine(
                    color = if (stripeIdx % 3 == 0) stripeB else stripeA,
                    start = Offset(sx, 0f),
                    end = Offset(sx + size.height * 0.35f, size.height),
                    strokeWidth = stripeWidth,
                )
                sx += stripeSpacing
                stripeIdx++
            }

            // Fine orthogonal hairline grid lines — softened visibly by glass blur.
            val gridPx = (if (highContrastGrid) 20.dp else 26.dp).toPx()
            val gridStroke = 0.9.dp.toPx()
            var gx = 0f
            while (gx <= size.width) {
                drawLine(color = gridColor, start = Offset(gx, 0f), end = Offset(gx, size.height), strokeWidth = gridStroke)
                gx += gridPx
            }
            var gy = 0f
            while (gy <= size.height) {
                drawLine(color = gridColor, start = Offset(0f, gy), end = Offset(size.width, gy), strokeWidth = gridStroke)
                gy += gridPx
            }
        }
    }

    companion object {
        private const val TAG = "AppleGlassInstrumented"
        private const val SNAPSHOT_DIR = "appleglass-snapshots"
    }
}
