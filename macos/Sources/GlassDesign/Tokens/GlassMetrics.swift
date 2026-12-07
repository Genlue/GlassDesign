import CoreGraphics
import GlassCore
import SwiftUI

/// Canonical spacing scale synced with `GeneratedTokens.swift` and Rust `SPEC.spacing`.
public enum GlassSpacing {
    public static let s1: CGFloat = GlassGeneratedTokens.Spacing.s1
    public static let s2: CGFloat = GlassGeneratedTokens.Spacing.s2
    public static let s3: CGFloat = GlassGeneratedTokens.Spacing.s3
    public static let s4: CGFloat = GlassGeneratedTokens.Spacing.s4
    public static let s5: CGFloat = GlassGeneratedTokens.Spacing.s5
    public static let s6: CGFloat = GlassGeneratedTokens.Spacing.s6
    public static let s7: CGFloat = GlassGeneratedTokens.Spacing.s7
    public static let s8: CGFloat = GlassGeneratedTokens.Spacing.s8
    public static let s9: CGFloat = GlassGeneratedTokens.Spacing.s9
    public static let s10: CGFloat = GlassGeneratedTokens.Spacing.s10
    public static let s11: CGFloat = GlassGeneratedTokens.Spacing.s11
}

/// Canonical layout metrics synced with `GeneratedTokens.swift` and Rust `SPEC.metrics`.
public enum GlassMetrics {
    public static let toolbarHeight: CGFloat = GlassGeneratedTokens.Metrics.toolbarHeight
    public static let capsuleHeight: CGFloat = GlassGeneratedTokens.Metrics.capsuleHeight
    public static let controlHeightSm: CGFloat = GlassGeneratedTokens.Metrics.controlHeightSm
    public static let controlHeightMd: CGFloat = GlassGeneratedTokens.Metrics.controlHeightMd
    public static let controlHeightLg: CGFloat = GlassGeneratedTokens.Metrics.controlHeightLg
    public static let rowHeight: CGFloat = GlassGeneratedTokens.Metrics.rowHeight
    public static let gridGap: CGFloat = GlassGeneratedTokens.Metrics.gridGap
    public static let navWidth: CGFloat = GlassGeneratedTokens.Metrics.navWidth
    public static let navWidthMin: CGFloat = GlassGeneratedTokens.Metrics.navWidthMin
    public static let navWidthMax: CGFloat = GlassGeneratedTokens.Metrics.navWidthMax
    public static let dockButtonSize: CGFloat = GlassGeneratedTokens.Metrics.dockButtonSize
    public static let iconStrokeWidth: CGFloat = GlassGeneratedTokens.Metrics.iconStrokeWidth
    public static let hairline: CGFloat = 0.5
}

/// Corner radii resolved from Rust FFI (`smooth` continuous track vs `round` track).
public struct GlassRadii: Equatable {
    public let xs: CGFloat
    public let sm: CGFloat
    public let md: CGFloat
    public let lg: CGFloat
    public let xl: CGFloat
    public let window: CGFloat
    public let pill: CGFloat
    public let cornerK: CGFloat

    public init(smooth: Bool = true) {
        let r = GlassCoreBridge.radii(smooth: smooth)
        self.xs = CGFloat(r.xs)
        self.sm = CGFloat(r.sm)
        self.md = CGFloat(r.md)
        self.lg = CGFloat(r.lg)
        self.xl = CGFloat(r.xl)
        self.window = CGFloat(r.window)
        self.pill = CGFloat(r.pill)
        self.cornerK = CGFloat(r.cornerK)
    }

    public func continuousRect(_ radius: CGFloat) -> RoundedRectangle {
        RoundedRectangle(cornerRadius: radius, style: .continuous)
    }
}

/// Semantic typography scale using Apple SF Pro / system fonts and Rust tracking ratios.
public enum GlassTypography {
    public static let tokens: FfiTypographyTokens = GlassCoreBridge.typography()

    public static var display: Font {
        .system(size: CGFloat(tokens.fs34), weight: .bold, design: .default)
    }

    public static var pageTitle: Font {
        .system(size: CGFloat(tokens.fs28), weight: .semibold, design: .default)
    }

    public static var title: Font {
        .system(size: CGFloat(tokens.fs22), weight: .semibold, design: .default)
    }

    public static var headline: Font {
        .system(size: CGFloat(tokens.fs17), weight: .semibold, design: .default)
    }

    public static var subheadline: Font {
        .system(size: CGFloat(tokens.fs15), weight: .medium, design: .default)
    }

    public static var body: Font {
        .system(size: CGFloat(tokens.fs13), weight: .regular, design: .default)
    }

    public static var bodyMedium: Font {
        .system(size: CGFloat(tokens.fs13), weight: .medium, design: .default)
    }

    public static var callout: Font {
        .system(size: CGFloat(tokens.fs12), weight: .regular, design: .default)
    }

    public static var caption: Font {
        .system(size: CGFloat(tokens.fs11), weight: .regular, design: .default)
    }

    public static var sectionHeader: Font {
        .system(size: CGFloat(tokens.fs11), weight: .semibold, design: .default)
    }

    public static var mono: Font {
        .system(size: CGFloat(tokens.fs12), weight: .regular, design: .monospaced)
    }

    public static func tracking(for size: CGFloat, em: Double) -> CGFloat {
        size * CGFloat(em)
    }
}

/// Motion timing constants synced with Rust core, automatically collapsing when Reduce Motion is enabled.
public enum GlassMotion {
    public static let dur1: Double = GlassGeneratedTokens.Motion.dur1Seconds
    public static let dur2: Double = GlassGeneratedTokens.Motion.dur2Seconds
    public static let dur3: Double = GlassGeneratedTokens.Motion.dur3Seconds
    public static let navDur: Double = GlassGeneratedTokens.Motion.navDurSeconds
    public static let exitDur: Double = GlassGeneratedTokens.Motion.exitSeconds
    public static let toastStay: Double = GlassGeneratedTokens.Motion.toastStaySeconds

    /// Crisp ease-out curve matching `spec/design-tokens.json` (`[0.32, 0.72, 0.0, 1.0]`).
    public static func quick(reduceMotion: Bool) -> Animation? {
        reduceMotion ? nil : .timingCurve(0.32, 0.72, 0.0, 1.0, duration: dur1)
    }

    public static func standard(reduceMotion: Bool) -> Animation? {
        reduceMotion ? nil : .timingCurve(0.32, 0.72, 0.0, 1.0, duration: dur2)
    }

    public static func spatial(reduceMotion: Bool) -> Animation? {
        reduceMotion ? nil : .timingCurve(0.32, 0.72, 0.0, 1.0, duration: dur3)
    }

    public static func spring(reduceMotion: Bool) -> Animation? {
        reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.86)
    }
}
