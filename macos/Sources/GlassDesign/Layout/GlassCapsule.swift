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

/// Organic Liquid Glass capsule shape inspired by SwiftUI Liquid Glass:
/// - 1:1 ratio: strictly a **pure geometric circle** (never a superellipse).
/// - Elongated pill (`width > height` or `height > width`): subtly crowned fluid droplet edges
///   (~1.2% of the minor axis) that smoothly fade to zero as the capsule contracts to 1:1.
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

        let minDim = min(r.width, r.height)
        let maxDim = max(r.width, r.height)
        // 1:1 单个圆形严禁使用超椭圆，直接返回纯圆
        if abs(r.width - r.height) <= 0.5 {
            return Path(ellipseIn: r)
        }

        let radius = minDim * 0.5
        let aspectRatio = maxDim / max(minDim, 1)
        let dropletFactor = min(max((aspectRatio - 1.15) / 0.85, 0), 1)
        // 水滴鼓起严格落在 rect 内部（中点恰好贴齐 r.minY/r.maxY，绝不被裁平），34pt 高度约 1.4pt 肉眼可见微弧
        let peak = minDim * 0.042 * dropletFactor
        let endRadius = max(radius - peak, 1)

        var path = Path()
        if r.width >= r.height {
            let leftCenter = CGPoint(x: r.minX + endRadius, y: r.midY)
            let rightCenter = CGPoint(x: r.maxX - endRadius, y: r.midY)
            path.move(to: CGPoint(x: leftCenter.x, y: r.minY + peak))
            path.addQuadCurve(
                to: CGPoint(x: rightCenter.x, y: r.minY + peak),
                control: CGPoint(x: r.midX, y: r.minY - peak)
            )
            path.addArc(center: rightCenter, radius: endRadius, startAngle: .degrees(-90), endAngle: .degrees(90), clockwise: false)
            path.addQuadCurve(
                to: CGPoint(x: leftCenter.x, y: r.maxY - peak),
                control: CGPoint(x: r.midX, y: r.maxY + peak)
            )
            path.addArc(center: leftCenter, radius: endRadius, startAngle: .degrees(90), endAngle: .degrees(270), clockwise: false)
        } else {
            let topCenter = CGPoint(x: r.midX, y: r.minY + endRadius)
            let bottomCenter = CGPoint(x: r.midX, y: r.maxY - endRadius)
            path.move(to: CGPoint(x: r.maxX - peak, y: topCenter.y))
            path.addQuadCurve(
                to: CGPoint(x: r.maxX - peak, y: bottomCenter.y),
                control: CGPoint(x: r.maxX + peak, y: r.midY)
            )
            path.addArc(center: bottomCenter, radius: endRadius, startAngle: .degrees(0), endAngle: .degrees(180), clockwise: false)
            path.addQuadCurve(
                to: CGPoint(x: r.minX + peak, y: topCenter.y),
                control: CGPoint(x: r.minX - peak, y: r.midY)
            )
            path.addArc(center: topCenter, radius: endRadius, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
        }
        path.closeSubpath()
        return path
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

/// Generic collapsible Liquid Glass capsule (not limited to search).
///
/// - Expanded: subtly crowned liquid droplet pill hosting a leading icon and arbitrary expanded
///   content (search field, quick actions, filters, transport controls, etc.).
/// - Collapsed: contracts with liquid spring elasticity into a strictly **pure circle**
///   (`GlassLiquidCapsuleShape` at 1:1, never a superellipse); tapping expands it back into a pill.
public struct GlassCollapsibleCapsule<IconContent: View, ExpandedContent: View>: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Binding private var isExpanded: Bool

    private let collapsedSize: CGFloat
    private let expandedHeight: CGFloat
    private let expandedMaxWidth: CGFloat?
    private let tint: Color?
    private let onExpand: (() -> Void)?
    private let icon: IconContent
    private let expandedContent: ExpandedContent

    public init(
        isExpanded: Binding<Bool>,
        collapsedSize: CGFloat = GlassMetrics.capsuleHeight,
        expandedHeight: CGFloat = GlassMetrics.capsuleHeight,
        expandedMaxWidth: CGFloat? = 320,
        tint: Color? = nil,
        onExpand: (() -> Void)? = nil,
        @ViewBuilder icon: () -> IconContent,
        @ViewBuilder expandedContent: () -> ExpandedContent
    ) {
        self._isExpanded = isExpanded
        self.collapsedSize = collapsedSize
        self.expandedHeight = expandedHeight
        self.expandedMaxWidth = expandedMaxWidth
        self.tint = tint
        self.onExpand = onExpand
        self.icon = icon()
        self.expandedContent = expandedContent()
    }

    public var body: some View {
        HStack(spacing: isExpanded ? GlassSpacing.s4 : 0) {
            icon
                .frame(width: isExpanded ? 20 : collapsedSize, height: isExpanded ? 20 : collapsedSize)

            if isExpanded {
                expandedContent
                    .transition(.opacity.combined(with: .scale(scale: 0.94, anchor: .leading)))
            }
        }
        .padding(.horizontal, isExpanded ? GlassSpacing.s6 : 0)
        .frame(
            minWidth: collapsedSize,
            idealWidth: isExpanded ? expandedMaxWidth : collapsedSize,
            maxWidth: isExpanded ? expandedMaxWidth : collapsedSize,
            minHeight: isExpanded ? expandedHeight : collapsedSize,
            maxHeight: isExpanded ? expandedHeight : collapsedSize
        )
        .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), tint: tint, interactive: true)
        .contentShape(GlassLiquidCapsuleShape())
        .onTapGesture {
            guard !isExpanded else { return }
            withAnimation(reduceMotion ? nil : .spring(response: 0.38, dampingFraction: 0.72, blendDuration: 0.1)) {
                isExpanded = true
            }
            onExpand?()
        }
        .animation(reduceMotion ? nil : .spring(response: 0.38, dampingFraction: 0.72, blendDuration: 0.1), value: isExpanded)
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
