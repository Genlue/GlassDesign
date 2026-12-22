import GlassCore
import SwiftUI

/// Expandable / collapsible Liquid Glass capsule achieving 1:1 parity with Windows
/// `CollapsibleCapsule` and Android `GlassCollapsibleCapsule`.
///
/// Enforces GlassDesign's strict geometry rules:
/// - Collapsed (`!isExpanded`): **strict 1:1 pure geometric circle** (`Circle()`, never superellipse).
/// - Expanded (`isExpanded`): `GlassLiquidCapsuleShape` ($G^1$ streamlined bi-arc droplet pill)
///   with liquid spring surface-tension animation.
public struct GlassCollapsibleCapsule<CollapsedContent: View, ExpandedContent: View>: View {
    @Binding private var isExpanded: Bool
    private let height: CGFloat
    private let expandedMinWidth: CGFloat?
    private let interactive: Bool
    private let collapsed: CollapsedContent
    private let expanded: ExpandedContent

    public init(
        isExpanded: Binding<Bool>,
        height: CGFloat = GlassMetrics.capsuleHeight,
        expandedMinWidth: CGFloat? = nil,
        interactive: Bool = true,
        @ViewBuilder collapsed: () -> CollapsedContent,
        @ViewBuilder expanded: () -> ExpandedContent
    ) {
        self._isExpanded = isExpanded
        self.height = height
        self.expandedMinWidth = expandedMinWidth
        self.interactive = interactive
        self.collapsed = collapsed()
        self.expanded = expanded()
    }

    public var body: some View {
        Group {
            if isExpanded {
                HStack(spacing: GlassSpacing.s2) {
                    expanded
                }
                .padding(.horizontal, GlassSpacing.s3)
                .frame(minWidth: expandedMinWidth, minHeight: height, maxHeight: height)
                .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), interactive: interactive)
                .transition(.opacity.combined(with: .scale(scale: 0.94)))
            } else {
                Button {
                    withAnimation(.spring(response: 0.34, dampingFraction: 0.66)) {
                        isExpanded = true
                    }
                } label: {
                    collapsed
                        .frame(width: height, height: height)
                }
                .buttonStyle(.plain)
                .glassSurface(.capsule, in: Circle(), interactive: interactive)
                .transition(.opacity.combined(with: .scale(scale: 0.92)))
            }
        }
        .animation(.spring(response: 0.34, dampingFraction: 0.66), value: isExpanded)
    }
}
