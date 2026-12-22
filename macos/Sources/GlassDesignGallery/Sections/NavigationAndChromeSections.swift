import GlassCore
import GlassDesign
import SwiftUI

struct NavigationSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var selectedTab: String = "overview"
    @State private var docTabs: [FfiDocumentTab] = [
        FfiDocumentTab(id: "spec", label: "design-tokens.json", dirty: false, pinned: true, closable: false),
        FfiDocumentTab(id: "optics", label: "GlassMaterial.swift", dirty: true, pinned: false, closable: true),
        FfiDocumentTab(id: "backdrop", label: "GlassBackdrop.kt", dirty: false, pinned: false, closable: true),
    ]
    @State private var activeDocTabId: String = "spec"
    @State private var dockSelection: String = "explore"
    @State private var waveActiveIndex: Int = 1
    @State private var capsuleExpanded: Bool = false
    @State private var capsuleQuery: String = ""

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("面包屑与导航胶囊", "Breadcrumbs & Glass Nav Pair", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassBreadcrumb(items: [
                        GlassCrumb("GlassDesign", icon: GlassGeneratedTokens.IconKey.house),
                        GlassCrumb("macOS 27", icon: GlassGeneratedTokens.IconKey.appWindow),
                        GlassCrumb("Navigation", icon: GlassGeneratedTokens.IconKey.compass),
                    ]) { crumb in
                        toastCenter.show("Navigated -> \(crumb.label)", tone: .info)
                    }

                    HStack(spacing: GlassSpacing.s5) {
                        GlassNavPair(
                            canGoBack: true,
                            canGoForward: true,
                            onBack: { toastCenter.show("Back", tone: .info) },
                            onForward: { toastCenter.show("Forward", tone: .info) }
                        )

                        GlassCapsule(interactive: true) {
                            HStack(spacing: GlassSpacing.s3) {
                                GlassIcon(GlassGeneratedTokens.IconKey.sparkles, size: 14, color: theme.colors.accent)
                                Text("Capsule 34pt")
                                    .font(GlassTypography.bodyMedium)
                            }
                            .padding(.horizontal, GlassSpacing.s5)
                        }

                        GlassCollapsibleCapsule(
                            isExpanded: $capsuleExpanded,
                            expandedMinWidth: 210,
                            collapsed: {
                                GlassIcon(GlassGeneratedTokens.IconKey.search, size: 15, color: theme.colors.textPrimary)
                            },
                            expanded: {
                                GlassIcon(GlassGeneratedTokens.IconKey.search, size: 14, color: theme.colors.textSecondary)
                                TextField(localized("快速搜索…", "Quick Search…", locale: locale), text: $capsuleQuery)
                                    .textFieldStyle(.plain)
                                    .font(GlassTypography.body)
                                Button {
                                    capsuleQuery = ""
                                    capsuleExpanded = false
                                } label: {
                                    GlassIcon(GlassGeneratedTokens.IconKey.x, size: 13, color: theme.colors.textSecondary)
                                }
                                .buttonStyle(.plain)
                            }
                        )
                    }
                }
            }

            GlassSection(localized("标签页与文档标签", "Tabs & Rust Document Tabs", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassTabs(
                        tabs: [
                            GlassTabItem(id: "overview", label: localized("概览", "Overview", locale: locale), icon: GlassGeneratedTokens.IconKey.compass),
                            GlassTabItem(id: "tokens", label: "Tokens", icon: GlassGeneratedTokens.IconKey.sliders),
                            GlassTabItem(id: "ffi", label: "UniFFI", icon: GlassGeneratedTokens.IconKey.layers),
                        ],
                        selection: $selectedTab
                    )

                    GlassDocumentTabs(tabs: $docTabs, activeId: $activeDocTabId) {
                        let newId = "tab-\(docTabs.count + 1)"
                        docTabs.append(FfiDocumentTab(id: newId, label: "Untitled-\(docTabs.count + 1).swift", dirty: false, pinned: false, closable: true))
                        activeDocTabId = newId
                    }
                }
            }

            GlassSection(localized("悬浮玻璃 Dock、导航信息卡片与章节波浪", "Nav Dock, Cards & Section Wave", locale: locale)) {
                HStack(alignment: .top, spacing: GlassSpacing.s7) {
                    GlassNavDock(
                        items: [
                            GlassDockItem(id: "home", label: "Home", icon: GlassGeneratedTokens.IconKey.house),
                            GlassDockItem(id: "explore", label: "Explore", icon: GlassGeneratedTokens.IconKey.compass, badge: "3"),
                            GlassDockItem(id: "layers", label: "Layers", icon: GlassGeneratedTokens.IconKey.layers),
                            GlassDockItem(id: "settings", label: "Settings", icon: GlassGeneratedTokens.IconKey.settings),
                        ],
                        selection: $dockSelection,
                        orientation: .bottom,
                        separatorAfterId: "layers"
                    )

                    GlassSectionWave(
                        labels: ["Tokens", "Optics", "Layout", "Media"],
                        activeIndex: $waveActiveIndex,
                        trackHeight: 112
                    )
                }

                VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                    GlassNavInfo(
                        icon: GlassGeneratedTokens.IconKey.sparkles,
                        title: localized("Golden Gate 克制玻璃原则", "Golden Gate Restrained Glass", locale: locale),
                        subtitle: localized("导航与胶囊承载透明折射，内容保持平铺与清晰层次。", "Reserve glass for chrome & capsules while keeping primary content settled.", locale: locale)
                    ) {
                        toastCenter.show("Opened design guideline", tone: .info)
                    }

                    GlassNavCard(
                        icon: GlassGeneratedTokens.IconKey.layers,
                        title: "Shared Rust Core",
                        description: "Selection, virtual window, calendar math, color WCAG derivation, and 20-param glass optics live in glass-core."
                    )
                }
            }
        }
    }
}

