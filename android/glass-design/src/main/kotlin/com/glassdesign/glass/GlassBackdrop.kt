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
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiGlassOptics
import com.glassdesign.ffi.FfiGlassTierSpec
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
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import com.kyant.capsule.Continuity
import com.kyant.capsule.continuities.G2Continuity
import com.kyant.capsule.continuities.G2ContinuityProfile
import com.kyant.capsule.continuities.lerp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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

fun glassShape(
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

fun glassAsymmetricShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = true,
): Shape = BottomBarSquircleShape(
    topStart = CornerSize(topStart),
    topEnd = CornerSize(topEnd),
    bottomEnd = CornerSize(bottomEnd),
    bottomStart = CornerSize(bottomStart),
    smoothing = squircleSmoothingFor(cornerK, smoothTrack),
)

fun glassCapsuleShape(
    cornerK: Double = GlassGeneratedTokens.Radii.CORNER_K.toDouble(),
    smoothTrack: Boolean = true,
): Shape = BottomBarSquircleShape(
    corner = CornerSize(50),
    smoothing = if (smoothTrack) 0.6f else 0f,
)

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
    // Layer 0 (leaf wallpaper only): safe for in-page elements inside `backgroundContent`
    // so they can refract ambient orbs without forming cyclic RenderNode graphs.
    val wallpaperBackdrop = rememberLayerBackdrop()
    val wallpaperCrystalBackdrop = rememberCrystalLayerBackdrop()
    // Layer 1 (wallpaper + scrolling page content): sampled only by `overlayContent`
    // (floating toolbar, Aria bottom dock, drawer, toasts).
    val stageBackdrop = rememberLayerBackdrop()
    val stageCrystalBackdrop = rememberCrystalLayerBackdrop()

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .crystalBackdropSource(stageCrystalBackdrop)
                .layerBackdrop(stageBackdrop),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .crystalBackdropSource(wallpaperCrystalBackdrop)
                    .layerBackdrop(wallpaperBackdrop),
            ) {
                GlassWallpaperBackground(
                    colors = colors,
                    showAmbientOrbs = showAmbientOrbs,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            CompositionLocalProvider(
                LocalGlassBackdrop provides wallpaperBackdrop,
                LocalCrystalBackdrop provides wallpaperCrystalBackdrop,
            ) {
                backgroundContent()
            }
        }
        CompositionLocalProvider(
            LocalGlassBackdrop provides stageBackdrop,
            LocalCrystalBackdrop provides stageCrystalBackdrop,
        ) {
            overlayContent()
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
    val secondaryOrb = remember(colors.isDark, colors.success) {
        if (colors.isDark) Color(0xFF38BDF8) else Color(0xFF60A5FA)
    }
    val violetOrb = remember(colors.isDark) {
        if (colors.isDark) Color(0xFFA855F7) else Color(0xFFC084FC)
    }
    val bridgeOrb = remember(colors.accent, secondaryOrb) {
        lerp(colors.accent, secondaryOrb, 0.45f)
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
            val orbAlphaPrimary = if (colors.isDark) 0.24f else 0.16f
            val orbAlphaSecondary = if (colors.isDark) 0.17f else 0.13f
            val orbAlphaTertiary = if (colors.isDark) 0.15f else 0.11f
            val orbAlphaBridge = if (colors.isDark) 0.13f else 0.10f

            // Elliptical top-left accent ambient orb matching Aria LiquidGlassAmbientBackground
            withTransform({
                scale(scaleX = 1.15f, scaleY = 0.88f, pivot = Offset(w * 0.18f, h * 0.14f))
            }) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.accent.copy(alpha = orbAlphaPrimary), Color.Transparent),
                        center = Offset(w * 0.18f, h * 0.14f),
                        radius = w * 0.82f,
                    ),
                )
            }
            // Upper-right cool cerulean sky ambient orb
            withTransform({
                scale(scaleX = 0.92f, scaleY = 1.18f, pivot = Offset(w * 0.86f, h * 0.30f))
            }) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryOrb.copy(alpha = orbAlphaSecondary), Color.Transparent),
                        center = Offset(w * 0.86f, h * 0.30f),
                        radius = w * 0.76f,
                    ),
                )
            }
            // Lower-left violet/indigo anchor glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(violetOrb.copy(alpha = orbAlphaTertiary), Color.Transparent),
                    center = Offset(w * 0.28f, h * 0.84f),
                    radius = w * 0.88f,
                ),
            )
            // Lower-right harmonic bridge orb behind floating dock
            withTransform({
                scale(scaleX = 1.20f, scaleY = 0.85f, pivot = Offset(w * 0.78f, h * 0.76f))
            }) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(bridgeOrb.copy(alpha = orbAlphaBridge), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.76f),
                        radius = w * 0.72f,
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
            glassCapsuleShape(cornerK = optics.cornerK, smoothTrack = registry.cornerTrackSmooth)
        } else {
            glassShape(
                radius = cornerRadius,
                cornerK = optics.cornerK,
                smoothTrack = registry.cornerTrackSmooth,
            )
        }
    }

    if (effectiveTier == ResolvedGlassTier.SolidFallback || backdrop == null) {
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

    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { resolvedShape },
        effects = {
            if (optics.vibrancy > 0.0) {
                vibrancy()
                val satScale = (optics.vibrancy / 1.5).toFloat().coerceIn(0.45f, 2.2f)
                if (abs(satScale - 1.0f) > 0.06f) {
                    colorControls(saturation = satScale)
                }
            }
            val blurDp = GlassCoreBridge.computeTierBlur(
                tier = tierSpec,
                intensity = registry.glassIntensity.toDouble(),
                blurK = optics.blurK,
            ).toFloat().coerceIn(0f, 44f)
            if (blurDp > 0.01f) {
                blur(blurDp.dp.toPx())
            }
            if (isFullRefraction) {
                val bandPx = optics.band.toFloat().dp.toPx().coerceAtLeast(0f)
                val amountPx = optics.amount.toFloat().dp.toPx().coerceAtLeast(0f)
                if (bandPx > 0f && amountPx > 0f) {
                    lens(
                        refractionHeight = bandPx,
                        refractionAmount = amountPx,
                        depthEffect = optics.depth > 0.05,
                        chromaticAberration = optics.dispersion > 0.05,
                    )
                }
            }
        },
        highlight = {
            // Exact-outline specular stroke is rendered directly inside `onDrawSurface` on the
            // resolved shape outline so HighlightNode's rounded-rect SDF never diverges from
            // continuous squircle or asymmetric drawer corners.
            null
        },
        shadow = {
            val shadowK = registry.shadowMultiplier
            if (!elevationShadow || shadowK <= 0.01f) {
                null
            } else {
                val radiusDp = when (surface) {
                    SurfaceKind.Sheet -> 26.dp
                    SurfaceKind.Menu, SurfaceKind.Dock -> 20.dp
                    SurfaceKind.Toast -> 16.dp
                    SurfaceKind.Thumb -> 8.dp
                    else -> 14.dp
                }
                Shadow(
                    radius = radiusDp,
                    offset = DpOffset(0.dp, radiusDp / 5f),
                    color = Color.Black.copy(alpha = if (isDark) 0.34f else 0.11f),
                    alpha = shadowK.coerceIn(0f, 1.8f),
                )
            }
        },
        onDrawSurface = {
            drawGlassCoatingAndRim(
                shape = resolvedShape,
                colors = colors,
                isDark = isDark,
                optics = optics,
                tierSpec = tierSpec,
                intensity = registry.glassIntensity,
                globalWeight = registry.globalWeight,
                isFullRefraction = isFullRefraction,
            )
        },
    )
}

