import SwiftUI

/// B+A 融合液态弹簧参数（与 Web/Android 严格对齐：mass=1, stiffness=315, ζ=0.85, response=0.355s）。
public enum GlassMorphSpring {
    public static let response: Double = 0.355
    public static let dampingFraction: Double = 0.85

    public static func animation(reduceMotion: Bool = false) -> Animation {
        reduceMotion
            ? .easeOut(duration: 0.18)
            : .spring(response: response, dampingFraction: dampingFraction)
    }
}

/// 采集浮动锚点胶囊在容器坐标系中的精确 frame。
public struct GlassMorphAnchorFrameKey: PreferenceKey {
    public static var defaultValue: CGRect = .zero
    public static func reduce(value: inout CGRect, nextValue: () -> CGRect) {
        let next = nextValue()
        if next != .zero { value = next }
    }
}

public extension View {
    /// 标记某个浮动胶囊/底栏作为 `GlassMorphSheet` 的展开源锚点。
    func glassMorphAnchor(in coordinateSpace: String = "GlassMorphSheetSpace") -> some View {
        background(
            GeometryReader { proxy in
                Color.clear.preference(
                    key: GlassMorphAnchorFrameKey.self,
                    value: proxy.frame(in: .named(coordinateSpace))
                )
            }
        )
    }
}

/// 液态弹簧胶囊到全屏抽拉容器（GlassMorphSheet）。
///
/// 底层 `base` 保持常驻并随展开进度产生景深微缩与暗幕；浮动 `anchor` 在 `0.00–0.22` 提前淡出并在归位时获得轻微缓冲回弹；
/// `sheet` 从锚点胶囊的精确矩形与圆角形变展开至全屏，支持上拉/下拉连续跟手拖拽（含 `0.14×` 橡皮筋越界阻尼与快速甩动判定）。
public struct GlassMorphSheet<BaseContent: View, AnchorContent: View, SheetContent: View>: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @Binding private var isPresented: Bool
    private let coordinateSpaceName: String
    private let enableAnchorDrag: Bool
    private let enableSheetDrag: Bool
    private let baseContent: BaseContent
    private let anchorContent: AnchorContent
    private let sheetContent: (_ dismissDragChanged: @escaping (CGFloat) -> Void, _ dismissDragEnded: @escaping (CGFloat, CGFloat) -> Void) -> SheetContent

    @State private var morphProgress: CGFloat = 0
    @State private var isDraggingMorph = false
    @State private var dragStartProgress: CGFloat? = nil
    @State private var containerSize: CGSize = CGSize(width: 960, height: 640)
    @State private var anchorFrame: CGRect = .zero

    public init(
        isPresented: Binding<Bool>,
        coordinateSpaceName: String = "GlassMorphSheetSpace",
        enableAnchorDrag: Bool = true,
        enableSheetDrag: Bool = true,
        @ViewBuilder base: () -> BaseContent,
        @ViewBuilder anchor: () -> AnchorContent,
        @ViewBuilder sheet: @escaping (
            _ dismissDragChanged: @escaping (CGFloat) -> Void,
            _ dismissDragEnded: @escaping (CGFloat, CGFloat) -> Void
        ) -> SheetContent
    ) {
        self._isPresented = isPresented
        self.coordinateSpaceName = coordinateSpaceName
        self.enableAnchorDrag = enableAnchorDrag
        self.enableSheetDrag = enableSheetDrag
        self.baseContent = base()
        self.anchorContent = anchor()
        self.sheetContent = sheet
    }

    public var body: some View {
        let fallbackAnchor = CGRect(
            x: max(20, (containerSize.width - min(640, containerSize.width - 40)) * 0.5),
            y: max(0, containerSize.height - 82),
            width: min(640, max(240, containerSize.width - 40)),
            height: 64
        )
        let sourceRect = anchorFrame.width > 24 && anchorFrame.height > 24 ? anchorFrame : fallbackAnchor

        ZStack(alignment: .bottom) {
            baseContent
                .allowsHitTesting(!isPresented && morphProgress < 0.05)

            if morphProgress > 0.002 {
                Color.black
                    .opacity(Double(0.38 * max(0, min(1, morphProgress))))
                    .ignoresSafeArea()
                    .allowsHitTesting(false)
                    .zIndex(10)
            }

            anchorContent
                .glassMorphAnchor(in: coordinateSpaceName)
                .modifier(GlassMorphAnchorFadeModifier(progress: morphProgress))
                .allowsHitTesting(!isPresented && morphProgress < 0.15)
                .gesture(
                    DragGesture(minimumDistance: 8)
                        .onChanged { value in
                            guard enableAnchorDrag else { return }
                            handleDragChanged(translationY: value.translation.height, containerHeight: containerSize.height)
                        }
                        .onEnded { value in
                            guard enableAnchorDrag else { return }
                            handleDragEnded(
                                translationY: value.translation.height,
                                predictedEndY: value.predictedEndTranslation.height,
                                containerHeight: containerSize.height
                            )
                        }
                )
                .zIndex(15)

            if isPresented || isDraggingMorph || morphProgress > 0.002 {
                sheetContent(
                    { dy in
                        guard enableSheetDrag else { return }
                        handleDragChanged(translationY: dy, containerHeight: containerSize.height)
                    },
                    { dy, predictedDy in
                        guard enableSheetDrag else { return }
                        handleDragEnded(
                            translationY: dy,
                            predictedEndY: predictedDy,
                            containerHeight: containerSize.height
                        )
                    }
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .ignoresSafeArea()
                .modifier(
                    GlassMorphOverlayModifier(
                        progress: morphProgress,
                        sourceRect: sourceRect,
                        containerSize: containerSize
                    )
                )
                .allowsHitTesting(isPresented || isDraggingMorph)
                .zIndex(20)
            }
        }
        .background(
            GeometryReader { geo in
                Color.clear.preference(key: GlassMorphContainerSizeKey.self, value: geo.size)
            }
            .ignoresSafeArea()
        )
        .coordinateSpace(name: coordinateSpaceName)
        .onPreferenceChange(GlassMorphContainerSizeKey.self) { size in
            if size.width > 0 && size.height > 0 {
                containerSize = size
            }
        }
        .onPreferenceChange(GlassMorphAnchorFrameKey.self) { rect in
            if rect != .zero {
                anchorFrame = rect
            }
        }
        .onAppear {
            morphProgress = isPresented ? 1 : 0
        }
        .onChange(of: isPresented) { _, open in
            guard !isDraggingMorph else { return }
            animateMorph(to: open)
        }
    }

    private func handleDragChanged(translationY: CGFloat, containerHeight: CGFloat) {
        if !isDraggingMorph {
            isDraggingMorph = true
            dragStartProgress = morphProgress
        }
        let base = dragStartProgress ?? (isPresented ? 1 : 0)
        let travel = max(320, containerHeight * 0.72)
        let raw = base - translationY / travel
        let rubber: CGFloat
        if raw > 1 {
            rubber = 1 + min(0.08, (raw - 1) * 0.14)
        } else if raw < 0 {
            rubber = max(-0.08, raw * 0.14)
        } else {
            rubber = raw
        }
        morphProgress = rubber
    }

    private func handleDragEnded(translationY: CGFloat, predictedEndY: CGFloat, containerHeight: CGFloat) {
        let base = dragStartProgress ?? (isPresented ? 1 : 0)
        let travel = max(320, containerHeight * 0.72)
        let projected = base - predictedEndY / travel
        let shouldOpen: Bool
        if base > 0.5 {
            shouldOpen = projected > 0.62 && morphProgress > 0.56
        } else {
            shouldOpen = projected > 0.34 || morphProgress > 0.42
        }
        isDraggingMorph = false
        dragStartProgress = nil
        isPresented = shouldOpen
        animateMorph(to: shouldOpen)
    }

    private func animateMorph(to open: Bool) {
        withAnimation(GlassMorphSpring.animation(reduceMotion: reduceMotion)) {
            morphProgress = open ? 1 : 0
        }
    }
}

