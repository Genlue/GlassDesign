package com.glassdesign.gallery.sections

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.glassdesign.components.BreadcrumbItem
import com.glassdesign.components.ColumnTone
import com.glassdesign.components.DocumentTabData
import com.glassdesign.components.DrawerSide
import com.glassdesign.components.GlassBadge
import com.glassdesign.components.GlassBreadcrumb
import com.glassdesign.components.GlassButton
import com.glassdesign.components.GlassCard
import com.glassdesign.components.GlassColumnSpec
import com.glassdesign.components.GlassColumns
import com.glassdesign.components.GlassDialog
import com.glassdesign.components.GlassDocumentTabs
import com.glassdesign.components.GlassDrawer
import com.glassdesign.components.GlassEmpty
import com.glassdesign.components.GlassExpandCard
import com.glassdesign.components.GlassInlineMessage
import com.glassdesign.components.GlassMenuButton
import com.glassdesign.components.GlassNavCard
import com.glassdesign.components.GlassNavInfo
import com.glassdesign.components.GlassPopover
import com.glassdesign.components.GlassProgress
import com.glassdesign.components.GlassProgressRing
import com.glassdesign.components.GlassRow
import com.glassdesign.components.GlassSectionTitle
import com.glassdesign.components.GlassSectionWave
import com.glassdesign.components.GlassSheet
import com.glassdesign.components.GlassSkeleton
import com.glassdesign.components.GlassSpinner
import com.glassdesign.components.GlassSplitView
import com.glassdesign.components.GlassStatusBar
import com.glassdesign.components.GlassStatusItem
import com.glassdesign.components.GlassStatusProgress
import com.glassdesign.components.GlassStickyBar
import com.glassdesign.components.GlassSwitch
import com.glassdesign.components.GlassTabs
import com.glassdesign.components.GlassToolbarCustomization
import com.glassdesign.components.GlassToolbarOverflow
import com.glassdesign.components.GlassTooltip
import com.glassdesign.components.LocalGlassToast
import com.glassdesign.components.MessageTone
import com.glassdesign.components.RingSize
import com.glassdesign.components.StatusTone
import com.glassdesign.components.TabItemData
import com.glassdesign.components.ToolbarActionItem
import com.glassdesign.components.ToolbarFieldItem
import com.glassdesign.components.WaveItemData
import com.glassdesign.components.ButtonVariant
import com.glassdesign.gallery.GalleryFixtures
import com.glassdesign.gallery.tr
import com.glassdesign.glass.glassShape
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens

@Composable
fun NavigationScreen(locale: GlassLocale) {
    val toast = LocalGlassToast.current
    var tabId by remember { mutableStateOf("overview") }
    var docTabs by remember {
        mutableStateOf(
            listOf(
                DocumentTabData("t1", "design-tokens.json", dirty = false, pinned = true, closable = false),
                DocumentTabData("t2", "GlassBackdrop.kt", dirty = true, pinned = false, closable = true),
                DocumentTabData("t3", "tokens.rs", dirty = false, pinned = false, closable = true),
            ),
        )
    }
    var activeDocId by remember { mutableStateOf("t1") }
    var waveIdx by remember { mutableIntStateOf(1) }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("面包屑与标签页", "Breadcrumbs, Tabs & Document Tabs", locale))
        GlassCard {
            GlassBreadcrumb(
                items = listOf(
                    BreadcrumbItem("GlassDesign", GlassGeneratedTokens.IconKey.HOUSE) { toast?.show("Root") },
                    BreadcrumbItem("Android", GlassGeneratedTokens.IconKey.LAYERS),
                    BreadcrumbItem("Navigation"),
                ),
            )
            GlassTabs(
                tabs = listOf(
                    TabItemData("overview", tr("概览", "Overview", locale), GlassGeneratedTokens.IconKey.COMPASS),
                    TabItemData("backdrop", "Backdrop", GlassGeneratedTokens.IconKey.SPARKLES),
                    TabItemData("uniffi", "UniFFI", GlassGeneratedTokens.IconKey.SLIDERS),
                ),
                selectedId = tabId,
                onSelect = { tabId = it },
            )
            GlassDocumentTabs(
                tabs = docTabs,
                activeId = activeDocId,
                onSelect = { activeDocId = it },
                onClose = { id ->
                    docTabs = docTabs.filterNot { it.id == id }
                    if (activeDocId == id) activeDocId = docTabs.firstOrNull()?.id ?: ""
                },
                onNewTab = {
                    val idx = docTabs.size + 1
                    val id = "tab-$idx"
                    docTabs = docTabs + DocumentTabData(id, "Draft-$idx.kt")
                    activeDocId = id
                },
            )
        }

        GlassSectionTitle(tr("导航信息与章节波浪", "Nav Info, Cards & Section Wave", locale))
        GlassCard {
            GlassNavInfo(
                title = "AndroidLiquidGlass Stage",
                subtitle = tr("顶部与底部悬浮栏自动采样背景层并随触摸/滚动折射。", "Top and bottom chrome sample live Backdrop layer underneath.", locale),
                icon = GlassGeneratedTokens.IconKey.SPARKLES,
                onClick = { toast?.show("NavInfo clicked") },
            )
            GlassNavCard(
                title = "Rust FFI Parity",
                description = "Color contrast, calendar grids, selection models, and overlay stacking share zero-drift logic.",
                icon = GlassGeneratedTokens.IconKey.LAYERS,
            )
            GlassSectionWave(
                items = listOf(
                    WaveItemData("w0", "Tokens"),
                    WaveItemData("w1", "Backdrop"),
                    WaveItemData("w2", "Layout"),
                    WaveItemData("w3", "Media"),
                ),
                activeIndex = waveIdx,
                onSelect = { waveIdx = it },
            )
        }
    }
}

