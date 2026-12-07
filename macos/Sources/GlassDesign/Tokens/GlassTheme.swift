import GlassCore
import Observation
import SwiftUI

/// Observable theme and localization store backed by Rust `glass-core` FFI.
@Observable
public final class GlassTheme {
    public var themeMode: FfiThemeMode = .system
    public var systemIsDark: Bool = false
    public var accentHex: String = GlassGeneratedTokens.defaultAccentHex
    public var locale: FfiLocale = .zhCn
    public var cornerSmooth: Bool = true
    public var increasedContrast: Bool = false

    /// Live optical parameters for the Gallery Optics Tuner and custom surfaces.
    public var glassIntensity: Double = 1.0
    public var shadowMultiplier: Double = 1.0
    public var iconStrokeWidth: CGFloat = GlassMetrics.iconStrokeWidth
    public var topVeilHeight: CGFloat = 64.0
    public var surfaceOpticsOverrides: [FfiSurfaceKind: FfiGlassOptics] = [:]

    public init(
        themeMode: FfiThemeMode = .system,
        locale: FfiLocale = .zhCn,
        accentHex: String = GlassGeneratedTokens.defaultAccentHex,
        cornerSmooth: Bool = true
    ) {
        self.themeMode = themeMode
        self.locale = locale
        self.accentHex = Self.normalizedAccentHex(accentHex) ?? GlassGeneratedTokens.defaultAccentHex
        self.cornerSmooth = cornerSmooth
    }

    /// Resolved appearance taking explicit mode and system appearance into account.
    public var isDark: Bool {
        switch themeMode {
        case .light: return false
        case .dark: return true
        case .system: return systemIsDark
        }
    }

    public var preferredColorScheme: ColorScheme? {
        switch themeMode {
        case .light: return .light
        case .dark: return .dark
        case .system: return nil
        }
    }

    public var colors: GlassResolvedColors {
        GlassResolvedColors(
            isDark: isDark,
            accentHex: accentHex,
            increasedContrast: increasedContrast
        )
    }

    public var strings: FfiStrings {
        GlassLocalization.strings(for: locale)
    }

    public var radii: GlassRadii {
        GlassRadii(smooth: cornerSmooth)
    }

    public var accentPresets: [FfiSwatchPreset] {
        GlassCoreBridge.presets()
    }

    public func optics(for surface: FfiSurfaceKind) -> FfiGlassOptics {
        surfaceOpticsOverrides[surface] ?? GlassOpticsEngine.optics(for: surface)
    }

    public func setOptics(_ optics: FfiGlassOptics, for surface: FfiSurfaceKind) {
        surfaceOpticsOverrides[surface] = GlassOpticsEngine.normalize(optics)
    }

    public func resetOptics(for surface: FfiSurfaceKind? = nil) {
        if let surface {
            surfaceOpticsOverrides.removeValue(forKey: surface)
        } else {
            surfaceOpticsOverrides.removeAll()
        }
    }

    public func tier(for surface: FfiSurfaceKind) -> FfiGlassTierSpec {
        GlassOpticsEngine.tier(for: surface)
    }

    public func cycleThemeMode() {
        themeMode = nextThemeMode(mode: themeMode)
    }

    public func setAccentHex(_ hex: String) {
        if let normalized = Self.normalizedAccentHex(hex) {
            accentHex = normalized
        }
    }

    private static func normalizedAccentHex(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let prefixed = trimmed.hasPrefix("#") ? trimmed : "#\(trimmed)"
        guard GlassColorEngine.parseHex(prefixed) != nil else { return nil }
        return GlassColorEngine.normalizeHex(prefixed)
    }

    public func themeLabel(for mode: FfiThemeMode) -> String {
        let s = strings
        switch mode {
        case .light: return s.themeLight
        case .dark: return s.themeDark
        case .system: return s.themeSystem
        }
    }
}

private struct GlassThemeKey: EnvironmentKey {
    static let defaultValue = GlassTheme()
}

public extension EnvironmentValues {
    var glassTheme: GlassTheme {
        get { self[GlassThemeKey.self] }
        set { self[GlassThemeKey.self] = newValue }
    }
}

/// Synchronizes system color scheme and contrast settings into `GlassTheme` at the scene root.
public struct GlassThemeRoot<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast
    private var theme: GlassTheme
    private let content: Content

    public init(theme: GlassTheme, @ViewBuilder content: () -> Content) {
        self.theme = theme
        self.content = content()
    }

    public var body: some View {
        content
            .environment(\.glassTheme, theme)
            .preferredColorScheme(theme.preferredColorScheme)
            .tint(theme.colors.accent)
            .onAppear {
                syncEnvironment()
            }
            .onChange(of: colorScheme) { _, _ in
                syncEnvironment()
            }
            .onChange(of: colorSchemeContrast) { _, _ in
                syncEnvironment()
            }
    }

    private func syncEnvironment() {
        let isDarkNow = (colorScheme == .dark)
        if theme.systemIsDark != isDarkNow {
            theme.systemIsDark = isDarkNow
        }
        let highContrast = (colorSchemeContrast == .increased)
        if theme.increasedContrast != highContrast {
            theme.increasedContrast = highContrast
        }
    }
}

public extension View {
    /// Wraps this view in a `GlassThemeRoot` synchronized with system appearance and contrast.
    func glassThemeRoot(theme: GlassTheme) -> some View {
        GlassThemeRoot(theme: theme) {
            self
        }
    }
}
