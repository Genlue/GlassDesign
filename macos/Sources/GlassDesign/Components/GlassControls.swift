import GlassCore
import SwiftUI

// MARK: - Buttons

public enum GlassButtonVariant: Sendable {
    case `default`
    case primary
    case tonal
    case danger
    case plain
    case glass
}

public enum GlassControlSize: Sendable {
    case sm
    case md
    case lg

    var height: CGFloat {
        switch self {
        case .sm: return GlassMetrics.controlHeightSm
        case .md: return GlassMetrics.controlHeightMd
        case .lg: return GlassMetrics.controlHeightLg
        }
    }

    var horizontalPadding: CGFloat {
        switch self {
        case .sm: return GlassSpacing.s4
        case .md: return GlassSpacing.s6
        case .lg: return GlassSpacing.s7
        }
    }

    var iconSize: CGFloat {
        switch self {
        case .sm: return 13
        case .md: return 14
        case .lg: return 16
        }
    }

    var font: Font {
        switch self {
        case .sm: return GlassTypography.callout
        case .md: return GlassTypography.bodyMedium
        case .lg: return GlassTypography.subheadline
        }
    }
}

/// Primary action and control button preserving native macOS interaction and Golden Gate restraint.
/// On macOS 26+ (unless Reduce Transparency is enabled), `.primary` uses native `.glassProminent`
/// and `.glass` uses native `.glass` button styles with system-controlled foreground colors.
public struct GlassButton: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityShowBorders) private var showBorders

    private let label: String
    private let iconKey: String?
    private let systemImage: String?
    private let variant: GlassButtonVariant
    private let size: GlassControlSize
    private let action: () -> Void

    public init(
        _ label: String,
        icon: String? = nil,
        systemImage: String? = nil,
        variant: GlassButtonVariant = .default,
        size: GlassControlSize = .md,
        action: @escaping () -> Void = {}
    ) {
        self.label = label
        self.iconKey = icon
        self.systemImage = systemImage
        self.variant = variant
        self.size = size
        self.action = action
    }

    public var body: some View {
        Group {
            if #available(macOS 26.0, *) {
                if !reduceTransparency && (variant == .primary || variant == .glass) {
                    nativeLiquidGlassButton
                } else {
                    standardButton
                }
            } else {
                standardButton
            }
        }
        .opacity(isEnabled ? 1.0 : 0.48)
        .accessibilityLabel(label)
    }

    private var standardButton: some View {
        Button(action: action) {
            HStack(spacing: GlassSpacing.s3) {
                if let iconKey {
                    GlassIcon(iconKey, size: size.iconSize, color: foregroundColor)
                } else if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: size.iconSize - 1, weight: .medium))
                        .foregroundStyle(foregroundColor)
                        .accessibilityHidden(true)
                }
                Text(label)
                    .font(size.font)
                    .foregroundStyle(foregroundColor)
                    .lineLimit(1)
            }
            .padding(.horizontal, size.horizontalPadding)
            .frame(height: size.height)
            .contentShape(Capsule())
        }
        .buttonStyle(GlassButtonInternalStyle(variant: variant, size: size, colors: theme.colors, cornerSmooth: theme.cornerSmooth, showBorders: showBorders))
    }

    @available(macOS 26.0, *)
    private var nativeLiquidGlassButton: some View {
        Button(action: action) {
            HStack(spacing: GlassSpacing.s3) {
                if let iconKey {
                    if let sfName = GlassSFSymbolMapper.symbolName(for: iconKey) {
                        Image(systemName: sfName)
                            .font(.system(size: size.iconSize - 1, weight: .medium))
                            .accessibilityHidden(true)
                    } else {
                        // Inherit native button label foreground style (same as Text/Image above).
                        GlassIcon(
                            iconKey,
                            size: size.iconSize,
                            color: nil
                        )
                    }
                } else if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: size.iconSize - 1, weight: .medium))
                        .accessibilityHidden(true)
                }
                Text(label)
                    .font(size.font)
                    .lineLimit(1)
            }
            .padding(.horizontal, size.horizontalPadding)
            .frame(height: size.height)
            .contentShape(Capsule())
        }
        .modifier(GlassNativeButtonStyleModifier(variant: variant, accent: theme.colors.accent))
    }

    private var foregroundColor: Color {
        switch variant {
        case .primary:
            return theme.colors.textOnAccent
        case .danger:
            return theme.colors.danger
        case .default, .tonal, .plain, .glass:
            return theme.colors.textPrimary
        }
    }
}

