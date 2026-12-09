package com.glassdesign.glass

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiGlassOptics
import com.glassdesign.ffi.FfiSurfaceKind
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.theme.GlassColors
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.LocalGlassBackdrop
import com.glassdesign.theme.ResolvedGlassTier
import com.glassdesign.theme.resolveGlassTier
import com.glassdesign.tokens.GlassGeneratedTokens
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.capsule.Continuity
import com.kyant.capsule.continuities.G2Continuity
import com.kyant.capsule.continuities.G2ContinuityProfile
import com.kyant.capsule.continuities.lerp
import kotlin.math.abs

/**
 * The 8 standardized liquid glass surface kinds defined by GlassDesign (`spec/design-tokens.json`).
 */
enum class SurfaceKind {
    Chrome,
    Panel,
    Capsule,
    Dock,
    Menu,
    Toast,
    Sheet,
    Thumb;

    fun toFfi(): FfiSurfaceKind = when (this) {
        Chrome -> FfiSurfaceKind.CHROME
        Panel -> FfiSurfaceKind.PANEL
        Capsule -> FfiSurfaceKind.CAPSULE
        Dock -> FfiSurfaceKind.DOCK
        Menu -> FfiSurfaceKind.MENU
        Toast -> FfiSurfaceKind.TOAST
        Sheet -> FfiSurfaceKind.SHEET
        Thumb -> FfiSurfaceKind.THUMB
    }

    fun defaultCornerRadius(): Dp = when (this) {
        Chrome -> 0.dp
        Panel -> GlassGeneratedTokens.Radii.lg
        Capsule, Dock, Toast, Thumb -> GlassGeneratedTokens.Radii.pill
        Menu -> GlassGeneratedTokens.Radii.md
        Sheet -> GlassGeneratedTokens.Radii.xl
    }

    fun defaultUsesCapsule(): Boolean = when (this) {
        Capsule, Dock, Toast, Thumb -> true
        else -> false
    }
}

/**
 * Maps GlassDesign's `cornerK` (`1.0` round vs `1.15` G2 continuous smooth) onto Kyant0's
 * Capsule [Continuity] curve profiles.
 */
fun continuityForCornerK(cornerK: Double, smoothTrack: Boolean = true): Continuity {
    if (!smoothTrack || cornerK <= 1.01) {
        return G2Continuity(
            profile = G2ContinuityProfile.G1Equivalent,
            capsuleProfile = G2ContinuityProfile.G1Equivalent,
        )
    }
    if (abs(cornerK - 1.15) < 0.02) {
        return Continuity.Default
    }
    val fraction = ((cornerK - 1.0) / 0.30).coerceIn(0.0, 1.4)
    val rectProfile = lerp(G2ContinuityProfile.G1Equivalent, G2ContinuityProfile.RoundedRectangle, fraction.coerceAtMost(1.0))
    val capsuleProfile = lerp(G2ContinuityProfile.G1Equivalent, G2ContinuityProfile.Capsule, fraction.coerceAtMost(1.0))
    return G2Continuity(profile = rectProfile, capsuleProfile = capsuleProfile)
}

private fun squircleSmoothingFor(cornerK: Double, smoothTrack: Boolean): Float =
    if (!smoothTrack || cornerK <= 1.01) {
        0f
    } else {
        ((cornerK - 1.0).toFloat() / 0.15f * 0.6f).coerceIn(0f, 0.72f)
    }

internal fun createGlassShape(
    radius: Dp = GlassGeneratedTokens.Radii.md,
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = true,
): Shape {
    if (radius <= 0.dp) {
        return RectangleShape
    }
    return BottomBarSquircleShape(
        corner = CornerSize(radius),
        smoothing = squircleSmoothingFor(cornerK, smoothTrack),
    )
}

internal fun createGlassCapsuleShape(
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = true,
): Shape = BottomBarSquircleShape(
    corner = CornerSize(50),
    smoothing = if (smoothTrack) 0.6f else 0f,
)

@Composable
fun glassShape(
    radius: Dp = GlassGeneratedTokens.Radii.md,
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = GlassTheme.optics.cornerTrackSmooth,
): Shape = remember(radius, cornerK, smoothTrack) {
    createGlassShape(radius = radius, cornerK = cornerK, smoothTrack = smoothTrack)
}

