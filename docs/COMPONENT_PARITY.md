# GlassDesign Cross-Platform Component Parity (SwiftUI 27 Target)

> **One API. One Design Language. Every Platform.**
> Parity matrix mapping core Liquid Glass primitives, declarative app skeleton components,
> runtime resource governance, and adaptive accessibility degradation across Windows, Android, and macOS.

## 1. Liquid Glass Optical & Geometry Primitives

| Capability | Windows (Tauri + Leptos) | Android (Compose + AGSL) | macOS (SwiftUI 14–26/27) | Notes |
| --- | --- | --- | --- | --- |
| Surface Kind Enum | `GlassSurfaceKind` | `SurfaceKind` | `FfiSurfaceKind` | `chrome`, `panel`, `capsule`, `dock`, `menu`, `sheet`, `toast`, `thumb` |
| Nesting Guard (No Glass-on-Glass) | `InsideGlassSurface` context | `LocalInsideGlassSurface` | `EnvironmentValues.isInsideGlassSurface` | Nested glass auto-degrades to flat translucent fill; containers inherit enclosing state |
| Grouping Container | `GlassEffectContainer` | `GlassEffectContainer` | `GlassEffectGroup` (`GlassEffectContainer` on 26+) | Isolated spacing without bypassing nesting guard |
| Adaptive Glass Surface | `GlassSurface` | `Modifier.glassEffectPrimitive` / `GlassSurfacePrimitive` | `View.glassEffectPrimitive` | Pointer/touch shimmer, optical rim, spring press |
| Capsule Union | `GlassUnion` | `GlassUnion` | `View.glassUnion(id:namespace:)` | Merges adjacent controls cleanly without internal seams |
| Concentric Corners | `ConcentricShape` | `concentricGlassShape(...)` | `GlassConcentricShape` | `inner = max(0, outer - inset)`; strict pure circle on `1:1` circles |
| Scroll-Edge Veil | `ScrollEdgeEffect` (`Soft`/`Hard`/`Automatic`) | `GlassScrollEdgeEffect` | `GlassScrollEdgeVeil` + `.glassScrollEdgeStyle` | Optical top/bottom separation beneath floating chrome |
| Accessibility Auto-Degradation | `@media (prefers-reduced-transparency|prefers-contrast|prefers-reduced-motion)` | `ANIMATOR_DURATION_SCALE`, API 34+ `UiModeManager.contrast` | `accessibilityReduceTransparency`, `colorSchemeContrast`, `accessibilityReduceMotion`, `appearsActive` | Automatic graceful fallback |

## 2. SwiftUI 27 Declarative App Skeleton

| Component | Windows | Android | macOS |
| --- | --- | --- | --- |
| Adaptive Split View (2/3 col) | `GlassNavigationSplitView` | `GlassNavigationSplitView` | `GlassNavigationSplitView` |
| Path-Based Navigation Stack | `GlassNavigationStack` + `GlassNavEntry` | `GlassNavigationStack` + `GlassNavEntry` | `GlassNavigationStack` + `GlassNavEntry` |
| Trailing Inspector Panel | `GlassInspector` | `GlassInspector` | `GlassInspector` |
| Floating Liquid Glass Tab Bar | `GlassTabBar` + `GlassTabBarItem` | `GlassTabBar` + `GlassTabBarItem` | `GlassTabBar` + `GlassTabBarItem` |
| Spotlight Command Palette | `GlassCommandPalette` (`Ctrl+K`) | `GlassCommandPalette` | `GlassCommandPalette` (`⌘K`) |
| Declarative Form Validator | `GlassFormValidator` | `GlassFormValidator` | `GlassFormValidator` |
| App Framework Root & Loadable | `GlassFrameworkApp`, `GlassLoadable`, `GlassErrorState` | `GlassFrameworkApp`, `GlassLoadable`, `GlassErrorState` | `GlassFrameworkApp`, `GlassLoadable`, `GlassErrorState` |

## 3. Runtime Resource Governance (`glass-core` + Platform Adapters)

| Capability | Rust Core / FFI | Windows | Android | macOS |
| --- | --- | --- | --- | --- |
| Ed25519 Small-Order Guard | `ed25519_verify` + `is_small_order` | Via core | `GlassCoreBridge.verifyEd25519Raw` | Native CryptoKit |
| Canonical Float Formatting | `format_canonical_fixed` | Via core | `formatCanonicalFixed` | `formatCanonicalFixed` |
| Strict SemVer Parsing | `SemVer::parse` | Via core | `GlassSemVer.parse` | `GlassSemVer.parse` |
| Persistent Rollback Floor | `high_water_version` | Via core | `highWaterVersion` | `highWaterVersion` |
| Fail-Closed Verified Restore | `import_state_json_verified` | Fail-closed restore | Verified restore | Atomic `importStateJSONVerified` |
| Safe SVG Fragment Sanitizer | `is_safe_svg_fragment` | Used on custom icons | LRU + `clipRect` | Balanced tag stack + cache |
| Golden Vector Spec | `spec/runtime-bundle-golden.json` | — | — | — |
