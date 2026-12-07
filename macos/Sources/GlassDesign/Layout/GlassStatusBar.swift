import GlassCore
import SwiftUI

/// Quiet content-plane footer status bar separated by a 1px top hairline (never glass).
public struct GlassStatusBar<Leading: View, Trailing: View>: View {
    @Environment(\.glassTheme) private var theme

    private let leading: Leading
    private let trailing: Trailing

    public init(
        @ViewBuilder leading: () -> Leading,
        @ViewBuilder trailing: () -> Trailing
    ) {
        self.leading = leading()
        self.trailing = trailing()
    }

    public var body: some View {
        VStack(spacing: 0) {
            GlassDivider()
            HStack(spacing: GlassSpacing.s6) {
                leading
                Spacer(minLength: GlassSpacing.s4)
                trailing
            }
            .padding(.horizontal, GlassSpacing.s6)
            .frame(height: 28)
            .background(theme.colors.surfaceContent)
        }
    }
}

public extension GlassStatusBar where Trailing == EmptyView {
    init(@ViewBuilder leading: () -> Leading) {
        self.init(leading: leading, trailing: { EmptyView() })
    }
}

/// Compact status metric item placed inside `GlassStatusBar`.
public struct GlassStatusItem: View {
    @Environment(\.glassTheme) private var theme

    private let iconKey: String?
    private let label: String
    private let value: String?
    private let tone: GlassTone?
    private let action: (() -> Void)?

    public init(
        icon: String? = nil,
        label: String,
        value: String? = nil,
        tone: GlassTone? = nil,
        action: (() -> Void)? = nil
    ) {
        self.iconKey = icon
        self.label = label
        self.value = value
        self.tone = tone
        self.action = action
    }

    public var body: some View {
        Group {
            if let action {
                Button(action: action) {
                    itemContent
                }
                .buttonStyle(.plain)
            } else {
                itemContent
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var itemContent: some View {
        HStack(spacing: GlassSpacing.s2) {
            if let tone {
                Circle()
                    .fill(tone.color(in: theme.colors))
                    .frame(width: 6, height: 6)
            }
            if let iconKey {
                GlassIcon(iconKey, size: 12, color: theme.colors.textSecondary)
            }
            Text(label)
                .font(GlassTypography.caption)
                .foregroundStyle(theme.colors.textSecondary)
            if let value, !value.isEmpty {
                Text(value)
                    .font(GlassTypography.caption)
                    .fontWeight(.medium)
                    .foregroundStyle(theme.colors.textPrimary)
            }
        }
    }
}

/// Inline status-bar progress readout (`value` in `0...1`).
public struct GlassStatusProgress: View {
    @Environment(\.glassTheme) private var theme

    private let label: String
    private let value: Double

    public init(label: String, value: Double) {
        self.label = label
        self.value = min(max(value, 0), 1)
    }

    public var body: some View {
        HStack(spacing: GlassSpacing.s3) {
            Text(label)
                .font(GlassTypography.caption)
                .foregroundStyle(theme.colors.textSecondary)
            ProgressView(value: value)
                .progressViewStyle(.linear)
                .tint(theme.colors.accent)
                .frame(width: 72)
            Text("\(Int((value * 100).rounded()))%")
                .font(GlassTypography.caption)
                .monospacedDigit()
                .foregroundStyle(theme.colors.textSecondary)
        }
        .accessibilityElement(children: .combine)
        .accessibilityValue("\(Int((value * 100).rounded()))%")
    }
}
