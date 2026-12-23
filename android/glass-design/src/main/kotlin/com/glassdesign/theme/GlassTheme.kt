package com.glassdesign.theme

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.glassdesign.ffi.FfiGlassOptics
import com.glassdesign.ffi.FfiGlassTierSpec
import com.glassdesign.ffi.FfiLocale
import com.glassdesign.ffi.FfiRgba
import com.glassdesign.ffi.FfiStrings
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.tokens.GlassGeneratedTokens
import com.kyant.backdrop.Backdrop

@Immutable
data class GlassAccentPreset(
    val id: String,
    val name: String,
    val nameZh: String,
    val hex: String,
    val color: Color,
)

@Immutable
data class GlassColors(
    val isDark: Boolean,
    val glassRgb: Color,
    val scrim: Color,
    val surfaceWindow: Color,
    val surfaceContent: Color,
    val surfaceElevated: Color,
    val surfaceSunken: Color,
    val surfaceCard: Color,
    val surfaceCardHover: Color,
    val surfaceWell: Color,
    val surfaceControl: Color,
    val surfaceControlHover: Color,
    val surfaceControlActive: Color,
    val surfaceControlSolid: Color,
    val surfaceSelection: Color,
    val surfaceSelectionStrong: Color,
    val surfaceHover: Color,
    val surfaceNavSelected: Color,
    val surfaceNavCard: Color,
    val surfaceNavCardHover: Color,
    val navRing: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textQuaternary: Color,
    val textOnAccent: Color,
    val textGlass1: Color,
    val textGlass2: Color,
    val textGlass3: Color,
    val textGlass4: Color,
    val line: Color,
    val lineSoft: Color,
    val lineStrong: Color,
    val lineHighlight: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val accentRing: Color,
    val danger: Color,
    val dangerSoft: Color,
    val warning: Color,
    val success: Color,
    val wallpaperStops: List<Color>,
)

@Immutable
data class GlassOpticsRegistry(
    val surfaces: Map<SurfaceKind, FfiGlassOptics> = defaultSurfaces(),
    val globalWeight: Float = 1.0f,
    val shadowMultiplier: Float = 1.0f,
    val iconStrokeWidth: Float = GlassGeneratedTokens.Metrics.ICON_STROKE_WIDTH,
    val topVeilHeight: Dp = 64.dp,
    val glassIntensity: Float = 1.0f,
    val cornerTrackSmooth: Boolean = true,
    val tiers: Map<SurfaceKind, FfiGlassTierSpec> = defaultTiers(),
    /** Global liquid-glass transparency: `0f` = most tinted/opaque, `1f` = ultra-clear. Default `0.55`. */
    val transparency: Float = 0.55f,
) {
    fun opticsFor(surface: SurfaceKind): FfiGlassOptics =
        surfaces[surface] ?: GlassCoreBridge.opticsForSurface(surface.toFfi())

    fun tierFor(surface: SurfaceKind): FfiGlassTierSpec =
        tiers[surface] ?: GlassCoreBridge.tierForSurface(surface.toFfi())

    fun withSurfaceOptics(surface: SurfaceKind, optics: FfiGlassOptics): GlassOpticsRegistry {
        val normalized = GlassCoreBridge.normalizeOptics(optics)
        return copy(surfaces = surfaces + (surface to normalized))
    }

    companion object {
        private val cachedDefault: GlassOpticsRegistry by lazy {
            GlassOpticsRegistry(surfaces = defaultSurfaces(), tiers = defaultTiers())
        }

        fun defaultSurfaces(): Map<SurfaceKind, FfiGlassOptics> =
            SurfaceKind.entries.associateWith { GlassCoreBridge.opticsForSurface(it.toFfi()) }

        fun defaultTiers(): Map<SurfaceKind, FfiGlassTierSpec> =
            SurfaceKind.entries.associateWith { GlassCoreBridge.tierForSurface(it.toFfi()) }

        fun default(): GlassOpticsRegistry = cachedDefault
    }
}

@Immutable
data class GlassStrings(
    val raw: FfiStrings,
) {
    fun fill(template: String, vararg pairs: Pair<String, String>): String =
        GlassCoreBridge.fill(template, *pairs)
}

private fun FfiRgba.toComposeColor(): Color = Color(
    red = r.toInt(),
    green = g.toInt(),
    blue = b.toInt(),
    alpha = (a.coerceIn(0.0, 1.0) * 255.0).toInt(),
)