/// Native Liquid Glass button styling entry for plain SwiftUI `Button`s:
/// `Button("保存") { ... }.glassButtonStyle(prominent: true)`.
/// Uses `.glassProminent` / `.glass` on macOS 26+ (when Reduce Transparency is off) and falls back to
/// GlassDesign's crisp capsule style on macOS 14–15 or opaque-accessibility mode.
public extension View {
    func glassButtonStyle(prominent: Bool = false) -> some View {
        modifier(GlassButtonStyleModifier(prominent: prominent))
    }
}

private struct GlassButtonStyleModifier: ViewModifier {
    let prominent: Bool
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.accessibilityShowBorders) private var showBorders

    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(macOS 26.0, *), !reduceTransparency {
            if prominent {
                content
                    .buttonStyle(.glassProminent)
                    .buttonBorderShape(.capsule)
            } else {
                content
                    .buttonStyle(.glass)
                    .buttonBorderShape(.capsule)
            }
        } else {
            content
                .padding(.horizontal, GlassControlSize.md.horizontalPadding)
                .frame(height: GlassControlSize.md.height)
                .buttonStyle(
                    GlassButtonInternalStyle(
                        variant: prominent ? .primary : .glass,
                        size: .md,
                        colors: theme.colors,
                        cornerSmooth: theme.cornerSmooth,
                        showBorders: showBorders
                    )
                )
        }
    }
}

@available(macOS 26.0, *)
private struct GlassNativeButtonStyleModifier: ViewModifier {
    let variant: GlassButtonVariant
    let accent: Color

    @ViewBuilder
    func body(content: Content) -> some View {
        switch variant {
        case .primary:
            content
                .buttonStyle(.glassProminent)
                .buttonBorderShape(.capsule)
                .tint(accent)
        default:
            content
                .buttonStyle(.glass)
                .buttonBorderShape(.capsule)
        }
    }
}

private struct GlassButtonInternalStyle: ButtonStyle {
    let variant: GlassButtonVariant
    let size: GlassControlSize
    let colors: GlassResolvedColors
    let cornerSmooth: Bool
    var showBorders: Bool = false

    func makeBody(configuration: Configuration) -> some View {
        standardStyled(configuration: configuration, shape: Capsule())
    }

    @ViewBuilder
    private func standardStyled(configuration: Configuration, shape: Capsule) -> some View {
        let pressed = configuration.isPressed
        configuration.label
            .background(backgroundColor(pressed: pressed), in: shape)
            .overlay(
                shape.strokeBorder(borderColor, lineWidth: borderWidth)
            )
            .scaleEffect(pressed ? 0.98 : 1.0)
    }

    private func backgroundColor(pressed: Bool) -> Color {
        switch variant {
        case .default:
            return pressed ? colors.surfaceControlActive : colors.surfaceControl
        case .primary:
            return pressed ? colors.accentHover : colors.accent
        case .tonal:
            return pressed ? colors.accentSoft.opacity(1.3) : colors.accentSoft
        case .danger:
            return pressed ? colors.dangerSoft.opacity(1.35) : colors.dangerSoft
        case .plain:
            return pressed ? colors.surfaceHover : .clear
        case .glass:
            return pressed ? colors.surfaceControlActive : colors.surfaceControl
        }
    }