struct PanelsSectionView: View {
    @Environment(\.glassTheme) private var theme

    @State private var expandCardOpen: Bool = true
    @State private var rowToggle: Bool = true

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("平铺列表行与容器", "Flat Settings Rows & Surface Container", locale: locale)) {
                GlassSurfaceContainer {
                    VStack(spacing: 0) {
                        GlassRow(localized("跨端令牌同步", "Canonical Token Sync", locale: locale), hint: "spec/design-tokens.json", showsSeparator: true) {
                            GlassToggleSwitch(isOn: $rowToggle)
                        }
                        GlassRow(localized("光学位移核", "Optical Displacement Kernel", locale: locale), hint: "glass-core::tokens") {
                            GlassBadge("20 params", variant: .accent)
                        }
                    }
                }
            }

            GlassSection(localized("可展开卡片与分栏视图", "Expand Card & Split Views", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s6) {
                    GlassExpandCard(
                        title: localized("FFI 运行时架构摘要", "FFI Runtime Architecture", locale: locale),
                        isExpanded: $expandCardOpen,
                        summary: {
                            Text("glass-core -> glass-ffi (UniFFI) -> Swift & Kotlin")
                                .font(GlassTypography.callout)
                                .foregroundStyle(theme.colors.textSecondary)
                        },
                        expanded: {
                            Text(localized("Windows 直接引用 Rust crates/glass-core；macOS 通过静态库 + XCFramework 绑定；Android 通过 cargo-ndk 生成三架构 .so 并经由 UniFFI Kotlin 调用。", "Windows consumes crates/glass-core directly; macOS links libglass_ffi.a / XCFramework; Android loads arm64-v8a / armeabi-v7a / x86_64 JNI libraries via UniFFI.", locale: locale))
                                .font(GlassTypography.callout)
                                .foregroundStyle(theme.colors.textSecondary)
                        }
                    )

                    GlassColumns {
                        GlassColumn(minWidth: 160, tone: .subtle) {
                            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                                Text("Source Column")
                                    .font(GlassTypography.bodyMedium)
                                Text("Plain & subtle full-height panes separated by crisp 1px lines.")
                                    .font(GlassTypography.callout)
                                    .foregroundStyle(theme.colors.textSecondary)
                            }
                            .padding(GlassSpacing.s5)
                        }

                        GlassColumn(minWidth: 260, tone: .plain) {
                            VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                                Text("Detail Column")
                                    .font(GlassTypography.bodyMedium)
                                Text("Zero unnecessary outer cards around workspace content.")
                                    .font(GlassTypography.callout)
                                    .foregroundStyle(theme.colors.textSecondary)
                            }
                            .padding(GlassSpacing.s5)
                        }
                    }
                    .frame(height: 140)
                    .clipShape(RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous).strokeBorder(theme.colors.line, lineWidth: 0.75))

                    GlassSplitView(orientation: .horizontal, initial: 0.42, collapsible: true) {
                        Text("Primary Split Pane")
                            .font(GlassTypography.body)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(theme.colors.surfaceWell)
                    } second: {
                        Text("Secondary Split Pane")
                            .font(GlassTypography.body)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(theme.colors.surfaceElevated)
                    }
                    .frame(height: 110)
                    .clipShape(RoundedRectangle(cornerRadius: theme.radii.md, style: .continuous))
                }
            }
        }
    }
}

