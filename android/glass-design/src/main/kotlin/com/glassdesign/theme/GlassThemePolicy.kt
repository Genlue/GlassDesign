package com.glassdesign.theme

import android.os.Build
import com.glassdesign.ffi.FfiGlassEffects
import com.glassdesign.ffi.FfiLocale
import com.glassdesign.ffi.FfiThemeMode
import com.glassdesign.ffi.GlassCoreBridge

enum class ThemeMode {
    Light,
    Dark,
    System;

    fun toFfi(): FfiThemeMode = when (this) {
        Light -> FfiThemeMode.LIGHT
        Dark -> FfiThemeMode.DARK
        System -> FfiThemeMode.SYSTEM
    }

    fun next(): ThemeMode = when (GlassCoreBridge.cycleThemeMode(toFfi())) {
        FfiThemeMode.LIGHT -> Light
        FfiThemeMode.DARK -> Dark
        FfiThemeMode.SYSTEM -> System
    }
}

enum class GlassEffectsTier {
    Auto,
    Blur,
    Solid;

    fun toFfi(): FfiGlassEffects = when (this) {
        Auto -> FfiGlassEffects.AUTO
        Blur -> FfiGlassEffects.BLUR
        Solid -> FfiGlassEffects.SOLID
    }
}

enum class ResolvedGlassTier {
    /** Android 13+ (API 33+) with AGSL lens refraction, vibrancy, blur, and specular highlight. */
    FullRefraction,
    /** Android 12 (API 31-32) or explicit [GlassEffectsTier.Blur]: RenderEffect blur + vibrancy + coating. */
    BlurOnly,
    /** Android <= 11 (API <= 30), [GlassEffectsTier.Solid], or reduced transparency fallback. */
    SolidFallback,
}

/**
 * Pure resolution rule for progressive Liquid Glass degradation across Android API levels
 * and accessibility preferences.
 */
fun resolveGlassTier(
    effectsTier: GlassEffectsTier,
    sdkInt: Int = Build.VERSION.SDK_INT,
    reduceTransparency: Boolean = false,
): ResolvedGlassTier {
    if (reduceTransparency || effectsTier == GlassEffectsTier.Solid || sdkInt < Build.VERSION_CODES.S) {
        return ResolvedGlassTier.SolidFallback
    }
    if (effectsTier == GlassEffectsTier.Blur || sdkInt < Build.VERSION_CODES.TIRAMISU) {
        return ResolvedGlassTier.BlurOnly
    }
    return ResolvedGlassTier.FullRefraction
}

enum class GlassLocale {
    ZhCn,
    En;

    fun toFfi(): FfiLocale = when (this) {
        ZhCn -> FfiLocale.ZH_CN
        En -> FfiLocale.EN
    }
}