    private var borderColor: Color {
        if showBorders { return colors.lineStrong }
        switch variant {
        case .primary, .plain:
            return .clear
        case .danger:
            return colors.danger.opacity(0.26)
        case .tonal:
            return colors.accent.opacity(0.22)
        case .default, .glass:
            return colors.line
        }
    }

    private var borderWidth: CGFloat {
        if showBorders { return 1.0 }
        switch variant {
        case .primary, .plain: return 0
        default: return colors.increasedContrast ? 1 : GlassMetrics.hairline
        }
    }
}

public enum GlassIconButtonVariant: Sendable {
    case `default`
    case tonal
    case plain
    case glass
}

/// Compact symbol-only button requiring an explicit accessibility label.
public struct GlassIconButton: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.accessibilityShowBorders) private var showBorders

    private let iconKey: String?
    private let systemImage: String?
    private let accessibilityLabelText: String
    private let variant: GlassIconButtonVariant
    private let size: GlassControlSize
    private let action: () -> Void

    public init(
        icon: String,
        label: String,
        variant: GlassIconButtonVariant = .default,
        size: GlassControlSize = .md,
        action: @escaping () -> Void = {}
    ) {
        self.iconKey = icon
        self.systemImage = nil
        self.accessibilityLabelText = label
        self.variant = variant
        self.size = size
        self.action = action
    }

    public init(
        systemImage: String,
        label: String,
        variant: GlassIconButtonVariant = .default,
        size: GlassControlSize = .md,
        action: @escaping () -> Void = {}
    ) {
        self.iconKey = nil
        self.systemImage = systemImage
        self.accessibilityLabelText = label
        self.variant = variant
        self.size = size
        self.action = action
    }

    public var body: some View {
        let mappedVariant: GlassButtonVariant = switch variant {
        case .default: .default
        case .tonal: .tonal
        case .plain: .plain
        case .glass: .glass
        }

        Button(action: action) {
            Group {
                if let iconKey {
                    GlassIcon(iconKey, size: size.iconSize)
                } else if let systemImage {
                    Image(systemName: systemImage)
                        .font(.system(size: size.iconSize, weight: .medium))
                        .accessibilityHidden(true)
                }
            }
            .frame(width: size.height, height: size.height)
            .contentShape(Circle())
        }
        .buttonStyle(GlassButtonInternalStyle(variant: mappedVariant, size: size, colors: theme.colors, cornerSmooth: theme.cornerSmooth, showBorders: showBorders))
        .opacity(isEnabled ? 1.0 : 0.48)
        .help(accessibilityLabelText)
        .accessibilityLabel(accessibilityLabelText)
    }
}

// MARK: - Toggle Switch & Checkbox

public struct GlassToggleSwitch: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var isOn: Bool
    private let label: String

    public init(_ label: String = "", isOn: Binding<Bool>) {
        self.label = label
        self._isOn = isOn
    }

    public var body: some View {
        Toggle(label, isOn: $isOn)
            .toggleStyle(.switch)
            .tint(theme.colors.accent)
            .labelsHidden(if: label.isEmpty)
            .accessibilityLabel(label.isEmpty ? "Switch" : label)
    }
}

public struct GlassCheckbox: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var isChecked: Bool
    private let label: String

    public init(_ label: String, isChecked: Binding<Bool>) {
        self.label = label
        self._isChecked = isChecked
    }

    public var body: some View {
        Toggle(label, isOn: $isChecked)
            .toggleStyle(.checkbox)
            .tint(theme.colors.accent)
            .font(GlassTypography.body)
            .foregroundStyle(theme.colors.textPrimary)
    }
}

private extension View {
    @ViewBuilder
    func labelsHidden(if condition: Bool) -> some View {
        if condition {
            self.labelsHidden()
        } else {
            self
        }
    }
}

// MARK: - Badge, Chip, Avatar

public enum GlassBadgeVariant: Sendable {
    case `default`
    case accent
    case danger
    case success
    case warning
}

