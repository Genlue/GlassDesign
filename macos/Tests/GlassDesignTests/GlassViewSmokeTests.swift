import AppKit
import SwiftUI
import XCTest
import GlassCore
@testable import GlassDesign

@MainActor
final class GlassViewSmokeTests: XCTestCase {
    /// Keep mounted windows alive for the test process lifetime: closing/nil-ing a borderless
    /// `defer: true` NSWindow inside a test scope leaves over-released AppKit/SwiftUI internals in
    /// the outer autorelease pool that XCTMemoryChecker then releases (SIGSEGV in objc_release).
    private static var mountedWindows: [NSWindow] = []

    private func ensureAppKitReady() {
        _ = NSApplication.shared
        NSApp.setActivationPolicy(.accessory)
    }

    /// Mounts a view inside `GlassThemeRoot`, lays it out in an off-screen window (never ordered on screen),
    /// and pumps the main RunLoop so SwiftUI evaluates body closures (surfacing missing `@Environment` crashes).
    private func mountSmoke<V: View>(
        _ label: String,
        _ view: V,
        width: CGFloat = 960,
        height: CGFloat = 640,
        attachWindow: Bool = true,
        assertImageRender: Bool = false
    ) {
        ensureAppKitReady()
        let theme = GlassTheme(themeMode: .light, locale: .en)
        let resources = GlassResourceManager(persistenceKey: nil)
        let wrapped = GlassThemeRoot(theme: theme, resources: resources) {
            view.frame(minWidth: 120, minHeight: 60)
        }
        .frame(width: width, height: height)

        let hosting = NSHostingView(rootView: wrapped)
        hosting.frame = NSRect(x: 0, y: 0, width: width, height: height)

        if attachWindow {
            let window = NSWindow(
                contentRect: NSRect(x: 0, y: 0, width: width, height: height),
                styleMask: [.borderless],
                backing: .buffered,
                defer: true
            )
            window.isReleasedWhenClosed = false
            window.contentView = hosting
            Self.mountedWindows.append(window)
            hosting.layoutSubtreeIfNeeded()
            RunLoop.current.run(until: Date().addingTimeInterval(0.05))
            hosting.layoutSubtreeIfNeeded()
        } else {
            hosting.layoutSubtreeIfNeeded()
            RunLoop.current.run(until: Date().addingTimeInterval(0.03))
            hosting.layoutSubtreeIfNeeded()
        }

        if assertImageRender {
            let renderer = ImageRenderer(content: wrapped)
            renderer.scale = 1
            let image = renderer.nsImage
            XCTAssertNotNil(image, "\(label) should produce an NSImage via ImageRenderer")
            XCTAssertGreaterThan(image?.size.width ?? 0, 0, "\(label) NSImage width should be positive")
            XCTAssertGreaterThan(image?.size.height ?? 0, 0, "\(label) NSImage height should be positive")
        }
    }

    func testGlassTabBarMinimizedAndProminentMountAndRender() {
        let items = [
            GlassTabBarItem(id: "a", label: "Home", systemImage: "house"),
            GlassTabBarItem(id: "b", label: "Search", icon: "search"),
            GlassTabBarItem(id: "c", label: "Profile", systemImage: "person"),
        ]
        mountSmoke(
            "GlassTabBar",
            GlassTabBar(
                items: items,
                selectedID: .constant("a"),
                minimized: false,
                prominentSystemImage: "plus",
                prominentLabel: "Create",
                onProminentClick: {}
            ),
            assertImageRender: true
        )
        mountSmoke(
            "GlassTabBar minimized",
            GlassTabBar(items: items, selectedID: .constant("b"), minimized: true),
            assertImageRender: true
        )
    }

    func testGlassNavigationStackEmptyAndNonEmptyPathWithDestination() {
        mountSmoke(
            "GlassNavigationStack empty path",
            GlassNavigationStack(
                rootTitle: "Root",
                path: .constant([]),
                content: { Text("Root body") },
                destination: { entry in Text("Dest: \(entry.title)") }
            )
        )
        let nonEmptyPath = [GlassNavEntry(id: "one", title: "Detail One")]
        mountSmoke(
            "GlassNavigationStack non-empty path destination",
            GlassNavigationStack(
                path: .constant(nonEmptyPath),
                rootTitle: "Root",
                content: { Text("Root body") },
                destination: { entry in VStack { Text(entry.title); GlassButton("Action") {} } }
            )
        )
        mountSmoke(
            "GlassNavigationStack EmptyView destination convenience",
            GlassNavigationStack(
                path: .constant([]),
                rootTitle: "Plain Root",
                content: { Text("Plain root") }
            )
        )
        mountSmoke(
            "GlassNavigationStack rootTitle-first content-only convenience",
            GlassNavigationStack(
                rootTitle: "Plain Root 2",
                path: .constant([]),
                content: { Text("Plain root 2") }
            )
        )
    }

