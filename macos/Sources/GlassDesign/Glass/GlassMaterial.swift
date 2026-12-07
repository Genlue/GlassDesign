import GlassCore
import SwiftUI

/// Scroll-edge separation style between scrolling content and pinned chrome/toolbars.
public enum GlassScrollEdgeStyle: Sendable, Hashable {
    case automatic
    case hard
    case soft
}

public extension View {
    /// Applies restrained Liquid Glass material to compact controls, toolbars, capsules,
    /// popovers, menus, sheets, and floating utilities.
    ///
    /// Never apply this to primary reading regions, dense tables, lists, forms, or an entire app shell.
    func glassSurface<S: Shape>(
        _ kind: FfiSurfaceKind = .panel,
        in shape: S,
        tint: Color? = nil,
        interactive: Bool = false,
        shadowEnabled: Bool = true
    ) -> some View {
        modifier(
            GlassSurfaceModifier(
                kind: kind,
                shape: shape,
                tint: tint,
                interactive: interactive,
                shadowEnabled: shadowEnabled
            )
        )
    }

    /// Convenience rounded-rectangle Liquid Glass surface using `GlassTheme.radii`.
    func glassSurface(
        _ kind: FfiSurfaceKind = .panel,
        cornerRadius: CGFloat,
        tint: Color? = nil,
        interactive: Bool = false,
        shadowEnabled: Bool = true
    ) -> some View {
        glassSurface(
            kind,
            in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous),
            tint: tint,
            interactive: interactive,
            shadowEnabled: shadowEnabled
        )
    }

    /// Associates a Liquid Glass morph identity within `GlassEffectGroup` on macOS 26+,
    /// falling back to `matchedGeometryEffect` on macOS 14–15.
    @ViewBuilder
    func glassMorphID<ID: Hashable & Sendable>(_ id: ID, in namespace: Namespace.ID) -> some View {
        if #available(macOS 26.0, *) {
            self.glassEffectID(id, in: namespace)
        } else {
            self.matchedGeometryEffect(id: id, in: namespace)
        }
    }

    /// Configures how scrolling content transitions underneath pinned chrome and toolbars.
    @ViewBuilder
    func glassScrollEdgeStyle(_ style: GlassScrollEdgeStyle, for edges: Edge.Set = .top) -> some View {
        if #available(macOS 26.0, *) {
            switch style {
            case .automatic:
                self.scrollEdgeEffectStyle(.automatic, for: edges)
            case .hard:
                self.scrollEdgeEffectStyle(.hard, for: edges)
            case .soft:
                self.scrollEdgeEffectStyle(.soft, for: edges)
            }
        } else {
            self
        }
    }

    /// Extends visually rich content (artwork, imagery, media headers) seamlessly underneath
    /// adjacent sidebars and inspectors on macOS 26+.
    @ViewBuilder
    func glassBackgroundExtension() -> some View {
        if #available(macOS 26.0, *) {
            self.backgroundExtensionEffect()
        } else {
            self
        }
    }
}

/// Groups adjacent Liquid Glass surfaces so macOS 26+ can coordinate rendering,
/// blending, and morphing transitions cleanly.
public struct GlassEffectGroup<Content: View>: View {
    private let spacing: CGFloat?
    private let content: Content

    public init(spacing: CGFloat? = nil, @ViewBuilder content: () -> Content) {
        self.spacing = spacing
        self.content = content()
    }

    public var body: some View {
        if #available(macOS 26.0, *) {
            GlassEffectContainer(spacing: spacing) {
                content
            }
        } else {
            content
        }
    }
}

private struct GlassSurfaceModifier<S: Shape>: ViewModifier {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast
    @Environment(\.controlActiveState) private var controlActiveState

    let kind: FfiSurfaceKind
    let shape: S
    let tint: Color?
    let interactive: Bool
    let shadowEnabled: Bool