public struct GlassBadge: View {
    @Environment(\.glassTheme) private var theme
    private let label: String
    private let variant: GlassBadgeVariant

    public init(_ label: String, variant: GlassBadgeVariant = .default) {
        self.label = label
        self.variant = variant
    }

    public var body: some View {
        let colors = theme.colors
        Text(label)
            .font(GlassTypography.caption)
            .fontWeight(.medium)
            .foregroundStyle(foreground(colors))
            .padding(.horizontal, GlassSpacing.s4)
            .padding(.vertical, GlassSpacing.s1)
            .background(background(colors), in: Capsule())
    }

    private func foreground(_ c: GlassResolvedColors) -> Color {
        switch variant {
        case .default: return c.textSecondary
        case .accent: return c.textOnAccent
        case .danger: return c.danger
        case .success: return c.success
        case .warning: return c.warning
        }
    }

    private func background(_ c: GlassResolvedColors) -> Color {
        switch variant {
        case .default: return c.surfaceControl
        case .accent: return c.accent.opacity(0.92)
        case .danger: return c.dangerSoft
        case .success: return c.success.opacity(c.isDark ? 0.20 : 0.14)
        case .warning: return c.warning.opacity(c.isDark ? 0.20 : 0.14)
        }
    }
}

public struct GlassChip: View {
    @Environment(\.glassTheme) private var theme

    private let label: String
    private let iconKey: String?
    private let selected: Bool
    private let size: GlassControlSize
    private let onTap: (() -> Void)?
    private let onRemove: (() -> Void)?

    public init(
        _ label: String,
        icon: String? = nil,
        selected: Bool = false,
        size: GlassControlSize = .md,
        onTap: (() -> Void)? = nil,
        onRemove: (() -> Void)? = nil
    ) {
        self.label = label
        self.iconKey = icon
        self.selected = selected
        self.size = size
        self.onTap = onTap
        self.onRemove = onRemove
    }

    public var body: some View {
        let colors = theme.colors
        let fg = selected ? colors.textOnAccent : colors.textPrimary
        let bg = selected ? colors.accent.opacity(0.92) : colors.surfaceControl
        let border = selected ? Color.clear : colors.lineSoft

        HStack(spacing: GlassSpacing.s2) {
            if let iconKey {
                GlassIcon(iconKey, size: size == .sm ? 12 : 13, color: fg)
            }
            Text(label)
                .font(size == .sm ? GlassTypography.caption : GlassTypography.callout)
                .fontWeight(selected ? .medium : .regular)
                .foregroundStyle(fg)
                .lineLimit(1)

            if let onRemove {
                Button(action: onRemove) {
                    GlassIcon(GlassGeneratedTokens.IconKey.x, size: 11, color: colors.textSecondary)
                        .frame(width: 16, height: 16)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(
                    GlassLocalization.format(
                        theme.strings.removeFmt,
                        ["name": label]
                    )
                )
            }
        }
        .padding(.leading, GlassSpacing.s4)
        .padding(.trailing, onRemove == nil ? GlassSpacing.s4 : GlassSpacing.s2)
        .frame(height: size == .sm ? 22 : GlassMetrics.controlHeightSm)
        .background(bg, in: Capsule())
        .overlay(Capsule().strokeBorder(border, lineWidth: 1))
        .contentShape(Capsule())
        .onTapGesture {
            onTap?()
        }
        .accessibilityAddTraits(onTap != nil ? .isButton : [])
    }
}

public enum GlassAvatarSize: Sendable {
    case sm
    case md
    case lg

    var dimension: CGFloat {
        switch self {
        case .sm: return 24
        case .md: return 32
        case .lg: return 42
        }
    }

    var font: Font {
        switch self {
        case .sm: return .system(size: 10, weight: .semibold)
        case .md: return .system(size: 12, weight: .semibold)
        case .lg: return .system(size: 15, weight: .semibold)
        }
    }
}

public enum GlassAvatarStatus: Sendable {
    case none
    case online
    case busy
    case away
    case offline