private func glassMorphSmoothstep(_ edge0: CGFloat, _ edge1: CGFloat, _ x: CGFloat) -> CGFloat {
    let t = max(0, min(1, (x - edge0) / (edge1 - edge0)))
    return t * t * (3 - 2 * t)
}

private struct GlassMorphContainerSizeKey: PreferenceKey {
    static let defaultValue: CGSize = .zero
    static func reduce(value: inout CGSize, nextValue: () -> CGSize) {
        let next = nextValue()
        if next.width > 0 && next.height > 0 { value = next }
    }
}

private struct GlassMorphAnchorFadeModifier: ViewModifier, Animatable {
    var progress: CGFloat
    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    func body(content: Content) -> some View {
        let p = max(0, min(1, progress))
        let alpha = 1 - glassMorphSmoothstep(0.0, 0.22, p)
        let cushion = max(0, -progress)
        content
            .opacity(Double(alpha))
            .scaleEffect(x: 1 + cushion * 0.35, y: 1 + cushion * 0.70)
            .offset(y: -10 * p)
    }
}

private struct GlassMorphClipShape: Shape {
    var rect: CGRect
    var cornerRadius: CGFloat

    var animatableData: AnimatablePair<AnimatablePair<CGFloat, CGFloat>, AnimatablePair<CGFloat, CGFloat>> {
        get {
            AnimatablePair(
                AnimatablePair(rect.origin.x, rect.origin.y),
                AnimatablePair(rect.size.width, rect.size.height)
            )
        }
        set {
            rect = CGRect(
                x: newValue.first.first,
                y: newValue.first.second,
                width: max(1, newValue.second.first),
                height: max(1, newValue.second.second)
            )
        }
    }

    func path(in _: CGRect) -> Path {
        RoundedRectangle(cornerRadius: max(0, cornerRadius), style: .continuous).path(in: rect)
    }
}

private struct GlassMorphOverlayModifier: ViewModifier, Animatable {
    var progress: CGFloat
    let sourceRect: CGRect
    let containerSize: CGSize

    var animatableData: CGFloat {
        get { progress }
        set { progress = newValue }
    }

    func body(content: Content) -> some View {
        let p = max(0, min(1, progress))
        let targetRect = CGRect(origin: .zero, size: containerSize)
        let curRect = CGRect(
            x: sourceRect.origin.x + (targetRect.origin.x - sourceRect.origin.x) * p,
            y: sourceRect.origin.y + (targetRect.origin.y - sourceRect.origin.y) * p,
            width: max(1, sourceRect.width + (targetRect.width - sourceRect.width) * p),
            height: max(1, sourceRect.height + (targetRect.height - sourceRect.height) * p)
        )
        let startRadius = min(32, max(18, sourceRect.height * 0.5))
        let radius = startRadius * (1 - p)
        let shellAlpha = glassMorphSmoothstep(0.0, 0.14, p)
        let overshootScale = 1 + max(0, progress - 1) * 0.14

        content
            .clipShape(GlassMorphClipShape(rect: curRect, cornerRadius: radius))
            .scaleEffect(overshootScale)
            .opacity(Double(shellAlpha))
    }
}