fun buildGlassColors(isDark: Boolean, accentHex: String): GlassColors {
    val tokens = GlassCoreBridge.colorTokens(isDark)
    val palette = GlassCoreBridge.deriveAccentPalette(accentHex, isDark)
    val accentColor = palette.accent.toComposeColor()
    val baseStops = if (isDark) {
        listOf(Color(0xFF141518), Color(0xFF17181C), Color(0xFF131417))
    } else {
        listOf(Color(0xFFF6F7F9), Color(0xFFF9FAFC), Color(0xFFF4F5F8))
    }
    val tintStrength = if (isDark) 0.028f else 0.018f
    val wallpaperStops = listOf(
        lerp(baseStops[0], accentColor, tintStrength),
        lerp(baseStops[1], accentColor, tintStrength * 0.35f),
        lerp(baseStops[2], accentColor, tintStrength * 0.55f),
    )
    return GlassColors(
        isDark = isDark,
        glassRgb = Color(
            red = tokens.glassRgb.r.toInt(),
            green = tokens.glassRgb.g.toInt(),
            blue = tokens.glassRgb.b.toInt(),
        ),
        scrim = tokens.scrim.toComposeColor(),
        surfaceWindow = tokens.surfaceWindow.toComposeColor(),
        surfaceContent = tokens.surfaceContent.toComposeColor(),
        surfaceElevated = tokens.surfaceElevated.toComposeColor(),
        surfaceSunken = tokens.surfaceSunken.toComposeColor(),
        surfaceCard = tokens.surfaceCard.toComposeColor(),
        surfaceCardHover = tokens.surfaceCardHover.toComposeColor(),
        surfaceWell = tokens.surfaceWell.toComposeColor(),
        surfaceControl = tokens.surfaceControl.toComposeColor(),
        surfaceControlHover = tokens.surfaceControlHover.toComposeColor(),
        surfaceControlActive = tokens.surfaceControlActive.toComposeColor(),
        surfaceControlSolid = tokens.surfaceControlSolid.toComposeColor(),
        surfaceSelection = tokens.surfaceSelection.toComposeColor(),
        surfaceSelectionStrong = tokens.surfaceSelectionStrong.toComposeColor(),
        surfaceHover = tokens.surfaceHover.toComposeColor(),
        surfaceNavSelected = tokens.surfaceNavSelected.toComposeColor(),
        surfaceNavCard = tokens.surfaceNavCard.toComposeColor(),
        surfaceNavCardHover = tokens.surfaceNavCardHover.toComposeColor(),
        navRing = tokens.navRing.toComposeColor(),
        textPrimary = tokens.textPrimary.toComposeColor(),
        textSecondary = tokens.textSecondary.toComposeColor(),
        textTertiary = tokens.textTertiary.toComposeColor(),
        textQuaternary = tokens.textQuaternary.toComposeColor(),
        textOnAccent = Color(
            red = palette.textOnAccent.r.toInt(),
            green = palette.textOnAccent.g.toInt(),
            blue = palette.textOnAccent.b.toInt(),
        ),
        textGlass1 = tokens.textGlass1.toComposeColor(),
        textGlass2 = tokens.textGlass2.toComposeColor(),
        textGlass3 = tokens.textGlass3.toComposeColor(),
        textGlass4 = tokens.textGlass4.toComposeColor(),
        line = tokens.line.toComposeColor(),
        lineSoft = tokens.lineSoft.toComposeColor(),
        lineStrong = tokens.lineStrong.toComposeColor(),
        lineHighlight = tokens.lineHighlight.toComposeColor(),
        accent = accentColor,
        accentHover = palette.accentHover.toComposeColor(),
        accentSoft = palette.accentSoft.toComposeColor(),
        accentRing = palette.accentRing.toComposeColor(),
        danger = tokens.danger.toComposeColor(),
        dangerSoft = tokens.dangerSoft.toComposeColor(),
        warning = tokens.warning.toComposeColor(),
        success = tokens.success.toComposeColor(),
        wallpaperStops = wallpaperStops,
    )
}