    func testGlassCommandPaletteClosedAndOpenAndModifierAndCommands() {
        let actions = [
            GlassCommandAction(id: "open", title: "Open", subtitle: "Open file", shortcut: "⌘O", systemImage: "doc"),
            GlassCommandAction(id: "save", title: "Save", systemImage: "square.and.arrow.down"),
        ]
        // Window-attach false avoids AppKit presenting real modal sheets on invisible test windows;
        // NSHostingView still evaluates view tree and sheet content closures.
        mountSmoke(
            "GlassCommandPalette closed",
            GlassCommandPalette(isPresented: .constant(false), actions: actions, onExecute: { _ in }),
            attachWindow: false
        )
        mountSmoke(
            "GlassCommandPalette open",
            GlassCommandPalette(isPresented: .constant(true), actions: actions, onExecute: { _ in }),
            attachWindow: false
        )
        mountSmoke(
            "glassCommandPalette modifier",
            Text("Host content")
                .glassCommandPalette(
                    isPresented: .constant(true),
                    actions: actions,
                    shortcut: nil,
                    onExecute: { _ in }
                ),
            attachWindow: false
        )
        let _: GlassCommandPaletteCommands = GlassCommandPaletteCommands(isPresented: .constant(false))
    }

    func testGlassCollapsibleCapsuleLegacyAndSlotSignatures() {
        mountSmoke(
            "GlassCollapsibleCapsule legacy collapsed",
            GlassCollapsibleCapsule(
                isExpanded: .constant(false),
                collapsedSize: 36,
                expandedHeight: 38,
                expandedMaxWidth: 300,
                tint: .blue,
                onExpand: {},
                icon: { Image(systemName: "magnifyingglass") },
                expandedContent: { TextField("Search", text: .constant("")) }
            ),
            assertImageRender: true
        )
        mountSmoke(
            "GlassCollapsibleCapsule legacy expanded",
            GlassCollapsibleCapsule(
                isExpanded: .constant(true),
                icon: { Image(systemName: "magnifyingglass") },
                expandedContent: { Text("Legacy expanded content") }
            ),
            assertImageRender: true
        )
        mountSmoke(
            "GlassCollapsibleCapsule slot collapsed",
            GlassCollapsibleCapsule(
                isExpanded: .constant(false),
                expandedMinWidth: 180,
                collapsed: { Image(systemName: "sparkles") },
                expanded: { Text("Slot expanded") }
            ),
            assertImageRender: true
        )
        mountSmoke(
            "GlassCollapsibleCapsule slot expanded",
            GlassCollapsibleCapsule(
                isExpanded: .constant(true),
                collapsed: { Image(systemName: "sparkles") },
                expanded: { Text("Slot expanded") }
            ),
            assertImageRender: true
        )
    }

    func testGlassInspectorLegacyAndNativeShellTypes() {
        // 1-generic `main` type (`GlassInspector<Content>` from GlassOverlays.swift).
        let legacyInspector: GlassInspector<Text> = GlassInspector(
            title: "Tokens",
            tabs: ["Light", "Dark"],
            selectedTab: .constant("Light"),
            content: { Text("Legacy inspector content") }
        )
        mountSmoke("GlassInspector<Content> legacy", legacyInspector, assertImageRender: true)

        // Native `.inspector` shell wrapper `GlassInspectorShell<Content, InspectorContent>`
        // (distinct nominal name avoids invalid redeclaration by generic arity in Swift).
        let nativeShell: GlassInspectorShell<Text, Text> = GlassInspectorShell(
            isPresented: .constant(false),
            title: "Inspector",
            content: { Text("Main pane") },
            inspector: { Text("Inspector pane") }
        )
        mountSmoke("GlassInspectorShell closed", nativeShell)
        mountSmoke(
            "GlassInspectorShell open",
            GlassInspectorShell(
                isPresented: .constant(true),
                title: "Inspector",
                content: { Text("Main pane") },
                inspector: { Text("Inspector pane") }
            ),
            attachWindow: false
        )

        let alias: GlassNativeInspector<Text, Text> = nativeShell
        mountSmoke("GlassNativeInspector alias", alias)
    }

