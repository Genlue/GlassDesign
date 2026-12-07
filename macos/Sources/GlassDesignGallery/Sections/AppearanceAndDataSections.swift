import GlassCore
import GlassDesign
import SwiftUI

struct AppearanceSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var files: [GlassFileItem] = [
        GlassFileItem(name: "design-tokens.json", mimeType: "application/json", sizeBytes: 14_280),
        GlassFileItem(name: "glass_ffi.xcframework", mimeType: "application/octet-stream", sizeBytes: 1_842_000),
    ]

    var body: some View {
        @Bindable var bindableTheme = theme
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("外观模式与材质降级", "Theme Mode & Material Degradation", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassSegmented(
                        options: FfiThemeMode.allCases.map {
                            GlassSegmentedOption(id: $0, label: theme.themeLabel(for: $0))
                        },
                        selection: $bindableTheme.themeMode
                    )

                    GlassEffectsSetting()

                    GlassToggleSwitch(
                        localized("超椭圆连续圆角 (cornerK = 1.15)", "Continuous Superellipse Corners (K = 1.15)", locale: locale),
                        isOn: $bindableTheme.cornerSmooth
                    )
                }
            }

            GlassSection(localized("动态强调色引擎 (WCAG Contrast)", "Dynamic Accent Palette Engine (WCAG Contrast)", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassColorSwatches(selectedHex: $bindableTheme.accentHex)

                    HStack(alignment: .top, spacing: GlassSpacing.s8) {
                        GlassColorPicker(hex: $bindableTheme.accentHex, width: 248)

                        VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                            GlassColorWell(
                                hex: $bindableTheme.accentHex,
                                label: localized("当前强调色", "Active Accent", locale: locale)
                            )

                            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                                paletteChip("accent", theme.colors.accent, text: theme.colors.textOnAccent)
                                paletteChip("accentHover", theme.colors.accentHover, text: theme.colors.textOnAccent)
                                paletteChip("accentSoft", theme.colors.accentSoft, text: theme.colors.textPrimary)
                                paletteChip("accentRing", theme.colors.accentRing, text: theme.colors.textPrimary)
                            }
                        }
                    }
                }
            }

            GlassSection(localized("文件选择与拖放区", "File Picker & Drop Zone", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassFilePicker(
                        files: $files,
                        label: localized("资源附件", "Asset Attachments", locale: locale),
                        accept: ".json,.svg,.png,.swift,.kt",
                        multiple: true,
                        maxFiles: 6
                    )

                    GlassDropZone(
                        files: $files,
                        label: localized("拖放设计资源或令牌快照", "Drop design assets or token snapshots", locale: locale),
                        hint: "JSON / PNG / SVG"
                    )
                }
            }
        }
    }

    private func paletteChip(_ title: String, _ fill: Color, text: Color) -> some View {
        HStack {
            Text(title)
                .font(GlassTypography.mono)
                .foregroundStyle(text)
            Spacer()
        }
        .padding(.horizontal, GlassSpacing.s5)
        .padding(.vertical, GlassSpacing.s3)
        .frame(width: 220)
        .background(fill, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
    }
}

