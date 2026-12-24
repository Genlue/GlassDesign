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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiGlassOptics
import com.glassdesign.ffi.FfiSurfaceKind
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.theme.GlassColors
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.LocalGlassBackdrop
import com.glassdesign.glass.apple.AppleGlassShaderInstance
import com.glassdesign.glass.apple.GlassTransparencyCurves
import com.glassdesign.glass.apple.appleGlassSurface
import com.glassdesign.theme.ResolvedGlassTier
import com.glassdesign.theme.resolveGlassTier
import com.glassdesign.tokens.GlassGeneratedTokens
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.capsule.Continuity
import com.kyant.capsule.continuities.G2Continuity
import com.kyant.capsule.continuities.G2ContinuityProfile
import com.kyant.capsule.continuities.lerp
import android.os.Build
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
): Shape = GlassDropletCapsuleShape()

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
    GlassDropletCapsuleShape()
}

/**
 * Root stage providing a single-pass [Backdrop] recording the ambient wallpaper plus scrolling
 * content underneath floating liquid glass overlays (top capsules, floating dock, collapsible
 * capsules, drawer, toasts).
 *
 * Floating glass elements live in [overlayContent] as siblings above the recorded
 * [backgroundContent] so they sample live scrolling content directly without cyclic self-recording
 * or redundant double-blur passes.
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
    // Static vertical highlight direction to avoid continuous gravity-sensor wakeups and redraws.
    val staticTilt = remember { mutableStateOf(DeviceTiltState()) }
    // Layer 0 (leaf wallpaper only): safe for in-page elements inside `backgroundContent`.
    val wallpaperBackdrop = rememberLayerBackdrop()
    val wallpaperCrystalBackdrop = rememberCrystalLayerBackdrop()
    // Stage Crystal layer (wallpaper + scrolling page content) for Crystal-based floating overlays,
    // so floating tabs/docks refract live scrolling content rather than only the static wallpaper.
    val stageCrystalBackdrop = rememberCrystalLayerBackdrop()
    // Layer 1 (wallpaper + scrolling page content): sampled directly by `overlayContent`
    // in a single pass without secondary veil re-recording.
    val stageBackdrop = rememberLayerBackdrop()

    CompositionLocalProvider(LocalDeviceTilt provides staticTilt) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (needsBackdrop) Modifier.layerBackdrop(stageBackdrop) else Modifier)
                    .crystalBackdropSource(
                        backdrop = stageCrystalBackdrop,
                        enabled = needsBackdrop,
                        staticKey = null,
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (needsBackdrop) Modifier.layerBackdrop(wallpaperBackdrop) else Modifier)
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
                    LocalGlassBackdrop provides if (needsBackdrop) wallpaperBackdrop else null,
                    LocalCrystalBackdrop provides wallpaperCrystalBackdrop,
                ) {
                    backgroundContent()
                }
            }
            CompositionLocalProvider(
                LocalGlassBackdrop provides if (needsBackdrop) stageBackdrop else null,
                LocalCrystalBackdrop provides if (needsBackdrop) stageCrystalBackdrop else null,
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
 * Lightweight, restrained Liquid Glass surface built directly on `drawBackdrop`:
 * - Balanced Gaussian blur (`6–12dp`) + subtle edge lens refraction (`12–20dp`)
 * - No permanent chromatic dispersion at rest (preserving crisp foreground legibility)
 * - Clean neutral surface tint + adaptive highlight (crisp subtle hairline in light mode,
 *   soft default specular rim in dark mode) and optional elevation shadow
 */
