package com.glassdesign.gallery

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.glassdesign.components.BadgeVariant
import com.glassdesign.components.BindCollapsibleCapsuleToScroll
import com.glassdesign.components.DockItem
import com.glassdesign.components.DockOrientation
import com.glassdesign.components.GlassAppShell
import com.glassdesign.components.GlassBadge
import com.glassdesign.components.GlassButton
import com.glassdesign.components.GlassCollapsibleSearchBar
import com.glassdesign.components.GlassDivider
import com.glassdesign.components.GlassDrawer
import com.glassdesign.components.GlassHeadline
import com.glassdesign.components.GlassTabletNavStyle
import com.glassdesign.components.rememberGlassCollapsibleCapsuleState
import com.glassdesign.components.GlassIconButton
import com.glassdesign.components.GlassNavColumn
import com.glassdesign.components.GlassNavDock
import com.glassdesign.components.GlassNavItem
import com.glassdesign.components.GlassNavSection
import com.glassdesign.components.GlassOverlayHost
import com.glassdesign.components.GlassToastHost
import com.glassdesign.components.GlassToolbar
import com.glassdesign.components.DrawerSide
import com.glassdesign.components.IconButtonVariant
import com.glassdesign.components.LocalGlassToast
import com.glassdesign.components.rememberGlassToastState
import com.glassdesign.components.rememberGlassWidthSizeClass
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.gallery.sections.AppearanceScreen
import com.glassdesign.gallery.sections.BasicsScreen
import com.glassdesign.gallery.sections.DataScreen
import com.glassdesign.gallery.sections.FormsScreen
import com.glassdesign.gallery.sections.FrameworkDogfoodScreen
import com.glassdesign.gallery.sections.NavigationScreen
import com.glassdesign.gallery.sections.OverlaysScreen
import com.glassdesign.gallery.sections.PanelsScreen
import com.glassdesign.gallery.sections.ToolbarsScreen
import com.glassdesign.gallery.sections.TunerScreen
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassOpticsRegistry
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ThemeMode
import com.glassdesign.tokens.GlassGeneratedTokens

