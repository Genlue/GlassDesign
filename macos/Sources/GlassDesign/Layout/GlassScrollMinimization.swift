import AppKit
import Observation
import SwiftUI

/// Shared scroll-driven minimization state for `GlassTabBar` on macOS.
///
/// `GlassFrameworkApp` and `GlassScreen` inject a concrete instance through `\.glassMinimization`
/// and attach `GlassScrollMinimizationProbe` to observe the enclosing AppKit `NSScrollView`.
@MainActor
@Observable
public final class GlassScrollMinimization {
    public private(set) var isMinimized: Bool = false

    private var lastOffset: CGFloat = 0
    private var accumulatedDownwardDelta: CGFloat = 0

    public init() {}

    /// Feeds a monotonic scroll position (`NSScrollView.contentView.bounds.origin.y`).
    /// - Downward movement accumulates until it exceeds 24 pt while away from the top (`offset > 4`) -> minimize.
    /// - Upward movement (`delta < -1`), returning near the top (`offset <= 4`), or reaching the content
    ///   bottom -> restore expanded state.
    public func updateScrollOffset(
        _ offset: CGFloat,
        contentHeight: CGFloat? = nil,
        viewportHeight: CGFloat? = nil
    ) {
        let delta = offset - lastOffset
        lastOffset = offset

        if offset <= 4 {
            accumulatedDownwardDelta = 0
            isMinimized = false
            return
        }

        if let contentHeight, let viewportHeight, contentHeight > viewportHeight + 4 {
            let maxOffset = contentHeight - viewportHeight
            if offset >= maxOffset - 2 {
                accumulatedDownwardDelta = 0
                isMinimized = false
                return
            }
        }

        if delta < -1 {
            accumulatedDownwardDelta = 0
            isMinimized = false
        } else if delta > 0 {
            accumulatedDownwardDelta += delta
            if accumulatedDownwardDelta > 24 {
                accumulatedDownwardDelta = 0
                isMinimized = true
            }
        }
    }

    public func reset() {
        lastOffset = 0
        accumulatedDownwardDelta = 0
        isMinimized = false
    }
}

private struct GlassScrollMinimizationKey: EnvironmentKey {
    // Nonisolated EnvironmentKey default bridged via MainActor.assumeIsolated (same pattern as GlassThemeKey).
    nonisolated static let defaultValue: GlassScrollMinimization = MainActor.assumeIsolated {
        GlassScrollMinimization()
    }
}

public extension EnvironmentValues {
    var glassMinimization: GlassScrollMinimization {
        get { self[GlassScrollMinimizationKey.self] }
        set { self[GlassScrollMinimizationKey.self] = newValue }
    }
}

/// Invisible AppKit bridge that finds the enclosing (or nearest overlapping) `NSScrollView`
/// and forwards `NSView.boundsDidChangeNotification` positions to `GlassScrollMinimization`.
struct GlassScrollMinimizationProbe: NSViewRepresentable {
    let minimization: GlassScrollMinimization

    func makeNSView(context: Context) -> ProbeView {
        ProbeView(minimization: minimization)
    }

    func updateNSView(_ nsView: ProbeView, context: Context) {
        nsView.minimization = minimization
        nsView.scheduleAttach()
    }

    final class ProbeView: NSView {
        var minimization: GlassScrollMinimization

        private weak var observedScrollView: NSScrollView?
        private var observerToken: NSObjectProtocol?
        private var attachScheduled = false
        private var retryScheduled = false

        init(minimization: GlassScrollMinimization) {
            self.minimization = minimization
            super.init(frame: .zero)
        }

        required init?(coder: NSCoder) {
            fatalError("init(coder:) has not been implemented")
        }

        override var isOpaque: Bool { false }

        override func hitTest(_ point: NSPoint) -> NSView? {
            // Never intercept clicks or scroll-wheel events.
            nil
        }

        override func viewDidMoveToWindow() {
            super.viewDidMoveToWindow()
            scheduleAttach()
        }