fun Modifier.restrainedLiquidGlass(
    backdrop: Backdrop?,
    shape: () -> Shape,
    tint: Color = Color.Unspecified,
    blurRadius: Dp = 8.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 20.dp,
    intensity: Float = 1f,
    fullRefraction: Boolean = true,
    isDark: Boolean = true,
    highlight: Highlight? = if (isDark) Highlight.Default else null,
    shadow: Shadow? = null,
    saturate: Float? = null,
): Modifier {
    if (backdrop == null) return this
    val clampedIntensity = intensity.coerceIn(0f, 1.5f)
    return drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = {
            if (saturate != null) {
                colorControls(0f, saturate.coerceIn(0.5f, 3.0f), 1f)
            } else {
                vibrancy()
            }
            val blurPx = blurRadius.toPx() * clampedIntensity
            if (blurPx > 0.5f) {
                blur(blurPx)
            }
            if (fullRefraction) {
                val bandPx = refractionHeight.toPx() * clampedIntensity
                val amountPx = refractionAmount.toPx() * clampedIntensity
                if (bandPx > 0.5f && amountPx > 0.5f) {
                    lens(
                        refractionHeight = bandPx,
                        refractionAmount = amountPx,
                        depthEffect = false,
                        chromaticAberration = false,
                    )
                }
            }
        },
        highlight = highlight?.let { { it } },
        shadow = shadow?.let { { it } },
        onDrawSurface = {
            if (tint.isSpecified) {
                drawRect(tint)
            }
            if (size.width > 1f && size.height > 1f) {
                val outline = shape().createOutline(size, layoutDirection, this)
                // SwiftUI 27 material signature: bright specular top sheen + restrained darkened outer rim
                // so glass separates from complex backgrounds without a milky coating.
                drawOutline(
                    outline = outline,
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = if (isDark) 0.46f else 0.55f),
                        0.24f to Color.White.copy(alpha = 0.06f),
                        0.72f to Color.Transparent,
                        1.0f to Color.White.copy(alpha = if (isDark) 0.16f else 0.18f),
                        startY = 0f,
                        endY = size.height,
                    ),
                    style = Stroke(width = 0.75.dp.toPx()),
                )
                drawOutline(
                    outline = outline,
                    color = Color.Black.copy(alpha = if (isDark) 0.30f else 0.09f),
                    style = Stroke(width = 0.6.dp.toPx()),
                )
            }
        },
    )
}

internal fun computeGlassBlurDp(
    baseBlurDp: Float,
    tierBlur: Float,
    defaultTierBlur: Float,
    blurK: Double,
): Float {
    val tierScale = if (defaultTierBlur > 0.1f) (tierBlur / defaultTierBlur).coerceIn(0f, 3f) else 1f
    return (baseBlurDp * tierScale * (0.75f + 0.25f * blurK.toFloat().coerceIn(0f, 3f))).coerceIn(4f, 24f)
}

internal fun computeGlassRefractionDp(
    baseBandDp: Float,
    baseAmountDp: Float,
    opticsBand: Double,
    defaultBand: Double,
    opticsAmount: Double,
    defaultAmount: Double,
): Pair<Float, Float> {
    val bandScale = if (defaultBand > 0.01) (opticsBand / defaultBand).coerceIn(0.0, 2.5) else 1.0
    val amountScale = if (defaultAmount > 0.01) (opticsAmount / defaultAmount).coerceIn(0.0, 2.5) else 1.0
    val band = if (baseBandDp <= 0f) 0f else (baseBandDp * bandScale.toFloat()).coerceIn(0f, 32f)
    val amount = if (baseAmountDp <= 0f) 0f else (baseAmountDp * amountScale.toFloat()).coerceIn(0f, 40f)
    return band to amount
}

internal fun computeGlassCoatingAlpha(
    baseAlpha: Float,
    tierAlpha: Float,
    glassIntensity: Float,
    coatingOptics: Double = 0.2,
): Float {
    val intensityFactor = 0.65f + 0.35f * glassIntensity.coerceIn(0.2f, 1.4f)
    val coatingFactor = (0.85f + 0.3f * coatingOptics.coerceIn(0.0, 1.0)).toFloat()
    return (baseAlpha * (0.85f + 0.15f * tierAlpha.coerceIn(0f, 1f)) * intensityFactor * coatingFactor)
        .coerceIn(0.16f, 0.38f)
}