    func testGlassFrameworkAppWithAndWithoutColumnVisibility() {
        // Omitting both columnVisibility and toolbar (owned @State path).
        mountSmoke(
            "GlassFrameworkApp owned columnVisibility & empty toolbar",
            GlassFrameworkApp(
                title: "Owned",
                theme: GlassTheme(themeMode: .light),
                resources: GlassResourceManager(persistenceKey: nil),
                sidebar: { Text("Sidebar") },
                detail: { Text("Detail") }
            ),
            width: 1100,
            height: 720
        )

        // Explicit external columnVisibility binding and toolbar items.
        let colVis = Binding<NavigationSplitViewVisibility>.constant(.detailOnly)
        mountSmoke(
            "GlassFrameworkApp external columnVisibility & toolbar",
            GlassFrameworkApp(
                title: "External",
                columnVisibility: colVis,
                sidebar: { Text("Sidebar") },
                detail: { Text("Detail") },
                toolbar: {
                    ToolbarItem(placement: .primaryAction) {
                        Button("Run") {}
                    }
                }
            ),
            width: 1100,
            height: 720
        )

        // Also with toolbar and omitted columnVisibility.
        mountSmoke(
            "GlassFrameworkApp omitted columnVisibility with toolbar",
            GlassFrameworkApp(
                title: "ToolbarOnly",
                sidebar: { Text("Sidebar") },
                detail: { Text("Detail") },
                toolbar: {
                    ToolbarItem(placement: .primaryAction) { Button("OK") {} }
                }
            ),
            width: 1100,
            height: 720
        )
    }

    func testGlassNavigationSplitViewOwnedAndBoundSidebarAndGlassAppShell() {
        mountSmoke(
            "GlassNavigationSplitView owned sidebar (no Binding)",
            GlassNavigationSplitView(
                sidebar: { Text("Side") },
                detail: { Text("Detail") }
            ),
            width: 960,
            height: 600
        )
        mountSmoke(
            "GlassNavigationSplitView 3-column bound sidebar",
            GlassNavigationSplitView(
                sidebarOpen: .constant(true),
                sidebar: { Text("Side") },
                content: { Text("Middle") },
                detail: { Text("Detail") }
            ),
            width: 1000,
            height: 600
        )
        mountSmoke(
            "GlassAppShell + GlassToolbarGroup + GlassToolbarSpacer",
            GlassAppShell(
                title: "Shell",
                sidebar: { List { GlassNavItem("Nav", systemImage: "star", isSelected: true) } },
                detail: {
                    Text("Detail")
                        .toolbar {
                            GlassToolbarGroup(placement: .primaryAction, sharedBackgroundVisible: true, highPriority: true) {
                                ToolbarItem(placement: .primaryAction) { Button("One") {} }
                                ToolbarItem(placement: .primaryAction) { Button("Two") {} }
                            }
                            GlassToolbarSpacer(flexible: false, placement: .primaryAction)
                        }
                }
            ),
            width: 1000,
            height: 640
        )
    }

    func testGlassScreenSettingsGroupConcentricShapesAndVeil() {
        mountSmoke(
            "GlassScreen + GlassSettingsGroup + GlassConcentricShape",
            GlassScreen(heading: "Settings", description: "Semantic spacing and width cap") {
                GlassSettingsGroup(title: "Group", description: "Hairline card") {
                    Text("Row A")
                    GlassConcentricShape(outerRadius: 24, inset: 2)
                        .fill(Color.accentColor)
                        .frame(width: 60, height: 60)
                    GlassConcentricShape(outerRadius: 20, isCircle: true)
                        .fill(Color.blue)
                        .frame(width: 40, height: 40)
                }
                GlassConcentricBackground(fill: Color.green.opacity(0.2))
                    .frame(height: 40)
            },
            assertImageRender: true
        )

        mountSmoke(
            "GlassScrollEdgeVeil top & bottom",
            VStack(spacing: 0) {
                GlassScrollEdgeVeil(style: .hard, position: .top)
                GlassScrollEdgeVeil(style: .soft, position: .bottom, height: 60)
            },
            assertImageRender: true
        )
    }

