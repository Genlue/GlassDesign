import GlassCore
import SwiftUI

/// Expandable / collapsible Liquid Glass capsule with two source-compatible call styles:
///
/// 1. Legacy (`icon` + `expandedContent`): keeps the main-branch layout where `icon` stays in the leading
///    slot when expanded, `collapsedSize`/`expandedHeight`/`expandedMaxWidth` drive sizing, `tint` and
///    `onExpand` are forwarded, and 1:1 collapse is a strict pure geometric circle.
/// 2. Slot-based (`collapsed` + `expanded`): swaps between a collapsed circle button and an expanded
///    Liquid Glass pill with Esc-to-collapse and focus handoff.
///
/// Both layouts respect `accessibilityReduceMotion` and route through `.glassSurface` (with the shared
/// No Glass-on-Glass guard).
public struct GlassCollapsibleCapsule: View {
    private enum FocusSlot: Hashable {
        case collapsed
        case expanded
    }

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Binding private var isExpanded: Bool
    @FocusState private var focusedSlot: FocusSlot?

    private let usesLegacyLayout: Bool
    private let collapsedSize: CGFloat
    private let expandedHeight: CGFloat
    private let expandedMaxWidth: CGFloat?
    private let tint: Color?
    private let onExpand: (() -> Void)?
    private let height: CGFloat
    private let expandedMinWidth: CGFloat?
    private let interactive: Bool

    private let legacyIcon: AnyView
    private let legacyExpandedContent: AnyView
    private let collapsedSlot: AnyView
    private let expandedSlot: AnyView

    /// Legacy initializer from `main` — parameter labels, defaults, and behavior preserved verbatim.
    public init<IconContent: View, ExpandedContent: View>(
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
        self.usesLegacyLayout = true
        self.collapsedSize = collapsedSize
        self.expandedHeight = expandedHeight
        self.expandedMaxWidth = expandedMaxWidth
        self.tint = tint
        self.onExpand = onExpand
        self.height = expandedHeight
        self.expandedMinWidth = nil
        self.interactive = true
        self.legacyIcon = AnyView(icon())
        self.legacyExpandedContent = AnyView(expandedContent())
        self.collapsedSlot = AnyView(icon())
        self.expandedSlot = AnyView(expandedContent())
    }

    /// Slot-based initializer with separate collapsed and expanded content views.
    public init<CollapsedContent: View, ExpandedContent: View>(
        isExpanded: Binding<Bool>,
        height: CGFloat = GlassMetrics.capsuleHeight,
        expandedMinWidth: CGFloat? = nil,
        interactive: Bool = true,
        @ViewBuilder collapsed: () -> CollapsedContent,
        @ViewBuilder expanded: () -> ExpandedContent
    ) {
        self._isExpanded = isExpanded
        self.usesLegacyLayout = false
        self.collapsedSize = height
        self.expandedHeight = height
        self.expandedMaxWidth = nil
        self.tint = nil
        self.onExpand = nil
        self.height = height
        self.expandedMinWidth = expandedMinWidth
        self.interactive = interactive
        self.legacyIcon = AnyView(EmptyView())
        self.legacyExpandedContent = AnyView(EmptyView())
        self.collapsedSlot = AnyView(collapsed())
        self.expandedSlot = AnyView(expanded())
    }

    private var liquidAnimation: Animation? {
        reduceMotion ? nil : .spring(response: 0.38, dampingFraction: 0.72, blendDuration: 0.1)
    }

    public var body: some View {
        Group {
            if usesLegacyLayout {
                legacyBody
            } else {
                slotBody
            }
        }
        .onExitCommand {
            guard isExpanded else { return }
            collapse()
        }
        .animation(liquidAnimation, value: isExpanded)
    }

    private var legacyBody: some View {
        HStack(spacing: isExpanded ? GlassSpacing.s4 : 0) {
            legacyIcon
                .frame(width: isExpanded ? 20 : collapsedSize, height: isExpanded ? 20 : collapsedSize)

            if isExpanded {
                legacyExpandedContent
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
        .modifier(CapsuleGlassTransitionModifier(materialize: false))
        .onTapGesture {
            guard !isExpanded else { return }
            expand()
        }
    }

    private var slotBody: some View {
        Group {
            if isExpanded {
                HStack(spacing: GlassSpacing.s2) {
                    expandedSlot
                }
                .padding(.horizontal, GlassSpacing.s3)
                .frame(minWidth: expandedMinWidth, minHeight: height, maxHeight: height)
                .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), interactive: interactive)
                .contentShape(GlassLiquidCapsuleShape())
                .focused($focusedSlot, equals: .expanded)
                .transition(.opacity.combined(with: .scale(scale: 0.94)))
            } else {
                Button {
                    expand()
                } label: {
                    collapsedSlot
                        .frame(width: height, height: height)
                        .contentShape(GlassLiquidCapsuleShape())
                }
                .buttonStyle(.plain)
                .focused($focusedSlot, equals: .collapsed)
                .glassSurface(.capsule, in: GlassLiquidCapsuleShape(), interactive: interactive)
                .transition(.opacity.combined(with: .scale(scale: 0.92)))
            }
        }
        .modifier(CapsuleGlassTransitionModifier(materialize: true))
    }

    private func expand() {
        withAnimation(liquidAnimation) {
            isExpanded = true
        }
        if !usesLegacyLayout {
            focusedSlot = .expanded
        }
        onExpand?()
    }

    private func collapse() {
        withAnimation(liquidAnimation) {
            isExpanded = false
        }
        focusedSlot = .collapsed
    }
}

private struct CapsuleGlassTransitionModifier: ViewModifier {
    let materialize: Bool

    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(macOS 26.0, *) {
            if materialize {
                content.glassEffectTransition(.materialize)
            } else {
                content.glassEffectTransition(.matchedGeometry)
            }
        } else {
            content
        }
    }
}