@Composable
fun PanelsScreen(locale: GlassLocale) {
    var rowToggle by remember { mutableStateOf(true) }
    var expandOpen by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("设置行与展开卡片", "Settings Rows & Expand Card", locale))
        GlassCard {
            GlassRow(
                label = tr("自动跟随暗黑模式", "Automatic Dark Appearance", locale),
                hint = "GlassThemeMode.System",
            ) {
                GlassSwitch(checked = rowToggle, onCheckedChange = { rowToggle = it })
            }
            GlassRow(
                label = tr("Rust 核心库版本", "glass-core Version", locale),
            ) {
                GlassBadge("v0.15.0")
            }
            GlassExpandCard(
                title = tr("跨平台布局适配矩阵", "Adaptive Layout Architecture", locale),
                expanded = expandOpen,
                onExpandedChange = { expandOpen = it },
                trigger = {
                    GlassButton(
                        label = if (expandOpen) tr("收起详情", "Collapse", locale) else tr("展开详情", "Expand", locale),
                        variant = ButtonVariant.Tonal,
                        onClick = { expandOpen = !expandOpen },
                    )
                },
            ) {
                Text(
                    text = "Phone viewports collapse GlassColumns to a single pane while tablets render side-by-side split columns.",
                    color = GlassTheme.colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs13,
                )
            }
        }

        GlassSectionTitle(tr("响应式多栏与双向分栏", "Responsive Columns & SplitView", locale))
        GlassCard {
            val frameShape = glassShape(14.dp)
            GlassColumns(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(frameShape)
                    .border(0.5.dp, GlassTheme.colors.lineSoft, frameShape),
                columns = listOf(
                    GlassColumnSpec(width = 160.dp, tone = ColumnTone.Subtle) {
                        Text("Master Column", color = GlassTheme.colors.textPrimary)
                        Text("Adapts automatically on narrow screens.", color = GlassTheme.colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
                    },
                    GlassColumnSpec(tone = ColumnTone.Plain) {
                        Text("Detail Column", color = GlassTheme.colors.textPrimary)
                        Text("Shares unified 0.5dp hairlines and typography.", color = GlassTheme.colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
                    },
                ),
            )
            GlassSplitView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                first = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("First Pane", color = GlassTheme.colors.textPrimary)
                    }
                },
                second = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Second Pane", color = GlassTheme.colors.textSecondary)
                    }
                },
            )
        }
    }
}

