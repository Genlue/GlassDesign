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
        if let dict = NSDictionary(contentsOfFile: path) {
            if let version = dict["Version"] as? String, !version.isEmpty {
                return version
            }
            if let version = dict["CFBundleShortVersionString"] as? String, !version.isEmpty {
                return version
            }
        }
    }
    return nil
}

// `ToolbarContent.visibilityPriority` is not declared in the macOS 26.x SDK swiftinterface
// (DocC lists iOS 27.0+ with an inconsistent macOS 26.1 tag). Only enable native calls when
// compiling against an SDK whose major version actually declares it (macOS 27+).
private let glassSwiftSettings: [SwiftSetting] = {
    guard let sdkVersion = resolveMacOSSDKVersion(),
          let majorPart = sdkVersion.split(separator: ".").first,
          let major = Int(majorPart), major >= 27 else {
        return []
    }
    return [.define("GLASS_SDK_HAS_VISIBILITY_PRIORITY")]
}()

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
            path: "Sources/GlassDesign",
            swiftSettings: glassSwiftSettings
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
