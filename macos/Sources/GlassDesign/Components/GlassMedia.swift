import GlassCore
import SwiftUI

// MARK: - Cover Art

public enum GlassCoverArtSize: Sendable {
    case sm
    case md
    case lg
    case xl

    var dimension: CGFloat {
        switch self {
        case .sm: return 40
        case .md: return 56
        case .lg: return 112
        case .xl: return 196
        }
    }

    var cornerRadius: CGFloat {
        switch self {
        case .sm: return 8
        case .md: return 10
        case .lg: return 14
        case .xl: return 18
        }
    }
}

public struct GlassCoverArt: View {
    @Environment(\.glassTheme) private var theme
    private let title: String
    private let accentColors: [Color]
    private let size: GlassCoverArtSize
    private let isPlaying: Bool

    public init(
        title: String = "Album",
        accentColors: [Color] = [Color.blue, Color.purple],
        size: GlassCoverArtSize = .md,
        isPlaying: Bool = false
    ) {
        self.title = title
        self.accentColors = accentColors
        self.size = size
        self.isPlaying = isPlaying
    }

    public var body: some View {
        let dim = size.dimension
        let radius = size.cornerRadius
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)

        ZStack {
            LinearGradient(
                colors: accentColors,
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            GlassIcon(
                GlassGeneratedTokens.MediaIconKey.disc,
                size: dim * 0.48,
                color: Color.white.opacity(0.92)
            )
        }
        .frame(width: dim, height: dim)
        .clipShape(shape)
        .overlay(shape.strokeBorder(Color.white.opacity(0.22), lineWidth: 1))
        .shadow(
            color: (accentColors.first ?? theme.colors.accent).opacity(isPlaying ? 0.32 : 0.14),
            radius: isPlaying ? 12 : 4,
            y: isPlaying ? 6 : 2
        )
        .accessibilityLabel(title)
    }
}

// MARK: - Audio Spectrum (Normalized via Rust normalizeSpectrumBar)

public enum GlassSpectrumSize: Sendable {
    case compact
    case normal
    case large

    var barWidth: CGFloat {
        switch self {
        case .compact: return 2.5
        case .normal: return 3.5
        case .large: return 5.0
        }
    }

    var maxHeight: CGFloat {
        switch self {
        case .compact: return 16
        case .normal: return 26
        case .large: return 40
        }
    }
}

public struct GlassAudioSpectrum: View {
    @Environment(\.glassTheme) private var theme
    private let bars: [Float]
    private let active: Bool
    private let size: GlassSpectrumSize

    public init(bars: [Float], active: Bool = true, size: GlassSpectrumSize = .normal) {
        self.bars = bars.isEmpty ? Array(repeating: Float(0.25), count: 12) : bars
        self.active = active
        self.size = size
    }

    public var body: some View {
        let colors = theme.colors

        HStack(alignment: .center, spacing: 2.5) {
            ForEach(Array(bars.enumerated()), id: \.offset) { _, raw in
                let level = GlassMediaEngine.normalizeSpectrumBar(raw, active: active)
                Capsule()
                    .fill(active ? colors.accent : colors.textTertiary.opacity(0.5))
                    .frame(width: size.barWidth, height: max(3, size.maxHeight * level))
            }
        }
        .frame(height: size.maxHeight)
        .accessibilityLabel("Audio Spectrum")
    }
}

// MARK: - Media Tile & Track List

public struct GlassMediaTile: View {
    @Environment(\.glassTheme) private var theme
    private let title: String
    private let subtitle: String
    private let qualityBadge: String?
    private let isPlaying: Bool
    private let onTap: (() -> Void)?

    public init(
        title: String,
        subtitle: String,
        qualityBadge: String? = nil,
        isPlaying: Bool = false,
        onTap: (() -> Void)? = nil
    ) {
        self.title = title
        self.subtitle = subtitle
        self.qualityBadge = qualityBadge
        self.isPlaying = isPlaying
        self.onTap = onTap
    }

