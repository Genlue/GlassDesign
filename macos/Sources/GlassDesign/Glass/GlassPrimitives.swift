import GlassCore
import SwiftUI

// MARK: - Structural "No Glass-on-Glass" Environment Guard

private struct InsideGlassSurfaceKey: EnvironmentKey {
    static let defaultValue: Bool = false
}

public extension EnvironmentValues {
    /// `true` when the view is already rendered inside a Liquid Glass surface.
    /// Nested glass primitives automatically degrade to a crisp flat translucent fill.
    var isInsideGlassSurface: Bool {
        get { self[InsideGlassSurfaceKey.self] }
        set { self[InsideGlassSurfaceKey.self] = newValue }
    }
}

// MARK: - Concentric Corner Geometry (Strict Pure Circle on 1:1 Circles)

/// Concentric shape enforcing fixed-geometry corner approximation (`innerRadius = max(0, outerRadius - inset)`).
/// This is a deterministic geometric approximation; for native macOS 26+ container-relative concentricity
/// prefer `.containerShape(RoundedRectangle(...))` paired with `ConcentricRectangle()` or `GlassConcentricBackground`.
/// When `isCircle == true`, strictly renders a pure `Circle()` — never a squircle.
public struct GlassConcentricShape: InsettableShape, Sendable {
    public var outerRadius: CGFloat
    public var insetAmount: CGFloat
    public var isCircle: Bool

    public init(outerRadius: CGFloat = 24, inset: CGFloat = 0, isCircle: Bool = false) {
        self.outerRadius = max(0, outerRadius)
        // Preserve negative insets (outsets) to satisfy InsettableShape contract.
        self.insetAmount = inset
        self.isCircle = isCircle
    }

    public func path(in rect: CGRect) -> Path {
        let insetRect = rect.insetBy(dx: insetAmount, dy: insetAmount)
        guard insetRect.width > 0, insetRect.height > 0 else { return Path() }
        if isCircle {
            return Circle().path(in: insetRect)
        }
        let radius = max(0, outerRadius - insetAmount)
        return RoundedRectangle(cornerRadius: radius, style: .continuous).path(in: insetRect)
    }

    public func inset(by amount: CGFloat) -> GlassConcentricShape {
        GlassConcentricShape(
            outerRadius: outerRadius,
            inset: insetAmount + amount,
            isCircle: isCircle
        )
    }
}

// MARK: - Glass Surface Primitive with Automatic Nesting Degradation

public extension View {
    /// Renders an adaptive Liquid Glass surface with structural **No Glass-on-Glass** protection.
    func glassEffectPrimitive<S: InsettableShape>(
        _ kind: FfiSurfaceKind = .panel,
        in shape: S,
        tint: Color? = nil,
        interactive: Bool = false,
        shadowEnabled: Bool = true
    ) -> some View {
        // Single material + nesting guard pipeline: thin compatibility entry over `glassSurface`.
        glassSurface(
            kind,
            in: shape,
            tint: tint,
            interactive: interactive,
            shadowEnabled: shadowEnabled
        )
    }

    /// Convenience overload defaulting to `GlassConcentricShape(outerRadius: 16)`.
    func glassEffectPrimitive(
        _ kind: FfiSurfaceKind = .panel,
        tint: Color? = nil,
        interactive: Bool = false,
        shadowEnabled: Bool = true
    ) -> some View {
        glassEffectPrimitive(
            kind,
            in: GlassConcentricShape(outerRadius: 16),
            tint: tint,
            interactive: interactive,
            shadowEnabled: shadowEnabled
        )
    }

    /// Merges adjacent glass controls into one unified Liquid Glass capsule on macOS 26+
    /// (`.glassEffectUnion(id:namespace:)`), degrading cleanly on macOS 14–15.
    @ViewBuilder
    func glassUnion<ID: Hashable & Sendable>(
        id: ID,
        namespace: Namespace.ID
    ) -> some View {
        if #available(macOS 26.0, *) {
            self.glassEffectUnion(id: id, namespace: namespace)
        } else {
            self
        }
    }

    /// Convenience `glassUnion` overload owning its own `Namespace` so callers only supply `id:`.
    func glassUnion<ID: Hashable & Sendable>(id: ID) -> some View {
        modifier(GlassUnionModifier(id: id))
    }
}

private struct GlassUnionModifier<ID: Hashable & Sendable>: ViewModifier {
    @Namespace private var namespace
    let id: ID

    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(macOS 26.0, *) {
            content.glassEffectUnion(id: id, namespace: namespace)
        } else {
            content
        }
    }
}

/// Concentric container-relative fill for content placed near the edge of a
/// `containerShape(...)` container on macOS 26+, falling back to a continuous rounded rectangle on macOS 14–15.
public struct GlassConcentricBackground: View {
    private let fill: Color
    private let fallbackCornerRadius: CGFloat

    public init(fill: Color, fallbackCornerRadius: CGFloat = 12) {
        self.fill = fill
        self.fallbackCornerRadius = max(0, fallbackCornerRadius)
    }

    public var body: some View {
        if #available(macOS 26.0, *) {
            ConcentricRectangle().fill(fill)
        } else {
            RoundedRectangle(cornerRadius: fallbackCornerRadius, style: .continuous).fill(fill)
        }
    }
}

// MARK: - Scroll-Edge Optical Separation Veil

/// Edge position for `GlassScrollEdgeVeil`.
public enum GlassScrollEdgePosition: Sendable {
    case top
    case bottom
}

/// Supplemental optical scroll-edge veil intended for custom non-native floating bars
/// (e.g. custom capsule tab bars). Prefer native `.glassScrollEdgeStyle(...)` for native bars
/// and `NavigationStack`/`NavigationSplitView` chrome; on macOS 26+ native chrome applies
/// `scrollEdgeEffectStyle` automatically without stacking a veil.
public struct GlassScrollEdgeVeil: View {
    @Environment(\.glassTheme) private var theme

    public let style: GlassScrollEdgeStyle
    public let position: GlassScrollEdgePosition
    public let height: CGFloat

    public init(
        style: GlassScrollEdgeStyle = .soft,
        position: GlassScrollEdgePosition = .top,
        height: CGFloat = 44
    ) {
        self.style = style
        self.position = position
        self.height = max(8, height)
    }

    public var body: some View {
        let base = theme.colors.surfaceWindow
        let stops: [Gradient.Stop] = switch style {
        case .hard:
            if position == .top {
                [
                    .init(color: base.opacity(0.92), location: 0),
                    .init(color: base.opacity(0.64), location: 0.72),
                    .init(color: .clear, location: 1),
                ]
            } else {
                [
                    .init(color: .clear, location: 0),
                    .init(color: base.opacity(0.64), location: 0.28),
                    .init(color: base.opacity(0.92), location: 1),
                ]
            }
        case .soft, .automatic:
            if position == .top {
                [
                    .init(color: base.opacity(0.86), location: 0),
                    .init(color: base.opacity(0.36), location: 0.55),
                    .init(color: .clear, location: 1),
                ]
            } else {
                [
                    .init(color: .clear, location: 0),
                    .init(color: base.opacity(0.36), location: 0.45),
                    .init(color: base.opacity(0.86), location: 1),
                ]
            }
        }

        LinearGradient(stops: stops, startPoint: .top, endPoint: .bottom)
            .frame(height: height)
            .allowsHitTesting(false)
    }
}
