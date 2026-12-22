import GlassCore
import Observation
import SwiftUI
#if os(macOS)
import AppKit
#endif

/// Observable theme and localization store backed by Rust `glass-core` FFI.
@Observable
public final class GlassTheme {
    public var themeMode: FfiThemeMode = .system
    public var systemIsDark: Bool = GlassTheme.detectSystemIsDark()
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

    /// Reads the actual macOS system appearance independent of any app/window override.
    public static func detectSystemIsDark() -> Bool {
        #if os(macOS)
        return UserDefaults.standard.string(forKey: "AppleInterfaceStyle") == "Dark"
        #else
        return false
        #endif
    }

    /// Resolved appearance taking explicit mode and system appearance into account.
    public var isDark: Bool {
        switch themeMode {
        case .light: return false
        case .dark: return true
        case .system: return systemIsDark
        }
    }

    /// Explicit preferred scheme (`nil` when `.system`).
    public var preferredColorScheme: ColorScheme? {
        switch themeMode {
        case .light: return .light
        case .dark: return .dark
        case .system: return nil
        }
    }

    /// Concrete resolved color scheme (`.light` or `.dark`), avoiding macOS SwiftUI's
    /// bug where transitioning `.preferredColorScheme(.dark)` → `.preferredColorScheme(nil)`
    /// leaves AppKit-backed sidebar/toolbar/inspector chrome stuck in dark appearance.
    public var resolvedColorScheme: ColorScheme {
        isDark ? .dark : .light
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

    /// Applies an active `GlassRuntimeResourceBundle` (accent & optics overrides) to this theme,
    /// or restores embedded defaults when `bundle` is `nil` (rollback / offline fallback).
    public func applyRuntimeBundle(_ bundle: GlassRuntimeResourceBundle?) {
        guard let bundle else {
            resetOptics()
            accentHex = GlassGeneratedTokens.defaultAccentHex
            return
        }
        if let accent = bundle.accentDefault {
            setAccentHex(accent)
        }
        if !bundle.opticsOverrides.isEmpty {
            let surfaces: [FfiSurfaceKind] = [.chrome, .panel, .capsule, .dock, .menu, .toast, .sheet, .thumb]
            for surface in surfaces {
                var o = GlassOpticsEngine.optics(for: surface)
                for (k, v) in bundle.opticsOverrides where v.isFinite {
                    switch k {
                    case "band": o.band = v
                    case "amount": o.amount = v
                    case "depth": o.depth = v
                    case "dispersion": o.dispersion = v
                    case "vibrancy": o.vibrancy = v
                    case "coating": o.coating = v
                    case "bloom": o.bloom = v
                    case "blur_k", "blurK": o.blurK = v
                    case "corner_k", "cornerK": o.cornerK = v
                    default: break
                    }
                }
                setOptics(o, for: surface)
            }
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
            .preferredColorScheme(theme.resolvedColorScheme)
            .tint(theme.colors.accent)
            .accentColor(theme.colors.accent)
            .onAppear {
                syncEnvironment()
                applyPlatformAppearance()
            }
            .onChange(of: theme.themeMode) { _, _ in
                syncSystemAppearance()
                applyPlatformAppearance()
            }
            .onChange(of: colorScheme) { _, _ in
                syncEnvironment()
            }
            .onChange(of: colorSchemeContrast) { _, _ in
                syncEnvironment()
            }
            #if os(macOS)
            .onReceive(
                DistributedNotificationCenter.default().publisher(
                    for: Notification.Name("AppleInterfaceThemeChangedNotification")
                )
            ) { _ in
                syncSystemAppearance()
                applyPlatformAppearance()
            }
            #endif
    }

    private func syncSystemAppearance() {
        #if os(macOS)
        let isDarkNow = GlassTheme.detectSystemIsDark()
        #else
        let isDarkNow = (colorScheme == .dark)
        #endif
        if theme.systemIsDark != isDarkNow {
            theme.systemIsDark = isDarkNow
        }
    }

    private func syncEnvironment() {
        #if os(macOS)
        syncSystemAppearance()
        #else
        if theme.themeMode == .system {
            let isDarkNow = (colorScheme == .dark)
            if theme.systemIsDark != isDarkNow {
                theme.systemIsDark = isDarkNow
            }
        }
        #endif
        let highContrast = (colorSchemeContrast == .increased)
        if theme.increasedContrast != highContrast {
            theme.increasedContrast = highContrast
        }
    }

    private func applyPlatformAppearance() {
        #if os(macOS)
        let target: NSAppearance? = switch theme.themeMode {
        case .light: NSAppearance(named: .aqua)
        case .dark: NSAppearance(named: .darkAqua)
        case .system: nil
        }
        if let app = NSApp {
            app.appearance = target
            for window in app.windows {
                window.appearance = target
            }
        }
        #endif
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
