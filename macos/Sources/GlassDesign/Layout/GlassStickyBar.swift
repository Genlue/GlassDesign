import GlassCore
import SwiftUI

/// Inline filter/action bar that transitions smoothly into a floating Liquid Glass capsule
/// when scrolled past `stickOffset` (computed via Rust `stickyBarIsStuck`).
public struct GlassStickyBar<Content: View, Actions: View>: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private let coordinateSpaceName: String
    private let stickOffset: CGFloat
    private let content: Content
    private let actions: Actions
    private let hasActions: Bool

    @State private var isStuck = false

    public init(
        coordinateSpaceName: String = "GlassStickyScroll",
        stickOffset: CGFloat = 12,
        @ViewBuilder content: () -> Content,
        @ViewBuilder actions: () -> Actions
    ) {
        self.coordinateSpaceName = coordinateSpaceName
        self.stickOffset = stickOffset
        self.content = content()
        self.actions = actions()
        self.hasActions = Actions.self != EmptyView.self
    }

    public var body: some View {
        VStack(spacing: 0) {
            GeometryReader { proxy in
                let top = proxy.frame(in: .named(coordinateSpaceName)).minY
                Color.clear
                    .onAppear {
                        updateStuck(sentinelTop: top)
                    }
                    .onChange(of: top) { _, newTop in
                        updateStuck(sentinelTop: newTop)
                    }
            }
            .frame(height: 1)

            HStack(spacing: GlassSpacing.s4) {
                content
                if hasActions {
                    Spacer(minLength: GlassSpacing.s4)
                    actions
                }
            }
            .padding(.horizontal, isStuck ? GlassSpacing.s6 : 0)
            .padding(.vertical, isStuck ? GlassSpacing.s3 : GlassSpacing.s2)
            .background {
                if isStuck {
                    GlassLiquidCapsuleShape()
                        .fill(.clear)
                }
            }
            .modifier(StickyGlassModifier(isStuck: isStuck))
            .animation(GlassMotion.spring(reduceMotion: reduceMotion), value: isStuck)
        }
    }

    private func updateStuck(sentinelTop: CGFloat) {
        let next = GlassNavigationEngine.isStickyBarStuck(
            sentinelTop: sentinelTop,
            containerTop: 0,
            stickOffset: stickOffset
        )
        if next != isStuck {
            isStuck = next
        }
    }
}

public extension GlassStickyBar where Actions == EmptyView {
    init(
        coordinateSpaceName: String = "GlassStickyScroll",
        stickOffset: CGFloat = 12,
        @ViewBuilder content: () -> Content
    ) {
        self.init(
            coordinateSpaceName: coordinateSpaceName,
            stickOffset: stickOffset,
            content: content,
            actions: { EmptyView() }
        )
    }
}

private struct StickyGlassModifier: ViewModifier {
    let isStuck: Bool

    func body(content: Content) -> some View {
        if isStuck {
            content.glassSurface(.capsule, in: GlassLiquidCapsuleShape(), interactive: false)
        } else {
            content
        }
    }
}
