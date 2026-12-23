import Foundation
import GlassCore
import GlassDesign
import SwiftUI

enum GallerySection: String, CaseIterable, Identifiable, Hashable, Sendable {
    case basics
    case forms
    case appearance
    case data
    case navigation
    case panels
    case toolbars
    case overlays
    case tuner
    case framework

    var id: String { rawValue }

    enum Group: CaseIterable, Sendable {
        case foundations
        case system

        func title(for locale: FfiLocale) -> String {
            switch (self, locale) {
            case (.foundations, .zhCn): return "基础与表单"
            case (.foundations, .en): return "Foundations"
            case (.system, .zhCn): return "布局、反馈与光学"
            case (.system, .en): return "Workspace & Optics"
            }
        }
    }

    var group: Group {
        switch self {
        case .basics, .forms, .appearance, .data:
            return .foundations
        case .navigation, .panels, .toolbars, .overlays, .tuner, .framework:
            return .system
        }
    }

    var iconKey: String {
        switch self {
        case .basics: return GlassGeneratedTokens.IconKey.layoutGrid
        case .forms: return GlassGeneratedTokens.IconKey.squarePen
        case .appearance: return GlassGeneratedTokens.IconKey.palette
        case .data: return GlassGeneratedTokens.IconKey.folderTree
        case .navigation: return GlassGeneratedTokens.IconKey.compass
        case .panels: return GlassGeneratedTokens.IconKey.columns2
        case .toolbars: return GlassGeneratedTokens.IconKey.appWindow
        case .overlays: return GlassGeneratedTokens.IconKey.layers
        case .tuner: return GlassGeneratedTokens.IconKey.sparkles
        case .framework: return GlassGeneratedTokens.IconKey.appWindow
        }
    }

    var badge: String? {
        switch self {
        case .tuner: return "FFI"
        case .framework: return "26+"
        default: return nil
        }
    }

    func title(for locale: FfiLocale) -> String {
        switch (self, locale) {
        case (.basics, .zhCn): return "基础控件"
        case (.basics, .en): return "Basics"
        case (.forms, .zhCn): return "表单与选择器"
        case (.forms, .en): return "Forms & Pickers"
        case (.appearance, .zhCn): return "外观与令牌"
        case (.appearance, .en): return "Appearance"
        case (.data, .zhCn): return "数据与媒体"
        case (.data, .en): return "Data & Media"
        case (.navigation, .zhCn): return "导航"
        case (.navigation, .en): return "Navigation"
        case (.panels, .zhCn): return "面板与分栏"
        case (.panels, .en): return "Panels & Split"
        case (.toolbars, .zhCn): return "工具栏与状态"
        case (.toolbars, .en): return "Toolbars"
        case (.overlays, .zhCn): return "浮层与反馈"
        case (.overlays, .en): return "Overlays & Feedback"
        case (.tuner, .zhCn): return "光学调节"
        case (.tuner, .en): return "Optics Tuner"
        case (.framework, .zhCn): return "SwiftUI 框架"
        case (.framework, .en): return "SwiftUI Framework"
        }
    }

    func subtitle(for locale: FfiLocale) -> String {
        switch (self, locale) {
        case (.basics, .zhCn): return "按钮、开关、标签、头像与 Rust FFI SVG 矢量图标。"
        case (.basics, .en): return "Buttons, toggles, chips, avatars, and Rust-backed SVG vector icons."
        case (.forms, .zhCn): return "文本输入、滑块、分词、日期/时间选择器与表单布局。"
        case (.forms, .en): return "Inputs, sliders, tokens, date/time pickers, and validation layout."
        case (.appearance, .zhCn): return "明暗主题、无障碍透明度跟随、连续圆角与强调色板。"
        case (.appearance, .en): return "Theme modes, accessibility transparency, continuous corners, and accent presets."
        case (.data, .zhCn): return "排序/可编辑表格、虚拟树、集合视图与音频播放器套件。"
        case (.data, .en): return "Sortable editable table, tree view, collection layout, and media player."
        case (.navigation, .zhCn): return "面包屑、分段标签、文档标签页、悬浮 Dock 与章节波浪。"
        case (.navigation, .en): return "Breadcrumbs, document tabs, floating glass dock, and section wave."
        case (.panels, .zhCn): return "全高分栏、列表行、可折叠卡片与双向分割视图。"
        case (.panels, .en): return "Full-height columns, flat rows, expandable cards, and split views."
        case (.toolbars, .zhCn): return "吸顶玻璃栏、自适应溢出菜单、字段自定义与状态栏。"
        case (.toolbars, .en): return "Sticky glass bar, adaptive overflow, customization, and status bar."
        case (.overlays, .zhCn): return "菜单、气泡、对话框、抽屉、Toast 与进度反馈。"
        case (.overlays, .en): return "Menus, popovers, dialogs, drawers, toasts, and progress feedback."
        case (.tuner, .zhCn): return "实时驱动 glass-core 20 项光学参数与 SDF 位移尺度预览。"
        case (.tuner, .en): return "Drive 20 Rust glass-core optical parameters and live SDF stage rendering."
        case (.framework, .zhCn): return "原生 NavigationStack、TabBar 液态滑移、⌘K 命令面板、同心圆角与状态切换。"
        case (.framework, .en): return "Native NavigationStack, morphing GlassTabBar, ⌘K palette, concentric corners, and loadable states."
        }
    }
}

