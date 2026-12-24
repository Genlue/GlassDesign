package com.glassdesign.gallery

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.glassdesign.components.BadgeVariant
import com.glassdesign.components.GlassBadge
import com.glassdesign.components.GlassCapsule
import com.glassdesign.components.GlassFrameworkApp
import com.glassdesign.components.GlassIconButton
import com.glassdesign.components.GlassNavColumn
import com.glassdesign.components.GlassNavItem
import com.glassdesign.components.GlassNavSection
import com.glassdesign.components.GlassOverlayHost
import com.glassdesign.components.GlassTabBar
import com.glassdesign.components.GlassTabBarItem
import com.glassdesign.components.GlassToastHost
import com.glassdesign.components.IconButtonVariant
import com.glassdesign.components.LocalGlassToast
import com.glassdesign.components.rememberGlassToastState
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
import com.glassdesign.glass.GlassSurfacePrimitive
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassOpticsRegistry
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.ThemeMode
import com.glassdesign.tokens.GlassGeneratedTokens

/**
 * Pure iOS 27 / iPadOS 27 SwiftUI GlassDesign showcase — zero legacy desktop baggage:
 * - NO macOS left hamburger drawer on iPhone.
 * - NO desktop Spotlight command palette modal.
 * - Real GPU `AppleGlass-17` optical refraction/specular glass across floating capsules,
 *   bottom `TabView` pill, detached `Tab(role: .search)` button, inline bottom search capsule,
 *   and adaptive iPadOS `GlassNavColumn` sidebar.
 */
