// swift-tools-version: 5.10
import Foundation
import PackageDescription

private let packageRoot = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
private let vendorDir = packageRoot.appendingPathComponent("Vendor").path

private func resolveMacOSSDKVersion() -> String? {
    let env = ProcessInfo.processInfo.environment
    var candidates: [String] = []
    if let sdkRoot = env["SDKROOT"], !sdkRoot.isEmpty {
        candidates.append("\(sdkRoot)/SDKSettings.plist")
    }
    if let devDir = env["DEVELOPER_DIR"], !devDir.isEmpty {
        candidates.append("\(devDir)/Platforms/MacOSX.platform/Developer/SDKs/MacOSX.sdk/SDKSettings.plist")
    }
    candidates.append("/Applications/Xcode.app/Contents/Developer/Platforms/MacOSX.platform/Developer/SDKs/MacOSX.sdk/SDKSettings.plist")
    candidates.append("/Library/Developer/CommandLineTools/SDKs/MacOSX.sdk/SDKSettings.plist")
    for path in candidates {
        if let dict = NSDictionary(contentsOfFile: path),
           let version = dict["Version"] as? String,
           !version.isEmpty {
            return version
        }
    }
    return nil
}

private let sdkLinkerSettings: [LinkerSetting] = {
    guard let sdkVersion = resolveMacOSSDKVersion() else { return [] }
    return [.unsafeFlags(["-Xlinker", "-platform_version", "-Xlinker", "macos", "-Xlinker", "14.0", "-Xlinker", sdkVersion])]
}()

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
            path: "Sources/GlassDesignGallery",
            linkerSettings: sdkLinkerSettings
        ),
        .testTarget(
            name: "GlassDesignTests",
            dependencies: ["GlassDesign", "GlassCore"],
            path: "Tests/GlassDesignTests",
            linkerSettings: sdkLinkerSettings
        )
    ]
)