@Composable
fun ToolbarsScreen(locale: GlassLocale) {
    val toast = LocalGlassToast.current
    var stickyActive by remember { mutableStateOf(true) }
    var fields by remember {
        mutableStateOf(
            listOf(
                ToolbarFieldItem("search", "Search", visible = true, locked = true),
                ToolbarFieldItem("filter", "Filter", visible = true, locked = false),
                ToolbarFieldItem("sync", "Sync", visible = true, locked = false),
                ToolbarFieldItem("export", "Export", visible = false, locked = false),
            ),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("粘性工具条、溢出与字段配置", "Sticky Bar, Overflow & Customization", locale))
        GlassCard {
            GlassStickyBar(
                stuck = stickyActive,
                actions = {
                    GlassButton(
                        label = if (stickyActive) "Stuck" else "Inline",
                        variant = ButtonVariant.Tonal,
                        onClick = { stickyActive = !stickyActive },
                    )
                },
            ) {
                Text(tr("粘性玻璃操作栏", "Sticky Utility Bar", locale), color = GlassTheme.colors.textPrimary)
            }

            GlassToolbarOverflow(
                actions = listOf(
                    ToolbarActionItem("new", "New", GlassGeneratedTokens.IconKey.PLUS),
                    ToolbarActionItem("sync", "Sync", GlassGeneratedTokens.IconKey.REFRESH_CW),
                    ToolbarActionItem("filter", "Filter", GlassGeneratedTokens.IconKey.LIST_FILTER),
                    ToolbarActionItem("export", "Export", GlassGeneratedTokens.IconKey.DOWNLOAD),
                ),
                priority = listOf("export", "filter", "sync", "new"),
                maxVisibleWidth = 220.dp,
                onAction = { id -> toast?.show("Toolbar action: $id") },
            )

            GlassToolbarCustomization(fields = fields, onFieldsChange = { fields = it })
        }

        GlassSectionTitle(tr("状态栏与进度指示", "Status Bar", locale))
        GlassCard {
            GlassStatusBar(
                right = {
                    GlassStatusProgress(label = "FFI", progress = 0.85f)
                },
            ) {
                GlassStatusItem(label = "Surface", value = "Backdrop", icon = GlassGeneratedTokens.IconKey.LAYERS, tone = StatusTone.Success)
                GlassStatusItem(label = "Target", value = "Android 15", tone = StatusTone.Neutral)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverlaysScreen(locale: GlassLocale) {
    val toast = LocalGlassToast.current
    var dialogOpen by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    var popoverOpen by remember { mutableStateOf(false) }
    var showInline by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0.66f) }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("对话框、Sheet、抽屉与菜单", "Dialog, Sheet, Drawer & Menu", locale))
        GlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                GlassMenuButton(
                    label = tr("上下文菜单", "Menu", locale),
                    items = GalleryFixtures.menuItems(locale),
                    icon = GlassGeneratedTokens.IconKey.MORE,
                    onSelect = { id -> toast?.show("Selected menu: $id") },
                )
                GlassPopover(
                    open = popoverOpen,
                    onDismiss = { popoverOpen = false },
                    trigger = {
                        GlassButton(label = tr("气泡", "Popover", locale), variant = ButtonVariant.Tonal, onClick = { popoverOpen = true })
                    },
                ) {
                    Text("Anchored via FfiOverlayStack", color = GlassTheme.colors.textPrimary)
                    Text("Supports Back / scrim dismissal.", color = GlassTheme.colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
                }
                GlassButton(label = tr("对话框", "Dialog", locale), onClick = { dialogOpen = true })
                GlassButton(label = tr("底部 Sheet", "Bottom Sheet", locale), onClick = { sheetOpen = true })
                GlassButton(label = tr("右侧抽屉", "Drawer", locale), onClick = { drawerOpen = true })
                GlassTooltip(label = "Long-press tooltip") {
                    GlassBadge("Long-press")
                }
            }
        }

        GlassSectionTitle(tr("Toast、内联提示、进度与骨架屏", "Toasts, Inline, Progress & Skeleton", locale))
        GlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                GlassButton("Info Toast", onClick = { toast?.show("Design tokens active", MessageTone.Info) })
                GlassButton("Success Toast", onClick = { toast?.show("Synced cleanly", MessageTone.Success) })
                GlassButton("Warn Toast", onClick = { toast?.show("High contrast active", MessageTone.Warning) })
                GlassButton("Danger Toast", variant = ButtonVariant.Danger, onClick = { toast?.show("Verification needed", MessageTone.Danger) })
            }

            if (showInline) {
                GlassInlineMessage(
                    title = tr("Backdrop 层级提示", "Backdrop Overlay Active", locale),
                    description = tr("所有弹窗均接入 FfiOverlayStack 托管 zIndex 顺序。", "All modals register on Rust FfiOverlayStack.", locale),
                    tone = MessageTone.Info,
                    dismissible = true,
                    onDismiss = { showInline = false },
                )
            }

            GlassProgress(value = progress, label = tr("同步进度", "Sync Progress", locale))
            Row(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassProgressRing(value = progress, size = RingSize.Md, label = "66%")
                GlassSpinner()
            }
            GlassSkeleton(lines = 2, width = 220.dp)
            GlassEmpty(
                title = tr("无阻塞告警", "No Blocking Warnings", locale),
                description = tr("若关闭上方提示可点按钮恢复。", "Tap below to restore inline message if dismissed.", locale),
            )
            if (!showInline) {
                GlassButton(label = tr("恢复提示", "Restore Banner", locale), onClick = { showInline = true })
            }
        }
    }

    GlassDialog(
        open = dialogOpen,
        title = tr("GlassDialog 对话框", "GlassDialog Modal", locale),
        description = tr("使用 Backdrop 材质面板与 scrim 遮罩呈现。", "Rendered on elevated Backdrop surface over translucent scrim.", locale),
        onDismiss = { dialogOpen = false },
        actions = {
            GlassButton(label = GlassTheme.strings.raw.close, variant = ButtonVariant.Primary, onClick = { dialogOpen = false })
        },
    )

    GlassSheet(
        open = sheetOpen,
        title = tr("原生 Material 3 底部 Sheet", "Native ModalBottomSheet", locale),
        description = tr("贴合 Android 手势拖拽规范。", "Matches native Android modal sheet ergonomics.", locale),
        onDismiss = { sheetOpen = false },
        footer = {
            GlassButton(label = GlassTheme.strings.raw.confirm, variant = ButtonVariant.Primary, onClick = { sheetOpen = false })
        },
    ) {
        Text("All GlassDesign controls fit seamlessly inside modal sheets.", color = GlassTheme.colors.textSecondary)
    }

    GlassDrawer(
        open = drawerOpen,
        onDismiss = { drawerOpen = false },
        side = DrawerSide.Right,
    ) {
        Text("Trailing Glass Drawer", color = GlassTheme.colors.textPrimary)
        GlassButton(label = GlassTheme.strings.raw.close, onClick = { drawerOpen = false })
    }
}
