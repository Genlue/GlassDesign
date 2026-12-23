package com.glassdesign.gallery

import com.glassdesign.components.CollectionItemData
import com.glassdesign.components.ComboboxOption
import com.glassdesign.components.DataColumn
import com.glassdesign.components.DataRow
import com.glassdesign.components.GlassListItem
import com.glassdesign.components.LyricLineItem
import com.glassdesign.components.MenuItemData
import com.glassdesign.components.OutlineItemData
import com.glassdesign.components.PlayerTrackInfo
import com.glassdesign.components.TrackItemData
import com.glassdesign.components.TreeNodeItem
import com.glassdesign.theme.GlassLocale
import com.glassdesign.tokens.GlassGeneratedTokens

enum class GalleryPageGroup {
    Foundations,
    Workspace;

    fun title(locale: GlassLocale): String = when (this to locale) {
        Foundations to GlassLocale.ZhCn -> "基础与表单"
        Foundations to GlassLocale.En -> "Foundations"
        Workspace to GlassLocale.ZhCn -> "布局、反馈与光学"
        else -> "Workspace & Optics"
    }
}

enum class GalleryPage(
    val id: String,
    val group: GalleryPageGroup,
    val iconKey: String,
    val badge: String? = null,
) {
    Basics("basics", GalleryPageGroup.Foundations, GlassGeneratedTokens.IconKey.LAYOUT_GRID),
    Forms("forms", GalleryPageGroup.Foundations, GlassGeneratedTokens.IconKey.SQUARE_PEN),
    Appearance("appearance", GalleryPageGroup.Foundations, GlassGeneratedTokens.IconKey.PALETTE),
    Data("data", GalleryPageGroup.Foundations, GlassGeneratedTokens.IconKey.FOLDER_TREE),
    Navigation("navigation", GalleryPageGroup.Workspace, GlassGeneratedTokens.IconKey.COMPASS),
    Panels("panels", GalleryPageGroup.Workspace, GlassGeneratedTokens.IconKey.COLUMNS_2),
    Toolbars("toolbars", GalleryPageGroup.Workspace, GlassGeneratedTokens.IconKey.APP_WINDOW),
    Overlays("overlays", GalleryPageGroup.Workspace, GlassGeneratedTokens.IconKey.LAYERS),
    Tuner("tuner", GalleryPageGroup.Workspace, GlassGeneratedTokens.IconKey.SPARKLES, badge = "FX"),
    Framework("framework", GalleryPageGroup.Workspace, GlassGeneratedTokens.IconKey.APP_WINDOW, badge = "NEW");

    fun title(locale: GlassLocale): String = when (this to locale) {
        Basics to GlassLocale.ZhCn -> "基础控件"
        Basics to GlassLocale.En -> "Basics"
        Forms to GlassLocale.ZhCn -> "表单与选择"
        Forms to GlassLocale.En -> "Forms"
        Appearance to GlassLocale.ZhCn -> "外观与令牌"
        Appearance to GlassLocale.En -> "Appearance"
        Data to GlassLocale.ZhCn -> "数据与媒体"
        Data to GlassLocale.En -> "Data & Media"
        Navigation to GlassLocale.ZhCn -> "导航"
        Navigation to GlassLocale.En -> "Navigation"
        Panels to GlassLocale.ZhCn -> "面板分栏"
        Panels to GlassLocale.En -> "Panels"
        Toolbars to GlassLocale.ZhCn -> "工具栏"
        Toolbars to GlassLocale.En -> "Toolbars"
        Overlays to GlassLocale.ZhCn -> "浮层反馈"
        Overlays to GlassLocale.En -> "Overlays"
        Framework to GlassLocale.ZhCn -> "框架演示"
        Tuner to GlassLocale.ZhCn -> "光学调节"
        else -> if (this == Framework) "Framework Dogfood" else "Optics Tuner"
    }

    fun subtitle(locale: GlassLocale): String = when (this to locale) {
        Basics to GlassLocale.ZhCn -> "48dp 触控热区、按钮、开关、标签与 Rust SVG 图标。"
        Basics to GlassLocale.En -> "48dp touch targets, buttons, switches, chips, and Rust SVG icons."
        Forms to GlassLocale.ZhCn -> "输入框、滑块、分词标签与 Rust 日历/时间选择器。"
        Forms to GlassLocale.En -> "Text inputs, sliders, tokens, and Rust calendar/time pickers."
        Appearance to GlassLocale.ZhCn -> "Android API 分级玻璃降级、G2 连续圆角与动态强调色。"
        Appearance to GlassLocale.En -> "Progressive Backdrop tiers, G2 continuous corners, and accent palette."
        Data to GlassLocale.ZhCn -> "数据表、树形目录、集合视图与液态玻璃音频播放套件。"
        Data to GlassLocale.En -> "Data table, tree view, collection grid, and media player bar."
        Navigation to GlassLocale.ZhCn -> "面包屑、分段标签、文档标签页、底部 Dock 与章节波浪。"
        Navigation to GlassLocale.En -> "Breadcrumbs, document tabs, floating glass dock, and section wave."
        Panels to GlassLocale.ZhCn -> "设置行、响应式多栏、分隔视图与展开卡片。"
        Panels to GlassLocale.En -> "Flat rows, responsive columns, split view, and expand card."
        Toolbars to GlassLocale.ZhCn -> "吸顶玻璃栏、自适应溢出菜单、字段配置与状态栏。"
        Toolbars to GlassLocale.En -> "Sticky glass bar, toolbar overflow, customization, and status bar."
        Overlays to GlassLocale.ZhCn -> "对话框、底部 Sheet、侧边抽屉、菜单与 Toast 提示。"
        Overlays to GlassLocale.En -> "Dialog, bottom sheet, drawer, menu, popover, and toasts."
        Tuner to GlassLocale.ZhCn -> "实时调节 Backdrop 透镜折射、色散、鲜艳度与高光描边。"
        Framework to GlassLocale.ZhCn -> "声明式导航栈、TabBar、命令面板、Loadable 与底部附属栏最小化一体演示。"
        else -> if (this == Framework) "Declarative stack, TabBar, command palette, Loadable, and bottom accessory minimization." else "Tune real Backdrop lens refraction, dispersion, vibrancy, and rim lighting."
    }

    companion object {
        fun fromId(id: String): GalleryPage = entries.firstOrNull { it.id == id } ?: Basics
    }
}