@Composable
fun GlassGalleryApp() {
    var themeMode by remember { mutableStateOf(ThemeMode.System) }
    // null = follow runtime resource bundle's accentDefault (or SDK default when no bundle active).
    var accentHex by remember { mutableStateOf<String?>(null) }
    var effectsTier by remember { mutableStateOf(GlassEffectsTier.Auto) }
    var locale by remember { mutableStateOf(GlassLocale.ZhCn) }
    var opticsRegistry by remember { mutableStateOf(GlassOpticsRegistry.default()) }
    var transparency by rememberSaveable { mutableStateOf(0.55f) }
    var reduceTransparency by remember { mutableStateOf(false) }

    var currentPage by remember { mutableStateOf(GalleryPage.Basics) }
    var drawerOpen by remember { mutableStateOf(false) }
    var sideNavExpanded by remember { mutableStateOf(true) }
    var tabletNavStyle by remember { mutableStateOf(GlassTabletNavStyle.FloatingLeft) }
    var smartSearchQuery by remember { mutableStateOf("") }
    val smartCapsuleState = rememberGlassCollapsibleCapsuleState(initialExpanded = true)

    val toastState = rememberGlassToastState()
    val widthSizeClass = rememberGlassWidthSizeClass()
    val showSideNav = widthSizeClass != WindowWidthSizeClass.Compact

    GlassTheme(
        themeMode = themeMode,
        accentHex = accentHex,
        effectsTier = effectsTier,
        locale = locale,
        opticsRegistry = opticsRegistry,
        reduceTransparency = reduceTransparency,
    ) {
        CompositionLocalProvider(LocalGlassToast provides toastState) {
            GlassOverlayHost {
                val colors = GlassTheme.colors
                val view = LocalView.current
                if (!view.isInEditMode) {
                    SideEffect {
                        val window = (view.context as? Activity)?.window
                        if (window != null) {
                            val controller = WindowCompat.getInsetsController(window, view)
                            controller.isAppearanceLightStatusBars = !colors.isDark
                            controller.isAppearanceLightNavigationBars = !colors.isDark
                        }
                    }
                }

                GlassAppShell(
                    widthSizeClass = widthSizeClass,
                    showSideNav = showSideNav,
                    tabletNavStyle = tabletNavStyle,
                    sideNavExpanded = sideNavExpanded,
                    toolbar = {
                        GlassToolbar(
                            title = currentPage.title(locale),
                            subtitle = "GlassDesign v${GlassCoreBridge.version()} · ${if (GlassCoreBridge.isNativeAvailable) "UniFFI" else "Preview Fallback"}",
                            navigationAction = {
                                GlassIconButton(
                                    icon = if (showSideNav && tabletNavStyle == GlassTabletNavStyle.Sidebar && !sideNavExpanded) {
                                        GlassGeneratedTokens.IconKey.PANEL_RIGHT
                                    } else {
                                        GlassGeneratedTokens.IconKey.PANEL_LEFT
                                    },
                                    label = if (showSideNav && tabletNavStyle == GlassTabletNavStyle.Sidebar) {
                                        tr("切换侧边栏", "Toggle Sidebar", locale)
                                    } else {
                                        tr("打开导航抽屉", "Open Navigation", locale)
                                    },
                                    variant = IconButtonVariant.Plain,
                                    onClick = {
                                        if (showSideNav && tabletNavStyle == GlassTabletNavStyle.Sidebar) {
                                            sideNavExpanded = !sideNavExpanded
                                        } else {
                                            drawerOpen = true
                                        }
                                    },
                                )
                            },
                            actions = {
                                if (showSideNav) {
                                    GlassIconButton(
                                        icon = GlassGeneratedTokens.IconKey.LAYOUT_GRID,
                                        label = tr("切换平板导航形态", "Cycle Tablet Dock", locale),
                                        variant = IconButtonVariant.Plain,
                                        onClick = {
                                            tabletNavStyle = when (tabletNavStyle) {
                                                GlassTabletNavStyle.FloatingLeft -> GlassTabletNavStyle.FloatingBottomLeft
                                                GlassTabletNavStyle.FloatingBottomLeft -> GlassTabletNavStyle.Sidebar
                                                GlassTabletNavStyle.Sidebar -> GlassTabletNavStyle.FloatingLeft
                                            }
                                            toastState.show(
                                                when (tabletNavStyle) {
                                                    GlassTabletNavStyle.FloatingLeft -> tr("平板导航：左侧悬浮", "Tablet Nav: Floating Left", locale)
                                                    GlassTabletNavStyle.FloatingBottomLeft -> tr("平板导航：左下悬浮", "Tablet Nav: Bottom-Left", locale)
                                                    GlassTabletNavStyle.Sidebar -> tr("平板导航：侧边栏", "Tablet Nav: Sidebar", locale)
                                                },
                                            )
                                        },
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(0.5.dp)
                                            .height(16.dp)
                                            .background(colors.lineSoft),
                                    )
                                }
                                GlassIconButton(
                                    icon = GlassGeneratedTokens.IconKey.GLOBE,
                                    label = tr("切换语言", "Toggle Locale", locale),
                                    variant = IconButtonVariant.Plain,
                                    onClick = {
                                        locale = if (locale == GlassLocale.ZhCn) GlassLocale.En else GlassLocale.ZhCn
                                    },
                                )
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .height(16.dp)
                                        .background(colors.lineSoft),
                                )
                                GlassIconButton(
                                    icon = when (themeMode) {
                                        ThemeMode.Light -> GlassGeneratedTokens.IconKey.SUN
                                        ThemeMode.Dark -> GlassGeneratedTokens.IconKey.MOON
                                        ThemeMode.System -> GlassGeneratedTokens.IconKey.MONITOR
                                    },
                                    label = tr("切换主题", "Cycle Theme", locale),
                                    variant = IconButtonVariant.Plain,
                                    onClick = { themeMode = themeMode.next() },
                                )
                            },
                        )
                    },
                    navigationRail = {
                        GlassNavColumn(modifier = Modifier.width(GlassGeneratedTokens.Metrics.navWidth)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = GlassGeneratedTokens.Spacing.s4,
                                        vertical = GlassGeneratedTokens.Spacing.s2,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "GlassDesign",
                                    color = colors.textPrimary,
                                    fontSize = GlassGeneratedTokens.Typography.fs15,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                )
                                GlassBadge(
                                    label = GlassTheme.resolvedTier.name,
                                    variant = BadgeVariant.Accent,
                                )
                            }
                            GalleryPageGroup.entries.forEach { group ->
                                GlassNavSection(label = group.title(locale))
                                GalleryPage.entries.filter { it.group == group }.forEach { page ->
                                    GlassNavItem(
                                        icon = page.iconKey,
                                        label = page.title(locale),
                                        selected = currentPage == page,
                                        badge = page.badge,
                                        onClick = { currentPage = page },
                                    )
                                }
                            }
                        }
                    },
                    bottomDock = {
                        val dockPages = remember {
                            listOf(
                                GalleryPage.Basics,
                                GalleryPage.Forms,
                                GalleryPage.Data,
                                GalleryPage.Overlays,
                                GalleryPage.Tuner,
                            )
                        }
                        val dockItems = remember(locale) {
                            dockPages.map { page ->
                                DockItem(
                                    id = page.id,
                                    label = page.title(locale),
                                    icon = page.iconKey,
                                    badge = page.badge,
                                )
                            }
                        }
                        if (showSideNav && tabletNavStyle == GlassTabletNavStyle.FloatingLeft) {
                            GlassNavDock(
                                items = dockItems,
                                selectedId = currentPage.id,
                                onSelect = { selected -> currentPage = GalleryPage.fromId(selected) },
                                orientation = DockOrientation.Left,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                            GlassCollapsibleSearchBar(
                                query = smartSearchQuery,
                                onQueryChange = { smartSearchQuery = it },
                                state = smartCapsuleState,
                                placeholder = tr("搜索组件或参数…", "Search components…", locale),
                                collapsedAlignment = Alignment.CenterEnd,
                                expandedMaxWidth = 320.dp,
                                onSearch = {
                                    if (smartSearchQuery.isNotBlank()) {
                                        toastState.show("Search: $smartSearchQuery")
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                            )
                        } else if (showSideNav && tabletNavStyle == GlassTabletNavStyle.FloatingBottomLeft) {
                            GlassNavDock(
                                items = dockItems,
                                selectedId = currentPage.id,
                                onSelect = { selected -> currentPage = GalleryPage.fromId(selected) },
                                orientation = DockOrientation.Bottom,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
                            GlassCollapsibleSearchBar(
                                query = smartSearchQuery,
                                onQueryChange = { smartSearchQuery = it },
                                state = smartCapsuleState,
                                placeholder = tr("搜索组件或参数…", "Search components…", locale),
                                collapsedAlignment = Alignment.CenterEnd,
                                expandedMaxWidth = 280.dp,
                                onSearch = {
                                    if (smartSearchQuery.isNotBlank()) {
                                        toastState.show("Search: $smartSearchQuery")
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                GlassCollapsibleSearchBar(
                                    query = smartSearchQuery,
                                    onQueryChange = { smartSearchQuery = it },
                                    state = smartCapsuleState,
                                    placeholder = tr("搜索组件或参数…", "Search components…", locale),
                                    collapsedAlignment = Alignment.CenterEnd,
                                    onSearch = {
                                        if (smartSearchQuery.isNotBlank()) {
                                            toastState.show("Search: $smartSearchQuery")
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                                GlassNavDock(
                                    items = dockItems,
                                    selectedId = currentPage.id,
                                    onSelect = { selected -> currentPage = GalleryPage.fromId(selected) },
                                    orientation = DockOrientation.Bottom,
                                )
                            }
                        }
                    },
                    overlayHost = {
                        GlassToastHost(
                            state = toastState,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )

                        GlassDrawer(
                            open = drawerOpen,
                            onDismiss = { drawerOpen = false },
                            side = DrawerSide.Left,
                            width = 276.dp,
                        ) {
                            GlassHeadline(
                                title = "GlassDesign",
                                subtitle = tr("全部展示章节", "All Gallery Sections", locale),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
                            ) {
                                GalleryPageGroup.entries.forEach { group ->
                                    GlassNavSection(label = group.title(locale))
                                    GalleryPage.entries.filter { it.group == group }.forEach { page ->
                                        GlassNavItem(
                                            icon = page.iconKey,
                                            label = page.title(locale),
                                            selected = currentPage == page,
                                            badge = page.badge,
                                            onClick = {
                                                currentPage = page
                                                drawerOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                            GlassButton(
                                label = GlassTheme.strings.raw.close,
                                onClick = { drawerOpen = false },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                ) { contentPadding ->
                    val scrollState = rememberScrollState()
                    BindCollapsibleCapsuleToScroll(state = smartCapsuleState, scrollState = scrollState)
                    LaunchedEffect(currentPage) {
                        scrollState.scrollTo(0)
                        smartCapsuleState.expand()
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(contentPadding),
                        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s7),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2)) {
                            Text(
                                text = currentPage.subtitle(locale),
                                color = colors.textSecondary,
                                fontSize = GlassGeneratedTokens.Typography.fs13,
                            )
                        }

                        when (currentPage) {
                            GalleryPage.Basics -> BasicsScreen(locale = locale)
                            GalleryPage.Forms -> FormsScreen(locale = locale)
                            GalleryPage.Appearance -> AppearanceScreen(
                                locale = locale,
                                themeMode = themeMode,
                                onThemeModeChange = { themeMode = it },
                                accentHex = accentHex,
                                onAccentHexChange = { accentHex = it },
                                effectsTier = effectsTier,
                                onEffectsTierChange = { effectsTier = it },
                                cornerSmooth = opticsRegistry.cornerTrackSmooth,
                                onCornerSmoothChange = { smooth ->
                                    opticsRegistry = opticsRegistry.copy(cornerTrackSmooth = smooth)
                                },
                                reduceTransparency = reduceTransparency,
                                onReduceTransparencyChange = { reduceTransparency = it },
                                transparency = transparency,
                                onTransparencyChange = { next ->
                                    transparency = next
                                    opticsRegistry = opticsRegistry.copy(transparency = next)
                                },
                            )
                            GalleryPage.Data -> DataScreen(locale = locale)
                            GalleryPage.Navigation -> NavigationScreen(locale = locale)
                            GalleryPage.Panels -> PanelsScreen(locale = locale)
                            GalleryPage.Toolbars -> ToolbarsScreen(locale = locale)
                            GalleryPage.Overlays -> OverlaysScreen(locale = locale)
                            GalleryPage.Framework -> FrameworkDogfoodScreen(locale = locale)
                            GalleryPage.Tuner -> TunerScreen(
                                locale = locale,
                                opticsRegistry = opticsRegistry,
                                onOpticsRegistryChange = { opticsRegistry = it },
                            )
                        }
                    }
                }
            }
        }
    }
}