    func testGlassLoadableAllFourStatesAndGlassButtonStyles() {
        mountSmoke(
            "GlassLoadable loading",
            GlassLoadable<String, Text>(state: .loading, onRetry: {}) { Text($0) },
            assertImageRender: true
        )
        mountSmoke(
            "GlassLoadable empty",
            GlassLoadable<String, Text>(state: .empty, onRetry: {}) { Text($0) },
            assertImageRender: true
        )
        mountSmoke(
            "GlassLoadable error",
            GlassLoadable<String, Text>(state: .error("Boom"), onRetry: {}) { Text($0) },
            assertImageRender: true
        )
        mountSmoke(
            "GlassLoadable ready",
            GlassLoadable<String, Text>(state: .ready("Ready payload"), onRetry: {}) { Text($0) },
            assertImageRender: true
        )

        for variant in [GlassButtonVariant.default, .primary, .glass, .tonal, .danger, .plain] {
            mountSmoke(
                "GlassButton \(variant)",
                VStack(spacing: 8) {
                    GlassButton("Label", variant: variant) {}
                    GlassButton("Save", icon: "checkmark", variant: variant, size: .sm) {}
                },
                width: 320,
                height: 200,
                assertImageRender: true
            )
        }

        mountSmoke(
            "Plain Button.glassButtonStyle prominent and standard",
            VStack(spacing: 12) {
                Button("Standard glass") {}.glassButtonStyle()
                Button("Prominent glass") {}.glassButtonStyle(prominent: true)
            },
            width: 360,
            height: 200,
            assertImageRender: true
        )
    }

    func testGlassSurfacePrimitiveNestingGuardUnionAndMorphModifiers() {
        mountSmoke(
            "GlassEffectGroup + glassEffectPrimitive + nested glassSurface",
            GlassModifierDogfoodHost(),
            assertImageRender: true
        )
    }

    func testSelectionMorphViewsSegmentedTabsAndDock() {
        mountSmoke(
            "GlassSegmented native glass selection pill",
            GlassSegmented(
                options: [
                    GlassSegmentedOption(id: "a", label: "A"),
                    GlassSegmentedOption(id: "b", label: "B"),
                ],
                selection: .constant("a")
            ),
            width: 360,
            height: 120,
            assertImageRender: true
        )
        mountSmoke(
            "GlassTabs native glass selection pill",
            GlassTabs(
                tabs: [GlassTabItem(id: "t1", label: "Tab 1"), GlassTabItem(id: "t2", label: "Tab 2")],
                selection: .constant("t1")
            ),
            width: 360,
            height: 120,
            assertImageRender: true
        )
        mountSmoke(
            "GlassNavDock native glass selection circle",
            GlassNavDock(
                items: [
                    GlassDockItem(id: "d1", label: "One", icon: "house"),
                    GlassDockItem(id: "d2", label: "Two", icon: "star"),
                ],
                selection: .constant("d1")
            ),
            width: 360,
            height: 140,
            assertImageRender: true
        )
        mountSmoke(
            "GlassExpandCard without fixed morphID",
            GlassExpandCard(title: "Card", isExpanded: .constant(true), summary: { Text("Summary") }, expanded: { Text("Expanded") }),
            width: 420,
            height: 200,
            assertImageRender: true
        )
    }

