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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppleGlassInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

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
                "drawnDelta=${AppleGlassDiagnostics.renderedWithAppleGlassCount - since.renderedCount}",
        )
    }

    private fun pumpAndIdle(millis: Long = 1200L) {
        composeRule.waitForIdle()
        SystemClock.sleep(millis)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        composeRule.waitForIdle()
    }

    @Test
    fun appleGlassRuntimeShaderCompilesAndRendersFullRefraction() {
        assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        val before = baseline()
        composeRule.setContent {
            GlassTheme(themeMode = ThemeMode.Light, effectsTier = GlassEffectsTier.Auto, reduceTransparency = false) {
                GlassBackdropStage(
                    showAmbientOrbs = false,
                    backgroundContent = { SpecimenBackdrop() },
                    overlayContent = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(width = 280.dp, height = 96.dp)
                                    .glassSurface(
                                        surface = SurfaceKind.Capsule,
                                        effectsTierOverride = GlassEffectsTier.Auto,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "AppleGlass AGSL",
                                    color = GlassTheme.colors.textPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    },
                )
            }
        }
        pumpAndIdle()
        composeRule.onRoot().captureToImage()
        pumpAndIdle(300L)
        assertAppleGlassActive(before)
    }

    @Test
    fun exportAppleGlassLightSnapshot() {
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
    }

    @Test
    fun exportAppleGlassDarkSnapshot() {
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
    }

    @Test
    fun exportAppleGlassTransparencySnapshot() {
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
                                .padding(horizontal = 12.dp, vertical = 48.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "AppleGlass Transparency (Menu veil curve)",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(Color(0xCC10131A), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                        Text(
                                            "t=%.2f\nveil=%.2f".format(t, veil),
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .background(Color(0xDD10131A), RoundedCornerShape(8.dp))
                                                .padding(6.dp),
                                        )
                                        GlassTheme(
                                            themeMode = ThemeMode.Light,
                                            effectsTier = GlassEffectsTier.Auto,
                                            opticsRegistry = GlassOpticsRegistry.default().copy(transparency = t),
                                            reduceTransparency = false,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(width = 108.dp, height = 240.dp)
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
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "0.00 = tinted/opaque   ·   1.00 = ultra clear",
                                color = Color(0xFF10131A),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .background(Color(0xEEFFFFFF), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    },
                )
            }
        }
        assertHealthyAndExport(before, "android-appleglass-transparency.png")
    }

    @Test
    fun exportDropletShapesSnapshot() {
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
                                .padding(horizontal = 20.dp, vertical = 48.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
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
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("1:1", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GlassTheme.colors.textPrimary)
                                }
                                Spacer(Modifier.width(12.dp))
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
                                    Spacer(Modifier.width(10.dp))
                                    SpecimenLabel(label)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(width = 240.dp, height = 64.dp)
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
    }

    private fun assertHealthyAndExport(before: Baseline, fileName: String) {
        pumpAndIdle(1200L)
        val image = composeRule.onRoot().captureToImage()
        pumpAndIdle(200L)
        assertAppleGlassActive(before)

        val raw = image.asAndroidBitmap()
        val bitmap = if (raw.config == Bitmap.Config.HARDWARE) {
            raw.copy(Bitmap.Config.ARGB_8888, false) ?: raw
        } else {
            raw
        }
        assertNonBlankBitmap(bitmap, fileName)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.filesDir, SNAPSHOT_DIR).apply {
            check(mkdirs() || isDirectory) { "Unable to create snapshot directory ${absolutePath}" }
        }
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "Bitmap.compress failed for $fileName" }
            stream.flush()
        }
        assertTrue(
            "Snapshot ${outFile.absolutePath} too small (${outFile.length()} bytes <= 8192)",
            outFile.length() > 8192L,
        )
        // 同时写一份到外部应用专属目录，便于 CI 无需 run-as 直接 adb exec-out cat 拉取。
        context.getExternalFilesDir(null)?.let { extRoot ->
            val extDir = File(extRoot, SNAPSHOT_DIR).apply {
                check(mkdirs() || isDirectory) { "Unable to create external snapshot dir ${absolutePath}" }
            }
            val extFile = File(extDir, fileName)
            FileOutputStream(extFile).use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "External Bitmap.compress failed for $fileName" }
                stream.flush()
            }
            check(extFile.length() > 8192L) { "External snapshot too small: ${extFile.absolutePath}" }
        }
        Log.i(
            TAG,
            "APPLEGLASS_SNAPSHOT name=${outFile.name} path=${outFile.absolutePath} " +
                "package=${context.packageName} bytes=${outFile.length()}",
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
                .padding(horizontal = 22.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                color = GlassTheme.colors.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(GlassTheme.colors.surfaceElevated.copy(alpha = 0.88f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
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
                    .size(width = 300.dp, height = 172.dp)
                    .glassSurface(surface = SurfaceKind.Panel, effectsTierOverride = GlassEffectsTier.Auto)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                Text("AppleGlass Panel", color = GlassTheme.colors.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Spherical lens refraction · 8dp blur mix", color = GlassTheme.colors.textSecondary, fontSize = 13.sp)
                Text("VibrantMatrix + rim highlights", color = GlassTheme.colors.textSecondary, fontSize = 13.sp)
            }
            Column(
                modifier = Modifier
                    .size(width = 236.dp, height = 136.dp)
                    .glassSurface(surface = SurfaceKind.Menu, effectsTierOverride = GlassEffectsTier.Auto)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                Text("Menu Item A", color = GlassTheme.colors.textPrimary, fontSize = 15.sp)
                Text("Menu Item B", color = GlassTheme.colors.textPrimary, fontSize = 15.sp)
                Text("Menu Item C", color = GlassTheme.colors.textPrimary, fontSize = 15.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .glassSurface(surface = SurfaceKind.Thumb, effectsTierOverride = GlassEffectsTier.Auto),
                )
                Box(
                    modifier = Modifier
                        .size(width = 160.dp, height = 44.dp)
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
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .background(Color(0xDD10131A), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }

    @Composable
    private fun SpecimenBackdrop(
        darkTheme: Boolean = false,
        highContrastGrid: Boolean = false,
        modifier: Modifier = Modifier,
    ) {
        val accentColors = if (darkTheme) {
            listOf(Color(0xFF0D1B2A), Color(0xFF1B263B), Color(0xFF3A0CA3), Color(0xFF7209B7))
        } else {
            listOf(Color(0xFFFF5C8A), Color(0xFFFFC300), Color(0xFF00C2A8), Color(0xFF3A86FF), Color(0xFF9B5DE5))
        }
        val tiles = listOf(
            Color(0xFFFF3B30),
            Color(0xFFFFCC00),
            Color(0xFF34C759),
            Color(0xFF00C7FF),
            Color(0xFF5856D6),
            Color(0xFFFF2D55),
            Color(0xFFFFFFFF),
            Color(0xFF111111),
        )
        Canvas(modifier = modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = accentColors,
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            val cell = (if (highContrastGrid) 32.dp else 26.dp).toPx()
            var row = 0
            var y = 0f
            while (y < size.height) {
                var col = 0
                var x = 0f
                while (x < size.width) {
                    val color = if (highContrastGrid) {
                        tiles[(row * 5 + col * 3) % tiles.size]
                    } else {
                        accentColors[(row + col) % accentColors.size]
                    }
                    drawRect(
                        color = color.copy(alpha = if (highContrastGrid) 0.95f else 0.42f),
                        topLeft = Offset(x + 2f, y + 2f),
                        size = Size(cell - 4f, cell - 4f),
                    )
                    col++
                    x += cell
                }
                row++
                y += cell
            }
            // Crisp high-contrast stripes/circles behind glass so lens bending is unmistakable.
            val stripeWidth = 5.dp.toPx()
            var sx = 0f
            while (sx < size.width) {
                drawLine(
                    color = if (darkTheme) Color(0xAA00F5FF) else Color(0xCC101828),
                    start = Offset(sx, 0f),
                    end = Offset(sx + size.height * 0.25f, size.height),
                    strokeWidth = stripeWidth,
                )
                sx += 36.dp.toPx()
            }
            drawCircle(
                color = Color(0xFFFF007F),
                radius = size.width * 0.16f,
                center = Offset(size.width * 0.28f, size.height * 0.34f),
            )
            drawCircle(
                color = Color(0xFF00E676),
                radius = size.width * 0.14f,
                center = Offset(size.width * 0.76f, size.height * 0.66f),
            )
        }
    }

    companion object {
        private const val TAG = "AppleGlassInstrumented"
        private const val SNAPSHOT_DIR = "appleglass-snapshots"
    }
}
