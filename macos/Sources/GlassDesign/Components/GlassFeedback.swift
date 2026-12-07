import GlassCore
import Observation
import SwiftUI

// MARK: - Toast Center & Host (Restrained Liquid Glass Floating Surface)

public struct GlassToastMessage: Identifiable, Equatable, Sendable {
    public let id: UUID
    public let title: String
    public let tone: GlassTone
    public let actionTitle: String?
    public let createdAt: Date

    public init(
        id: UUID = UUID(),
        title: String,
        tone: GlassTone = .info,
        actionTitle: String? = nil,
        createdAt: Date = Date()
    ) {
        self.id = id
        self.title = title
        self.tone = tone
        self.actionTitle = actionTitle
        self.createdAt = createdAt
    }
}

@Observable
public final class GlassToastCenter {
    public private(set) var items: [GlassToastMessage] = []
    private var dismissTasks: [UUID: Task<Void, Never>] = [:]

    public init() {}

    @MainActor
    public func show(
        _ title: String,
        tone: GlassTone = .info,
        actionTitle: String? = nil,
        durationSeconds: Double = GlassMotion.toastStay
    ) {
        let item = GlassToastMessage(title: title, tone: tone, actionTitle: actionTitle)
        items.append(item)
        if items.count > 4 {
            let overflow = items.removeFirst()
            dismissTasks[overflow.id]?.cancel()
            dismissTasks.removeValue(forKey: overflow.id)
        }
        dismissTasks[item.id] = Task { [weak self] in
            let nanos = UInt64(max(0.5, durationSeconds) * 1_000_000_000)
            try? await Task.sleep(nanoseconds: nanos)
            guard !Task.isCancelled else { return }
            self?.dismiss(id: item.id)
        }
    }

    @MainActor
    public func dismiss(id: UUID) {
        dismissTasks[id]?.cancel()
        dismissTasks.removeValue(forKey: id)
        items.removeAll { $0.id == id }
    }

    @MainActor
    public func clearAll() {
        dismissTasks.values.forEach { $0.cancel() }
        dismissTasks.removeAll()
        items.removeAll()
    }
}

private struct GlassToastCenterKey: EnvironmentKey {
    static let defaultValue = GlassToastCenter()
}

public extension EnvironmentValues {
    var glassToastCenter: GlassToastCenter {
        get { self[GlassToastCenterKey.self] }
        set { self[GlassToastCenterKey.self] = newValue }
    }
}

/// Floating Liquid Glass toast host placed over the scene's top-trailing or bottom edge.
public struct GlassToastHost: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    private var center: GlassToastCenter

    public init(center: GlassToastCenter) {
        self.center = center
    }

    public var body: some View {
        let colors = theme.colors

        GlassEffectGroup(spacing: 8) {
            VStack(alignment: .trailing, spacing: GlassSpacing.s3) {
                ForEach(center.items) { item in
                    HStack(spacing: GlassSpacing.s3) {
                        GlassIcon(item.tone.iconKey, size: 15, color: item.tone.color(in: colors))
                        Text(item.title)
                            .font(GlassTypography.bodyMedium)
                            .foregroundStyle(colors.textPrimary)
                        Button {
                            withAnimation(GlassMotion.quick(reduceMotion: reduceMotion)) {
                                center.dismiss(id: item.id)
                            }
                        } label: {
                            GlassIcon(GlassGeneratedTokens.IconKey.x, size: 12, color: colors.textSecondary)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(theme.strings.close)
                    }
                    .padding(.horizontal, GlassSpacing.s5)
                    .padding(.vertical, GlassSpacing.s4)
                    .glassSurface(.toast, in: Capsule(), interactive: true)
                    .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
                }
            }
        }
        .animation(GlassMotion.spring(reduceMotion: reduceMotion), value: center.items)
        .padding(GlassSpacing.s7)
    }
}

// MARK: - Inline Message

public struct GlassInlineMessage: View {
    @Environment(\.glassTheme) private var theme
    private let tone: GlassTone
    private let title: String
    private let description: String?
    private let onDismiss: (() -> Void)?

    public init(
        tone: GlassTone = .info,
        title: String,
        description: String? = nil,
        onDismiss: (() -> Void)? = nil
    ) {
        self.tone = tone
        self.title = title
        self.description = description
        self.onDismiss = onDismiss
    }

