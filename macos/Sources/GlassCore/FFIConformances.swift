import Foundation

// Pure value FFI types declared in this module (`GlassCore`). Conforming them to `Sendable`
// inside their defining module avoids retroactive-conformance warnings and lets Swift 6 callers
// pass optical/tier descriptors across isolation boundaries safely.

extension FfiSurfaceKind: Sendable {}

extension FfiGlassOptics: Sendable {}

extension FfiGlassTierSpec: Sendable {}