struct DataSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var selectedListIds: [String] = ["l2"]
    @State private var selectedTileIndex: Int = 0
    @State private var rows: [FfiDataRow] = GallerySampleData.initialRows
    @State private var selectedRowIds: [String] = ["r1"]
    @State private var sortSpec: FfiSortSpec?
    @State private var expandedTreeIds: Set<String> = ["core"]
    @State private var selectedTreeId: String? = "core-tokens"
    @State private var selectedOutlineId: String = "o1"
    @State private var collectionLayoutGrid: Bool = true
    @State private var selectedCollectionIds: [String] = ["c2"]
    @State private var currentPage: Int = 2

    // Media showcase state
    @State private var tracks: [GlassTrackItem] = GallerySampleData.tracks
    @State private var activeTrackId: String = "t1"
    @State private var isPlaying: Bool = true
    @State private var currentMs: UInt64 = 48_000
    @State private var volume: Double = 0.72
    @State private var isMuted: Bool = false
    @State private var playMode: FfiPlayMode = .loopList

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("磁贴与结构化列表", "Tiles & Structured List", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    HStack(spacing: GlassSpacing.s4) {
                        GlassTile(
                            icon: GlassGeneratedTokens.IconKey.monitor,
                            title: "Windows 11",
                            subtitle: "Leptos + CSS + SVG FE",
                            badge: "v0.13",
                            selected: selectedTileIndex == 0
                        ) { selectedTileIndex = 0 }

                        GlassTile(
                            icon: GlassGeneratedTokens.IconKey.appWindow,
                            title: "macOS 27",
                            subtitle: "SwiftUI Golden Gate",
                            badge: "SwiftUI",
                            selected: selectedTileIndex == 1
                        ) { selectedTileIndex = 1 }

                        GlassTile(
                            icon: GlassGeneratedTokens.IconKey.layers,
                            title: "Android",
                            subtitle: "Compose + Backdrop",
                            badge: "UniFFI",
                            selected: selectedTileIndex == 2
                        ) { selectedTileIndex = 2 }
                    }

                    GlassList(
                        items: GallerySampleData.listItems,
                        selectionMode: .single,
                        selectedIds: $selectedListIds
                    ) { activated in
                        toastCenter.show("Activated: \(activated)", tone: .info)
                    }
                }
            }

            GlassSection(localized("可排序 / 可编辑数据表格", "Sortable & Editable Data Table", locale: locale)) {
                GlassDataTable(
                    columns: GallerySampleData.tableColumns,
                    rows: rows,
                    selectionMode: .multiple,
                    selectedIds: $selectedRowIds,
                    sort: $sortSpec,
                    maxHeight: 230,
                    onCellCommit: { edit in
                        if let rIdx = rows.firstIndex(where: { $0.id == edit.rowId }),
                           let cIdx = GallerySampleData.tableColumns.firstIndex(where: { $0.key == edit.columnKey }),
                           cIdx < rows[rIdx].cells.count {
                            rows[rIdx].cells[cIdx] = edit.value
                            toastCenter.show("Updated \(edit.columnKey) -> \(edit.value)", tone: .success)
                        }
                    }
                )
            }

            GlassSection(localized("虚拟树视图与大纲", "Tree View & Document Outline", locale: locale)) {
                HStack(alignment: .top, spacing: GlassSpacing.s6) {
                    GlassTreeView(
                        nodes: GallerySampleData.treeNodes,
                        expandedIds: $expandedTreeIds,
                        selectedId: $selectedTreeId,
                        maxHeight: 210
                    )

                    GlassOutline(
                        items: GallerySampleData.outlineItems,
                        selectedId: $selectedOutlineId
                    )
                    .frame(width: 260)
                }
            }

            GlassSection(
                localized("集合视图与分页", "Collection View & Pagination", locale: locale)
            ) {
                VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                    GlassSegmented(
                        options: [
                            GlassSegmentedOption(id: true, label: localized("网格", "Grid", locale: locale), icon: GlassGeneratedTokens.IconKey.grid2x2),
                            GlassSegmentedOption(id: false, label: localized("列表", "List", locale: locale), icon: GlassGeneratedTokens.IconKey.list),
                        ],
                        selection: $collectionLayoutGrid,
                        size: .sm
                    )

                    GlassCollectionView(
                        items: GallerySampleData.collectionItems,
                        layout: collectionLayoutGrid ? .grid(columns: 3) : .list,
                        selectionMode: .multiple,
                        selectedIds: $selectedCollectionIds
                    )

                    GlassPagination(currentPage: $currentPage, totalPages: 12)
                }
            }

            GlassSection(localized("媒体播放套件 (Rust Media Engine)", "Media Playback Suite", locale: locale)) {
                let currentTrack = tracks.first(where: { $0.id == activeTrackId }) ?? tracks[0]
                let activeLyricIndex = max(
                    0,
                    GallerySampleData.lyrics.lastIndex(where: { $0.timeMs <= currentMs }) ?? 0
                )

                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    HStack(spacing: GlassSpacing.s6) {
                        GlassCoverArt(
                            title: currentTrack.title,
                            accentColors: [theme.colors.accent, theme.colors.accentHover],
                            size: .lg,
                            isPlaying: isPlaying
                        )

                        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                            GlassMediaTile(
                                title: currentTrack.title,
                                subtitle: "\(currentTrack.artist) — \(currentTrack.album)",
                                qualityBadge: "24-bit Lossless",
                                isPlaying: isPlaying
                            ) {
                                isPlaying.toggle()
                            }
                            GlassAudioSpectrum(bars: GallerySampleData.spectrumBars, active: isPlaying, size: .normal)
                        }
                    }

                    HStack(alignment: .top, spacing: GlassSpacing.s6) {
                        GlassTrackList(
                            tracks: tracks,
                            activeTrackId: activeTrackId,
                            onSelectTrack: { track in
                                activeTrackId = track.id
                                currentMs = 12_000
                                isPlaying = true
                            },
                            onToggleLike: { toggled in
                                if let idx = tracks.firstIndex(where: { $0.id == toggled.id }) {
                                    let existing = tracks[idx]
                                    tracks[idx] = GlassTrackItem(
                                        id: existing.id,
                                        title: existing.title,
                                        artist: existing.artist,
                                        album: existing.album,
                                        durationMs: existing.durationMs,
                                        liked: !existing.liked
                                    )
                                }
                            }
                        )

                        GlassLyricView(
                            lines: GallerySampleData.lyrics,
                            activeIndex: activeLyricIndex
                        ) { seekMs in
                            currentMs = seekMs
                        }
                        .frame(width: 320, height: 180)
                    }

                    GlassPlayerBar(
                        track: currentTrack,
                        isPlaying: $isPlaying,
                        currentMs: $currentMs,
                        durationMs: currentTrack.durationMs,
                        volume: $volume,
                        isMuted: $isMuted,
                        playMode: $playMode,
                        spectrumBars: GallerySampleData.spectrumBars,
                        onPrevious: {
                            activeTrackId = tracks.first?.id ?? "t1"
                            currentMs = 0
                        },
                        onNext: {
                            activeTrackId = tracks.last?.id ?? "t3"
                            currentMs = 0
                        },
                        onToggleLike: {
                            if let idx = tracks.firstIndex(where: { $0.id == currentTrack.id }) {
                                let t = tracks[idx]
                                tracks[idx] = GlassTrackItem(id: t.id, title: t.title, artist: t.artist, album: t.album, durationMs: t.durationMs, liked: !t.liked)
                            }
                        }
                    )
                }
            }
        }
    }
}