    public var body: some View {
        let colors = theme.colors
        let accent = tone.color(in: colors)

        HStack(alignment: .top, spacing: GlassSpacing.s4) {
            GlassIcon(tone.iconKey, size: 16, color: accent)
                .padding(.top, 1)

            VStack(alignment: .leading, spacing: GlassSpacing.s1) {
                Text(title)
                    .font(GlassTypography.bodyMedium)
                    .foregroundStyle(colors.textPrimary)
                if let description, !description.isEmpty {
                    Text(description)
                        .font(GlassTypography.callout)
                        .foregroundStyle(colors.textSecondary)
                }
            }

            Spacer(minLength: GlassSpacing.s3)

            if let onDismiss {
                Button(action: onDismiss) {
                    GlassIcon(GlassGeneratedTokens.IconKey.x, size: 13, color: colors.textSecondary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(theme.strings.close)
            }
        }
        .padding(.horizontal, GlassSpacing.s5)
        .padding(.vertical, GlassSpacing.s4)
        .background(tone.softBackground(in: colors), in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                .strokeBorder(accent.opacity(0.26), lineWidth: 1)
        )
    }
}

// MARK: - Progress, Ring, Spinner, Skeleton & Empty State

public struct GlassProgressBar: View {
    @Environment(\.glassTheme) private var theme
    private let value: Double // 0...100
    private let label: String?

    public init(value: Double, label: String? = nil) {
        self.value = min(max(value, 0), 100)
        self.label = label
    }

    public var body: some View {
        let colors = theme.colors
        VStack(alignment: .leading, spacing: GlassSpacing.s2) {
            if let label, !label.isEmpty {
                HStack {
                    Text(label).font(GlassTypography.callout).foregroundStyle(colors.textSecondary)
                    Spacer()
                    Text("\(Int(value.rounded()))%")
                        .font(GlassTypography.caption)
                        .monospacedDigit()
                        .foregroundStyle(colors.textTertiary)
                }
            }
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(colors.surfaceControl)
                    Capsule()
                        .fill(colors.accent)
                        .frame(width: geo.size.width * (value / 100.0))
                }
            }
            .frame(height: 6)
        }
        .accessibilityElement(children: .combine)
        .accessibilityValue("\(Int(value.rounded()))%")
    }
}

public enum GlassRingSize: Sendable {
    case sm
    case md
    case lg

    var diameter: CGFloat {
        switch self {
        case .sm: return 18
        case .md: return 28
        case .lg: return 40
        }
    }

    var strokeWidth: CGFloat {
        switch self {
        case .sm: return 2.5
        case .md: return 3.0
        case .lg: return 4.0
        }
    }
}

public struct GlassProgressRing: View {
    @Environment(\.glassTheme) private var theme
    private let value: Double // 0...100
    private let size: GlassRingSize
    private let label: String?

    public init(value: Double, size: GlassRingSize = .md, label: String? = nil) {
        self.value = min(max(value, 0), 100)
        self.size = size
        self.label = label
    }

    public var body: some View {
        let colors = theme.colors
        ZStack {
            Circle()
                .stroke(colors.surfaceControl, lineWidth: size.strokeWidth)
            Circle()
                .trim(from: 0, to: value / 100.0)
                .stroke(
                    colors.accent,
                    style: StrokeStyle(lineWidth: size.strokeWidth, lineCap: .round)
                )
                .rotationEffect(.degrees(-90))
        }
        .frame(width: size.diameter, height: size.diameter)
        .accessibilityLabel(label ?? "Progress")
        .accessibilityValue("\(Int(value.rounded()))%")
    }
}

public struct GlassSpinner: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    private let size: CGFloat
    @State private var spinning = false

    public init(size: CGFloat = 16) {
        self.size = size
    }

    public var body: some View {
        ProgressView()
            .progressViewStyle(.circular)
            .controlSize(size <= 16 ? .small : .regular)
            .accessibilityLabel(theme.strings.loading)
    }
}

public struct GlassSkeleton: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private let lines: Int
    private let width: CGFloat?
    private let height: CGFloat
    @State private var phase = false

    public init(lines: Int = 1, width: CGFloat? = nil, height: CGFloat = 12) {
        self.lines = max(1, lines)
        self.width = width
        self.height = height
    }

    public var body: some View {
        let colors = theme.colors

        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
            ForEach(0..<lines, id: \.self) { index in
                RoundedRectangle(cornerRadius: height / 2, style: .continuous)
                    .fill(colors.surfaceControl.opacity(phase ? 0.48 : 0.92))
                    .frame(
                        maxWidth: index == lines - 1 && lines > 1 ? 220 : (width ?? .infinity),
                        minHeight: height,
                        maxHeight: height
                    )
            }
        }
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 1.0).repeatForever(autoreverses: true)) {
                phase = true
            }
        }
        .accessibilityHidden(true)
    }
}

public struct GlassEmptyState<ActionContent: View>: View {
    @Environment(\.glassTheme) private var theme
    private let iconKey: String
    private let title: String
    private let description: String?
    private let actionContent: ActionContent

    public init(
        icon: String = GlassGeneratedTokens.IconKey.folderOpen,
        title: String,
        description: String? = nil,
        @ViewBuilder action: () -> ActionContent
    ) {
        self.iconKey = icon
        self.title = title
        self.description = description
        self.actionContent = action()
    }

    public var body: some View {
        let colors = theme.colors

        VStack(spacing: GlassSpacing.s3) {
            GlassIcon(iconKey, size: 28, color: colors.textTertiary)
            Text(title)
                .font(GlassTypography.subheadline)
                .foregroundStyle(colors.textPrimary)
            if let description, !description.isEmpty {
                Text(description)
                    .font(GlassTypography.callout)
                    .foregroundStyle(colors.textSecondary)
                    .multilineTextAlignment(.center)
            }
            actionContent
                .padding(.top, GlassSpacing.s2)
        }
        .padding(.vertical, GlassSpacing.s8)
        .frame(maxWidth: .infinity)
    }
}

public extension GlassEmptyState where ActionContent == EmptyView {
    init(
        icon: String = GlassGeneratedTokens.IconKey.folderOpen,
        title: String,
        description: String? = nil
    ) {
        self.init(icon: icon, title: title, description: description) { EmptyView() }
    }
}
