package com.glassdesign.gallery.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.glassdesign.components.CollectionLayout
import com.glassdesign.components.CoverArtSize
import com.glassdesign.components.GlassAudioSpectrum
import com.glassdesign.components.GlassButton
import com.glassdesign.components.ButtonVariant
import com.glassdesign.components.GlassBadge
import com.glassdesign.components.GlassCard
import com.glassdesign.components.GlassCollectionView
import com.glassdesign.components.GlassColorPicker
import com.glassdesign.components.GlassColorWell
import com.glassdesign.components.GlassCoverArt
import com.glassdesign.components.GlassDataTable
import com.glassdesign.components.GlassDropZone
import com.glassdesign.components.GlassEffectsSetting
import com.glassdesign.components.GlassFilePicker
import com.glassdesign.components.GlassRuntimeResourcesSetting
import com.glassdesign.components.GlassList
import com.glassdesign.components.GlassLyricView
import com.glassdesign.components.GlassMediaTile
import com.glassdesign.components.GlassOutline
import com.glassdesign.components.GlassPagination
import com.glassdesign.components.GlassPlayerBar
import com.glassdesign.components.GlassSectionTitle
import com.glassdesign.components.GlassSegmented
import com.glassdesign.components.GlassSegmentedOption
import com.glassdesign.components.GlassSwatches
import com.glassdesign.components.GlassSwitch
import com.glassdesign.components.GlassThemeToggle
import com.glassdesign.components.GlassTile
import com.glassdesign.components.GlassTrackList
import com.glassdesign.components.GlassTreeView
import com.glassdesign.components.ListSelectionMode
import com.glassdesign.components.LocalGlassToast
import com.glassdesign.components.PickedFileItem
import com.glassdesign.components.PlayMode
import com.glassdesign.components.SortSpec
import com.glassdesign.components.SpectrumSize
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.gallery.GalleryFixtures
import com.glassdesign.gallery.tr
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ThemeMode
import com.glassdesign.tokens.GlassGeneratedTokens

@Composable
fun AppearanceScreen(
    locale: GlassLocale,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    accentHex: String?,
    onAccentHexChange: (String?) -> Unit,
    effectsTier: GlassEffectsTier,
    onEffectsTierChange: (GlassEffectsTier) -> Unit,
    cornerSmooth: Boolean,
    onCornerSmoothChange: (Boolean) -> Unit,
    reduceTransparency: Boolean,
    onReduceTransparencyChange: (Boolean) -> Unit,
    transparency: Float = 0.55f,
    onTransparencyChange: ((Float) -> Unit)? = null,
) {
    val toast = LocalGlassToast.current
    var files by remember {
        mutableStateOf(
            listOf(
                PickedFileItem("design-tokens.json", "application/json", 14_280L),
                PickedFileItem("libglass_ffi.so", "application/octet-stream", 920_000L),
            ),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("主题模式与材质分级降级", "Theme & Progressive Glass Tiers", locale))
        GlassCard {
            GlassThemeToggle(themeMode = themeMode, onThemeModeChange = onThemeModeChange)
            GlassEffectsSetting(
                effectsTier = effectsTier,
                onEffectsTierChange = onEffectsTierChange,
                transparency = transparency,
                onTransparencyChange = onTransparencyChange,
            )
            GlassSwitch(
                checked = cornerSmooth,
                onCheckedChange = onCornerSmoothChange,
                label = tr("G2 连续超椭圆圆角 (K=1.15)", "G2 Continuous Smooth Corners", locale),
            )
            GlassSwitch(
                checked = reduceTransparency,
                onCheckedChange = onReduceTransparencyChange,
                label = tr("模拟减少透明度无障碍降级", "Simulate Reduce Transparency", locale),
            )
            GlassBadge(label = "Resolved Tier: ${GlassTheme.resolvedTier.name}")
        }

        GlassRuntimeResourcesSetting(
            title = tr("运行时视觉资源（Runtime Resources）", "Runtime Visual Resources", locale),
        )

        GlassSectionTitle(tr("强调色盘与 HSV 取色器", "Accent Presets & Color Picker", locale))
        GlassCard {
            val resolvedAccent = accentHex ?: GlassTheme.accentHex
            GlassButton(
                label = when {
                    accentHex == null -> tr("当前跟随资源默认强调色", "Following runtime default accent", locale)
                    else -> tr("恢复跟随资源默认", "Follow Runtime Default", locale)
                },
                variant = if (accentHex == null) ButtonVariant.Tonal else ButtonVariant.Default,
                onClick = { onAccentHexChange(null) },
            )
            GlassSwatches(selectedHex = resolvedAccent, onSelectHex = { onAccentHexChange(it) })
            GlassColorWell(
                hex = resolvedAccent,
                onHexChange = { onAccentHexChange(it) },
                label = tr("当前强调色", "Accent Hex", locale),
            )
            GlassColorPicker(hex = resolvedAccent, onHexChange = { onAccentHexChange(it) })
        }

        GlassSectionTitle(tr("文件选择与拖放区", "File Picker & Drop Zone", locale))
        GlassCard {
            GlassFilePicker(files = files, onFilesChange = { files = it }, multiple = true)
            GlassDropZone(
                label = tr("添加示例令牌资源", "Add Sample Token Asset", locale),
                hint = "JSON / SVG / PNG",
                onAddSampleOrPick = {
                    val next = files + PickedFileItem("optics-preset-${files.size + 1}.json", "application/json", 2_048L)
                    files = next
                    toast?.show(tr("已添加示例文件", "Added sample file", locale))
                },
            )
        }
    }
}