@Composable
fun glassAsymmetricShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = GlassTheme.optics.cornerTrackSmooth,
): Shape = remember(topStart, topEnd, bottomEnd, bottomStart, cornerK, smoothTrack) {
    BottomBarSquircleShape(
        topStart = CornerSize(topStart),
        topEnd = CornerSize(topEnd),
        bottomEnd = CornerSize(bottomEnd),
        bottomStart = CornerSize(bottomStart),
        smoothing = squircleSmoothingFor(cornerK, smoothTrack),
    )
}

@Composable
fun glassCapsuleShape(
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = GlassTheme.optics.cornerTrackSmooth,
): Shape = remember(cornerK, smoothTrack) {
    createGlassCapsuleShape(cornerK = cornerK, smoothTrack = smoothTrack)
}

/**
 * Root stage providing an AndroidLiquidGlass [Backdrop] recording the `#wallpaper` accent-linked
 * gradient plus scrolling content underneath floating liquid glass overlays (Chrome, Dock, Menus,
 * Sheets, Toasts).
 *
 * Floating glass elements should be placed in [overlayContent] (siblings above the recorded
 * [backgroundContent]) so they refract both the wallpaper and scrolled content without cyclic
 * self-recording.
 */
@Composable
fun GlassBackdropStage(
    modifier: Modifier = Modifier,
    showAmbientOrbs: Boolean = true,
    overlayContent: @Composable BoxScope.() -> Unit = {},
    backgroundContent: @Composable BoxScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    val needsBackdrop = GlassTheme.resolvedTier != ResolvedGlassTier.SolidFallback
    // Keep a single shared gravity tilt listener for the entire stage rather than one per glass node.
    val sharedTilt = rememberStandaloneDeviceTilt(enabled = needsBackdrop)
    // Non-null sentinel for LocalGlassBackdrop (without attaching redundant `.layerBackdrop()` recorders
    // that would double-record the full screen every scroll frame).
    val backdropSentinel = rememberLayerBackdrop()
    // Layer 0 (leaf wallpaper only): safe for in-page elements inside `backgroundContent`
    // so they can refract ambient canvas without forming cyclic RenderNode graphs.
    val wallpaperCrystalBackdrop = rememberCrystalLayerBackdrop()
    // Layer 1 (wallpaper + scrolling page content): sampled only by `overlayContent`
    // (floating toolbar, uniform top bar, bottom dock, drawer, toasts).
    val stageCrystalBackdrop = rememberCrystalLayerBackdrop()

    CompositionLocalProvider(LocalDeviceTilt provides sharedTilt) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .crystalBackdropSource(stageCrystalBackdrop, enabled = needsBackdrop),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .crystalBackdropSource(
                            backdrop = wallpaperCrystalBackdrop,
                            enabled = needsBackdrop,
                            staticKey = Triple(colors.isDark, colors.accent, showAmbientOrbs),
                        ),
                ) {
                    GlassWallpaperBackground(
                        colors = colors,
                        showAmbientOrbs = showAmbientOrbs,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                CompositionLocalProvider(
                    LocalGlassBackdrop provides backdropSentinel,
                    LocalCrystalBackdrop provides wallpaperCrystalBackdrop,
                ) {
                    backgroundContent()
                }
            }
            CompositionLocalProvider(
                LocalGlassBackdrop provides backdropSentinel,
                LocalCrystalBackdrop provides stageCrystalBackdrop,
            ) {
                overlayContent()
            }
        }
    }
}

