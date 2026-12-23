import GlassCore
import SwiftUI

public enum GlassCapsuleSize: Sendable {
    case auto
    case sm
    case md
    case lg

    var height: CGFloat? {
        switch self {
        case .auto: return nil
        case .sm: return GlassMetrics.controlHeightSm
        case .md: return GlassMetrics.capsuleHeight
        case .lg: return 40
        }
    }
}

/// Unified four-arc internally tangent droplet capsule curve (shared math with Windows/Android):
/// - 1:1 ratio: strictly a **pure geometric circle** (`Path(ellipseIn:)`).
/// - Non-1:1 (horizontal or vertical): full rounded end caps with radius `r = b - P` plus gently
///   arched side walls (`P = 0.06 * b * tanh(Δ / (0.32 * b))`) that are exactly tangent to the four
///   circles and touch all four box edges. As `Δ → 0`, `P → 0`, `r → b` and the curve converges to a circle.
public struct GlassLiquidCapsuleShape: InsettableShape, Sendable {
    public var insetAmount: CGFloat = 0

    public init(insetAmount: CGFloat = 0) {
        self.insetAmount = insetAmount
    }

    public func inset(by amount: CGFloat) -> GlassLiquidCapsuleShape {
        var copy = self
        copy.insetAmount += amount
        return copy
    }

    public func path(in rect: CGRect) -> Path {
        let r = rect.insetBy(dx: insetAmount, dy: insetAmount)
        guard r.width > 0, r.height > 0 else { return Path() }

        let w = r.width
        let h = r.height
        let a = max(w, h) * 0.5
        let b = min(w, h) * 0.5
        let delta = a - b

        // 1:1（含浮点微差）：精确纯圆，杜绝超椭圆或双轨近似。
        if delta <= 1e-6 {
            return Path(ellipseIn: r)
        }

        let p = (0.06 * b) * tanh(delta / (0.32 * b))
        let endRadius = b - p
        let d = a - endRadius
        let sideRadius = b + delta + (delta * delta) / (2 * p)
        let sinAlpha = d / (sideRadius - endRadius)
        let cosAlpha = sqrt(max(0, 1 - sinAlpha * sinAlpha))

        // 主坐标系（y-down、中心在原点、长轴沿 x）下的四个圆心与四个切点。
        let cRight = CGPoint(x: d, y: 0)
        let cLeft = CGPoint(x: -d, y: 0)
        let cTop = CGPoint(x: 0, y: sideRadius - b)
        let cBottom = CGPoint(x: 0, y: b - sideRadius)
        let tx = d + endRadius * sinAlpha
        let ty = -endRadius * cosAlpha

        let tTL = CGPoint(x: -tx, y: ty)
        let tTR = CGPoint(x: tx, y: ty)
        let tBR = CGPoint(x: tx, y: -ty)
        let tBL = CGPoint(x: -tx, y: -ty)

        let isHorizontal = w >= h
        func mapPoint(_ point: CGPoint) -> CGPoint {
            let rotated = isHorizontal
                ? point
                : CGPoint(x: -point.y, y: point.x)
            return CGPoint(x: rotated.x + r.midX, y: rotated.y + r.midY)
        }

        var path = Path()
        let start = mapPoint(tTL)
        path.move(to: start)
        var current = start
        let segments: [(CGPoint, CGPoint)] = [
            (cTop, tTR),
            (cRight, tBR),
            (cBottom, tBL),
            (cLeft, tTL)
        ]
        for (center, nextTangent) in segments {
            let mappedCenter = mapPoint(center)
            let next = mapPoint(nextTangent)
            Self.addArcSegment(in: &path, from: current, to: next, center: mappedCenter)
            current = next
        }
        path.closeSubpath()
        return path
    }

    /// Appends the minor positive-angle arc from `current` to `next` around `center`.
    /// In SwiftUI's y-down coordinates, increasing `atan2` angle with `clockwise: false`
    /// traces visually clockwise (top → right → bottom → left) and lands on exact endpoints.
    private static func addArcSegment(in path: inout Path, from current: CGPoint, to next: CGPoint, center: CGPoint) {
        let dx0 = current.x - center.x
        let dy0 = current.y - center.y
        let dx1 = next.x - center.x
        let dy1 = next.y - center.y
        let radius = hypot(dx0, dy0)
        let a0 = atan2(dy0, dx0)
        let a1 = atan2(dy1, dx1)
        let twoPi = CGFloat.pi * 2
        var sweep = a1 - a0
        while sweep <= 0 {
            sweep += twoPi
        }
        path.addArc(
            center: center,
            radius: radius,
            startAngle: Angle(radians: Double(a0)),
            endAngle: Angle(radians: Double(a0 + sweep)),
            clockwise: false
        )
    }
}

/// Compact floating Liquid Glass capsule used for toolbar chrome, overlays, or stage previews.
public struct GlassCapsule<Content: View>: View {
    private let size: GlassCapsuleSize
    private let tint: Color?
    private let interactive: Bool
    private let content: Content

    public init(
        size: GlassCapsuleSize = .md,
        tint: Color? = nil,
        interactive: Bool = false,
        @ViewBuilder content: () -> Content
    ) {
        self.size = size
        self.tint = tint
        self.interactive = interactive
        self.content = content()
    }

    public var body: some View {
        HStack(spacing: GlassSpacing.s2) {
            content
        }
        .padding(.horizontal, GlassSpacing.s6)
        .padding(.vertical, size == .auto ? GlassSpacing.s3 : 0)
        .frame(height: size.height)
        .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), tint: tint, interactive: interactive)
    }
}

/// Compact Back / Forward navigation pair inside a single Liquid Glass capsule.
public struct GlassNavPair: View {
    @Environment(\.glassTheme) private var theme

    private let canGoBack: Bool
    private let canGoForward: Bool
    private let onBack: () -> Void
    private let onForward: () -> Void

    public init(
        canGoBack: Bool = true,
        canGoForward: Bool = false,
        onBack: @escaping () -> Void,
        onForward: @escaping () -> Void
    ) {
        self.canGoBack = canGoBack
        self.canGoForward = canGoForward
        self.onBack = onBack
        self.onForward = onForward
    }

    public var body: some View {
        GlassEffectGroup(spacing: 2) {
            HStack(spacing: 1) {
                Button(action: onBack) {
                    GlassIcon(GlassGeneratedTokens.IconKey.chevronLeft, size: 14)
                        .frame(width: 28, height: 26)
                }
                .buttonStyle(.plain)
                .disabled(!canGoBack)
                .opacity(canGoBack ? 1 : 0.35)
                .accessibilityLabel("Back")

                Rectangle()
                    .fill(theme.colors.lineSoft)
                    .frame(width: 1, height: 14)

                Button(action: onForward) {
                    GlassIcon(GlassGeneratedTokens.IconKey.chevronRight, size: 14)
                        .frame(width: 28, height: 26)
                }
                .buttonStyle(.plain)
                .disabled(!canGoForward)
                .opacity(canGoForward ? 1 : 0.35)
                .accessibilityLabel("Forward")
            }
            .padding(.horizontal, 4)
            .frame(height: GlassMetrics.controlHeightMd)
            .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), interactive: true)
        }
    }
}