struct ToolbarsSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var toolbarWidth: Double = 340
    @State private var toolbarFields: [FfiToolbarField] = [
        FfiToolbarField(id: "search", label: "Search", visible: true, locked: true),
        FfiToolbarField(id: "filter", label: "Filter", visible: true, locked: false),
        FfiToolbarField(id: "sort", label: "Sort", visible: true, locked: false),
        FfiToolbarField(id: "export", label: "Export", visible: false, locked: false),
    ]

    private let actions: [GlassToolbarAction] = [
        GlassToolbarAction(id: "new", label: "New", icon: GlassGeneratedTokens.IconKey.plus),
        GlassToolbarAction(id: "sync", label: "Sync", icon: GlassGeneratedTokens.IconKey.refreshCw),
        GlassToolbarAction(id: "filter", label: "Filter", icon: GlassGeneratedTokens.IconKey.listFilter),
        GlassToolbarAction(id: "share", label: "Share", icon: GlassGeneratedTokens.IconKey.externalLink),
        GlassToolbarAction(id: "print", label: "Print", icon: GlassGeneratedTokens.IconKey.printer),
    ]

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("自适应工具栏与字段自定义", "Adaptive Toolbar Overflow & Customization", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassStickyBar {
                        HStack(spacing: GlassSpacing.s3) {
                            GlassIcon(GlassGeneratedTokens.IconKey.layers, size: 15, color: theme.colors.accent)
                            Text(localized("粘性工具条 · 随滚动固定并浮现玻璃底衬", "Sticky Utility Bar", locale: locale))
                                .font(GlassTypography.bodyMedium)
                        }
                    } actions: {
                        GlassButton(localized("同步", "Sync", locale: locale), variant: .tonal, size: .sm) {
                            toastCenter.show("Sticky bar action", tone: .info)
                        }
                    }

                    GlassSlider(
                        value: $toolbarWidth,
                        min: 180,
                        max: 520,
                        step: 10,
                        label: localized("可用宽度 (pt)", "Available Width (pt)", locale: locale)
                    )
                    .frame(maxWidth: 380)

                    GlassToolbarOverflow(
                        actions: actions,
                        priorityOrder: ["print", "share", "filter", "sync", "new"],
                        availableWidth: CGFloat(toolbarWidth)
                    ) { actionId in
                        toastCenter.show("Toolbar action: \(actionId)", tone: .info)
                    }

                    GlassToolbarCustomization(fields: $toolbarFields)
                }
            }

            GlassSection(localized("状态栏与内嵌进度", "Status Bar & Inline Status Items", locale: locale)) {
                GlassStatusBar {
                    GlassStatusItem(icon: GlassGeneratedTokens.IconKey.circleCheck, label: "FFI Sync", value: "Ready", tone: .success)
                    GlassStatusItem(icon: GlassGeneratedTokens.IconKey.layers, label: "Targets", value: "Win · Mac · Android", tone: .info)
                } trailing: {
                    GlassStatusProgress(label: "Index", value: 0.78)
                }
            }
        }
    }
}

