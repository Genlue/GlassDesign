package com.glassdesign.gallery.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassdesign.components.ButtonVariant
import com.glassdesign.components.GlassButton
import com.glassdesign.components.GlassCard
import com.glassdesign.components.GlassCommandAction
import com.glassdesign.components.GlassCommandPalette
import com.glassdesign.components.GlassFrameworkApp
import com.glassdesign.components.GlassLoadable
import com.glassdesign.components.GlassLoadableState
import com.glassdesign.components.GlassNavEntry
import com.glassdesign.components.GlassNavigationSplitView
import com.glassdesign.components.GlassNavigationStack
import com.glassdesign.components.GlassTabBar
import com.glassdesign.components.GlassTabBarItem
import com.glassdesign.components.GlassToolbarAction
import com.glassdesign.components.GlassToolbarPriority
import com.glassdesign.components.GlassSectionTitle
import com.glassdesign.components.rememberGlassBarMinimization
import com.glassdesign.glass.GlassSurfacePrimitive
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassTheme

/**
 * Gallery dogfood screen exercising the declarative framework + SwiftUI 27 interaction grammar
 * with minimal-argument call sites and default visual styling.
 */
@Composable
fun FrameworkDogfoodScreen(locale: GlassLocale) {
    val colors = GlassTheme.colors
    val isEn = locale == GlassLocale.En
    fun t(zh: String, en: String) = if (isEn) en else zh

    var loadableMode by remember { mutableStateOf(3) }
    var navPath by remember { mutableStateOf<List<GlassNavEntry>>(emptyList()) }
    var paletteOpen by remember { mutableStateOf(false) }
    var splitOpen by remember { mutableStateOf(true) }
    var tabId by remember { mutableStateOf("overview") }
    val listState = rememberLazyListState()
    val barMinimization = rememberGlassBarMinimization(listState)

    val loadableState: GlassLoadableState<String> = when (loadableMode) {
        0 -> GlassLoadableState.Loading
        1 -> GlassLoadableState.Empty
        2 -> GlassLoadableState.Error(t("模拟网络超时，可点击重试", "Simulated network timeout — tap retry"))
        else -> GlassLoadableState.Ready(t("远程配置与令牌已就绪。", "Remote configuration and tokens are ready."))
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1) Minimal-parameter GlassLoadable four-state switcher
        GlassSectionTitle(t("GlassLoadable 四态一键切换", "GlassLoadable Four-State Switcher"))
        GlassCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(t("加载", "Loading"), { loadableMode = 0 })
                GlassButton(t("空态", "Empty"), { loadableMode = 1 })
                GlassButton(t("错误", "Error"), { loadableMode = 2 })
                GlassButton(t("就绪", "Ready"), { loadableMode = 3 })
            }
            GlassLoadable(state = loadableState, onRetry = { loadableMode = 0 }) { data ->
                Text(text = data, color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 2) Path-based GlassNavigationStack with system BackHandler + smooth AnimatedContent
        GlassSectionTitle(t("GlassNavigationStack 三层导航（支持系统返回）", "GlassNavigationStack Push/Pop & System Back"))
        GlassCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(t("进入一级子页", "Push Detail A"), { navPath = navPath + GlassNavEntry("detail-a", t("子页 A", "Detail A")) })
                GlassButton(t("进入二级子页", "Push Detail B"), { navPath = navPath + GlassNavEntry("detail-b", t("子页 B", "Detail B")) })
                GlassButton(t("打开命令面板", "Command Palette"), { paletteOpen = true })
            }
            GlassNavigationStack(
                path = navPath,
                onPop = { if (navPath.isNotEmpty()) navPath = navPath.dropLast(1) },
                modifier = Modifier.fillMaxWidth().height(320.dp),
                rootTitle = t("声明式框架根页面", "Declarative Root"),
                content = { current ->
                    Column(
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = current?.let { "${it.title} · id=${it.id}" } ?: t("当前位于根页面，按上方按钮压栈", "At root — push an entry above"),
                            color = colors.textSecondary,
                            fontSize = 14.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassButton(t("继续压栈 1", "Push Level 1"), {
                                navPath = navPath + GlassNavEntry("p-${navPath.size + 1}", t("嵌套层 ${navPath.size + 1}", "Nested ${navPath.size + 1}"))
                            })
                            if (current != null) {
                                GlassButton(t("出栈返回", "Pop"), { navPath = navPath.dropLast(1) }, variant = ButtonVariant.Tonal)
                            }
                        }
                    }
                },
            )
        }

        // 3) Full GlassFrameworkApp shell: TabBar minimization on scroll, bottomAccessory slot,
        //    toolbar priority overflow, and command palette via button or Ctrl+K.
        GlassSectionTitle(t("GlassFrameworkApp + TabBar + 附属栏 + 优先级收纳", "GlassFrameworkApp + TabBar + Accessory + Priority Overflow"))
        Text(
            text = t(
                "在下方区域内向下滚动：TabBar 自动进入最小化紧凑态，向上滚动或到底恢复；上方工具栏的 Low 优先级按钮自动收纳进“更多”。",
                "Scroll inside the area below: TabBar minimizes on scroll down and restores on scroll up or bottom; low-priority toolbar actions move into More.",
            ),
            color = colors.textSecondary,
            fontSize = 12.sp,
        )
        GlassFrameworkApp(
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.K) {
                        paletteOpen = true
                        true
                    } else {
                        false
                    }
                },
            themeMode = GlassTheme.themeMode,
            locale = locale,
            bottomNav = {
                GlassTabBar(
                    items = listOf(
                        GlassTabBarItem("overview", t("概览", "Overview"), "layout-grid"),
                        GlassTabBarItem("activity", t("动态", "Activity"), "compass"),
                        GlassTabBarItem("profile", t("我的", "Profile"), "settings"),
                    ),
                    selectedId = tabId,
                    onSelect = { tabId = it },
                    minimizationState = barMinimization,
                )
            },
            bottomMinimization = barMinimization,
            bottomAccessory = {
                GlassSurfacePrimitive(kind = SurfaceKind.Capsule) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(text = t("迷你状态胶囊（Bottom Accessory）", "Mini Status Capsule"), color = colors.textPrimary, fontSize = 12.sp)
                        GlassButton(t("打开面板", "Palette"), { paletteOpen = true })
                    }
                }
            },
            toolbarActions = listOf(
                GlassToolbarAction("share", t("分享页面", "Share Page"), { tabId = "activity" }, icon = "square-pen", pinned = true),
                GlassToolbarAction("filter", t("筛选当前列表", "Filter Items"), { tabId = "overview" }, priority = GlassToolbarPriority.High),
                GlassToolbarAction("export", t("导出完整分析报告", "Export Detailed Report"), { tabId = "profile" }, priority = GlassToolbarPriority.Low),
                GlassToolbarAction("archive", t("归档历史演示数据", "Archive Demo Data"), { tabId = "activity" }, priority = GlassToolbarPriority.Low),
            ),
        ) { contentPadding ->
            LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                items(24) { index ->
                    GlassSurfacePrimitive(
                        kind = SurfaceKind.Capsule,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = t("列表项目 #${index + 1}（当前标签 $tabId）", "Scrollable row #${index + 1} (tab $tabId)"),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        // 4) Adaptive NavigationSplitView with hoisted sidebarOpen state
        GlassSectionTitle(t("GlassNavigationSplitView 自适应分栏", "Adaptive GlassNavigationSplitView"))
        GlassCard {
            GlassButton(
                label = if (splitOpen) t("收起侧边栏", "Close Sidebar") else t("展开侧边栏", "Open Sidebar"),
                onClick = { splitOpen = !splitOpen },
            )
            GlassNavigationSplitView(
                modifier = Modifier.fillMaxWidth().height(280.dp),
                sidebarOpen = splitOpen,
                onSidebarOpenChange = { splitOpen = it },
                sidebar = {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("侧栏导航", "Sidebar"), fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        listOf("首页", "资源", "设置").forEach {
                            Text(it, color = colors.textSecondary, fontSize = 13.sp)
                        }
                    }
                },
                detail = {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(t("Detail 详情区域", "Detail Area"), color = colors.textPrimary)
                    }
                },
            )
        }
    }

    GlassCommandPalette(
        open = paletteOpen,
        actions = listOf(
            GlassCommandAction("go-overview", t("跳转到概览标签", "Switch to Overview tab"), "Tab", "1", "layout-grid"),
            GlassCommandAction("go-activity", t("跳转到动态标签", "Switch to Activity tab"), "Tab", "2", "compass"),
            GlassCommandAction("push-deep", t("在导航栈压入新子页", "Push a new detail page"), "Stack", "↵", "arrow-right"),
        ),
        onExecute = { actionId ->
            when (actionId) {
                "go-overview" -> tabId = "overview"
                "go-activity" -> tabId = "activity"
                "push-deep" -> navPath = navPath + GlassNavEntry("cmd-${navPath.size}", t("命令面板子页", "Palette Detail"))
            }
        },
        onDismiss = { paletteOpen = false },
    )
}