private fun DrawScope.drawGlassCoatingAndRim(
    shape: Shape,
    colors: GlassColors,
    isDark: Boolean,
    optics: FfiGlassOptics,
    tierSpec: FfiGlassTierSpec,
    intensity: Float,
    globalWeight: Float,
    isFullRefraction: Boolean,
) {
    val tierAlpha = GlassCoreBridge.computeTierAlpha(
        tier = tierSpec,
        isDark = isDark,
        intensity = intensity.toDouble(),
    ).toFloat()
    val coatingScale = if (isDark) 0.62f else 0.46f
    val coatingAlpha = (optics.coating.toFloat() * coatingScale * (0.4f + 0.6f * tierAlpha))
        .coerceIn(0f, 0.94f)
    if (coatingAlpha > 0.005f) {
        drawRect(color = colors.glassRgb.copy(alpha = coatingAlpha))
    }

    val bloomAlpha = (optics.bloom.toFloat() * globalWeight * (if (isDark) 0.12f else 0.22f))
        .coerceIn(0f, 0.45f)
    val bottomAlpha = (optics.hlBottom.toFloat() * optics.strokeAlpha.toFloat() * globalWeight *
        (if (isDark) 0.08f else 0.14f)).coerceIn(0f, 0.30f)

    if (bloomAlpha > 0.005f || bottomAlpha > 0.005f) {
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = bloomAlpha),
                0.28f to Color.Transparent,
                0.76f to Color.Transparent,
                1f to Color.White.copy(alpha = bottomAlpha),
            ),
        )
    }

    val rimAlpha = (optics.strokeAlpha * globalWeight).toFloat().coerceIn(0f, 1f)
    if (rimAlpha > 0.01f && size.width > 1f && size.height > 1f) {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = if (isFullRefraction) {
            (optics.strokeHalf * 2.0).toFloat().coerceIn(0.8f, 2.2f).dp.toPx()
        } else {
            0.8.dp.toPx()
        }
        val angleRad = Math.toRadians((45.0 + optics.light))
        val dirX = cos(angleRad).toFloat()
        val dirY = sin(angleRad).toFloat()
        val reach = size.maxDimension * 0.58f
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val peakAlpha = (if (isDark) 0.44f else 0.80f) * rimAlpha * if (isFullRefraction) 1f else 0.72f
        val secondaryAlpha = peakAlpha * 0.32f * optics.hlBottom.toFloat().coerceIn(0.4f, 1.2f)
        drawOutline(
            outline = outline,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = secondaryAlpha),
                    Color.White.copy(alpha = peakAlpha),
                    Color.White.copy(alpha = secondaryAlpha),
                    Color.Transparent,
                ),
                start = center - Offset(dirX * reach, dirY * reach),
                end = center + Offset(dirX * reach, dirY * reach),
            ),
            style = Stroke(width = strokePx),
        )
    }
}