@Composable
fun GlassGalleryApp() {
    var themeMode by remember { mutableStateOf(ThemeMode.System) }
    var accentHex by remember { mutableStateOf<String?>(null) }
    var effectsTier by remember { mutableStateOf(GlassEffectsTier.Auto) }
    var locale by remember { mutableStateOf(GlassLocale.ZhCn) }
    var opticsRegistry by remember { mutableStateOf(GlassOpticsRegistry.default()) }
    var transparency by rememberSaveable { mutableStateOf(0.55f) }
    var reduceTransparency by remember { mutableStateOf(false) }

    var currentPage by remember { mutableStateOf(GalleryPage.Framework) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val toastState = rememberGlassToastState()

    val tabItems = remember(locale) {
        listOf(
            GlassTabBarItem(GalleryPage.Framework.id, tr("概览", "Overview", locale), GalleryPage.Framework.iconKey),
            GlassTabBarItem(GalleryPage.Basics.id, tr("基础", "Basics", locale), GalleryPage.Basics.iconKey),
            GlassTabBarItem(GalleryPage.Forms.id, tr("表单", "Forms", locale), GalleryPage.Forms.iconKey),
            GlassTabBarItem(GalleryPage.Data.id, tr("数据", "Data", locale), GalleryPage.Data.iconKey),
        )
    }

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

                GlassFrameworkApp(
                    themeMode = themeMode,
                    accentHex = accentHex,
                    effectsTier = effectsTier,
                    locale = locale,
                    topBar = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            // Authentic iOS 27 navigationTitle: bare crisp title typography, NO capsule box.
                            Text(
                                text = currentPage.title(locale),
                                color = colors.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            GlassCapsule {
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
                            }
                        }
                    },
                    tabletRail = {
                        GlassNavColumn(
                            modifier = Modifier.width(GlassGeneratedTokens.Metrics.navWidth),
                            applySystemBarsPadding = false,
                        ) {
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
                                    fontWeight = FontWeight.Bold,
                                )
                                GlassBadge(
                                    label = "v${GlassCoreBridge.version()}",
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
                    bottomNav = {
                        if (!searchOpen) {
                            GlassTabBar(
                                items = tabItems,
                                selectedId = currentPage.id,
                                onSelect = { id -> currentPage = GalleryPage.fromId(id) },
                                prominentIconName = GlassGeneratedTokens.IconKey.SEARCH,
                                prominentContentDescription = tr("搜索", "Search", locale),
                                onProminentClick = { searchOpen = true },
                            )
                        }
                    },
                    overlays = {
                        // Authentic iOS 27 `Tab(role: .search)` bottom floating Liquid Glass search capsule
                        // + results tray directly above it (replaces legacy desktop Spotlight modal).
                        AnimatedVisibility(
                            visible = searchOpen,
                            enter = fadeIn(spring(dampingRatio = 0.8f, stiffness = 420f)),
                            exit = fadeOut(spring(dampingRatio = 0.85f, stiffness = 460f)),
                        ) {
                            BackHandler(enabled = searchOpen) {
                                searchOpen = false
                                searchQuery = ""
                            }
                            val focusRequester = remember { FocusRequester() }
                            LaunchedEffect(searchOpen) {
                                if (searchOpen) runCatching { focusRequester.requestFocus() }
                            }
                            val matches = remember(searchQuery, locale) {
                                val q = searchQuery.trim().lowercase()
                                if (q.isEmpty()) GalleryPage.entries
                                else GalleryPage.entries.filter {
                                    it.title(locale).lowercase().contains(q) ||
                                        it.subtitle(locale).lowercase().contains(q) ||
                                        it.id.lowercase().contains(q)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = if (colors.isDark) 0.28f else 0.14f))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = {
                                            searchOpen = false
                                            searchQuery = ""
                                        },
                                    ),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .imePadding()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                        .animateEnterExit(
                                            enter = slideInVertically(
                                                animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
                                                initialOffsetY = { it / 2 },
                                            ),
                                            exit = slideOutVertically(
                                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
                                                targetOffsetY = { it / 2 },
                                            ),
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    GlassSurfacePrimitive(
                                        kind = SurfaceKind.Sheet,
                                        shape = glassShape(GlassGeneratedTokens.Radii.xl),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        LazyColumn(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 320.dp)
                                                .padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            items(matches, key = { it.id }) { page ->
                                                val isActive = page == currentPage
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .clip(glassShape(GlassGeneratedTokens.Radii.md))
                                                        .background(
                                                            if (isActive) colors.accent.copy(alpha = 0.92f)
                                                            else Color.Transparent,
                                                        )
                                                        .clickable {
                                                            currentPage = page
                                                            searchOpen = false
                                                            searchQuery = ""
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    GlassIcon(
                                                        key = page.iconKey,
                                                        size = 17.dp,
                                                        tint = if (isActive) colors.textOnAccent else colors.textSecondary,
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = page.title(locale),
                                                            color = if (isActive) colors.textOnAccent else colors.textPrimary,
                                                            fontSize = 14.sp,
                                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = page.subtitle(locale),
                                                            color = if (isActive) colors.textOnAccent.copy(alpha = 0.80f) else colors.textTertiary,
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Bottom floating AppleGlass-17 Search Capsule (exact 52dp height matching TabView).
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        GlassSurfacePrimitive(
                                            kind = SurfaceKind.Capsule,
                                            shape = glassCapsuleShape(),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(52.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                GlassIcon(
                                                    key = GlassGeneratedTokens.IconKey.SEARCH,
                                                    size = 18.dp,
                                                    tint = colors.textSecondary,
                                                )
                                                Box(modifier = Modifier.weight(1f)) {
                                                    if (searchQuery.isEmpty()) {
                                                        Text(
                                                            text = tr("搜索全部章节…", "Search all sections…", locale),
                                                            color = colors.textTertiary,
                                                            fontSize = 15.sp,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                    BasicTextField(
                                                        value = searchQuery,
                                                        onValueChange = { searchQuery = it },
                                                        singleLine = true,
                                                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp),
                                                        cursorBrush = SolidColor(colors.accent),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .focusRequester(focusRequester),
                                                    )
                                                }
                                                if (searchQuery.isNotEmpty()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .clip(CircleShape)
                                                            .background(colors.surfaceControl)
                                                            .clickable { searchQuery = "" },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        GlassIcon(
                                                            key = GlassGeneratedTokens.IconKey.X,
                                                            size = 12.dp,
                                                            tint = colors.textSecondary,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                    onClick = {
                                                        searchOpen = false
                                                        searchQuery = ""
                                                    },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            GlassSurfacePrimitive(
                                                kind = SurfaceKind.Capsule,
                                                shape = glassCapsuleShape(),
                                                interactive = true,
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.size(52.dp),
                                            ) {
                                                GlassIcon(
                                                    key = GlassGeneratedTokens.IconKey.X,
                                                    size = 19.dp,
                                                    tint = colors.textPrimary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        GlassToastHost(
                            state = toastState,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    },
                ) { contentPadding ->
                    val scrollState = rememberScrollState()
                    LaunchedEffect(currentPage) { scrollState.scrollTo(0) }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(contentPadding)
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6),
                    ) {
                        Text(
                            text = currentPage.subtitle(locale),
                            color = colors.textSecondary,
                            fontSize = GlassGeneratedTokens.Typography.fs13,
                        )

                        when (currentPage) {
                            GalleryPage.Framework -> FrameworkDogfoodScreen(locale = locale)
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
