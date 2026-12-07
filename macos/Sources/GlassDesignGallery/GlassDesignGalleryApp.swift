import GlassCore
import GlassDesign
import SwiftUI

@main
struct GlassDesignGalleryApp: App {
    @State private var theme = GlassTheme(themeMode: .system, locale: .zhCn)
    @State private var toastCenter = GlassToastCenter()
    @State private var overlayStack = GlassOverlayStack()
    @State private var selectedSection: GallerySection = .basics
    @State private var inspectorPresented: Bool = true

    var body: some Scene {
        WindowGroup("GlassDesign") {
            GalleryContentView(
                selectedSection: $selectedSection,
                inspectorPresented: $inspectorPresented
            )
            .frame(minWidth: 960, minHeight: 620)
            .environment(\.glassToastCenter, toastCenter)
            .environment(\.glassOverlayStack, overlayStack)
            .glassThemeRoot(theme: theme)
        }
        .defaultSize(width: 1220, height: 800)
        .commands {
            CommandMenu("GlassDesign") {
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
                    Button(section.title(for: theme.locale)) {
                        selectedSection = section
                    }
                    .keyboardShortcut(KeyEquivalent(Character("\(index + 1)")), modifiers: [.command])
                }
            }
        }

        Settings {
            GallerySettingsView(theme: theme)
                .frame(width: 460, height: 320)
        }
    }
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

                Picker(theme.strings.glassEffectsLabel, selection: $theme.glassEffects) {
                    ForEach(FfiGlassEffects.allCases, id: \.self) { effect in
                        Text(theme.glassEffectsLabel(for: effect)).tag(effect)
                    }
                }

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
