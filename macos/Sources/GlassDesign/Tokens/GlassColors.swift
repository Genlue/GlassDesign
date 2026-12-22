import GlassCore
import SwiftUI

/// Resolved semantic color palette derived from Rust `glass-core` tokens and dynamic accent palette,
/// with optional runtime resource color overrides.
public struct GlassResolvedColors: Equatable {
    public let tokens: FfiColorTokens
    public let accentPalette: FfiAccentPalette
    public let isDark: Bool
    public let increasedContrast: Bool
    public let colorOverrides: [String: Color]

    public init(
        isDark: Bool,
        accentHex: String = GlassGeneratedTokens.defaultAccentHex,
        increasedContrast: Bool = false,
        colorOverrides: [String: Color] = [:]
    ) {
        self.isDark = isDark
        self.increasedContrast = increasedContrast
        self.tokens = GlassCoreBridge.colorTokens(isDark: isDark)
        let normalized = GlassColorEngine.normalizeHex(accentHex)
        self.accentPalette = GlassCoreBridge.accentPalette(hex: normalized, isDark: isDark)
        self.colorOverrides = colorOverrides
    }

    /// Parses `#RGB`, `#RRGGBB`, `#RRGGBBAA` (CSS RGBA order), or `rgb(...)` / `rgba(...)` into SwiftUI `Color`.
    public static func parseCssColor(_ raw: String) -> Color? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.hasPrefix("#") {
            let hex = String(trimmed.dropFirst())
            guard let val = UInt64(hex, radix: 16) else { return nil }
            switch hex.count {
            case 3:
                let r = Double((val >> 8) & 0xF) / 15.0
                let g = Double((val >> 4) & 0xF) / 15.0
                let b = Double(val & 0xF) / 15.0
                return Color(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
            case 6:
                let r = Double((val >> 16) & 0xFF) / 255.0
                let g = Double((val >> 8) & 0xFF) / 255.0
                let b = Double(val & 0xFF) / 255.0
                return Color(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
            case 8:
                let r = Double((val >> 24) & 0xFF) / 255.0
                let g = Double((val >> 16) & 0xFF) / 255.0
                let b = Double((val >> 8) & 0xFF) / 255.0
                let a = Double(val & 0xFF) / 255.0
                return Color(.sRGB, red: r, green: g, blue: b, opacity: a)
            default:
                return nil
            }
        }
        let lower = trimmed.lowercased()
        if (lower.hasPrefix("rgb(") || lower.hasPrefix("rgba(")) && lower.hasSuffix(")") {
            let inner = String(trimmed[trimmed.index(after: trimmed.firstIndex(of: "(")!)..<trimmed.index(before: trimmed.endIndex)])
            let parts = inner.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
            guard parts.count == 3 || parts.count == 4,
                  let r = Double(parts[0]),
                  let g = Double(parts[1]),
                  let b = Double(parts[2]) else {
                return nil
            }
            let a = parts.count == 4 ? (Double(parts[3]) ?? 1.0) : 1.0
            return Color(
                .sRGB,
                red: min(max(r / 255.0, 0), 1),
                green: min(max(g / 255.0, 0), 1),
                blue: min(max(b / 255.0, 0), 1),
                opacity: min(max(a, 0), 1)
            )
        }
        return nil
    }

    private func resolved(_ key: String, _ fallback: Color) -> Color {
        colorOverrides[key] ?? fallback
    }

    // MARK: - Surface Tokens

    public var glassBase: Color { resolved("glassRgb", tokens.glassRgb.swiftUIColor) }
    public var scrim: Color { resolved("scrim", tokens.scrim.swiftUIColor) }
    public var surfaceWindow: Color { resolved("surfaceWindow", tokens.surfaceWindow.swiftUIColor) }
    public var surfaceContent: Color { resolved("surfaceContent", tokens.surfaceContent.swiftUIColor) }
    public var surfaceElevated: Color { resolved("surfaceElevated", tokens.surfaceElevated.swiftUIColor) }
    public var surfaceSunken: Color { resolved("surfaceSunken", tokens.surfaceSunken.swiftUIColor) }
    public var surfaceCard: Color { resolved("surfaceCard", tokens.surfaceCard.swiftUIColor) }
    public var surfaceCardHover: Color { resolved("surfaceCardHover", tokens.surfaceCardHover.swiftUIColor) }
    public var surfaceWell: Color { resolved("surfaceWell", tokens.surfaceWell.swiftUIColor) }
    public var surfaceControl: Color { resolved("surfaceControl", tokens.surfaceControl.swiftUIColor) }
    public var surfaceControlHover: Color { resolved("surfaceControlHover", tokens.surfaceControlHover.swiftUIColor) }
    public var surfaceControlActive: Color { resolved("surfaceControlActive", tokens.surfaceControlActive.swiftUIColor) }
    public var surfaceControlSolid: Color { resolved("surfaceControlSolid", tokens.surfaceControlSolid.swiftUIColor) }
    public var surfaceSelection: Color { resolved("surfaceSelection", tokens.surfaceSelection.swiftUIColor) }
    public var surfaceSelectionStrong: Color { resolved("surfaceSelectionStrong", tokens.surfaceSelectionStrong.swiftUIColor) }
    public var surfaceHover: Color { resolved("surfaceHover", tokens.surfaceHover.swiftUIColor) }
    public var surfaceNavSelected: Color { resolved("surfaceNavSelected", tokens.surfaceNavSelected.swiftUIColor) }
    public var surfaceNavCard: Color { resolved("surfaceNavCard", tokens.surfaceNavCard.swiftUIColor) }
    public var surfaceNavCardHover: Color { resolved("surfaceNavCardHover", tokens.surfaceNavCardHover.swiftUIColor) }
    public var navRing: Color { resolved("navRing", tokens.navRing.swiftUIColor) }

    // MARK: - Text Tokens

    public var textPrimary: Color { resolved("textPrimary", tokens.textPrimary.swiftUIColor) }
    public var textSecondary: Color {
        if let override = colorOverrides["textSecondary"] { return override }
        return increasedContrast ? tokens.textPrimary.withAlpha(0.84).swiftUIColor : tokens.textSecondary.swiftUIColor
    }
    public var textTertiary: Color {
        if let override = colorOverrides["textTertiary"] { return override }
        return increasedContrast ? tokens.textPrimary.withAlpha(0.66).swiftUIColor : tokens.textTertiary.swiftUIColor
    }
    public var textQuaternary: Color { resolved("textQuaternary", tokens.textQuaternary.swiftUIColor) }
    public var textOnAccent: Color { resolved("textOnAccent", accentPalette.textOnAccent.swiftUIColor) }

    public var textGlass1: Color { resolved("textGlass1", tokens.textGlass1.swiftUIColor) }
    public var textGlass2: Color { resolved("textGlass2", tokens.textGlass2.swiftUIColor) }
    public var textGlass3: Color { resolved("textGlass3", tokens.textGlass3.swiftUIColor) }
    public var textGlass4: Color { resolved("textGlass4", tokens.textGlass4.swiftUIColor) }

    // MARK: - Hairline & Border Tokens

    public var line: Color {
        if let override = colorOverrides["line"] { return override }
        return increasedContrast ? tokens.lineStrong.swiftUIColor : tokens.line.swiftUIColor
    }
    public var lineSoft: Color {
        if let override = colorOverrides["lineSoft"] { return override }
        return increasedContrast ? tokens.line.swiftUIColor : tokens.lineSoft.swiftUIColor
    }
    public var lineStrong: Color {
        if let override = colorOverrides["lineStrong"] { return override }
        if increasedContrast {
            return isDark ? Color.white.opacity(0.32) : Color.black.opacity(0.28)
        }
        return tokens.lineStrong.swiftUIColor
    }
    public var lineHighlight: Color { resolved("lineHighlight", tokens.lineHighlight.swiftUIColor) }

    // MARK: - Accent & Semantic Tone Tokens

    public var accent: Color { resolved("accent", accentPalette.accent.swiftUIColor) }
    public var accentHover: Color { resolved("accentHover", accentPalette.accentHover.swiftUIColor) }
    public var accentSoft: Color { resolved("accentSoft", accentPalette.accentSoft.swiftUIColor) }
    public var accentRing: Color { resolved("accentRing", accentPalette.accentRing.swiftUIColor) }
    public var danger: Color { resolved("danger", tokens.danger.swiftUIColor) }
    public var dangerSoft: Color { resolved("dangerSoft", tokens.dangerSoft.swiftUIColor) }
    public var warning: Color { resolved("warning", tokens.warning.swiftUIColor) }
    public var success: Color { resolved("success", tokens.success.swiftUIColor) }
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