struct OverlaysSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var showPopover: Bool = false
    @State private var showDialog: Bool = false
    @State private var showSheet: Bool = false
    @State private var showDrawer: Bool = false
    @State private var showInline: Bool = true
    @State private var progress: Double = 0.68

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("菜单、气泡、对话框与抽屉", "Menu, Popover, Dialog, Sheet & Drawer", locale: locale)) {
                HStack(spacing: GlassSpacing.s4) {
                    GlassMenuButton(
                        localized("动作菜单", "Actions Menu", locale: locale),
                        icon: GlassGeneratedTokens.IconKey.more,
                        items: GallerySampleData.menuItems(locale: locale)
                    ) { id in
                        toastCenter.show("Menu selected: \(id)", tone: .info)
                    }

                    GlassPopover(isPresented: $showPopover) {
                        GlassButton(localized("打开气泡", "Open Popover", locale: locale), variant: .tonal) {
                            showPopover.toggle()
                        }
                    } content: {
                        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
                            Text("Popover Anchor")
                                .font(GlassTypography.headline)
                            Text("Anchored cleanly via Rust FFI placePopoverRect layout geometry.")
                                .font(GlassTypography.callout)
                                .foregroundStyle(theme.colors.textSecondary)
                        }
                        .frame(width: 240)
                    }

                    GlassButton(localized("模态对话框", "Open Dialog", locale: locale), variant: .default) {
                        showDialog = true
                    }

                    GlassButton(localized("原生 Sheet", "Open Sheet", locale: locale), variant: .default) {
                        showSheet = true
                    }

                    GlassButton(localized("侧边抽屉", "Open Drawer", locale: locale), variant: .glass) {
                        showDrawer = true
                    }

                    GlassTooltip("Hover tooltip via SwiftUI overlay") {
                        GlassBadge("Tooltip Target", variant: .accent)
                    }
                }
            }

            GlassSection(localized("Toast、内联提示与进度反馈", "Toasts, Inline Messages & Progress", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    HStack(spacing: GlassSpacing.s3) {
                        GlassButton("Info Toast", size: .sm) { toastCenter.show("Tokens synchronized.", tone: .info) }
                        GlassButton("Success Toast", size: .sm) { toastCenter.show("Build succeeded cleanly.", tone: .success) }
                        GlassButton("Warning Toast", size: .sm) { toastCenter.show("High contrast active.", tone: .warning) }
                        GlassButton("Danger Toast", variant: .danger, size: .sm) { toastCenter.show("FFI checksum mismatch.", tone: .danger) }
                    }

                    if showInline {
                        GlassInlineMessage(
                            tone: .info,
                            title: localized("透明反馈层已挂载", "Restrained Feedback Surface", locale: locale),
                            description: localized("所有浮层统一通过 FfiOverlayStack 管理层级与 Esc 退出。", "All overlays coordinate stacking order and Esc dismissal through FfiOverlayStack.", locale: locale),
                            onDismiss: { showInline = false }
                        )
                    }

                    HStack(spacing: GlassSpacing.s7) {
                        GlassProgressBar(value: progress, label: localized("构建进度", "Sync Progress", locale: locale))
                            .frame(width: 240)
                        GlassProgressRing(value: progress, size: .md, label: "FFI")
                        GlassSpinner(size: 18)
                    }

                    GlassSkeleton(lines: 3, width: 320, height: 11)

                    GlassEmptyState(
                        icon: GlassGeneratedTokens.IconKey.folderSearch,
                        title: localized("无更多异常项", "All Clear", locale: locale),
                        description: localized("示例空态组件展示与恢复操作按钮。", "Sample empty-state placeholder with recovery action.", locale: locale)
                    ) {
                        GlassButton(localized("重新显示内联提示", "Restore Banner", locale: locale), size: .sm) {
                            showInline = true
                        }
                    }
                }
            }
        }
        .glassDialog(
            isPresented: $showDialog,
            title: localized("GlassDialog 模态示例", "GlassDialog Preview", locale: locale),
            description: localized("由 FfiOverlayStack 分配 zIndex 并响应 Esc。", "Managed by Rust FfiOverlayStack with scrim and Esc handling.", locale: locale)
        ) {
            HStack {
                Spacer()
                GlassButton(theme.strings.close, variant: .primary) { showDialog = false }
            }
        }
        .glassSheet(isPresented: $showSheet, size: .md) {
            VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                Text("Native macOS Sheet")
                    .font(GlassTypography.title)
                Text("Uses system sheet presentation matched to GlassTypography and spacing tokens.")
                    .foregroundStyle(theme.colors.textSecondary)
                Spacer()
                HStack {
                    Spacer()
                    GlassButton(theme.strings.confirm, variant: .primary) { showSheet = false }
                }
            }
        }
        .glassDrawer(isPresented: $showDrawer, side: .trailing, width: 320) {
            Text("Trailing Glass Drawer")
                .font(GlassTypography.headline)
            Text("Renders with .sheet optical tier and slide transition.")
                .font(GlassTypography.callout)
                .foregroundStyle(theme.colors.textSecondary)
            Spacer()
            GlassButton(theme.strings.close, variant: .tonal) { showDrawer = false }
        }
    }
}