@Composable
fun GlassWallpaperBackground(
    colors: GlassColors = GlassTheme.colors,
    showAmbientOrbs: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val stops = remember(colors.wallpaperStops) { colors.wallpaperStops }
    val neutralHighlight = remember(colors.isDark) {
        if (colors.isDark) Color(0xFF2A2D36) else Color(0xFFFFFFFF)
    }
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.linearGradient(
                colors = stops,
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
        if (showAmbientOrbs && size.width > 0f && size.height > 0f) {
            val w = size.width
            val h = size.height
            // Keep the backdrop calm and refined: only a whisper of neutral/accent light lift,
            // never loud multi-color rainbow gradients.
            val accentWhisper = if (colors.isDark) 0.055f else 0.032f
            val neutralWhisper = if (colors.isDark) 0.060f else 0.28f

            withTransform({
                scale(scaleX = 1.15f, scaleY = 0.88f, pivot = Offset(w * 0.18f, h * 0.10f))
            }) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.accent.copy(alpha = accentWhisper), Color.Transparent),
                        center = Offset(w * 0.18f, h * 0.10f),
                        radius = w * 0.72f,
                    ),
                )
            }
            withTransform({
                scale(scaleX = 1.10f, scaleY = 0.90f, pivot = Offset(w * 0.82f, h * 0.22f))
            }) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(neutralHighlight.copy(alpha = neutralWhisper), Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.22f),
                        radius = w * 0.68f,
                    ),
                )
            }
        }
    }
}

/**
 * Applies the GlassDesign Liquid Glass material pipeline to any Composable using Kyant0's
 * `AndroidLiquidGlass` (`io.github.kyant0:backdrop`) + G2 continuous corners (`io.github.kyant0:capsule`),
 * with automatic progressive degradation across Android API levels and accessibility settings:
 *
 * - API 33+ & `Auto`: `vibrancy` + `blur` + AGSL `lens` refraction + `Highlight` + surface coating & rim
 * - API 31–32 or `Blur`: `vibrancy` + `blur` + surface coating & plain highlight (no AGSL lens)
 * - API <= 30, `Solid`, or reduced transparency: opaque `surfaceElevated` + 0.5dp border + shadow
 */
