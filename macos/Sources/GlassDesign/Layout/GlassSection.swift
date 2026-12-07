import SwiftUI

/// Thin semantic hairline separator between panes, sections, or table regions.
public struct GlassDivider: View {
    @Environment(\.glassTheme) private var theme
    private let strong: Bool

    public init(strong: Bool = false) {
        self.strong = strong
    }

    public var body: some View {
        Rectangle()
            .fill(strong ? theme.colors.lineStrong : theme.colors.lineSoft)
            .frame(height: 1)
            .accessibilityHidden(true)
    }
}

/// Section header styled with Golden Gate weight and spacing before adding containers.
public struct GlassSectionTitle<Trailing: View>: View {
    @Environment(\.glassTheme) private var theme

    private let title: String
    private let subtitle: String?
    private let trailing: Trailing

    public init(
        _ title: String,
        subtitle: String? = nil,
        @ViewBuilder trailing: () -> Trailing
    ) {
        self.title = title
        self.subtitle = subtitle
        self.trailing = trailing()
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s1) {
            HStack(alignment: .firstTextBaseline, spacing: GlassSpacing.s4) {
                Text(title)
                    .font(GlassTypography.headline)
                    .foregroundStyle(theme.colors.textPrimary)
                Spacer(minLength: GlassSpacing.s4)
                trailing
            }
            if let subtitle, !subtitle.isEmpty {
                Text(subtitle)
                    .font(GlassTypography.callout)
                    .foregroundStyle(theme.colors.textSecondary)
            }
        }
    }
}

public extension GlassSectionTitle where Trailing == EmptyView {
    init(_ title: String, subtitle: String? = nil) {
        self.init(title, subtitle: subtitle) { EmptyView() }
    }
}

/// Semantic unboxed section grouped by spacing, title, and an optional subtle divider.
///
/// Follows the Golden Gate zero-card-budget rule: ordinary sections sit directly on the
/// content plane rather than inside stacked rounded boxes.
public struct GlassSection<Content: View>: View {
    private let title: String
    private let subtitle: String?
    private let showsDivider: Bool
    private let content: Content

    public init(
        _ title: String,
        subtitle: String? = nil,
        showsDivider: Bool = true,
        @ViewBuilder content: () -> Content
    ) {
        self.title = title
        self.subtitle = subtitle
        self.showsDivider = showsDivider
        self.content = content()
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s5) {
            GlassSectionTitle(title, subtitle: subtitle)
            content
            if showsDivider {
                GlassDivider()
                    .padding(.top, GlassSpacing.s4)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Explicit framed surface reserved only for genuinely self-contained previews,
/// interactive stages, or discrete canvas objects whose boundary communicates meaning.
public struct GlassSurfaceContainer<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let padding: CGFloat
    private let content: Content

    public init(
        padding: CGFloat = GlassSpacing.s7,
        @ViewBuilder content: () -> Content
    ) {
        self.padding = padding
        self.content = content()
    }

    public var body: some View {
        let radius = theme.radii.md
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(theme.colors.surfaceCard, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: radius, style: .continuous)
                    .strokeBorder(theme.colors.lineSoft, lineWidth: 1)
            )
    }
}
