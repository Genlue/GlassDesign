import GlassCore
import SwiftUI

/// Resolved semantic color palette derived from Rust `glass-core` tokens and dynamic accent palette.
public struct GlassResolvedColors: Equatable {
    public let tokens: FfiColorTokens
    public let accentPalette: FfiAccentPalette
    public let isDark: Bool
    public let increasedContrast: Bool

    public init(
        isDark: Bool,
        accentHex: String = GlassGeneratedTokens.defaultAccentHex,
        increasedContrast: Bool = false
    ) {
        self.isDark = isDark
        self.increasedContrast = increasedContrast
        self.tokens = GlassCoreBridge.colorTokens(isDark: isDark)
        let normalized = GlassColorEngine.normalizeHex(accentHex)
        self.accentPalette = GlassCoreBridge.accentPalette(hex: normalized, isDark: isDark)
    }

    // MARK: - Surface Tokens

    public var glassBase: Color { tokens.glassRgb.swiftUIColor }
    public var scrim: Color { tokens.scrim.swiftUIColor }
    public var surfaceWindow: Color { tokens.surfaceWindow.swiftUIColor }
    public var surfaceContent: Color { tokens.surfaceContent.swiftUIColor }
    public var surfaceElevated: Color { tokens.surfaceElevated.swiftUIColor }
    public var surfaceSunken: Color { tokens.surfaceSunken.swiftUIColor }
    public var surfaceCard: Color { tokens.surfaceCard.swiftUIColor }
    public var surfaceCardHover: Color { tokens.surfaceCardHover.swiftUIColor }
    public var surfaceWell: Color { tokens.surfaceWell.swiftUIColor }
    public var surfaceControl: Color { tokens.surfaceControl.swiftUIColor }
    public var surfaceControlHover: Color { tokens.surfaceControlHover.swiftUIColor }
    public var surfaceControlActive: Color { tokens.surfaceControlActive.swiftUIColor }
    public var surfaceControlSolid: Color { tokens.surfaceControlSolid.swiftUIColor }
    public var surfaceSelection: Color { tokens.surfaceSelection.swiftUIColor }
    public var surfaceSelectionStrong: Color { tokens.surfaceSelectionStrong.swiftUIColor }
    public var surfaceHover: Color { tokens.surfaceHover.swiftUIColor }
    public var surfaceNavSelected: Color { tokens.surfaceNavSelected.swiftUIColor }
    public var surfaceNavCard: Color { tokens.surfaceNavCard.swiftUIColor }
    public var surfaceNavCardHover: Color { tokens.surfaceNavCardHover.swiftUIColor }
    public var navRing: Color { tokens.navRing.swiftUIColor }

    // MARK: - Text Tokens

    public var textPrimary: Color { tokens.textPrimary.swiftUIColor }
    public var textSecondary: Color {
        increasedContrast ? tokens.textPrimary.withAlpha(0.84).swiftUIColor : tokens.textSecondary.swiftUIColor
    }
    public var textTertiary: Color {
        increasedContrast ? tokens.textPrimary.withAlpha(0.66).swiftUIColor : tokens.textTertiary.swiftUIColor
    }
    public var textQuaternary: Color { tokens.textQuaternary.swiftUIColor }
    public var textOnAccent: Color { accentPalette.textOnAccent.swiftUIColor }

    public var textGlass1: Color { tokens.textGlass1.swiftUIColor }
    public var textGlass2: Color { tokens.textGlass2.swiftUIColor }
    public var textGlass3: Color { tokens.textGlass3.swiftUIColor }
    public var textGlass4: Color { tokens.textGlass4.swiftUIColor }

    // MARK: - Hairline & Border Tokens

    public var line: Color {
        increasedContrast ? tokens.lineStrong.swiftUIColor : tokens.line.swiftUIColor
    }
    public var lineSoft: Color {
        increasedContrast ? tokens.line.swiftUIColor : tokens.lineSoft.swiftUIColor
    }
    public var lineStrong: Color {
        if increasedContrast {
            return isDark ? Color.white.opacity(0.32) : Color.black.opacity(0.28)
        }
        return tokens.lineStrong.swiftUIColor
    }
    public var lineHighlight: Color { tokens.lineHighlight.swiftUIColor }

    // MARK: - Accent & Semantic Tone Tokens

    public var accent: Color { accentPalette.accent.swiftUIColor }
    public var accentHover: Color { accentPalette.accentHover.swiftUIColor }
    public var accentSoft: Color { accentPalette.accentSoft.swiftUIColor }
    public var accentRing: Color { accentPalette.accentRing.swiftUIColor }
    public var danger: Color { tokens.danger.swiftUIColor }
    public var dangerSoft: Color { tokens.dangerSoft.swiftUIColor }
    public var warning: Color { tokens.warning.swiftUIColor }
    public var success: Color { tokens.success.swiftUIColor }
}

/// Semantic tone used across inline messages, toasts, and status indicators.
public enum GlassTone: String, CaseIterable, Hashable, Sendable {
    case info
    case success
    case warning
    case danger

    public func color(in colors: GlassResolvedColors) -> Color {
        switch self {
        case .info: return colors.accent
        case .success: return colors.success
        case .warning: return colors.warning
        case .danger: return colors.danger
        }
    }

    public func softBackground(in colors: GlassResolvedColors) -> Color {
        switch self {
        case .info: return colors.accentSoft
        case .success: return colors.success.opacity(colors.isDark ? 0.18 : 0.12)
        case .warning: return colors.warning.opacity(colors.isDark ? 0.18 : 0.12)
        case .danger: return colors.dangerSoft
        }
    }

    public var iconKey: String {
        switch self {
        case .info: return GlassGeneratedTokens.IconKey.info
        case .success: return GlassGeneratedTokens.IconKey.circleCheck
        case .warning: return GlassGeneratedTokens.IconKey.triangleAlert
        case .danger: return GlassGeneratedTokens.IconKey.xCircle
        }
    }
}

public extension FfiSwatchPreset {
    func localizedTitle(for locale: FfiLocale) -> String {
        switch locale {
        case .zhCn: return nameZh
        case .en: return name
        }
    }

    var swiftUIColor: Color {
        GlassColorEngine.parseHex(hex)?.swiftUIColor ?? Color.accentColor
    }
}