@Composable
fun Modifier.glassSurface(
    surface: SurfaceKind = SurfaceKind.Panel,
    opticsOverride: FfiGlassOptics? = null,
    shape: Shape? = null,
    cornerRadius: Dp = surface.defaultCornerRadius(),
    backdrop: Backdrop? = GlassTheme.backdrop,
    crystalBackdrop: CrystalBackdrop? = LocalCrystalBackdrop.current,
    elevationShadow: Boolean = surface in setOf(
        SurfaceKind.Panel,
        SurfaceKind.Dock,
        SurfaceKind.Menu,
        SurfaceKind.Toast,
        SurfaceKind.Sheet,
        SurfaceKind.Thumb,
    ),
    effectsTierOverride: GlassEffectsTier? = null,
): Modifier {
    val colors = GlassTheme.colors
    val registry = GlassTheme.optics
    val baseTier = GlassTheme.resolvedTier
    val effectiveTier = if (effectsTierOverride != null) {
        resolveGlassTier(
            effectsTier = effectsTierOverride,
            reduceTransparency = baseTier == ResolvedGlassTier.SolidFallback &&
                GlassTheme.effectsTier != GlassEffectsTier.Solid,
        )
    } else {
        baseTier
    }

    val optics = remember(surface, opticsOverride, registry) {
        opticsOverride ?: registry.opticsFor(surface)
    }
    val tierSpec = remember(surface, registry) {
        registry.tierFor(surface)
    }

    val resolvedShape = remember(surface, shape, cornerRadius, optics.cornerK, registry.cornerTrackSmooth) {
        shape ?: if (surface.defaultUsesCapsule()) {
            createGlassCapsuleShape(cornerK = optics.cornerK, smoothTrack = registry.cornerTrackSmooth)
        } else {
            createGlassShape(
                radius = cornerRadius,
                cornerK = optics.cornerK,
                smoothTrack = registry.cornerTrackSmooth,
            )
        }
    }

    // If caller explicitly opted out of backdrop sampling (backdrop == null, e.g. Popup/Dialog
    // windows that cannot sample the Activity layer), do not attach a cross-window CrystalBackdrop.
    val activeCrystalBackdrop = if (backdrop == null && crystalBackdrop === LocalCrystalBackdrop.current) {
        null
    } else {
        crystalBackdrop
    }

    if (effectiveTier == ResolvedGlassTier.SolidFallback || activeCrystalBackdrop == null) {
        val isTranslucentWindowFallback = effectiveTier != ResolvedGlassTier.SolidFallback && activeCrystalBackdrop == null
        val solidColor = when (surface) {
            SurfaceKind.Chrome -> colors.surfaceContent
            SurfaceKind.Panel, SurfaceKind.Menu, SurfaceKind.Sheet -> colors.surfaceElevated
            SurfaceKind.Capsule, SurfaceKind.Dock, SurfaceKind.Toast -> colors.surfaceControlSolid
            SurfaceKind.Thumb -> Color.White
        }
        val elev = if (elevationShadow && registry.shadowMultiplier > 0.01f) {
            when (surface) {
                SurfaceKind.Sheet -> 12.dp
                SurfaceKind.Menu, SurfaceKind.Dock, SurfaceKind.Toast -> 8.dp
                SurfaceKind.Panel -> 4.dp
                SurfaceKind.Thumb -> 3.dp
                else -> 0.dp
            } * registry.shadowMultiplier.coerceIn(0f, 1.5f)
        } else {
            0.dp
        }
        if (isTranslucentWindowFallback) {
            val fallbackAlpha = when (surface) {
                SurfaceKind.Sheet -> if (colors.isDark) 0.84f else 0.82f
                SurfaceKind.Menu -> if (colors.isDark) 0.82f else 0.80f
                else -> if (colors.isDark) 0.72f else 0.70f
            }
            return this
                .then(
                    if (elev > 0.dp) Modifier.shadow(elev, resolvedShape, clip = false) else Modifier,
                )
                .liquidGlassSurface(
                    shape = resolvedShape,
                    tint = colors.glassRgb.copy(alpha = fallbackAlpha),
                    highlightAlpha = if (colors.isDark) 0.92f else 1.05f,
                )
                .clip(resolvedShape)
        }
        return this
            .then(
                if (elev > 0.dp) Modifier.shadow(elev, resolvedShape, clip = false) else Modifier,
            )
            .background(solidColor, resolvedShape)
            .border(0.5.dp, colors.lineStrong, resolvedShape)
            .clip(resolvedShape)
    }

    val isFullRefraction = effectiveTier == ResolvedGlassTier.FullRefraction
    val isDark = colors.isDark

    // Route ALL Android glass surfaces through Aria's bottom-bar crystal AGSL engine:
    // ultra-low blur (2–5dp) + 7-band chromatic dispersion lens + dual-peak gravity bloom rim.
    val baseCrystalBlur = when (surface) {
        SurfaceKind.Capsule, SurfaceKind.Dock, SurfaceKind.Toast, SurfaceKind.Thumb -> 2.0f
        SurfaceKind.Chrome, SurfaceKind.Panel -> 2.5f
        SurfaceKind.Menu -> 4.0f
        SurfaceKind.Sheet -> 5.0f
    }
    val blurDp = (baseCrystalBlur * (0.45f + 0.55f * optics.blurK.toFloat()))
        .coerceIn(0f, if (isFullRefraction) 6.5f else 14f)

    val tierAlpha = GlassCoreBridge.computeTierAlpha(
        tier = tierSpec,
        isDark = isDark,
        intensity = registry.glassIntensity.toDouble(),
    ).toFloat()
    val tintAlpha = (optics.coating.toFloat() * (0.55f + 0.45f * tierAlpha))
        .coerceIn(0.10f, if (isFullRefraction) 0.34f else 0.56f)

    return this.liquidGlass(
        backdrop = activeCrystalBackdrop,
        shape = resolvedShape,
        blurRadius = blurDp.dp,
        refractionHeight = optics.band.toFloat().coerceIn(0f, 48f).dp,
        refractionAmount = optics.amount.toFloat().coerceIn(0f, 48f).dp,
        tint = colors.glassRgb.copy(alpha = tintAlpha),
        vibrancySaturation = optics.vibrancy.toFloat().coerceIn(0.8f, 2.2f),
        highlightAlpha = (optics.strokeAlpha.toFloat() * registry.globalWeight * 1.65f).coerceIn(0f, 1.3f),
        drawShadow = elevationShadow && registry.shadowMultiplier > 0.01f,
        depthEffect = (optics.depth.toFloat() * 0.48f).coerceIn(0f, 0.85f),
        chromaticAberration = optics.dispersion.toFloat().coerceIn(0f, 1f),
        innerGlowAlpha = (optics.sheen.toFloat() * 5.2f).coerceIn(0f, 1.25f),
    )
}