fun glassAccentPresets(): List<GlassAccentPreset> =
    GlassCoreBridge.accentPresetsList().map { preset ->
        val parsed = GlassCoreBridge.parseHexColor(preset.hex)
        val color = parsed?.toComposeColor() ?: Color(0xFF0A84FF)
        GlassAccentPreset(
            id = preset.id,
            name = preset.name,
            nameZh = preset.nameZh,
            hex = preset.hex,
            color = color,
        )
    }

val LocalGlassColors = compositionLocalOf { buildGlassColors(isDark = false, accentHex = GlassGeneratedTokens.DEFAULT_ACCENT_HEX) }
val LocalGlassOpticsRegistry = compositionLocalOf { GlassOpticsRegistry.default() }
val LocalGlassStrings = compositionLocalOf { GlassStrings(GlassCoreBridge.strings(FfiLocale.ZH_CN)) }
val LocalGlassEffectsTier = compositionLocalOf { GlassEffectsTier.Auto }
val LocalResolvedGlassTier = compositionLocalOf { ResolvedGlassTier.FullRefraction }
val LocalThemeMode = compositionLocalOf { ThemeMode.System }
val LocalIsDarkTheme = compositionLocalOf { false }
val LocalGlassLocale = compositionLocalOf { GlassLocale.ZhCn }
val LocalAccentHex = compositionLocalOf { GlassGeneratedTokens.DEFAULT_ACCENT_HEX }
val LocalGlassBackdrop = compositionLocalOf<Backdrop?> { null }

object GlassTheme {
    val colors: GlassColors
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassColors.current

    val optics: GlassOpticsRegistry
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassOpticsRegistry.current

    val strings: GlassStrings
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassStrings.current

    val effectsTier: GlassEffectsTier
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassEffectsTier.current

    val resolvedTier: ResolvedGlassTier
        @Composable
        @ReadOnlyComposable
        get() = LocalResolvedGlassTier.current

    val themeMode: ThemeMode
        @Composable
        @ReadOnlyComposable
        get() = LocalThemeMode.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsDarkTheme.current

    val locale: GlassLocale
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassLocale.current

    val accentHex: String
        @Composable
        @ReadOnlyComposable
        get() = LocalAccentHex.current

    val backdrop: Backdrop?
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassBackdrop.current

    val resources: GlassResourceManager
        @Composable
        @ReadOnlyComposable
        get() = LocalGlassResources.current
}

@Composable
private fun rememberSystemReduceTransparency(): Boolean {
    val rawContext = LocalContext.current
    val context = rawContext.applicationContext ?: rawContext
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val state = androidx.compose.runtime.produceState(
        initialValue = isSystemReduceTransparency(context),
        context,
        configuration,
    ) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = isSystemReduceTransparency(context)
            }
        }
        context.contentResolver.registerContentObserver(Settings.Global.CONTENT_URI, true, observer)
        context.contentResolver.registerContentObserver(Settings.Secure.CONTENT_URI, true, observer)
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }
    return state.value
}

@Composable
fun rememberSystemReduceMotion(): Boolean {
    val rawContext = LocalContext.current
    val context = rawContext.applicationContext ?: rawContext
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val state = androidx.compose.runtime.produceState(
        initialValue = isSystemAnimatorScaleZero(context),
        context,
        configuration,
    ) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = isSystemAnimatorScaleZero(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            true,
            observer,
        )
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }
    return state.value
}

private fun isSystemAnimatorScaleZero(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

private fun isSystemReduceTransparency(context: Context): Boolean {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            (uiMode?.contrast ?: 0f) >= 0.5f
        } else {
            Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) != 0
        }
    }.getOrDefault(false)
}

private fun isVisuallyHealthyColors(colors: GlassColors): Boolean {
    fun lum(c: Color): Double {
        fun lin(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else Math.pow((d + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }
    if (colors.textPrimary.alpha < 0.35f) return false
    val l1 = lum(colors.textPrimary)
    val l2 = lum(colors.surfaceWindow)
    val contrast = (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    return contrast >= 1.6
}

private fun glassTypography(colors: GlassColors): Typography = Typography(
    displayLarge = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs34,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.022).em,
        color = colors.textPrimary,
    ),
    headlineMedium = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs22,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.014).em,
        color = colors.textPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs17,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.01).em,
        color = colors.textPrimary,
    ),
    bodyLarge = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs15,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.004).em,
        color = colors.textPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs13,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.004).em,
        color = colors.textSecondary,
    ),
    labelMedium = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs12,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.006.em,
        color = colors.textSecondary,
    ),
    labelSmall = TextStyle(
        fontSize = GlassGeneratedTokens.Typography.fs11,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.02.em,
        color = colors.textTertiary,
    ),
)