    func color(in colors: GlassResolvedColors) -> Color? {
        switch self {
        case .none: return nil
        case .online: return colors.success
        case .busy: return colors.danger
        case .away: return colors.warning
        case .offline: return colors.textTertiary
        }
    }
}

/// User or resource avatar computing initials automatically via Rust `computeInitials`.
public struct GlassAvatar: View {
    @Environment(\.glassTheme) private var theme

    private let name: String
    private let size: GlassAvatarSize
    private let status: GlassAvatarStatus
    private let square: Bool

    public init(
        name: String,
        size: GlassAvatarSize = .md,
        status: GlassAvatarStatus = .none,
        square: Bool = false
    ) {
        self.name = name
        self.size = size
        self.status = status
        self.square = square
    }

    public var body: some View {
        let colors = theme.colors
        let initials = GlassInputEngine.initials(for: name)
        let dim = size.dimension
        let cornerRadius = square ? theme.radii.xs : dim / 2

        ZStack(alignment: .bottomTrailing) {
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .fill(colors.accentSoft)
                .overlay(
                    RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                        .strokeBorder(colors.accent.opacity(0.24), lineWidth: 1)
                )
                .overlay(
                    Text(initials)
                        .font(size.font)
                        .foregroundStyle(colors.accent)
                )
                .frame(width: dim, height: dim)

            if let dotColor = status.color(in: colors) {
                Circle()
                    .fill(dotColor)
                    .frame(width: dim * 0.28, height: dim * 0.28)
                    .overlay(
                        Circle().strokeBorder(colors.surfaceContent, lineWidth: 1.5)
                    )
                    .offset(x: 1, y: 1)
            }
        }
        .accessibilityLabel(name)
    }
}

// MARK: - Disclosure

public struct GlassDisclosure<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var isExpanded: Bool
    private let title: String
    private let hint: String?
    private let content: Content

    public init(
        _ title: String,
        hint: String? = nil,
        isExpanded: Binding<Bool>,
        @ViewBuilder content: () -> Content
    ) {
        self.title = title
        self.hint = hint
        self._isExpanded = isExpanded
        self.content = content()
    }

    public var body: some View {
        DisclosureGroup(isExpanded: $isExpanded) {
            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                content
            }
            .padding(.top, GlassSpacing.s3)
        } label: {
            HStack(spacing: GlassSpacing.s4) {
                Text(title)
                    .font(GlassTypography.bodyMedium)
                    .foregroundStyle(theme.colors.textPrimary)
                if let hint, !hint.isEmpty {
                    Text(hint)
                        .font(GlassTypography.callout)
                        .foregroundStyle(theme.colors.textSecondary)
                }
            }
        }
    }
}

// MARK: - Theme Toggle & Glass Effects Setting

/// Cycles Light -> Dark -> System appearance modes using Rust `nextThemeMode`.
public struct GlassThemeToggle: View {
    @Environment(\.glassTheme) private var theme

    public init() {}

    public var body: some View {
        let mode = theme.themeMode
        let next = nextThemeMode(mode: mode)
        let curLabel = theme.themeLabel(for: mode)
        let nextLabel = theme.themeLabel(for: next)
        let tip = GlassLocalization.format(
            theme.strings.themeCycleFmt,
            ["cur": curLabel, "next": nextLabel]
        )

        let iconKey: String = switch mode {
        case .light: GlassGeneratedTokens.IconKey.sun
        case .dark: GlassGeneratedTokens.IconKey.moon
        case .system: GlassGeneratedTokens.IconKey.monitor
        }

        GlassButton(curLabel, icon: iconKey, variant: .default, size: .md) {
            theme.cycleThemeMode()
        }
        .help(tip)
        .accessibilityLabel(tip)
    }
}
