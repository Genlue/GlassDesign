// swift-tools-version: 5.10
import Foundation
import PackageDescription

private let packageRoot = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
private let vendorDir = packageRoot.appendingPathComponent("Vendor").path

let package = Package(
    name: "GlassDesign",
    defaultLocalization: "en",
    platforms: [
        .macOS(.v14)
    ],
    products: [
        .library(
            name: "GlassCore",
            targets: ["GlassCore"]
        ),
        .library(
            name: "GlassDesign",
            targets: ["GlassDesign"]
        ),
        .executable(
            name: "GlassDesignGallery",
            targets: ["GlassDesignGallery"]
        )
    ],
    targets: [
        .target(
            name: "GlassCoreFFI",
            path: "Sources/GlassCoreFFI",
            publicHeadersPath: "include"
        ),
        .target(
            name: "GlassCore",
            dependencies: ["GlassCoreFFI"],
            path: "Sources/GlassCore",
            linkerSettings: [
                .unsafeFlags(["-L\(vendorDir)", "-lglass_ffi"]),
                .linkedLibrary("System")
            ]
        ),
        .target(
            name: "GlassDesign",
            dependencies: ["GlassCore"],
            path: "Sources/GlassDesign"
        ),
        .executableTarget(
            name: "GlassDesignGallery",
            dependencies: ["GlassDesign", "GlassCore"],
            path: "Sources/GlassDesignGallery"
        ),
        .testTarget(
            name: "GlassDesignTests",
            dependencies: ["GlassDesign", "GlassCore"],
            path: "Tests/GlassDesignTests"
        )
    ]
)