    func testGlassThemeRootAutoSyncsRuntimeBundleAndClearsOnDisable() {
        ensureAppKitReady()
        let theme = GlassTheme(themeMode: .light, locale: .en)
        let originalAccent = theme.accentHex
        let secret = Data("root-sync-secret".utf8)

        let draft = GlassRuntimeResourceBundle(
            bundleId: "root-sync-bundle",
            version: "4.0.0",
            minSdkVersion: "0.15.0",
            maxSdkVersion: "0.99.0",
            channel: .stable,
            rolloutPercent: 100,
            publishedAtEpochSeconds: 1_000,
            sha256: "",
            signatureAlg: "hmac-sha256",
            accentDefault: "#bf5af2",
            customIcons: ["brand_spark_root": "<path d=\"M0 0L24 24\"/>"]
        )
        let payload = Data(draft.canonicalPayload().utf8)
        let bundle = GlassRuntimeResourceBundle(
            schemaVersion: draft.schemaVersion,
            bundleId: draft.bundleId,
            version: draft.version,
            minSdkVersion: draft.minSdkVersion,
            maxSdkVersion: draft.maxSdkVersion,
            channel: draft.channel,
            rolloutPercent: draft.rolloutPercent,
            publishedAtEpochSeconds: draft.publishedAtEpochSeconds,
            sha256: GlassResourceManager.sha256Hex(payload),
            signatureAlg: "hmac-sha256",
            signature: GlassResourceManager.hmacSha256Hex(key: secret, message: payload),
            accentDefault: draft.accentDefault,
            customIcons: draft.customIcons
        )

        let resources = GlassResourceManager(
            sdkVersion: "0.15.16",
            consent: .autoApplyCompatible,
            channel: .stable,
            installId: "root-sync-test",
            persistenceKey: nil
        )
        XCTAssertTrue(resources.activateBundle(bundle, hmacSecret: secret, nowEpochSeconds: 2_000).ok)
        XCTAssertNotNil(resources.resolveCustomIcon("brand_spark_root"))

        let wrapped = GlassThemeRoot(theme: theme, resources: resources) {
            GlassIcon("brand_spark_root", size: 20)
        }
        .frame(width: 240, height: 160)
        let hosting = NSHostingView(rootView: wrapped)
        let window = NSWindow(
            contentRect: NSRect(x: 0, y: 0, width: 240, height: 160),
            styleMask: [.borderless],
            backing: .buffered,
            defer: true
        )
        window.isReleasedWhenClosed = false
        window.contentView = hosting
        Self.mountedWindows.append(window)
        hosting.layoutSubtreeIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.15))
        hosting.layoutSubtreeIfNeeded()
        XCTAssertEqual(theme.accentHex, "#bf5af2")

        // Switching consent to disabled must clear active bundle and drive theme back to built-in accent.
        resources.consent = .disabled
        XCTAssertNil(resources.activeBundle)
        XCTAssertNil(resources.resolveCustomIcon("brand_spark_root"))
        RunLoop.current.run(until: Date().addingTimeInterval(0.15))
        XCTAssertEqual(theme.accentHex, originalAccent)
    }

    func testUnrootedEnvironmentFallbackDoesNotCrash() {
        // Render views that read `\.glassTheme` / `\.glassResources` without explicit GlassThemeRoot injection:
        // EnvironmentKey nonisolated defaultValue must work cleanly without @MainActor isolation traps.
        ensureAppKitReady()
        let hosting = NSHostingView(
            rootView: VStack(spacing: 8) {
                GlassIcon("sparkles", size: 16)
                GlassScrollEdgeVeil()
                Text("Plain")
            }
            .frame(width: 240, height: 120)
        )
        hosting.frame = NSRect(x: 0, y: 0, width: 240, height: 120)
        hosting.layoutSubtreeIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.05))
        hosting.layoutSubtreeIfNeeded()
        XCTAssertGreaterThan(hosting.fittingSize.width, 0)
    }
}

private struct GlassModifierDogfoodHost: View {
    @Namespace private var namespace

    var body: some View {
        VStack(spacing: 16) {
            // Nested glass surface inside glassSurface exercises `isInsideGlassSurface` degradation.
            VStack(spacing: 8) {
                Text("Outer glass")
                Text("Inner nested glass")
                    .padding(8)
                    .glassEffectPrimitive(.panel, in: RoundedRectangle(cornerRadius: 10))
            }
            .padding(12)
            .glassSurface(.panel, cornerRadius: 18)
            .glassBackgroundExtension()
            .environment(\.isInsideGlassSurface, false)

            GlassEffectGroup(spacing: 8) {
                HStack(spacing: 8) {
                    Text("A")
                        .padding(8)
                        .glassEffectPrimitive(.capsule)
                        .glassUnion(id: "u1")
                    Text("B")
                        .padding(8)
                        .glassEffectPrimitive(.capsule, in: Capsule())
                        .glassUnion(id: "u2", namespace: namespace)
                    Text("C")
                        .padding(8)
                        .glassEffectPrimitive()
                        .glassMorphID("m1", in: namespace)
                }
            }
        }
        .padding(16)
    }
}