    public var body: some View {
        let colors = theme.colors
        HStack(spacing: GlassSpacing.s4) {
            GlassCoverArt(title: title, size: .md, isPlaying: isPlaying)

            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(GlassTypography.bodyMedium)
                    .foregroundStyle(isPlaying ? colors.accent : colors.textPrimary)
                    .lineLimit(1)
                Text(subtitle)
                    .font(GlassTypography.caption)
                    .foregroundStyle(colors.textSecondary)
                    .lineLimit(1)
            }

            Spacer(minLength: GlassSpacing.s3)

            if let qualityBadge, !qualityBadge.isEmpty {
                GlassBadge(qualityBadge, variant: .accent)
            }
        }
        .padding(GlassSpacing.s3)
        .background(
            isPlaying ? colors.accentSoft : colors.surfaceCard,
            in: RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous)
        )
        .contentShape(Rectangle())
        .onTapGesture { onTap?() }
    }
}

public struct GlassTrackItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let artist: String
    public let album: String
    public let durationMs: UInt64
    public let liked: Bool

    public init(
        id: String,
        title: String,
        artist: String,
        album: String = "",
        durationMs: UInt64,
        liked: Bool = false
    ) {
        self.id = id
        self.title = title
        self.artist = artist
        self.album = album
        self.durationMs = durationMs
        self.liked = liked
    }
}

public struct GlassTrackList: View {
    @Environment(\.glassTheme) private var theme
    private let tracks: [GlassTrackItem]
    private let activeTrackId: String?
    private let onSelectTrack: (GlassTrackItem) -> Void
    private let onToggleLike: ((GlassTrackItem) -> Void)?

    public init(
        tracks: [GlassTrackItem],
        activeTrackId: String? = nil,
        onSelectTrack: @escaping (GlassTrackItem) -> Void,
        onToggleLike: ((GlassTrackItem) -> Void)? = nil
    ) {
        self.tracks = tracks
        self.activeTrackId = activeTrackId
        self.onSelectTrack = onSelectTrack
        self.onToggleLike = onToggleLike
    }

