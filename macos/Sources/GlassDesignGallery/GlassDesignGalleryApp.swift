import GlassCore
import GlassDesign
import SwiftUI

@main
struct GlassDesignGalleryApp: App {
    @State private var theme = GlassTheme(themeMode: .system, locale: .zhCn)
    @State private var resources = GlassResourceManager()
    @State private var toastCenter = GlassToastCenter()
    @State private var overlayStack = GlassOverlayStack()
    @State private var selectedSection: GallerySection = .basics
    @State private var inspectorPresented: Bool = true
    @State private var commandPalettePresented: Bool = false

    var body: some Scene {
        WindowGroup("GlassDesign") {
            GalleryContentView(
                selectedSection: $selectedSection,
                inspectorPresented: $inspectorPresented,
                commandPalettePresented: $commandPalettePresented
            )
            .frame(minWidth: 960, minHeight: 620)
            .environment(\.glassToastCenter, toastCenter)
            .environment(\.glassOverlayStack, overlayStack)
            .glassCommandPalette(
                isPresented: $commandPalettePresented,
                actions: Self.paletteActions,
                shortcut: KeyboardShortcut("k", modifiers: .command)
            ) { actionID in
                if let section = Self.paletteSectionMap[actionID] {
                    selectedSection = section
                } else if actionID == "toggle-theme" {
                    theme.cycleThemeMode()
                }
            }
            .glassThemeRoot(theme: theme, resources: resources)
        }
        .defaultSize(width: 1220, height: 800)
        .commands {
            CommandMenu("GlassDesign") {
                Button(localized("打开命令面板", "Open Command Palette", locale: theme.locale)) {
                    commandPalettePresented = true
                }
                // Keep the menu button keyboard shortcut single-sourced via the view modifier above.
                .keyboardShortcut("p", modifiers: [.command, .shift])

                Button(localized("切换主题 (亮 / 暗 / 跟随系统)", "Cycle Theme", locale: theme.locale)) {
                    theme.cycleThemeMode()
                }
                .keyboardShortcut("t", modifiers: [.command, .shift])

                Button(localized("切换语言 (中 / En)", "Switch Language", locale: theme.locale)) {
                    theme.locale = (theme.locale == .zhCn) ? .en : .zhCn
                }
                .keyboardShortcut("l", modifiers: [.command, .shift])

                Button(localized("显示/隐藏检查器", "Toggle Inspector", locale: theme.locale)) {
                    inspectorPresented.toggle()
                }
                .keyboardShortcut("i", modifiers: [.command])

                Divider()

                ForEach(Array(GallerySection.allCases.enumerated()), id: \.element.id) { index, section in
                    if index < 9 {
                        Button(section.title(for: theme.locale)) {
                            selectedSection = section
                        }
                        .keyboardShortcut(
                            KeyEquivalent(Character("\(index + 1)")),
                            modifiers: [.command]
                        )
                    } else {
                        Button(section.title(for: theme.locale)) {
                            selectedSection = section
                        }
                    }
                }
            }
        }

        Settings {
            GallerySettingsView(theme: theme)
                .frame(width: 460, height: 320)
        }
    }

    private static let paletteSectionMap: [String: GallerySection] = {
        var map: [String: GallerySection] = [:]
        for section in GallerySection.allCases {
            map["section.\(section.rawValue)"] = section
        }
        return map
    }()

    private static let paletteActions: [GlassCommandAction] = {
        var list = GallerySection.allCases.map { section in
            GlassCommandAction(
                id: "section.\(section.rawValue)",
                title: section.title(for: .zhCn) + " · " + section.title(for: .en),
                subtitle: "Jump to section",
                systemImage: "arrow.right.circle"
            )
        }
        list.append(
            GlassCommandAction(
                id: "toggle-theme",
                title: "切换主题 / Cycle Theme",
                subtitle: "Light, dark, or system appearance",
                systemImage: "circle.lefthalf.filled"
            )
        )
        return list
    }()
}

private struct GallerySettingsView: View {
    @Bindable var theme: GlassTheme

    var body: some View {
        Form {
            Section(localized("外观与材质", "Appearance & Material", locale: theme.locale)) {
                Picker(localized("主题模式", "Theme Mode", locale: theme.locale), selection: $theme.themeMode) {
                    ForEach(FfiThemeMode.allCases, id: \.self) { mode in
                        Text(theme.themeLabel(for: mode)).tag(mode)
                    }
                }
                .pickerStyle(.segmented)

                Toggle(localized("连续超椭圆圆角 (K=1.15)", "Continuous Smooth Corners", locale: theme.locale), isOn: $theme.cornerSmooth)
            }

            Section(localized("语言与版本", "Language & Build", locale: theme.locale)) {
                Picker(localized("界面语言", "Locale", locale: theme.locale), selection: $theme.locale) {
                    Text("简体中文").tag(FfiLocale.zhCn)
                    Text("English").tag(FfiLocale.en)
                }
                LabeledContent("glass-core FFI") {
                    Text("v\(GlassCoreBridge.version)")
                        .font(GlassTypography.mono)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .formStyle(.grouped)
        .padding(GlassSpacing.s5)
    }
}
