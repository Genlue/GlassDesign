import SwiftUI

/// Visual tone for a full-height pane inside `GlassColumns`.
public enum GlassColumnTone: Sendable {
    case plain
    case subtle
}

/// Full-height split columns separated by straight hairlines rather than nested card boxes.
public struct GlassColumns<Content: View>: View {
    private let content: Content

    public init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    public var body: some View {
        HSplitView {
            content
        }
    }
}

/// An independently scrollable full-height column inside `GlassColumns`.
public struct GlassColumn<Content: View>: View {
    @Environment(\.glassTheme) private var theme

    private let minWidth: CGFloat
    private let idealWidth: CGFloat?
    private let maxWidth: CGFloat?
    private let tone: GlassColumnTone
    private let topInset: CGFloat
    private let content: Content

    public init(
        minWidth: CGFloat = 160,
        idealWidth: CGFloat? = nil,
        maxWidth: CGFloat? = nil,
        tone: GlassColumnTone = .plain,
        topInset: CGFloat = 0,
        @ViewBuilder content: () -> Content
    ) {
        self.minWidth = minWidth
        self.idealWidth = idealWidth
        self.maxWidth = maxWidth
        self.tone = tone
        self.topInset = topInset
        self.content = content()
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                content
            }
            .padding(.top, topInset + GlassSpacing.s6)
            .padding(.horizontal, GlassSpacing.s6)
            .padding(.bottom, GlassSpacing.s7)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(
            minWidth: minWidth,
            idealWidth: idealWidth,
            maxWidth: maxWidth ?? .infinity,
            maxHeight: .infinity
        )
        .background(tone == .subtle ? theme.colors.surfaceSunken.opacity(0.65) : Color.clear)
        .glassScrollEdgeStyle(.automatic, for: .top)
    }
}