fun tr(zh: String, en: String, locale: GlassLocale): String =
    if (locale == GlassLocale.ZhCn) zh else en

object GalleryFixtures {
    val listItems = listOf(
        GlassListItem("win", "Windows 11", "Tauri 2 + Leptos + WASM + SVG FE", "117 widgets", GlassGeneratedTokens.IconKey.MONITOR, chevron = true),
        GlassListItem("mac", "macOS 27", "SwiftUI Golden Gate Liquid Glass", "FFI", GlassGeneratedTokens.IconKey.APP_WINDOW, chevron = true),
        GlassListItem("and", "Android 15", "Compose + Kyant0 Backdrop + Capsule", "UniFFI", GlassGeneratedTokens.IconKey.LAYERS, chevron = true),
    )

    val columns = listOf(
        DataColumn("name", "Component", sortable = true, editable = true),
        DataColumn("surface", "Surface", sortable = true),
        DataColumn("tier", "Backdrop", sortable = true),
    )

    val rows = listOf(
        DataRow("r1", listOf("GlassNavDock", "Dock", "AGSL Lens + G2")),
        DataRow("r2", listOf("GlassToolbar", "Chrome", "Blur + Edge Veil")),
        DataRow("r3", listOf("GlassSlider", "Thumb", "Track Refract")),
        DataRow("r4", listOf("GlassDatePicker", "Menu", "Hinnant Epoch")),
    )

