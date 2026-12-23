import Foundation

// Pure value FFI types declared in this module (`GlassCore`). Conforming them to `Sendable`
// inside their defining module avoids retroactive-conformance warnings and lets Swift 6 callers
// pass optical/tier descriptors across isolation boundaries safely.

extension FfiSurfaceKind: Sendable {}

// Also required by `GlassSegmented<ID: Hashable & Sendable>` when the Appearance section
// binds segmented options directly to `FfiThemeMode`.
extension FfiThemeMode: Sendable {}

extension FfiGlassOptics: Sendable {}

extension FfiGlassTierSpec: Sendable {}
