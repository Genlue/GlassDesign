import GlassCore
import Observation
import SwiftUI
#if os(macOS)
import AppKit
#endif

/// Observable theme and localization store backed by Rust `glass-core` FFI.
@MainActor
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
    /// User-driven optics overrides (Optics Tuner / `setOptics`). These always win over runtime bundles
    /// and are never cleared by `applyRuntimeBundle(_:)`.
    public var surfaceOpticsOverrides: [FfiSurfaceKind: FfiGlassOptics] = [:]
    public var surfaceTierOverrides: [FfiSurfaceKind: FfiGlassTierSpec] = [:]
    private var runtimeOpticsOverrides: [FfiSurfaceKind: FfiGlassOptics] = [:]
    private var runtimeTierOverrides: [FfiSurfaceKind: FfiGlassTierSpec] = [:]
    public var runtimeLightColorOverrides: [String: Color] = [:]
    public var runtimeDarkColorOverrides: [String: Color] = [:]

    private var userCustomizedAccent: Bool = false
    private var preRuntimeAccentHex: String

    public init(
        themeMode: FfiThemeMode = .system,
        locale: FfiLocale = .zhCn,
        accentHex: String = GlassGeneratedTokens.defaultAccentHex,
        cornerSmooth: Bool = true
    ) {
        self.themeMode = themeMode
        self.locale = locale
        let initial = Self.normalizedAccentHex(accentHex) ?? GlassGeneratedTokens.defaultAccentHex
        self.accentHex = initial
        self.preRuntimeAccentHex = initial
        self.userCustomizedAccent = (initial.lowercased() != GlassGeneratedTokens.defaultAccentHex.lowercased())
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
            increasedContrast: increasedContrast,
            colorOverrides: isDark ? runtimeDarkColorOverrides : runtimeLightColorOverrides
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
        surfaceOpticsOverrides[surface] ?? runtimeOpticsOverrides[surface] ?? GlassOpticsEngine.optics(for: surface)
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
        surfaceTierOverrides[surface] ?? runtimeTierOverrides[surface] ?? GlassOpticsEngine.tier(for: surface)
    }

    public func cycleThemeMode() {
        themeMode = nextThemeMode(mode: themeMode)
    }

    public func setAccentHex(_ hex: String) {
        if let normalized = Self.normalizedAccentHex(hex) {
            accentHex = normalized
            preRuntimeAccentHex = normalized
            userCustomizedAccent = true
        }
    }

    /// Applies an active `GlassRuntimeResourceBundle` (colors, tiers, all 20 optics params, and default accent)
    /// to this theme without clobbering a user-customized `accentHex`, or restores embedded defaults when `bundle` is `nil`.
    public func applyRuntimeBundle(_ bundle: GlassRuntimeResourceBundle?) {
        var nextOptics: [FfiSurfaceKind: FfiGlassOptics] = [:]
        var nextTiers: [FfiSurfaceKind: FfiGlassTierSpec] = [:]
        var nextLightColors: [String: Color] = [:]
        var nextDarkColors: [String: Color] = [:]
        var nextAccent = accentHex

        if let bundle {
            if !userCustomizedAccent, let accent = bundle.accentDefault,
               let normalized = Self.normalizedAccentHex(accent) {
                nextAccent = normalized
            }
            for (k, raw) in bundle.lightColorOverrides {
                if let c = GlassResolvedColors.parseCssColor(raw) {
                    nextLightColors[k] = c
                }
            }
            for (k, raw) in bundle.darkColorOverrides {
                if let c = GlassResolvedColors.parseCssColor(raw) {
                    nextDarkColors[k] = c
                }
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
                        case "stroke_half", "strokeHalf": o.strokeHalf = v
                        case "stroke_feather", "strokeFeather": o.strokeFeather = v
                        case "stroke_alpha", "strokeAlpha": o.strokeAlpha = v
                        case "bloom": o.bloom = v
                        case "falloff": o.falloff = v
                        case "light": o.light = v
                        case "blur_k", "blurK": o.blurK = v
                        case "sheen": o.sheen = v
                        case "sheen_depth", "sheenDepth": o.sheenDepth = v
                        case "corner_gap", "cornerGap": o.cornerGap = v
                        case "dark_width", "darkWidth": o.darkWidth = v
                        case "dark_alpha", "darkAlpha": o.darkAlpha = v
                        case "hl_bottom", "hlBottom": o.hlBottom = v
                        case "corner_k", "cornerK": o.cornerK = v
                        default: break
                        }
                    }
                    nextOptics[surface] = GlassOpticsEngine.normalize(o)
                }
            }
            for tierOverride in bundle.tierOverrides {
                var base = GlassOpticsEngine.tier(for: tierOverride.surface)
                if let la = tierOverride.lightAlpha, la.isFinite { base.lightAlpha = min(max(la, 0), 1) }
                if let da = tierOverride.darkAlpha, da.isFinite { base.darkAlpha = min(max(da, 0), 1) }
                if let b = tierOverride.blur, b.isFinite { base.blur = min(max(b, 0), 64) }
                if let s = tierOverride.saturate, s.isFinite { base.saturate = min(max(s, 0.5), 3.0) }
                nextTiers[tierOverride.surface] = base
            }
        } else if !userCustomizedAccent {
            nextAccent = preRuntimeAccentHex
        }

        // Atomic snapshot assignment to prevent partial intermediate renders.
        // Only runtime-owned layers are replaced; user `setOptics` overrides remain intact.
        runtimeOpticsOverrides = nextOptics
        runtimeTierOverrides = nextTiers
        runtimeLightColorOverrides = nextLightColors
        runtimeDarkColorOverrides = nextDarkColors
        if accentHex != nextAccent {
            accentHex = nextAccent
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

// All mutable state on `GlassTheme` is protected by `@MainActor` isolation.
extension GlassTheme: @unchecked Sendable {}

private struct GlassThemeKey: EnvironmentKey {
    // Nonisolated EnvironmentKey requirement; MainActor init bridged once via assumeIsolated.
    // Only used as a fallback when a view is rendered outside `GlassThemeRoot`, which always injects a concrete instance.
    nonisolated static let defaultValue: GlassTheme = MainActor.assumeIsolated { GlassTheme() }
}

public extension EnvironmentValues {
    var glassTheme: GlassTheme {
        get { self[GlassThemeKey.self] }
        set { self[GlassThemeKey.self] = newValue }
    }
}

/// Synchronizes system color scheme, contrast settings, runtime resource state, and environment
/// (`\.glassTheme`, `\.glassResources`) into the whole descendant tree at the scene root.
public struct GlassThemeRoot<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast
    @Environment(\.glassResources) private var environmentResources
    private var theme: GlassTheme
    private let resources: GlassResourceManager?
    private let content: Content

    public init(theme: GlassTheme, resources: GlassResourceManager? = nil, @ViewBuilder content: () -> Content) {
        self.theme = theme
        self.resources = resources
        self.content = content()
    }

    public var body: some View {
        let resolvedResources = resources ?? environmentResources
        return content
            .environment(\.glassTheme, theme)
            .environment(\.glassResources, resolvedResources)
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
            .onChange(of: resolvedResources.revision, initial: true) { _, _ in
                theme.applyRuntimeBundle(resolvedResources.activeBundle)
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
    /// Wraps this view in a `GlassThemeRoot` synchronized with system appearance, contrast, and runtime resources.
    func glassThemeRoot(theme: GlassTheme, resources: GlassResourceManager? = nil) -> some View {
        GlassThemeRoot(theme: theme, resources: resources) {
            self
        }
    }
}