func localized(_ zh: String, _ en: String, locale: FfiLocale) -> String {
    locale == .zhCn ? zh : en
}

enum GallerySampleData {
    static let tableColumns: [GlassDataColumn] = [
        GlassDataColumn(key: "name", title: "Component", width: 170, sortable: true, editable: true),
        GlassDataColumn(key: "surface", title: "Surface", width: 110, sortable: true),
        GlassDataColumn(key: "platform", title: "Engines", width: 160, sortable: true),
        GlassDataColumn(key: "status", title: "Parity", width: 100, alignment: .trailing, sortable: true),
    ]

    static let initialRows: [FfiDataRow] = [
        FfiDataRow(id: "r1", cells: ["GlassAppShell", "Chrome", "Leptos + SwiftUI + Compose", "100%"]),
        FfiDataRow(id: "r2", cells: ["GlassButton", "Capsule", "CSS + LiquidGlass + Backdrop", "100%"]),
        FfiDataRow(id: "r3", cells: ["GlassDataTable", "Panel", "Rust glass-core Sort/Edit", "100%"]),
        FfiDataRow(id: "r4", cells: ["GlassNavDock", "Dock", "Interactive Morphing Capsule", "100%"]),
        FfiDataRow(id: "r5", cells: ["GlassDatePicker", "Menu", "Hinnant Epoch Calendar", "100%"]),
        FfiDataRow(id: "r6", cells: ["GlassPlayerBar", "Capsule", "Media Engine + Spectrum", "100%"]),
    ]

    static let treeNodes: [FfiTreeInputNode] = [
        FfiTreeInputNode(id: "spec", parentId: nil, label: "spec/design-tokens.json", icon: GlassGeneratedTokens.IconKey.fileText, badge: "v0.13", disabled: false, loading: false, errorMessage: nil),
        FfiTreeInputNode(id: "core", parentId: nil, label: "crates/glass-core", icon: GlassGeneratedTokens.IconKey.folder, badge: "15 mod", disabled: false, loading: false, errorMessage: nil),
        FfiTreeInputNode(id: "core-tokens", parentId: "core", label: "tokens.rs", icon: GlassGeneratedTokens.IconKey.sparkles, badge: "20 opt", disabled: false, loading: false, errorMessage: nil),
        FfiTreeInputNode(id: "core-dt", parentId: "core", label: "datetime.rs", icon: GlassGeneratedTokens.IconKey.calendarRange, badge: nil, disabled: false, loading: false, errorMessage: nil),
        FfiTreeInputNode(id: "macos", parentId: nil, label: "macos/Sources/GlassDesign", icon: GlassGeneratedTokens.IconKey.appWindow, badge: "SwiftUI", disabled: false, loading: false, errorMessage: nil),
        FfiTreeInputNode(id: "android", parentId: nil, label: "android/glass-design", icon: GlassGeneratedTokens.IconKey.layers, badge: "Compose", disabled: false, loading: false, errorMessage: nil),
    ]

    static let outlineItems: [GlassOutlineItem] = [
        GlassOutlineItem(id: "o1", title: "1. Unified Spec & Optics", depth: 0, icon: GlassGeneratedTokens.IconKey.sparkles),
        GlassOutlineItem(id: "o2", title: "1.1 Chromatic Dispersion", depth: 1),
        GlassOutlineItem(id: "o3", title: "1.2 Superellipse Corners (K=1.15)", depth: 1),
        GlassOutlineItem(id: "o4", title: "2. Golden Gate Native Chrome", depth: 0, icon: GlassGeneratedTokens.IconKey.columns2),
        GlassOutlineItem(id: "o5", title: "2.1 Restrained Glass Discipline", depth: 1),
    ]