@Composable
fun DataScreen(locale: GlassLocale) {
    val toast = LocalGlassToast.current
    val colors = GlassTheme.colors

    var selectedList by remember { mutableStateOf(listOf("and")) }
    var selectedTile by remember { mutableIntStateOf(2) }
    var rows by remember { mutableStateOf(GalleryFixtures.rows) }
    var selectedRows by remember { mutableStateOf(listOf("r1")) }
    var sortSpec by remember { mutableStateOf<SortSpec?>(null) }
    var selectedTree by remember { mutableStateOf("tokens") }
    var selectedOutline by remember { mutableStateOf("o1") }
    var colLayout by remember { mutableStateOf("grid") }
    var selectedCols by remember { mutableStateOf(listOf("c1")) }
    var page by remember { mutableIntStateOf(2) }

    var activeTrackId by remember { mutableStateOf("t1") }
    var playing by remember { mutableStateOf(true) }
    var posMs by remember { mutableLongStateOf(52_000L) }
    var playMode by remember { mutableStateOf(PlayMode.LoopList) }
    var liked by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("磁贴与列表", "Tiles & List", locale))
        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                GlassTile(
                    title = "Windows",
                    subtitle = "Leptos + CSS",
                    icon = GlassGeneratedTokens.IconKey.MONITOR,
                    selected = selectedTile == 0,
                    onClick = { selectedTile = 0 },
                    modifier = Modifier.weight(1f),
                )
                GlassTile(
                    title = "macOS",
                    subtitle = "SwiftUI",
                    icon = GlassGeneratedTokens.IconKey.APP_WINDOW,
                    selected = selectedTile == 1,
                    onClick = { selectedTile = 1 },
                    modifier = Modifier.weight(1f),
                )
                GlassTile(
                    title = "Android",
                    subtitle = "Backdrop",
                    icon = GlassGeneratedTokens.IconKey.LAYERS,
                    selected = selectedTile == 2,
                    onClick = { selectedTile = 2 },
                    modifier = Modifier.weight(1f),
                )
            }

            GlassList(
                items = GalleryFixtures.listItems,
                selectedIds = selectedList,
                onSelectionChange = { selectedList = it },
                onActivate = { toast?.show("Activated: $it") },
            )
        }

        GlassSectionTitle(tr("可排序数据表格 (Rust Sort Engine)", "Sortable Data Table", locale))
        GlassCard {
            GlassDataTable(
                columns = GalleryFixtures.columns,
                rows = rows,
                selectionMode = ListSelectionMode.Multiple,
                selectedIds = selectedRows,
                onSelectionChange = { selectedRows = it },
                sort = sortSpec,
                onSortChange = { sortSpec = it },
                onCellCommit = { rowId, colKey, newValue ->
                    val colIdx = GalleryFixtures.columns.indexOfFirst { it.key == colKey }
                    if (colIdx >= 0) {
                        rows = rows.map { row ->
                            if (row.id == rowId) {
                                val updated = row.cells.toMutableList()
                                if (colIdx < updated.size) updated[colIdx] = newValue
                                row.copy(cells = updated)
                            } else {
                                row
                            }
                        }
                    }
                },
            )
        }

        GlassSectionTitle(tr("树形目录、大纲、集合与分页", "Tree, Outline, Collection & Pagination", locale))
        GlassCard {
            GlassTreeView(
                nodes = GalleryFixtures.treeNodes,
                selectedId = selectedTree,
                onSelect = { selectedTree = it },
                initialExpandedIds = setOf("core"),
            )
            GlassOutline(
                items = GalleryFixtures.outlineItems,
                selectedId = selectedOutline,
                onSelect = { selectedOutline = it },
            )
            GlassSegmented(
                options = listOf(
                    GlassSegmentedOption("grid", tr("网格", "Grid", locale), GlassGeneratedTokens.IconKey.GRID_2X2),
                    GlassSegmentedOption("list", tr("列表", "List", locale), GlassGeneratedTokens.IconKey.LIST),
                ),
                value = colLayout,
                onValueChange = { colLayout = it },
                compact = true,
            )
            GlassCollectionView(
                items = GalleryFixtures.collectionItems,
                selectedIds = selectedCols,
                onSelectionChange = { selectedCols = it },
                layout = if (colLayout == "grid") CollectionLayout.Grid else CollectionLayout.List,
                columns = 2,
            )
            GlassPagination(currentPage = page, totalPages = 10, onPageChange = { page = it })
        }

        GlassSectionTitle(tr("媒体播放与歌词 (Rust Media Engine)", "Media Suite & Lyrics", locale))
        val track = GalleryFixtures.tracks.firstOrNull { it.id == activeTrackId } ?: GalleryFixtures.tracks.first()
        val activeLyricIdx = GalleryFixtures.lyrics.indexOfLast { it.timestampMs <= posMs }.coerceAtLeast(0)
        GlassCard {
            Row(horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5)) {
                GlassCoverArt(title = track.title, size = CoverArtSize.Md, accentColor = colors.accent, playing = playing)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2)) {
                    GlassMediaTile(title = track.title, artist = track.artist, active = playing, onClick = { playing = !playing })
                    GlassAudioSpectrum(active = playing, size = SpectrumSize.Md)
                }
            }
            GlassTrackList(
                tracks = GalleryFixtures.tracks,
                activeTrackId = activeTrackId,
                onSelectTrack = { id ->
                    activeTrackId = id
                    posMs = 0L
                    playing = true
                },
            )
            GlassLyricView(
                lines = GalleryFixtures.lyrics,
                activeIndex = activeLyricIdx,
                onSelectLine = { idx ->
                    posMs = GalleryFixtures.lyrics.getOrNull(idx)?.timestampMs ?: 0L
                },
            )
            GlassPlayerBar(
                track = GalleryFixtures.playerInfo(track),
                positionMs = posMs,
                playing = playing,
                playMode = playMode,
                liked = liked,
                onTogglePlay = { playing = !playing },
                onSeekMs = { posMs = it },
                onPrev = { posMs = 0L },
                onNext = {
                    val nextIdx = (GalleryFixtures.tracks.indexOfFirst { it.id == activeTrackId } + 1) % GalleryFixtures.tracks.size
                    activeTrackId = GalleryFixtures.tracks[nextIdx].id
                    posMs = 0L
                },
                onCyclePlayMode = {
                    val ffiNext = GlassCoreBridge.cyclePlayMode(playMode.toFfi())
                    playMode = PlayMode.fromFfi(ffiNext)
                },
                onToggleLike = { liked = !liked },
            )
        }
    }
}
