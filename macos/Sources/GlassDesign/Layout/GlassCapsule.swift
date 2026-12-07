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
        HStack(spacing: GlassSpacing.s4) {
            content
        }
        .padding(.horizontal, GlassSpacing.s6)
        .padding(.vertical, size == .auto ? GlassSpacing.s3 : 0)
        .frame(height: size.height)
        .glassSurface(.capsule, in: Capsule(), tint: tint, interactive: interactive)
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
            .glassSurface(.capsule, in: Capsule(), interactive: true)
        }
    }
}