    public var body: some View {
        let colors = theme.colors

        VStack(spacing: 0) {
            ForEach(Array(tracks.enumerated()), id: \.element.id) { index, track in
                let isActive = (track.id == activeTrackId)

                HStack(spacing: GlassSpacing.s4) {
                    Group {
                        if isActive {
                            GlassIcon(GlassGeneratedTokens.MediaIconKey.music, size: 13, color: colors.accent)
                        } else {
                            Text("\(index + 1)")
                                .font(GlassTypography.caption)
                                .monospacedDigit()
                                .foregroundStyle(colors.textTertiary)
                        }
                    }
                    .frame(width: 22)

                    VStack(alignment: .leading, spacing: 1) {
                        Text(track.title)
                            .font(GlassTypography.bodyMedium)
                            .foregroundStyle(isActive ? colors.accent : colors.textPrimary)
                            .lineLimit(1)
                        Text(track.artist)
                            .font(GlassTypography.caption)
                            .foregroundStyle(colors.textSecondary)
                            .lineLimit(1)
                    }

                    Spacer(minLength: GlassSpacing.s4)

                    if !track.album.isEmpty {
                        Text(track.album)
                            .font(GlassTypography.callout)
                            .foregroundStyle(colors.textTertiary)
                            .lineLimit(1)
                            .frame(maxWidth: 160, alignment: .leading)
                    }

                    if let onToggleLike {
                        Button {
                            onToggleLike(track)
                        } label: {
                            GlassIcon(
                                track.liked ? GlassGeneratedTokens.MediaIconKey.heartFilled : GlassGeneratedTokens.IconKey.heart,
                                size: 13,
                                color: track.liked ? colors.danger : colors.textTertiary
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(track.liked ? "Unlike \(track.title)" : "Like \(track.title)")
                    }

                    Text(GlassMediaEngine.formatDuration(ms: track.durationMs))
                        .font(GlassTypography.callout)
                        .monospacedDigit()
                        .foregroundStyle(colors.textSecondary)
                        .frame(width: 46, alignment: .trailing)
                }
                .padding(.horizontal, GlassSpacing.s4)
                .padding(.vertical, GlassSpacing.s3)
                .background(
                    isActive ? colors.accentSoft : Color.clear,
                    in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                )
                .contentShape(Rectangle())
                .onTapGesture {
                    onSelectTrack(track)
                }

                if index < tracks.count - 1 {
                    GlassDivider()
                }
            }
        }
    }
}

// MARK: - Lyric View (Powered by Rust Lyric State & Critically Damped Spring)

public struct GlassLyricLine: Identifiable, Hashable, Sendable {
    public let id: String
    public let timeMs: UInt64
    public let text: String
    public let translation: String?

    public init(id: String = UUID().uuidString, timeMs: UInt64, text: String, translation: String? = nil) {
        self.id = id
        self.timeMs = timeMs
        self.text = text
        self.translation = translation
    }
}

public struct GlassLyricView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private let lines: [GlassLyricLine]
    private let activeIndex: Int?
    private let onSeek: ((UInt64) -> Void)?

    public init(
        lines: [GlassLyricLine],
        activeIndex: Int?,
        onSeek: ((UInt64) -> Void)? = nil
    ) {
        self.lines = lines
        self.activeIndex = activeIndex
        self.onSeek = onSeek
    }

    public var body: some View {
        let colors = theme.colors

        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: GlassSpacing.s4) {
                    ForEach(Array(lines.enumerated()), id: \.element.id) { idx, line in
                        let state = GlassMediaEngine.lyricLineState(index: idx, activeIndex: activeIndex)
                        let dist = abs(idx - (activeIndex ?? idx))
                        let opacity: Double = switch state {
                        case .active: 1.0
                        case .past: max(0.32, 0.62 - Double(dist) * 0.08)
                        case .future: max(0.35, 0.72 - Double(dist) * 0.09)
                        }

                        Button {
                            onSeek?(line.timeMs)
                        } label: {
                            HStack(alignment: .firstTextBaseline, spacing: GlassSpacing.s4) {
                                Text(GlassMediaEngine.formatLyricTimestamp(ms: line.timeMs))
                                    .font(GlassTypography.mono)
                                    .foregroundStyle(colors.textTertiary)
                                    .frame(width: 48, alignment: .leading)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(line.text)
                                        .font(state == .active ? GlassTypography.headline : GlassTypography.subheadline)
                                        .foregroundStyle(state == .active ? colors.accent : colors.textPrimary)
                                    if let trans = line.translation, !trans.isEmpty {
                                        Text(trans)
                                            .font(GlassTypography.callout)
                                            .foregroundStyle(colors.textSecondary)
                                    }
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.vertical, GlassSpacing.s2)
                            .padding(.horizontal, GlassSpacing.s3)
                            .background(
                                state == .active ? colors.accentSoft : Color.clear,
                                in: RoundedRectangle(cornerRadius: 8, style: .continuous)
                            )
                            .opacity(opacity)
                        }
                        .buttonStyle(.plain)
                        .id(line.id)
                    }
                }
                .padding(GlassSpacing.s4)
            }
            .onChange(of: activeIndex) { _, nextIdx in
                guard let nextIdx, lines.indices.contains(nextIdx) else { return }
                let targetId = lines[nextIdx].id
                if reduceMotion {
                    proxy.scrollTo(targetId, anchor: .center)
                } else {
                    withAnimation(.spring(response: 0.42, dampingFraction: 0.96)) {
                        proxy.scrollTo(targetId, anchor: .center)
                    }
                }
            }
        }
    }
}

// MARK: - Floating Liquid Glass Player Bar

public struct GlassPlayerBar: View {
    @Environment(\.glassTheme) private var theme

    private let track: GlassTrackItem?
    @Binding private var isPlaying: Bool
    @Binding private var currentMs: UInt64
    private let durationMs: UInt64
    @Binding private var volume: Double
    @Binding private var isMuted: Bool
    @Binding private var playMode: FfiPlayMode
    private let spectrumBars: [Float]
    private let qualityLabel: String?
    private let onPrevious: () -> Void
    private let onNext: () -> Void
    private let onToggleLike: (() -> Void)?

    public init(
        track: GlassTrackItem?,
        isPlaying: Binding<Bool>,
        currentMs: Binding<UInt64>,
        durationMs: UInt64,
        volume: Binding<Double>,
        isMuted: Binding<Bool>,
        playMode: Binding<FfiPlayMode>,
        spectrumBars: [Float] = [],
        qualityLabel: String? = "Lossless",
        onPrevious: @escaping () -> Void = {},
        onNext: @escaping () -> Void = {},
        onToggleLike: (() -> Void)? = nil
    ) {
        self.track = track
        self._isPlaying = isPlaying
        self._currentMs = currentMs
        self.durationMs = max(1, durationMs)
        self._volume = volume
        self._isMuted = isMuted
        self._playMode = playMode
        self.spectrumBars = spectrumBars
        self.qualityLabel = qualityLabel
        self.onPrevious = onPrevious
        self.onNext = onNext
        self.onToggleLike = onToggleLike
    }