    val treeNodes = listOf(
        TreeNodeItem("spec", null, "spec/design-tokens.json", GlassGeneratedTokens.IconKey.FILE_TEXT, "v0.13"),
        TreeNodeItem("core", null, "crates/glass-core", GlassGeneratedTokens.IconKey.FOLDER, "15"),
        TreeNodeItem("tokens", "core", "tokens.rs", GlassGeneratedTokens.IconKey.SPARKLES, "20 opt"),
        TreeNodeItem("ffi", null, "crates/glass-ffi", GlassGeneratedTokens.IconKey.LAYERS, "UniFFI"),
        TreeNodeItem("and", null, "android/glass-design", GlassGeneratedTokens.IconKey.MONITOR, "Compose"),
    )

    val outlineItems = listOf(
        OutlineItemData("o1", "Unified Tokens & Spec", depth = 0, icon = GlassGeneratedTokens.IconKey.SPARKLES),
        OutlineItemData("o2", "G2 Continuous Curvature", depth = 1),
        OutlineItemData("o3", "Backdrop Lens Stage", depth = 0, icon = GlassGeneratedTokens.IconKey.LAYERS),
        OutlineItemData("o4", "API 33 / 31 / 30 Fallbacks", depth = 1),
    )

    val collectionItems = listOf(
        CollectionItemData("c1", "Chrome", "Top App Bar", GlassGeneratedTokens.IconKey.PANEL_LEFT),
        CollectionItemData("c2", "Capsule", "Floating Pills", GlassGeneratedTokens.IconKey.SLIDERS),
        CollectionItemData("c3", "Dock", "Bottom Nav Pill", GlassGeneratedTokens.IconKey.COMPASS),
        CollectionItemData("c4", "Sheet", "Modal Surface", GlassGeneratedTokens.IconKey.APP_WINDOW),
    )

    val tracks = listOf(
        TrackItemData("t1", "Liquid Prism", "Kyant & Glass Ensemble", 218_000L),
        TrackItemData("t2", "Curvature K=1.15", "UniFFI Acoustics", 184_000L),
        TrackItemData("t3", "Ambient Veil", "Horizon Lab", 242_000L),
    )

    val lyrics = listOf(
        LyricLineItem(0L, "Refraction bends smoothly across continuous curves", "光线沿 G2 连续曲率平滑折射"),
        LyricLineItem(48_000L, "One Rust core keeps three native worlds aligned", "一套 Rust 核心对齐三端原生体验"),
        LyricLineItem(96_000L, "Calm neutral glass lets real content breathe", "克制中性玻璃让真正的内容自由呼吸"),
    )

    val comboboxOptions = listOf(
        ComboboxOption("chrome", "Chrome", "Toolbar & Navigation Rail"),
        ComboboxOption("capsule", "Capsule", "Compact Floating Pills"),
        ComboboxOption("dock", "Dock", "Bottom Navigation Bar"),
        ComboboxOption("panel", "Panel", "Elevated Containers"),
        ComboboxOption("sheet", "Sheet", "Modal & Bottom Sheets"),
    )

    fun playerInfo(track: TrackItemData): PlayerTrackInfo =
        PlayerTrackInfo(track.title, track.artist, track.durationMs)

    fun menuItems(locale: GlassLocale): List<MenuItemData> = listOf(
        MenuItemData("sync", tr("同步令牌", "Sync Tokens", locale), GlassGeneratedTokens.IconKey.REFRESH_CW),
        MenuItemData("copy", tr("复制参数", "Copy Optics", locale), GlassGeneratedTokens.IconKey.COPY),
        MenuItemData(
            id = "export",
            label = tr("导出格式", "Export", locale),
            icon = GlassGeneratedTokens.IconKey.DOWNLOAD,
            separatorBefore = true,
            children = listOf(
                MenuItemData("exp-kt", "Kotlin Compose"),
                MenuItemData("exp-swift", "SwiftUI"),
            ),
        ),
        MenuItemData("reset", tr("重置设置", "Reset", locale), GlassGeneratedTokens.IconKey.ROTATE_CCW, danger = true, separatorBefore = true),
    )
}