    func body(content: Content) -> some View {
        let colors = theme.colors
        let highContrast = colorSchemeContrast == .increased
        let isOpaqueMode = reduceTransparency || theme.glassEffects == .solid
        let isInactive = controlActiveState == .inactive

        if isOpaqueMode {
            content
                .background(opaqueBackground(colors: colors), in: shape)
                .overlay(
                    shape.strokeBorder(
                        highContrast ? colors.lineStrong : colors.line,
                        lineWidth: highContrast ? 1.0 : GlassMetrics.hairline
                    )
                )
                .shadow(
                    color: shadowColor(colors: colors, isInactive: isInactive),
                    radius: shadowRadius,
                    x: 0,
                    y: shadowYOffset
                )
        } else if #available(macOS 26.0, *), theme.glassEffects == .auto {
            content
                .glassEffect(resolvedGlass(isInactive: isInactive), in: shape)
                .overlay {
                    if highContrast {
                        shape.strokeBorder(colors.lineStrong, lineWidth: 1.0)
                    }
                }
        } else {
            fallbackMaterialView(content: content, colors: colors, highContrast: highContrast, isInactive: isInactive)
        }
    }

    @available(macOS 26.0, *)
    private func resolvedGlass(isInactive: Bool) -> Glass {
        let base: Glass = switch kind {
        case .toast, .thumb:
            .clear
        default:
            .regular
        }
        let tinted: Glass = if let tint {
            base.tint(isInactive ? tint.opacity(0.45) : tint)
        } else {
            base
        }
        return tinted.interactive(interactive && !reduceMotion && !isInactive)
    }

    @ViewBuilder
    private func fallbackMaterialView(
        content: Content,
        colors: GlassResolvedColors,
        highContrast: Bool,
        isInactive: Bool
    ) -> some View {
        let tier = theme.tier(for: kind)
        let optics = theme.optics(for: kind)
        let tierAlpha = GlassOpticsEngine.alpha(
            tier: tier,
            isDark: colors.isDark,
            intensity: theme.glassIntensity
        )
        let coatingOpacity = min(max(optics.coating * tierAlpha * (isInactive ? 0.85 : 0.32), 0.04), 0.72)

        content
            .background(fallbackMaterial, in: shape)
            .background(
                shape.fill(colors.glassBase.opacity(coatingOpacity))
            )
            .background {
                if let tint {
                    shape.fill(tint.opacity(isInactive ? 0.10 : 0.18))
                }
            }
            .overlay(
                shape.strokeBorder(
                    highContrast ? colors.lineStrong : colors.lineHighlight.opacity(max(0.25, optics.strokeAlpha)),
                    lineWidth: highContrast ? 1.0 : 0.75
                )
            )
            .shadow(
                color: shadowColor(colors: colors, isInactive: isInactive),
                radius: shadowRadius,
                x: 0,
                y: shadowYOffset
            )
    }

    private var fallbackMaterial: Material {
        switch kind {
        case .chrome, .panel, .menu, .sheet:
            return .regularMaterial
        case .capsule, .dock, .toast, .thumb:
            return .ultraThinMaterial
        }
    }

    private func opaqueBackground(colors: GlassResolvedColors) -> Color {
        switch kind {
        case .capsule, .thumb, .dock:
            return colors.surfaceControlSolid
        default:
            return colors.surfaceElevated
        }
    }

    private var shadowRadius: CGFloat {
        guard shadowEnabled else { return 0 }
        let base: CGFloat = switch kind {
        case .sheet: 22
        case .menu, .toast: 14
        case .dock, .panel: 10
        case .capsule, .chrome, .thumb: 4
        }
        return base * CGFloat(theme.shadowMultiplier)
    }

    private var shadowYOffset: CGFloat {
        guard shadowEnabled else { return 0 }
        let base: CGFloat = switch kind {
        case .sheet: 10
        case .menu, .toast: 6
        case .dock, .panel: 4
        case .capsule, .chrome, .thumb: 2
        }
        return base * CGFloat(theme.shadowMultiplier)
    }

    private func shadowColor(colors: GlassResolvedColors, isInactive: Bool) -> Color {
        guard shadowEnabled, theme.shadowMultiplier > 0.01 else { return .clear }
        let baseOpacity = colors.isDark ? (isInactive ? 0.16 : 0.34) : (isInactive ? 0.06 : 0.12)
        return Color.black.opacity(baseOpacity)
    }
}

/// Interactive optics stage helper used by the Gallery Optics Tuner to visualize live
/// `FfiGlassOptics` adjustments (`coating`, `blurK`, `vibrancy`, `dispersion`, `strokeAlpha`, `bloom`, `hlBottom`, `light`).
public struct GlassOpticsStageSurface<S: Shape, Content: View>: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    private let kind: FfiSurfaceKind
    private let optics: FfiGlassOptics
    private let shape: S
    private let content: Content

    public init(
        kind: FfiSurfaceKind,
        optics: FfiGlassOptics,
        in shape: S,
        @ViewBuilder content: () -> Content
    ) {
        self.kind = kind
        self.optics = optics
        self.shape = shape
        self.content = content()
    }

    public var body: some View {
        let colors = theme.colors
        let tier = theme.tier(for: kind)
        let alpha = GlassOpticsEngine.alpha(
            tier: tier,
            isDark: colors.isDark,
            intensity: theme.glassIntensity
        )
        let normalized = GlassOpticsEngine.normalize(optics)

        content
            .background {
                if reduceTransparency || theme.glassEffects == .solid {
                    shape.fill(colors.surfaceElevated)
                } else {
                    ZStack {
                        shape.fill(kind == .chrome || kind == .sheet || kind == .panel ? .regularMaterial : .ultraThinMaterial)
                        shape.fill(colors.glassBase.opacity(min(0.92, normalized.coating * alpha)))
                        if normalized.dispersion > 0.001 {
                            LinearGradient(
                                colors: [
                                    Color.orange.opacity(0.18 * normalized.dispersion),
                                    .clear,
                                    Color.cyan.opacity(0.18 * normalized.dispersion)
                                ],
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                            .clipShape(shape)
                        }
                        if normalized.bloom > 0.001 {
                            LinearGradient(
                                colors: [
                                    Color.white.opacity((colors.isDark ? 0.22 : 0.45) * normalized.bloom),
                                    .clear
                                ],
                                startPoint: .top,
                                endPoint: .center
                            )
                            .clipShape(shape)
                        }
                        if normalized.hlBottom > 0.001 {
                            LinearGradient(
                                colors: [
                                    .clear,
                                    Color.white.opacity((colors.isDark ? 0.12 : 0.24) * normalized.hlBottom)
                                ],
                                startPoint: .center,
                                endPoint: .bottom
                            )
                            .clipShape(shape)
                        }
                    }
                    .saturation(normalized.vibrancy)
                }
            }
            .overlay(
                shape.strokeBorder(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(normalized.strokeAlpha),
                            Color.white.opacity(normalized.strokeAlpha * max(0.15, normalized.hlBottom))
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: max(0.5, CGFloat(normalized.strokeHalf * 2.0))
                )
            )
            .shadow(
                color: Color.black.opacity((colors.isDark ? 0.34 : 0.14) * theme.shadowMultiplier),
                radius: CGFloat(tier.level) * 5.0 * CGFloat(theme.shadowMultiplier),
                x: 0,
                y: CGFloat(tier.level) * 2.5 * CGFloat(theme.shadowMultiplier)
            )
    }
}
