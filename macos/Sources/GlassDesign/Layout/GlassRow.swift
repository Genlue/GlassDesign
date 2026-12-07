import SwiftUI

/// Standard preference/form row pairing a leading label + optional hint with a trailing control.
public struct GlassRow<Control: View>: View {
    @Environment(\.glassTheme) private var theme

    private let label: String
    private let hint: String?
    private let showsSeparator: Bool
    private let control: Control

    public init(
        _ label: String,
        hint: String? = nil,
        showsSeparator: Bool = false,
        @ViewBuilder control: () -> Control
    ) {
        self.label = label
        self.hint = hint
        self.showsSeparator = showsSeparator
        self.control = control()
    }

    public var body: some View {
        VStack(spacing: 0) {
            HStack(alignment: .center, spacing: GlassSpacing.s6) {
                VStack(alignment: .leading, spacing: GlassSpacing.s1) {
                    Text(label)
                        .font(GlassTypography.body)
                        .foregroundStyle(theme.colors.textPrimary)
                    if let hint, !hint.isEmpty {
                        Text(hint)
                            .font(GlassTypography.callout)
                            .foregroundStyle(theme.colors.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                Spacer(minLength: GlassSpacing.s6)
                control
            }
            .frame(minHeight: GlassMetrics.rowHeight)
            .padding(.vertical, GlassSpacing.s3)

            if showsSeparator {
                GlassDivider()
            }
        }
    }
}