        override func viewWillMove(toWindow newWindow: NSWindow?) {
            if newWindow == nil {
                detachObserver()
            }
            super.viewWillMove(toWindow: newWindow)
        }

        deinit {
            if let observerToken {
                NotificationCenter.default.removeObserver(observerToken)
            }
        }

        func scheduleAttach() {
            guard window != nil else {
                detachObserver()
                return
            }
            guard !attachScheduled else { return }
            attachScheduled = true
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.attachScheduled = false
                self.attachToEnclosingScrollView()
            }
        }

        private func attachToEnclosingScrollView() {
            guard let window, let rootView = window.contentView else {
                detachObserver()
                return
            }
            guard let target = findTargetScrollView(in: rootView) else {
                scheduleRetryIfNeeded()
                return
            }

            if observedScrollView === target, observerToken != nil {
                return
            }

            detachObserver()
            observedScrollView = target
            let clipView = target.contentView
            clipView.postsBoundsChangedNotifications = true
            observerToken = NotificationCenter.default.addObserver(
                forName: NSView.boundsDidChangeNotification,
                object: clipView,
                queue: .main
            ) { [weak self, weak target] _ in
                MainActor.assumeIsolated {
                    guard let self, let target else { return }
                    self.handleBoundsChange(target)
                }
            }
            handleBoundsChange(target)
        }

        private func findTargetScrollView(in rootView: NSView) -> NSScrollView? {
            // Fast path: probe lives inside the ScrollView content, so the nearest ancestor wins.
            var ancestor = superview
            while let view = ancestor {
                if let scrollView = view as? NSScrollView {
                    return scrollView
                }
                ancestor = view.superview
            }

            // Background-of-detail fallback: the probe may sit beside (not inside) the NSScrollView.
            // Pick the scroll view with the largest window-space overlap with the probe, else largest area.
            let probeRect = convert(bounds, to: nil)
            var candidates: [NSScrollView] = []
            collectScrollViews(in: rootView, into: &candidates)
            guard !candidates.isEmpty else { return nil }

            func area(_ rect: CGRect) -> CGFloat {
                guard !rect.isNull, !rect.isEmpty else { return 0 }
                return rect.width * rect.height
            }

            var best: NSScrollView?
            var bestScore: CGFloat = -1
            for candidate in candidates {
                let candidateRect = candidate.convert(candidate.bounds, to: nil)
                let overlap = area(probeRect.intersection(candidateRect))
                let score = overlap > 0 ? overlap * 1_000_000 + area(candidateRect) : area(candidateRect)
                if score > bestScore {
                    bestScore = score
                    best = candidate
                }
            }
            return best
        }

        private func collectScrollViews(in view: NSView, into result: inout [NSScrollView]) {
            for subview in view.subviews {
                if let scrollView = subview as? NSScrollView {
                    result.append(scrollView)
                }
                collectScrollViews(in: subview, into: &result)
            }
        }

        private func handleBoundsChange(_ scrollView: NSScrollView) {
            let clip = scrollView.contentView
            // In AppKit's NSClipView, increasing bounds.origin.y means the viewport moves down the
            // document (i.e. user scrolled down); negative values are top rubber-band overscroll.
            let offset = max(0, clip.bounds.origin.y)
            let contentHeight = scrollView.documentView.map { $0.bounds.height }
            minimization.updateScrollOffset(
                offset,
                contentHeight: contentHeight,
                viewportHeight: clip.bounds.height
            )
        }

        private func scheduleRetryIfNeeded() {
            guard !retryScheduled else { return }
            retryScheduled = true
            Task { @MainActor [weak self] in
                try? await Task.sleep(nanoseconds: 150_000_000)
                guard let self else { return }
                self.retryScheduled = false
                self.attachToEnclosingScrollView()
            }
        }

        private func detachObserver() {
            if let observerToken {
                NotificationCenter.default.removeObserver(observerToken)
            }
            observerToken = nil
            observedScrollView = nil
        }
    }
}