    static let collectionItems: [GlassCollectionItem] = [
        GlassCollectionItem(id: "c1", title: "Chrome Layer", subtitle: "Sidebar & Titlebar", icon: GlassGeneratedTokens.IconKey.panelLeft),
        GlassCollectionItem(id: "c2", title: "Capsule Controls", subtitle: "34pt Compact Pills", icon: GlassGeneratedTokens.IconKey.sliders),
        GlassCollectionItem(id: "c3", title: "Dock Surface", subtitle: "Floating Bar & Tabs", icon: GlassGeneratedTokens.IconKey.compass),
        GlassCollectionItem(id: "c4", title: "Menu Popover", subtitle: "Contextual Overlays", icon: GlassGeneratedTokens.IconKey.layers),
        GlassCollectionItem(id: "c5", title: "Sheet & Modal", subtitle: "Transient Dialogs", icon: GlassGeneratedTokens.IconKey.appWindow),
        GlassCollectionItem(id: "c6", title: "Toast Banner", subtitle: "Ephemeral Notices", icon: GlassGeneratedTokens.IconKey.info),
    ]

    static let listItems: [GlassListItem] = [
        GlassListItem(id: "l1", title: "Windows Engine", subtitle: "Tauri 2 + Leptos + WASM + SVG FE", meta: "117 widgets", icon: GlassGeneratedTokens.IconKey.monitor, showsChevron: true),
        GlassListItem(id: "l2", title: "macOS Engine", subtitle: "SwiftUI + macOS 26 Liquid Glass", meta: "Golden Gate", icon: GlassGeneratedTokens.IconKey.appWindow, showsChevron: true),
        GlassListItem(id: "l3", title: "Android Engine", subtitle: "Compose + Kyant0 Backdrop", meta: "UniFFI", icon: GlassGeneratedTokens.IconKey.globe, showsChevron: true),
    ]

    static let tracks: [GlassTrackItem] = [
        GlassTrackItem(id: "t1", title: "Golden Gate Dawn", artist: "Glass Acoustic Ensemble", album: "Refraction Study", durationMs: 218_000, liked: true),
        GlassTrackItem(id: "t2", title: "Specular Rim 1.15", artist: "Dispersion Lab", album: "Refraction Study", durationMs: 184_000, liked: false),
        GlassTrackItem(id: "t3", title: "Quiet Surface Horizon", artist: "Neutral Gray Trio", album: "Tinted Glass", durationMs: 246_000, liked: true),
    ]

    static let lyrics: [GlassLyricLine] = [
        GlassLyricLine(timeMs: 0, text: "Light bends quietly at the edge of glass", translation: "光线在玻璃边缘静静折射"),
        GlassLyricLine(timeMs: 42_000, text: "Content settles softly on neutral ground", translation: "内容平铺在安静的中性底面上"),
        GlassLyricLine(timeMs: 88_000, text: "Every platform native, one design soul", translation: "三端各自原生，却共同一套语言"),
        GlassLyricLine(timeMs: 136_000, text: "Chromatic dispersion fades into clarity", translation: "微弱色散最终融入通透秩序"),
    ]

    static let spectrumBars: [Float] = [
        0.18, 0.36, 0.62, 0.84, 0.55, 0.92, 0.71, 0.44, 0.78, 0.63, 0.39, 0.51, 0.87, 0.68, 0.32, 0.24
    ]

    static let comboboxOptions: [GlassComboboxOption] = [
        GlassComboboxOption(id: "chrome", label: "Chrome", hint: "Sidebar & Navigation"),
        GlassComboboxOption(id: "capsule", label: "Capsule", hint: "34pt Compact Controls"),
        GlassComboboxOption(id: "dock", label: "Dock", hint: "Floating Utility Bar"),
        GlassComboboxOption(id: "menu", label: "Menu", hint: "Popover & Contextual"),
        GlassComboboxOption(id: "sheet", label: "Sheet", hint: "Modal & Inspector"),
        GlassComboboxOption(id: "toast", label: "Toast", hint: "Ephemeral Status"),
    ]

    static func menuItems(locale: FfiLocale) -> [GlassMenuItem] {
        [
            GlassMenuItem(id: "refresh", label: localized("同步令牌", "Sync Tokens", locale: locale), icon: GlassGeneratedTokens.IconKey.refreshCw, shortcut: "Cmd+R"),
            GlassMenuItem(id: "copy", label: localized("复制配置", "Copy Config", locale: locale), icon: GlassGeneratedTokens.IconKey.copy, shortcut: "Cmd+C"),
            GlassMenuItem(
                id: "export",
                label: localized("导出目标", "Export Target", locale: locale),
                icon: GlassGeneratedTokens.IconKey.download,
                separatorBefore: true,
                children: [
                    GlassMenuItem(id: "export-swift", label: "SwiftUI Tokens"),
                    GlassMenuItem(id: "export-kotlin", label: "Compose Tokens"),
                    GlassMenuItem(id: "export-rust", label: "Rust glass-core"),
                ]
            ),
            GlassMenuItem(id: "reset", label: localized("重置选项", "Reset", locale: locale), icon: GlassGeneratedTokens.IconKey.rotateCcw, danger: true, separatorBefore: true),
        ]
    }
}
