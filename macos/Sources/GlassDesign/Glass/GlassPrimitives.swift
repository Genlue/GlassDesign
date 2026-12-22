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

/// Concentric shape enforcing SwiftUI 27 corner alignment (`innerRadius = max(0, outerRadius - inset)`).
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
        modifier(
            GlassEffectPrimitiveModifier(
                kind: kind,
                shape: shape,
                tint: tint,
                interactive: interactive,
                shadowEnabled: shadowEnabled
            )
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
}

private struct GlassEffectPrimitiveModifier<S: InsettableShape>: ViewModifier {
    @Environment(GlassTheme.self) private var theme
    @Environment(\.isInsideGlassSurface) private var isInsideGlassSurface
    @Environment(\.appearsActive) private var appearsActive
    @Environment(\.colorSchemeContrast) private var colorSchemeContrast
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    let kind: FfiSurfaceKind
    let shape: S
    let tint: Color?
    let interactive: Bool
    let shadowEnabled: Bool

    func body(content: Content) -> some View {
        if isInsideGlassSurface {
            let colors = theme.colors
            let highContrast = colorSchemeContrast == .increased
            let fill = (!reduceTransparency ? tint?.opacity(colors.isDark ? 0.16 : 0.12) : nil)
                ?? colors.surfaceControl
            content
                .background(fill, in: shape)
                .overlay(
                    shape.strokeBorder(
                        highContrast ? colors.lineStrong : colors.lineSoft,
                        lineWidth: highContrast ? 1.0 : GlassMetrics.hairline
                    )
                )
                .environment(\.isInsideGlassSurface, true)
        } else {
            content
                .glassSurface(
                    kind,
                    in: shape,
                    tint: tint,
                    interactive: interactive && appearsActive,
                    shadowEnabled: shadowEnabled
                )
                .environment(\.isInsideGlassSurface, true)
        }
    }
}

// MARK: - Scroll-Edge Optical Separation Veil

/// Edge position for `GlassScrollEdgeVeil`.
public enum GlassScrollEdgePosition: Sendable {
    case top
    case bottom
}

/// Optical scroll-edge veil rendered beneath floating toolbars or tab bars on macOS 14–15,
/// complementing native `.glassScrollEdgeStyle(...)` on macOS 26+.
public struct GlassScrollEdgeVeil: View {
    @Environment(GlassTheme.self) private var theme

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