@Composable
fun GlassTheme(
    themeMode: ThemeMode = ThemeMode.System,
    accentHex: String? = null,
    effectsTier: GlassEffectsTier = GlassEffectsTier.Auto,
    locale: GlassLocale = GlassLocale.ZhCn,
    opticsRegistry: GlassOpticsRegistry = GlassOpticsRegistry.default(),
    reduceTransparency: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> systemDark
    }
    val systemReduced = rememberSystemReduceTransparency()
    val resolvedTier = remember(effectsTier, reduceTransparency, systemReduced) {
        resolveGlassTier(
            effectsTier = effectsTier,
            sdkInt = Build.VERSION.SDK_INT,
            reduceTransparency = reduceTransparency || systemReduced,
        )
    }

    val resources = LocalGlassResources.current
    val activeBundle = resources.activeBundle
    // Only apply bundle's default accent when the caller did not specify an explicit accentHex.
    val effectiveAccentHex = accentHex
        ?: activeBundle?.accentDefault
        ?: GlassGeneratedTokens.DEFAULT_ACCENT_HEX
    val colors = remember(isDark, effectiveAccentHex, activeBundle) {
        applyRuntimeColorOverrides(buildGlassColors(isDark, effectiveAccentHex), activeBundle, isDark)
    }

    // Runtime resource staging health probe + auto-confirmation window: a newly activated bundle
    // stays in pendingConfirmation until either critical legibility checks fail (immediate rollback)
    // or 8s of live composition complete without failure (auto-confirmed).
    androidx.compose.runtime.LaunchedEffect(activeBundle, isDark) {
        if (activeBundle != null && resources.pendingConfirmation) {
            if (!isVisuallyHealthyColors(colors)) {
                resources.failActiveBundleImmediate()
            } else {
                kotlinx.coroutines.delay(8_000L)
                resources.confirmActiveBundle()
            }
        }
    }
    val effectiveOpticsRegistry = remember(opticsRegistry, activeBundle) {
        applyRuntimeOpticsAndTierOverrides(opticsRegistry, activeBundle)
    }
    val strings = remember(locale) { GlassStrings(GlassCoreBridge.strings(locale.toFfi())) }

    val materialScheme = remember(colors) {
        if (colors.isDark) {
            darkColorScheme(
                primary = colors.accent,
                onPrimary = colors.textOnAccent,
                background = colors.surfaceWindow,
                onBackground = colors.textPrimary,
                surface = colors.surfaceContent,
                onSurface = colors.textPrimary,
                surfaceVariant = colors.surfaceCard,
                onSurfaceVariant = colors.textSecondary,
                error = colors.danger,
                outline = colors.line,
            )
        } else {
            lightColorScheme(
                primary = colors.accent,
                onPrimary = colors.textOnAccent,
                background = colors.surfaceWindow,
                onBackground = colors.textPrimary,
                surface = colors.surfaceContent,
                onSurface = colors.textPrimary,
                surfaceVariant = colors.surfaceCard,
                onSurfaceVariant = colors.textSecondary,
                error = colors.danger,
                outline = colors.line,
            )
        }
    }

    CompositionLocalProvider(
        LocalGlassColors provides colors,
        LocalGlassOpticsRegistry provides effectiveOpticsRegistry,
        LocalGlassStrings provides strings,
        LocalGlassEffectsTier provides effectsTier,
        LocalResolvedGlassTier provides resolvedTier,
        LocalThemeMode provides themeMode,
        LocalIsDarkTheme provides isDark,
        LocalGlassLocale provides locale,
        LocalAccentHex provides effectiveAccentHex,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = glassTypography(colors),
        ) {
            // Disable Material's default rectangular press ripple globally so circular/capsule
            // glass controls never show square or rectangular press imprints.
            CompositionLocalProvider(LocalIndication provides NoOpIndication) {
                content()
            }
        }
    }
}

private object NoOpIndication : IndicationNodeFactory {
    private class EmptyNode : Modifier.Node()
    override fun create(interactionSource: InteractionSource): DelegatableNode = EmptyNode()
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = 0
}