/**
 * Applies the GlassDesign Liquid Glass material pipeline to any Composable using
 * `io.github.kyant0:backdrop` with automatic progressive degradation across Android API levels
 * and accessibility settings:
 *
 * - API 33+ & `Auto`: `vibrancy` + readable `blur` + restrained AGSL `lens` refraction + soft highlight + legible coating
 * - API 31–32 or `Blur`: `vibrancy` + `blur` + legible coating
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
    tint: Color? = null,
): Modifier {
    val colors = GlassTheme.colors
    val registry = GlassTheme.optics
    val baseTier = GlassTheme.resolvedTier
    val isNested = LocalInsideGlassSurface.current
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

    if (isNested) {
        val thinFill = tint?.copy(alpha = if (colors.isDark) 0.14f else 0.12f)
            ?: colors.surfaceControl.copy(alpha = if (colors.isDark) 0.18f else 0.16f)
        return this
            .clip(resolvedShape)
            .background(thinFill, resolvedShape)
            .border(0.5.dp, colors.lineSoft, resolvedShape)
    }

    if (effectiveTier == ResolvedGlassTier.SolidFallback || (backdrop == null && crystalBackdrop == null)) {
        val isTranslucentWindowFallback = effectiveTier != ResolvedGlassTier.SolidFallback && backdrop == null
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
                SurfaceKind.Sheet -> if (colors.isDark) 0.94f else 0.92f
                SurfaceKind.Menu -> if (colors.isDark) 0.88f else 0.86f
                else -> if (colors.isDark) 0.78f else 0.76f
            }
            return this
                .then(
                    if (elev > 0.dp) Modifier.shadow(elev, resolvedShape, clip = false) else Modifier,
                )
                .liquidGlassSurface(
                    shape = resolvedShape,
                    tint = colors.glassRgb.copy(alpha = fallbackAlpha),
                    highlightAlpha = if (colors.isDark) 0.78f else 0.65f,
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
    val intensity = registry.glassIntensity.coerceIn(0.2f, 1.4f)

    val defaultOptics = remember(surface) { GlassCoreBridge.opticsForSurface(surface.toFfi()) }
    val defaultTierSpec = remember(surface) { GlassCoreBridge.tierForSurface(surface.toFfi()) }
    val baseBlurDp = when (surface) {
        SurfaceKind.Capsule -> 6.dp
        SurfaceKind.Dock, SurfaceKind.Thumb -> 8.dp
        SurfaceKind.Toast -> 10.dp
        SurfaceKind.Chrome, SurfaceKind.Panel -> 10.dp
        SurfaceKind.Menu -> 12.dp
        SurfaceKind.Sheet -> 16.dp
    }
    val blurDp = computeGlassBlurDp(
        baseBlurDp = baseBlurDp.value,
        tierBlur = tierSpec.blur.toFloat(),
        defaultTierBlur = defaultTierSpec.blur.toFloat(),
        blurK = optics.blurK,
    ).dp

    val baseBandDp = when (surface) {
        SurfaceKind.Capsule -> 12.dp
        SurfaceKind.Dock -> 18.dp
        SurfaceKind.Thumb -> 10.dp
        SurfaceKind.Toast, SurfaceKind.Panel, SurfaceKind.Menu -> 12.dp
        SurfaceKind.Sheet -> 16.dp
        SurfaceKind.Chrome -> 0.dp
    }
    val baseAmountDp = when (surface) {
        SurfaceKind.Capsule -> 18.dp
        SurfaceKind.Dock -> 22.dp
        SurfaceKind.Thumb -> 14.dp
        SurfaceKind.Toast, SurfaceKind.Panel, SurfaceKind.Menu -> 16.dp
        SurfaceKind.Sheet -> 20.dp
        SurfaceKind.Chrome -> 0.dp
    }
    val (bandVal, amountVal) = computeGlassRefractionDp(
        baseBandDp = baseBandDp.value,
        baseAmountDp = baseAmountDp.value,
        opticsBand = optics.band,
        defaultBand = defaultOptics.band,
        opticsAmount = optics.amount,
        defaultAmount = defaultOptics.amount,
    )
    val bandDp = bandVal.dp
    val amountDp = amountVal.dp

    // Single global transparency slider mapped through per-surface scenario curves (AppleGlass
    // faceFill veil alpha AND BlurOnly coating tint both consume this exact curve value).
    val curveVeilAlpha = GlassTransparencyCurves.veilAlpha(
        kind = surface,
        transparency = registry.transparency,
        isDark = isDark,
    )
    val tintAlpha = GlassTransparencyCurves.applyCoatingModulation(curveVeilAlpha, optics.coating)
    val effectiveSurfaceTint = if (tint != null) {
        tint.copy(alpha = tintAlpha)
    } else {
        colors.glassRgb.copy(alpha = tintAlpha)
    }
    val saturate = (tierSpec.saturate.toFloat() * (optics.vibrancy / defaultOptics.vibrancy).toFloat().coerceIn(0.5f, 1.5f))
        .coerceIn(0.8f, 2.6f)

    val shadowSpec = if (elevationShadow && registry.shadowMultiplier > 0.01f) {
        val radiusDp = when (surface) {
            SurfaceKind.Sheet -> 22.dp
            SurfaceKind.Menu, SurfaceKind.Dock -> 16.dp
            SurfaceKind.Toast, SurfaceKind.Capsule -> 14.dp
            SurfaceKind.Panel -> 10.dp
            SurfaceKind.Thumb -> 6.dp
            SurfaceKind.Chrome -> 0.dp
        }
        if (radiusDp > 0.dp) {
            Shadow(
                radius = radiusDp,
                offset = DpOffset(0.dp, radiusDp / 5f),
                color = Color.Black.copy(alpha = if (isDark) 0.30f else 0.12f),
                alpha = (0.65f * registry.shadowMultiplier).coerceIn(0f, 1.2f),
            )
        } else {
            null
        }
    } else {
        null
    }

    val crystalLayerBackdrop = crystalBackdrop as? CrystalLayerBackdrop
    val canUseAppleGlass = isFullRefraction &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        crystalLayerBackdrop != null
    val appleShaderInstance = remember(surface, canUseAppleGlass) {
        if (canUseAppleGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AppleGlassShaderInstance.createOrNull()
        } else {
            null
        }
    }
    if (appleShaderInstance != null && crystalLayerBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val isThumb = surface == SurfaceKind.Thumb
        // Neutral veil aligned with SwiftUI 27 & Windows svg_lens calibration (zero blue cast).
        val isSheetOrPanel = surface == SurfaceKind.Sheet || surface == SurfaceKind.Panel || surface == SurfaceKind.Menu
        // True AppleGlass-17 faceFill tint (NOT heavy milky frosted paint!):
        // Dark:  nearly clear neutral smoked tint (0.04 on capsules/dock, 0.42 on sheets/panels)
        // Light: whisper crisp white glass (0.20 on capsules/dock, 0.52 on sheets/panels)
        val defaultVeil = when {
            isThumb && isDark -> Color(210f / 255f, 214f / 255f, 222f / 255f, 1f)
            isThumb -> Color(248f / 255f, 248f / 255f, 250f / 255f, 1f)
            isSheetOrPanel && isDark -> Color(30f / 255f, 32f / 255f, 36f / 255f, 1f)
            isSheetOrPanel -> Color(255f / 255f, 255f / 255f, 255f / 255f, 1f)
            else -> Color(255f / 255f, 255f / 255f, 255f / 255f, 1f)
        }
        val veilColor = tint ?: defaultVeil
        val effectiveVeilAlpha = when {
            isThumb -> if (isDark) 0.12f else 0.10f
            tint != null -> tint.alpha
            surface == SurfaceKind.Sheet -> if (isDark) 0.42f else 0.52f
            surface == SurfaceKind.Menu -> if (isDark) 0.36f else 0.44f
            surface == SurfaceKind.Panel -> if (isDark) 0.28f else 0.36f
            surface == SurfaceKind.Toast -> if (isDark) 0.30f else 0.38f
            // Capsules, Dock, Chrome: true AppleGlass-17 clear lens (0.00 Dark / 0.20 Light!)
            else -> if (isDark) 0.04f else 0.20f
        }
        val kindCode = when {
            isThumb -> 3f
            surface.defaultUsesCapsule() || shape is GlassDropletCapsuleShape -> 1f
            else -> 0f
        }
        val edgeFill = colors.wallpaperStops.firstOrNull() ?: colors.surfaceWindow
        return this.appleGlassSurface(
            shaderInstance = appleShaderInstance,
            shape = resolvedShape,
            crystalBackdrop = crystalLayerBackdrop,
            isDark = isDark,
            veilAlpha = effectiveVeilAlpha,
            veilColor = veilColor,
            capsuleCorner = surface.defaultUsesCapsule() || shape is GlassDropletCapsuleShape,
            fallbackCornerRadius = cornerRadius,
            elevationShadow = shadowSpec != null,
            shadowElevation = shadowSpec?.radius ?: 0.dp,
            shadowColor = Color.Black.copy(alpha = if (isDark) 0.24f else 0.12f),
            edgeFillColor = edgeFill,
            kindCode = kindCode,
        )
    }

    if (backdrop == null && crystalBackdrop != null) {
        return this.liquidGlass(
            backdrop = crystalBackdrop,
            shape = resolvedShape,
            blurRadius = blurDp,
            refractionHeight = bandDp,
            refractionAmount = amountDp,
            tint = effectiveSurfaceTint,
            vibrancySaturation = saturate,
            drawShadow = elevationShadow,
        )
    }

    return this.restrainedLiquidGlass(
        backdrop = backdrop,
        shape = { resolvedShape },
        tint = effectiveSurfaceTint,
        blurRadius = blurDp,
        refractionHeight = bandDp,
        refractionAmount = amountDp,
        intensity = intensity,
        fullRefraction = isFullRefraction,
        isDark = isDark,
        shadow = shadowSpec,
        saturate = saturate,
    )
}

/**
 * Glass surface container built on [glassSurface] that also marks its subtree as inside glass
 * (preventing nested glass children from double-blurring). Use instead of bare `Modifier.glassSurface`
 * when placing composable content inside the surface.
 */
@Composable
fun GlassSurfaceBox(
    modifier: Modifier = Modifier,
    surface: SurfaceKind = SurfaceKind.Panel,
    shape: Shape? = null,
    backdrop: Backdrop? = GlassTheme.backdrop,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.glassSurface(surface = surface, shape = shape, backdrop = backdrop),
        contentAlignment = contentAlignment,
    ) {
        CompositionLocalProvider(LocalInsideGlassSurface provides true) {
            content()
        }
    }
}