    public var body: some View {
        let colors = theme.colors

        HStack(spacing: GlassSpacing.s6) {
            // Leading: Cover + Track Info
            HStack(spacing: GlassSpacing.s4) {
                GlassCoverArt(title: track?.title ?? "Idle", size: .sm, isPlaying: isPlaying)
                VStack(alignment: .leading, spacing: 1) {
                    Text(track?.title ?? "No Track")
                        .font(GlassTypography.bodyMedium)
                        .foregroundStyle(colors.textPrimary)
                        .lineLimit(1)
                    Text(track?.artist ?? "—")
                        .font(GlassTypography.caption)
                        .foregroundStyle(colors.textSecondary)
                        .lineLimit(1)
                }
                if let track, let onToggleLike {
                    GlassIconButton(
                        icon: track.liked ? GlassGeneratedTokens.MediaIconKey.heartFilled : GlassGeneratedTokens.IconKey.heart,
                        label: "Like",
                        variant: .plain,
                        size: .sm,
                        action: onToggleLike
                    )
                }
            }
            .frame(minWidth: 160, alignment: .leading)

            // Center: Transport & Scrubbable Timeline
            VStack(spacing: 4) {
                HStack(spacing: GlassSpacing.s3) {
                    GlassIconButton(
                        icon: GlassMediaEngine.iconKey(for: playMode),
                        label: "Cycle Play Mode",
                        variant: .plain,
                        size: .sm
                    ) {
                        playMode = GlassMediaEngine.nextMode(playMode)
                    }

                    GlassIconButton(
                        icon: GlassGeneratedTokens.MediaIconKey.skipBack,
                        label: "Previous",
                        variant: .plain,
                        size: .sm,
                        action: onPrevious
                    )

                    GlassIconButton(
                        icon: isPlaying ? GlassGeneratedTokens.IconKey.pause : GlassGeneratedTokens.IconKey.play,
                        label: isPlaying ? "Pause" : "Play",
                        variant: .tonal,
                        size: .md
                    ) {
                        isPlaying.toggle()
                    }

                    GlassIconButton(
                        icon: GlassGeneratedTokens.MediaIconKey.skipForward,
                        label: "Next",
                        variant: .plain,
                        size: .sm,
                        action: onNext
                    )
                }

                HStack(spacing: GlassSpacing.s3) {
                    Text(GlassMediaEngine.formatDuration(ms: currentMs))
                        .font(GlassTypography.caption)
                        .monospacedDigit()
                        .foregroundStyle(colors.textSecondary)

                    GlassSlider(
                        value: Binding(
                            get: { Double(currentMs) },
                            set: { currentMs = UInt64(max(0, $0.rounded())) }
                        ),
                        min: 0,
                        max: Double(durationMs),
                        step: 1000,
                        label: "Playback Progress"
                    )
                    .frame(minWidth: 160, maxWidth: 260)

                    Text(GlassMediaEngine.formatDuration(ms: durationMs))
                        .font(GlassTypography.caption)
                        .monospacedDigit()
                        .foregroundStyle(colors.textSecondary)
                }
            }

            // Trailing: Spectrum, Quality & Volume
            HStack(spacing: GlassSpacing.s4) {
                GlassAudioSpectrum(bars: spectrumBars, active: isPlaying, size: .compact)

                if let qualityLabel, !qualityLabel.isEmpty {
                    GlassBadge(qualityLabel, variant: .accent)
                }

                GlassIconButton(
                    icon: isMuted ? GlassGeneratedTokens.IconKey.volumeX : GlassGeneratedTokens.MediaIconKey.volume1,
                    label: isMuted ? "Unmute" : "Mute",
                    variant: .plain,
                    size: .sm
                ) {
                    isMuted.toggle()
                }

                GlassSlider(
                    value: isMuted ? .constant(0) : $volume,
                    min: 0,
                    max: 1,
                    step: 0.02,
                    label: "Volume"
                )
                .frame(width: 72)
            }
        }
        .padding(.horizontal, GlassSpacing.s6)
        .padding(.vertical, GlassSpacing.s4)
        .glassSurface(.panel, cornerRadius: theme.radii.lg, interactive: false)
    }
}
