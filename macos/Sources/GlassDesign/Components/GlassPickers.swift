import AppKit
import GlassCore
import SwiftUI
import UniformTypeIdentifiers

// MARK: - Segmented Control

public struct GlassSegmentedOption<ID: Hashable>: Identifiable {
    public let id: ID
    public let label: String
    public let iconKey: String?

    public init(id: ID, label: String, icon: String? = nil) {
        self.id = id
        self.label = label
        self.iconKey = icon
    }
}

public struct GlassSegmented<ID: Hashable & Sendable>: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Namespace private var pillNamespace

    private let options: [GlassSegmentedOption<ID>]
    @Binding private var selection: ID
    private let size: GlassControlSize

    public init(
        options: [GlassSegmentedOption<ID>],
        selection: Binding<ID>,
        size: GlassControlSize = .md
    ) {
        self.options = options
        self._selection = selection
        self.size = size
    }

    public var body: some View {
        let colors = theme.colors

        GlassEffectGroup(spacing: 2) {
            HStack(spacing: 2) {
                ForEach(options) { option in
                    let isSelected = (option.id == selection)
                    Button {
                        withAnimation(GlassMotion.quick(reduceMotion: reduceMotion)) {
                            selection = option.id
                        }
                    } label: {
                        HStack(spacing: GlassSpacing.s2) {
                            if let iconKey = option.iconKey {
                                GlassIcon(
                                    iconKey,
                                    size: size == .sm ? 12 : 13,
                                    color: isSelected ? colors.textPrimary : colors.textSecondary
                                )
                            }
                            if !option.label.isEmpty {
                                Text(option.label)
                                    .font(size == .sm ? GlassTypography.caption : GlassTypography.callout)
                                    .fontWeight(isSelected ? .medium : .regular)
                                    .foregroundStyle(isSelected ? colors.textPrimary : colors.textSecondary)
                            }
                        }
                        .padding(.horizontal, option.label.isEmpty ? GlassSpacing.s3 : GlassSpacing.s5)
                        .frame(height: size.height - 4)
                        .background {
                            if isSelected {
                                if #available(macOS 26.0, *) {
                                    GlassLiquidCapsuleShape()
                                        .fill(colors.accentSoft.opacity(0.45))
                                        .glassEffect(.regular, in: GlassLiquidCapsuleShape())
                                        .glassEffectID(option.id, in: pillNamespace)
                                } else {
                                    GlassLiquidCapsuleShape()
                                        .fill(colors.surfaceControlSolid)
                                        .matchedGeometryEffect(id: option.id, in: pillNamespace)
                                        .shadow(color: Color.black.opacity(colors.isDark ? 0.25 : 0.08), radius: 2, y: 1)
                                }
                            }
                        }
                        .contentShape(GlassLiquidCapsuleShape())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .padding(2)
            .background(colors.surfaceWell, in: GlassLiquidCapsuleShape())
            .overlay(GlassLiquidCapsuleShape().strokeBorder(colors.lineSoft, lineWidth: 1))
        }
    }
}

// MARK: - Radio Group

public struct GlassRadioOption<ID: Hashable>: Identifiable {
    public let id: ID
    public let label: String

    public init(id: ID, label: String) {
        self.id = id
        self.label = label
    }
}

public struct GlassRadioGroup<ID: Hashable>: View {
    @Environment(\.glassTheme) private var theme
    private let options: [GlassRadioOption<ID>]
    @Binding private var selection: ID
    private let horizontal: Bool

    public init(
        options: [GlassRadioOption<ID>],
        selection: Binding<ID>,
        horizontal: Bool = true
    ) {
        self.options = options
        self._selection = selection
        self.horizontal = horizontal
    }

    public var body: some View {
        let colors = theme.colors
        let layout = horizontal ? AnyLayout(HStackLayout(spacing: GlassSpacing.s6)) : AnyLayout(VStackLayout(alignment: .leading, spacing: GlassSpacing.s3))

        layout {
            ForEach(options) { option in
                let isSelected = (option.id == selection)
                Button {
                    selection = option.id
                } label: {
                    HStack(spacing: GlassSpacing.s3) {
                        ZStack {
                            Circle()
                                .fill(isSelected ? colors.accent : colors.surfaceControlSolid)
                                .frame(width: 15, height: 15)
                                .overlay(
                                    Circle().strokeBorder(isSelected ? colors.accent : colors.lineStrong, lineWidth: 1)
                                )
                            if isSelected {
                                Circle()
                                    .fill(colors.textOnAccent)
                                    .frame(width: 5, height: 5)
                            }
                        }
                        Text(option.label)
                            .font(GlassTypography.body)
                            .foregroundStyle(colors.textPrimary)
                    }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
    }
}

// MARK: - Select Menu

public struct GlassSelectOption<ID: Hashable>: Identifiable {
    public let id: ID
    public let label: String
    public let iconKey: String?

    public init(id: ID, label: String, icon: String? = nil) {
        self.id = id
        self.label = label
        self.iconKey = icon
    }
}

public struct GlassSelect<ID: Hashable>: View {
    @Environment(\.glassTheme) private var theme
    private let options: [GlassSelectOption<ID>]
    @Binding private var selection: ID
    private let width: CGFloat?

    public init(
        options: [GlassSelectOption<ID>],
        selection: Binding<ID>,
        width: CGFloat? = nil
    ) {
        self.options = options
        self._selection = selection
        self.width = width
    }

    public var body: some View {
        let colors = theme.colors
        let currentLabel = options.first(where: { $0.id == selection })?.label ?? theme.strings.selectPlaceholder

        Menu {
            ForEach(options) { option in
                Button {
                    selection = option.id
                } label: {
                    HStack {
                        Text(option.label)
                        if option.id == selection {
                            Spacer()
                            Image(systemName: "checkmark")
                        }
                    }
                }
            }
        } label: {
            HStack(spacing: GlassSpacing.s3) {
                Text(currentLabel)
                    .font(GlassTypography.body)
                    .foregroundStyle(colors.textPrimary)
                    .lineLimit(1)
                Spacer(minLength: GlassSpacing.s3)
                GlassIcon(GlassGeneratedTokens.IconKey.chevronDown, size: 12, color: colors.textSecondary)
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .frame(width: width)
            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                    .strokeBorder(colors.line, lineWidth: 1)
            )
        }
        .menuStyle(.borderlessButton)
        .fixedSize(horizontal: width == nil, vertical: true)
    }
}

// MARK: - Date & DateRange Picker (Rust FFI 42-Cell Calendar)

public struct GlassDatePicker: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var dateYmd: String
    private let label: String
    private let minYmd: String?
    private let maxYmd: String?

    @State private var isOpen = false
    @State private var visibleYear: Int = 2026
    @State private var visibleMonth: Int = 11

    public init(
        dateYmd: Binding<String>,
        label: String? = nil,
        minYmd: String? = nil,
        maxYmd: String? = nil
    ) {
        self._dateYmd = dateYmd
        self.label = label ?? "Date"
        self.minYmd = minYmd
        self.maxYmd = maxYmd
    }

    public var body: some View {
        let colors = theme.colors

        Button {
            if let parsed = GlassCalendarEngine.parseDate(dateYmd) {
                visibleYear = Int(parsed.year)
                visibleMonth = Int(parsed.month)
            }
            isOpen.toggle()
        } label: {
            HStack(spacing: GlassSpacing.s3) {
                GlassIcon(GlassGeneratedTokens.IconKey.calendarRange, size: 14, color: colors.textSecondary)
                Text(dateYmd.isEmpty ? theme.strings.pickDate : dateYmd)
                    .font(GlassTypography.body)
                    .monospacedDigit()
                    .foregroundStyle(dateYmd.isEmpty ? colors.textTertiary : colors.textPrimary)
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                    .strokeBorder(colors.line, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(label): \(dateYmd)")
        .popover(isPresented: $isOpen, arrowEdge: .bottom) {
            calendarPopoverContent(
                selectedStart: dateYmd,
                selectedEnd: nil,
                onPick: { cell in
                    dateYmd = cell.key
                    isOpen = false
                }
            )
        }
    }

    @ViewBuilder
    fileprivate func calendarPopoverContent(
        selectedStart: String,
        selectedEnd: String?,
        onPick: @escaping (FfiCalendarCell) -> Void
    ) -> some View {
        let colors = theme.colors
        let strings = theme.strings
        let cells = GlassCalendarEngine.grid42(year: visibleYear, month: visibleMonth)
        let monthTitle = GlassLocalization.format(
            strings.monthYearFmt,
            ["y": String(visibleYear), "m": String(visibleMonth)]
        )

        VStack(spacing: GlassSpacing.s4) {
            HStack {
                GlassIconButton(icon: GlassGeneratedTokens.IconKey.chevronLeft, label: strings.prevMonth, variant: .plain, size: .sm) {
                    shiftMonth(-1)
                }
                Spacer()
                Text(monthTitle)
                    .font(GlassTypography.bodyMedium)
                Spacer()
                GlassIconButton(icon: GlassGeneratedTokens.IconKey.chevronRight, label: strings.nextMonth, variant: .plain, size: .sm) {
                    shiftMonth(1)
                }
            }

            LazyVGrid(columns: Array(repeating: GridItem(.fixed(32), spacing: 2), count: 7), spacing: 4) {
                ForEach(Array(strings.weekdays.enumerated()), id: \.offset) { _, day in
                    Text(day)
                        .font(GlassTypography.caption)
                        .foregroundStyle(colors.textTertiary)
                        .frame(width: 32, height: 22)
                }

                ForEach(cells) { cell in
                    let inBounds = isCellWithinBounds(cell.key)
                    let isStart = cell.key == selectedStart
                    let isEnd = selectedEnd.map { cell.key == $0 } ?? false
                    let isInRange = selectedEnd.map { cell.key > selectedStart && cell.key < $0 } ?? false
                    let isSelected = isStart || isEnd

                    Button {
                        if inBounds { onPick(cell) }
                    } label: {
                        Text("\(cell.day)")
                            .font(GlassTypography.callout)
                            .monospacedDigit()
                            .frame(width: 30, height: 28)
                            .foregroundStyle(
                                isSelected
                                    ? colors.textOnAccent
                                    : (cell.inMonth ? colors.textPrimary : colors.textTertiary)
                            )
                            .background(
                                isSelected
                                    ? colors.accent
                                    : (isInRange ? colors.accentSoft : Color.clear),
                                in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                    .disabled(!inBounds)
                    .opacity(inBounds ? 1 : 0.32)
                }
            }

            HStack {
                GlassButton(strings.today, variant: .plain, size: .sm) {
                    let comps = Calendar.current.dateComponents([.year, .month, .day], from: Date())
                    if let y = comps.year, let m = comps.month, let d = comps.day {
                        let key = GlassCalendarEngine.formatDate(
                            FfiDate(year: Int32(y), month: UInt32(m), day: UInt32(d))
                        )
                        visibleYear = y
                        visibleMonth = m
                        if isCellWithinBounds(key) {
                            onPick(FfiCalendarCell(year: Int32(y), month: UInt32(m), day: UInt32(d), key: key, inMonth: true))
                        }
                    }
                }
                Spacer()
                GlassButton(strings.close, variant: .plain, size: .sm) {
                    isOpen = false
                }
            }
        }
        .padding(GlassSpacing.s6)
        .frame(width: 268)
    }

    private func shiftMonth(_ delta: Int) {
        let shifted = GlassCalendarEngine.addMonths(
            to: FfiDate(year: Int32(visibleYear), month: UInt32(visibleMonth), day: 1),
            delta: delta
        )
        visibleYear = Int(shifted.year)
        visibleMonth = Int(shifted.month)
    }

    private func isCellWithinBounds(_ key: String) -> Bool {
        if let minYmd, !minYmd.isEmpty, key < minYmd { return false }
        if let maxYmd, !maxYmd.isEmpty, key > maxYmd { return false }
        return true
    }
}

public struct GlassDateRangePicker: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var startYmd: String
    @Binding private var endYmd: String
    private let label: String
    private let minYmd: String?
    private let maxYmd: String?

    @State private var isOpen = false
    @State private var visibleYear: Int = 2026
    @State private var visibleMonth: Int = 11
    @State private var pendingAnchor: FfiDate?

    public init(
        startYmd: Binding<String>,
        endYmd: Binding<String>,
        label: String? = nil,
        minYmd: String? = nil,
        maxYmd: String? = nil
    ) {
        self._startYmd = startYmd
        self._endYmd = endYmd
        self.label = label ?? "Date Range"
        self.minYmd = minYmd
        self.maxYmd = maxYmd
    }

    public var body: some View {
        let colors = theme.colors
        let display = (startYmd.isEmpty || endYmd.isEmpty) ? theme.strings.pickDateRange : "\(startYmd) → \(endYmd)"

        Button {
            if let parsed = GlassCalendarEngine.parseDate(startYmd) {
                visibleYear = Int(parsed.year)
                visibleMonth = Int(parsed.month)
            }
            pendingAnchor = nil
            isOpen.toggle()
        } label: {
            HStack(spacing: GlassSpacing.s3) {
                GlassIcon(GlassGeneratedTokens.IconKey.calendarRange, size: 14, color: colors.textSecondary)
                Text(display)
                    .font(GlassTypography.body)
                    .monospacedDigit()
                    .foregroundStyle(colors.textPrimary)
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                    .strokeBorder(colors.line, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(label): \(display)")
        .popover(isPresented: $isOpen, arrowEdge: .bottom) {
            rangeCalendarContent
        }
    }

    @ViewBuilder
    private var rangeCalendarContent: some View {
        let colors = theme.colors
        let strings = theme.strings
        let cells = GlassCalendarEngine.grid42(year: visibleYear, month: visibleMonth)
        let monthTitle = GlassLocalization.format(
            strings.monthYearFmt,
            ["y": String(visibleYear), "m": String(visibleMonth)]
        )

        VStack(spacing: GlassSpacing.s4) {
            HStack {
                GlassIconButton(icon: GlassGeneratedTokens.IconKey.chevronLeft, label: strings.prevMonth, variant: .plain, size: .sm) {
                    let s = GlassCalendarEngine.addMonths(to: FfiDate(year: Int32(visibleYear), month: UInt32(visibleMonth), day: 1), delta: -1)
                    visibleYear = Int(s.year)
                    visibleMonth = Int(s.month)
                }
                Spacer()
                Text(monthTitle).font(GlassTypography.bodyMedium)
                Spacer()
                GlassIconButton(icon: GlassGeneratedTokens.IconKey.chevronRight, label: strings.nextMonth, variant: .plain, size: .sm) {
                    let s = GlassCalendarEngine.addMonths(to: FfiDate(year: Int32(visibleYear), month: UInt32(visibleMonth), day: 1), delta: 1)
                    visibleYear = Int(s.year)
                    visibleMonth = Int(s.month)
                }
            }

            LazyVGrid(columns: Array(repeating: GridItem(.fixed(32), spacing: 2), count: 7), spacing: 4) {
                ForEach(Array(strings.weekdays.enumerated()), id: \.offset) { _, day in
                    Text(day)
                        .font(GlassTypography.caption)
                        .foregroundStyle(colors.textTertiary)
                        .frame(width: 32, height: 22)
                }

                ForEach(cells) { cell in
                    let inBounds = (minYmd.map { cell.key >= $0 } ?? true) && (maxYmd.map { cell.key <= $0 } ?? true)
                    let anchorKey = pendingAnchor.map { GlassCalendarEngine.formatDate($0) }
                    let isStart = (anchorKey ?? startYmd) == cell.key
                    let isEnd = pendingAnchor == nil && endYmd == cell.key
                    let isBetween = pendingAnchor == nil && cell.key > startYmd && cell.key < endYmd

                    Button {
                        guard inBounds else { return }
                        let pickedDate = FfiDate(year: cell.year, month: cell.month, day: cell.day)
                        if let first = pendingAnchor {
                            let ordered = GlassCalendarEngine.orderedPair(first, pickedDate)
                            startYmd = GlassCalendarEngine.formatDate(ordered.start)
                            endYmd = GlassCalendarEngine.formatDate(ordered.end)
                            pendingAnchor = nil
                            isOpen = false
                        } else {
                            pendingAnchor = pickedDate
                        }
                    } label: {
                        Text("\(cell.day)")
                            .font(GlassTypography.callout)
                            .monospacedDigit()
                            .frame(width: 30, height: 28)
                            .foregroundStyle((isStart || isEnd) ? colors.textOnAccent : (cell.inMonth ? colors.textPrimary : colors.textTertiary))
                            .background(
                                (isStart || isEnd) ? colors.accent : (isBetween ? colors.accentSoft : Color.clear),
                                in: RoundedRectangle(cornerRadius: 7, style: .continuous)
                            )
                    }
                    .buttonStyle(.plain)
                    .disabled(!inBounds)
                    .opacity(inBounds ? 1 : 0.32)
                }
            }
        }
        .padding(GlassSpacing.s6)
        .frame(width: 268)
    }
}

// MARK: - Time & TimeRange Picker (Vertical Looping Drum Wheel + Rust FFI Seconds Engine)

private struct GlassWheelScrollOverlay: NSViewRepresentable {
    let onStep: (Int) -> Void

    func makeNSView(context: Context) -> ScrollWheelNSView {
        let view = ScrollWheelNSView()
        view.onStep = onStep
        return view
    }

    func updateNSView(_ nsView: ScrollWheelNSView, context: Context) {
        nsView.onStep = onStep
    }

    final class ScrollWheelNSView: NSView {
        var onStep: ((Int) -> Void)?
        private var accumY: CGFloat = 0

        override func scrollWheel(with event: NSEvent) {
            let delta = event.hasPreciseScrollingDeltas ? event.scrollingDeltaY : event.scrollingDeltaY * 14
            accumY += delta
            let threshold: CGFloat = 18
            while accumY >= threshold {
                accumY -= threshold
                onStep?(-1)
            }
            while accumY <= -threshold {
                accumY += threshold
                onStep?(1)
            }
        }
    }
}

private struct GlassWheelDrumColumn: View {
    @Environment(\.glassTheme) private var theme
    let title: String
    let values: [Int]
    let selectedIndex: Int
    let onSelectIndex: (Int) -> Void

    @State private var dragAccum: CGFloat = 0

    private let rowHeight: CGFloat = 32
    private let offsets: [Int] = [-2, -1, 0, 1, 2]

    var body: some View {
        let colors = theme.colors
        let count = max(1, values.count)

        VStack(spacing: GlassSpacing.s2) {
            Text(title)
                .font(GlassTypography.caption)
                .fontWeight(.medium)
                .foregroundStyle(colors.textSecondary)

            ZStack {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(colors.surfaceWell.opacity(colors.isDark ? 0.55 : 0.72))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(colors.lineSoft, lineWidth: 0.75)
                    )

                VStack(spacing: 0) {
                    ForEach(offsets, id: \.self) { offset in
                        let idx = ((selectedIndex + offset) % count + count) % count
                        let val = values[idx]
                        let absOff = abs(offset)
                        let opacity: Double = absOff == 0 ? 1.0 : (absOff == 1 ? 0.58 : 0.28)
                        let scale: CGFloat = absOff == 0 ? 1.0 : (absOff == 1 ? 0.92 : 0.82)

                        Button {
                            if offset != 0 {
                                onSelectIndex(idx)
                            }
                        } label: {
                            Text(String(format: "%02d", val))
                                .font(.system(size: absOff == 0 ? 18 : 16, weight: absOff == 0 ? .semibold : .regular, design: .rounded))
                                .monospacedDigit()
                                .foregroundStyle(colors.textPrimary)
                                .opacity(opacity)
                                .scaleEffect(scale)
                                .frame(width: 58, height: rowHeight)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.vertical, 4)

                GlassWheelScrollOverlay { step in
                    let next = ((selectedIndex + step) % count + count) % count
                    onSelectIndex(next)
                }
            }
            .frame(width: 58, height: rowHeight * 5 + 8)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 4)
                    .onChanged { value in
                        let stepHeight: CGFloat = 24
                        let deltaSteps = Int((dragAccum - value.translation.height) / stepHeight)
                        if deltaSteps != 0 {
                            dragAccum -= CGFloat(deltaSteps) * stepHeight
                            let next = ((selectedIndex + deltaSteps) % count + count) % count
                            onSelectIndex(next)
                        }
                    }
                    .onEnded { _ in
                        dragAccum = 0
                    }
            )
        }
    }
}

public struct GlassTimePicker: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var timeText: String
    private let label: String
    private let hour12: Bool
    private let showSeconds: Bool
    private let stepSeconds: UInt32

    @State private var isOpen = false

    public init(
        timeText: Binding<String>,
        label: String? = nil,
        hour12: Bool = false,
        showSeconds: Bool = false,
        stepSeconds: UInt32 = 60
    ) {
        self._timeText = timeText
        self.label = label ?? "Time"
        self.hour12 = hour12
        self.showSeconds = showSeconds
        self.stepSeconds = max(1, stepSeconds)
    }

    public var body: some View {
        let colors = theme.colors
        let secs = GlassCalendarEngine.parseTime(timeText) ?? 0
        let hour24 = Int((secs / 3600) % 24)
        let minute = Int((secs % 3600) / 60)
        let second = Int(secs % 60)
        let isPm = hour24 >= 12
        let displayHour = hour12 ? ((hour24 % 12 == 0) ? 12 : hour24 % 12) : hour24
        let formatted: String = {
            let base = showSeconds
                ? String(format: "%02d:%02d:%02d", displayHour, minute, second)
                : String(format: "%02d:%02d", displayHour, minute)
            if hour12 {
                return "\(base) \(isPm ? theme.strings.pm : theme.strings.am)"
            }
            return base
        }()

        Button {
            isOpen.toggle()
        } label: {
            HStack(spacing: GlassSpacing.s3) {
                GlassIcon(GlassGeneratedTokens.IconKey.clock, size: 14, color: colors.textSecondary)
                Text(formatted)
                    .font(GlassTypography.body)
                    .monospacedDigit()
                    .foregroundStyle(colors.textPrimary)
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                    .strokeBorder(colors.line, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(label): \(formatted)")
        .popover(isPresented: $isOpen, arrowEdge: .bottom) {
            wheelPopoverContent(hour24: hour24, minute: minute, second: second, isPm: isPm)
        }
    }

    @ViewBuilder
    private func wheelPopoverContent(hour24: Int, minute: Int, second: Int, isPm: Bool) -> some View {
        let colors = theme.colors
        let strings = theme.strings
        let hourValues = hour12 ? Array(1...12) : Array(0...23)
        let hourIndex = hour12 ? ((hour24 % 12 == 0) ? 11 : (hour24 % 12 - 1)) : hour24
        let minuteValues = Array(0...59)
        let secStep = max(1, min(60, Int(showSeconds ? stepSeconds : 1)))
        let secondValues = Array(stride(from: 0, to: 60, by: secStep))
        let secondIndex = secondValues.firstIndex(where: { $0 >= second }) ?? 0

        VStack(spacing: GlassSpacing.s4) {
            ZStack {
                // 横跨所有拨号滚轮的连续选中高亮带（对齐中间第 3 行）
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(colors.accentSoft)
                    .overlay(
                        RoundedRectangle(cornerRadius: 8, style: .continuous)
                            .strokeBorder(colors.accent.opacity(0.65), lineWidth: 1)
                    )
                    .frame(height: 34)
                    .offset(y: 11)
                    .allowsHitTesting(false)

                HStack(spacing: 6) {
                    GlassWheelDrumColumn(
                        title: strings.hour,
                        values: hourValues,
                        selectedIndex: hourIndex
                    ) { nextIdx in
                        let chosen = hourValues[nextIdx]
                        let nextH24: Int = if hour12 {
                            (chosen % 12) + (isPm ? 12 : 0)
                        } else {
                            chosen
                        }
                        commit(hour24: nextH24, minute: minute, second: second)
                    }

                    Text(":")
                        .font(.system(size: 18, weight: .semibold, design: .rounded))
                        .foregroundStyle(colors.textPrimary)
                        .offset(y: 11)

                    GlassWheelDrumColumn(
                        title: strings.minute,
                        values: minuteValues,
                        selectedIndex: minute
                    ) { nextIdx in
                        commit(hour24: hour24, minute: minuteValues[nextIdx], second: second)
                    }

                    if showSeconds {
                        Text(":")
                            .font(.system(size: 18, weight: .semibold, design: .rounded))
                            .foregroundStyle(colors.textPrimary)
                            .offset(y: 11)

                        GlassWheelDrumColumn(
                            title: strings.second,
                            values: secondValues,
                            selectedIndex: secondIndex
                        ) { nextIdx in
                            commit(hour24: hour24, minute: minute, second: secondValues[nextIdx])
                        }
                    }
                }
                .padding(.horizontal, 6)
            }

            if hour12 {
                HStack(spacing: GlassSpacing.s3) {
                    GlassButton(strings.am, variant: isPm ? .plain : .tonal, size: .sm) {
                        if isPm { commit(hour24: hour24 - 12, minute: minute, second: second) }
                    }
                    GlassButton(strings.pm, variant: isPm ? .tonal : .plain, size: .sm) {
                        if !isPm { commit(hour24: hour24 + 12, minute: minute, second: second) }
                    }
                }
            }

            HStack {
                GlassButton(theme.locale == .zhCn ? "此刻" : "Now", variant: .plain, size: .sm) {
                    let comps = Calendar.current.dateComponents([.hour, .minute, .second], from: Date())
                    commit(
                        hour24: comps.hour ?? 0,
                        minute: comps.minute ?? 0,
                        second: showSeconds ? (comps.second ?? 0) : 0
                    )
                }
                Spacer()
                GlassButton(strings.close, variant: .primary, size: .sm) {
                    isOpen = false
                }
            }
        }
        .padding(GlassSpacing.s5)
    }

    private func commit(hour24: Int, minute: Int, second: Int) {
        let h = ((hour24 % 24) + 24) % 24
        let m = ((minute % 60) + 60) % 60
        let s = ((second % 60) + 60) % 60
        let raw = UInt32(h * 3600 + m * 60 + s)
        let snapped = GlassCalendarEngine.snapTime(seconds: raw, stepSeconds: showSeconds ? stepSeconds : 60)
        timeText = GlassCalendarEngine.formatTime(seconds: snapped, showSeconds: showSeconds)
    }
}

public struct GlassTimeRangePicker: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var startTime: String
    @Binding private var endTime: String

    public init(startTime: Binding<String>, endTime: Binding<String>) {
        self._startTime = startTime
        self._endTime = endTime
    }

    public var body: some View {
        HStack(spacing: GlassSpacing.s3) {
            GlassTimePicker(timeText: $startTime, label: theme.strings.startTime)
            Text("→").foregroundStyle(theme.colors.textTertiary)
            GlassTimePicker(timeText: $endTime, label: theme.strings.endTime)
            if GlassCalendarEngine.crossesMidnight(start: startTime, end: endTime) {
                GlassBadge(theme.strings.crossesMidnight, variant: .accent)
            }
        }
    }
}

// MARK: - Swatches, ColorPicker & ColorWell

public struct GlassColorSwatches: View {
    @Environment(\.glassTheme) private var theme
    private let presets: [FfiSwatchPreset]
    @Binding private var selectedHex: String

    public init(presets: [FfiSwatchPreset]? = nil, selectedHex: Binding<String>) {
        self.presets = presets ?? GlassCoreBridge.presets()
        self._selectedHex = selectedHex
    }

    public var body: some View {
        let colors = theme.colors
        let normalizedSelected = GlassColorEngine.normalizeHex(selectedHex).lowercased()

        HStack(spacing: GlassSpacing.s3) {
            ForEach(presets) { preset in
                let isSelected = GlassColorEngine.normalizeHex(preset.hex).lowercased() == normalizedSelected
                Button {
                    selectedHex = preset.hex
                } label: {
                    Circle()
                        .fill(preset.swiftUIColor)
                        .frame(width: 22, height: 22)
                        .overlay(
                            Circle().strokeBorder(colors.surfaceContent, lineWidth: isSelected ? 2 : 0)
                        )
                        .overlay(
                            Circle().strokeBorder(isSelected ? colors.textPrimary : colors.lineStrong, lineWidth: isSelected ? 1.5 : 0.75)
                        )
                }
                .buttonStyle(.plain)
                .help(preset.localizedTitle(for: theme.locale))
                .accessibilityLabel(preset.localizedTitle(for: theme.locale))
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
    }
}

public struct GlassColorPicker: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var hex: String
    private let presets: [FfiSwatchPreset]
    private let width: CGFloat

    @State private var hue: Double = 210
    @State private var saturation: Double = 0.9
    @State private var brightness: Double = 1.0
    @State private var alpha: Double = 1.0
    @State private var hexDraft: String = ""

    public init(
        hex: Binding<String>,
        presets: [FfiSwatchPreset]? = nil,
        width: CGFloat = 240
    ) {
        self._hex = hex
        self.presets = presets ?? GlassCoreBridge.presets()
        self.width = width
    }

    public var body: some View {
        let colors = theme.colors
        let pureHue = GlassColorEngine.fromHsv(h: hue, s: 1.0, v: 1.0, a: 1.0).rgba.swiftUIColor

        VStack(alignment: .leading, spacing: GlassSpacing.s4) {
            // 2D Saturation × Brightness area
            GeometryReader { geo in
                ZStack {
                    pureHue
                    LinearGradient(colors: [.white, .clear], startPoint: .leading, endPoint: .trailing)
                    LinearGradient(colors: [.clear, .black], startPoint: .top, endPoint: .bottom)

                    Circle()
                        .strokeBorder(Color.white, lineWidth: 2)
                        .shadow(color: .black.opacity(0.45), radius: 2)
                        .frame(width: 14, height: 14)
                        .position(
                            x: saturation * geo.size.width,
                            y: (1.0 - brightness) * geo.size.height
                        )
                }
                .clipShape(RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                        .strokeBorder(colors.line, lineWidth: 1)
                )
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            saturation = min(1, max(0, value.location.x / max(1, geo.size.width)))
                            brightness = min(1, max(0, 1.0 - value.location.y / max(1, geo.size.height)))
                            emitFromHsv()
                        }
                )
            }
            .frame(height: 132)

            // Hue strip
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    LinearGradient(
                        colors: [
                            Color(hue: 0, saturation: 1, brightness: 1),
                            Color(hue: 1 / 6, saturation: 1, brightness: 1),
                            Color(hue: 2 / 6, saturation: 1, brightness: 1),
                            Color(hue: 3 / 6, saturation: 1, brightness: 1),
                            Color(hue: 4 / 6, saturation: 1, brightness: 1),
                            Color(hue: 5 / 6, saturation: 1, brightness: 1),
                            Color(hue: 1, saturation: 1, brightness: 1)
                        ],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                    .clipShape(Capsule())

                    Circle()
                        .fill(Color.white)
                        .frame(width: 14, height: 14)
                        .shadow(color: .black.opacity(0.35), radius: 2)
                        .offset(x: max(0, min(geo.size.width - 14, (hue / 360.0) * (geo.size.width - 14))))
                }
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            let ratio = min(1, max(0, value.location.x / max(1, geo.size.width)))
                            hue = ratio * 360.0
                            emitFromHsv()
                        }
                )
            }
            .frame(height: 14)

            HStack(spacing: GlassSpacing.s3) {
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(GlassColorEngine.fromHsv(h: hue, s: saturation, v: brightness, a: alpha).rgba.swiftUIColor)
                    .frame(width: 26, height: 26)
                    .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).strokeBorder(colors.line, lineWidth: 1))

                TextField("#0a84ff", text: $hexDraft)
                    .textFieldStyle(.plain)
                    .font(GlassTypography.mono)
                    .padding(.horizontal, GlassSpacing.s3)
                    .frame(height: 26)
                    .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 6, style: .continuous).strokeBorder(colors.line, lineWidth: 1))
                    .onSubmit {
                        if let parsed = GlassColorEngine.fromHex(hexDraft) {
                            hue = parsed.h
                            saturation = parsed.s
                            brightness = parsed.v
                            alpha = parsed.a
                            hex = parsed.hex
                        }
                    }
            }

            if !presets.isEmpty {
                GlassColorSwatches(presets: presets, selectedHex: $hex)
            }
        }
        .frame(width: width)
        .onAppear { syncFromHex(hex) }
        .onChange(of: hex) { _, newValue in
            syncFromHex(newValue)
        }
    }

    private func syncFromHex(_ raw: String) {
        if let parsed = GlassColorEngine.fromHex(raw) {
            hue = parsed.h
            saturation = parsed.s
            brightness = parsed.v
            alpha = parsed.a
            hexDraft = parsed.hex
        }
    }

    private func emitFromHsv() {
        let res = GlassColorEngine.fromHsv(h: hue, s: saturation, v: brightness, a: alpha)
        hexDraft = res.hex
        hex = res.hex
    }
}

public struct GlassColorWell: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var hex: String
    private let label: String?
    private let showHex: Bool
    private let presets: [FfiSwatchPreset]

    @State private var isOpen = false

    public init(
        hex: Binding<String>,
        label: String? = nil,
        showHex: Bool = true,
        presets: [FfiSwatchPreset]? = nil
    ) {
        self._hex = hex
        self.label = label
        self.showHex = showHex
        self.presets = presets ?? GlassCoreBridge.presets()
    }

    public var body: some View {
        let colors = theme.colors
        let resolvedColor = GlassColorEngine.parseHex(hex)?.swiftUIColor ?? colors.accent

        Button {
            isOpen.toggle()
        } label: {
            HStack(spacing: GlassSpacing.s3) {
                Circle()
                    .fill(resolvedColor)
                    .frame(width: 16, height: 16)
                    .overlay(Circle().strokeBorder(colors.lineStrong, lineWidth: 0.75))
                if let label, !label.isEmpty {
                    Text(label)
                        .font(GlassTypography.body)
                        .foregroundStyle(colors.textPrimary)
                }
                if showHex {
                    Text(hex)
                        .font(GlassTypography.mono)
                        .foregroundStyle(colors.textSecondary)
                }
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .background(colors.surfaceControlSolid, in: Capsule())
            .overlay(Capsule().strokeBorder(colors.line, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .popover(isPresented: $isOpen, arrowEdge: .bottom) {
            GlassColorPicker(hex: $hex, presets: presets)
                .padding(GlassSpacing.s6)
        }
    }
}

// MARK: - File Picker & Drop Zone (Native NSOpenPanel + Rust Validation)

public struct GlassFileItem: Identifiable, Hashable, Sendable {
    public let id: String
    public let url: URL?
    public let name: String
    public let mimeType: String
    public let sizeBytes: Double

    public init(id: String = UUID().uuidString, url: URL? = nil, name: String, mimeType: String = "", sizeBytes: Double) {
        self.id = id
        self.url = url
        self.name = name
        self.mimeType = mimeType
        self.sizeBytes = sizeBytes
    }

    public var formattedSize: String {
        GlassInputEngine.formatByteSize(sizeBytes)
    }
}

public struct GlassFilePicker: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var files: [GlassFileItem]
    private let label: String
    private let acceptTokens: [String]
    private let multiple: Bool
    private let maxFiles: Int
    private let maxSizeBytes: Double?

    @State private var errorMessage: String?

    public init(
        files: Binding<[GlassFileItem]>,
        label: String? = nil,
        accept: String = "",
        multiple: Bool = false,
        maxFiles: Int = 10,
        maxSizeBytes: Double? = nil
    ) {
        self._files = files
        self.label = label ?? "Choose Files"
        self.acceptTokens = accept.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        self.multiple = multiple
        self.maxFiles = multiple ? max(1, maxFiles) : 1
        self.maxSizeBytes = maxSizeBytes
    }

    public var body: some View {
        let colors = theme.colors
        let strings = theme.strings

        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
            HStack(spacing: GlassSpacing.s3) {
                GlassButton(label, icon: GlassGeneratedTokens.IconKey.folderOpen, variant: .default) {
                    openPanel()
                }
                if !files.isEmpty {
                    Text(
                        GlassLocalization.format(
                            strings.filesSelectedFmt,
                            ["n": String(files.count)]
                        )
                    )
                    .font(GlassTypography.callout)
                    .foregroundStyle(colors.textSecondary)
                }
            }

            if let errorMessage, !errorMessage.isEmpty {
                Text(errorMessage)
                    .font(GlassTypography.caption)
                    .foregroundStyle(colors.danger)
            }

            if !files.isEmpty {
                VStack(alignment: .leading, spacing: GlassSpacing.s2) {
                    ForEach(files) { file in
                        HStack(spacing: GlassSpacing.s3) {
                            GlassIcon(GlassGeneratedTokens.IconKey.fileText, size: 14, color: colors.textSecondary)
                            Text(file.name)
                                .font(GlassTypography.body)
                                .lineLimit(1)
                            Spacer()
                            Text(file.formattedSize)
                                .font(GlassTypography.caption)
                                .foregroundStyle(colors.textTertiary)
                            Button {
                                files.removeAll { $0.id == file.id }
                            } label: {
                                GlassIcon(GlassGeneratedTokens.IconKey.x, size: 12, color: colors.textSecondary)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(
                                GlassLocalization.format(strings.removeFmt, ["name": file.name])
                            )
                        }
                        .padding(.horizontal, GlassSpacing.s4)
                        .padding(.vertical, GlassSpacing.s2)
                        .background(colors.surfaceWell, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                }
            }
        }
    }

    private func openPanel() {
        let panel = NSOpenPanel()
        panel.allowsMultipleSelection = multiple
        panel.canChooseDirectories = false
        panel.canChooseFiles = true
        guard panel.runModal() == .OK else { return }
        ingest(urls: panel.urls)
    }

    private func ingest(urls: [URL]) {
        let strings = theme.strings
        var errors: [String] = []
        var next = multiple ? files : []

        for url in urls {
            let name = url.lastPathComponent
            let resourceValues = try? url.resourceValues(forKeys: [.fileSizeKey, .contentTypeKey])
            let bytes = Double(resourceValues?.fileSize ?? 0)
            let mime = resourceValues?.contentType?.preferredMIMEType ?? ""

            if !acceptTokens.isEmpty && !GlassInputEngine.matchesAccept(fileName: name, mimeType: mime, tokens: acceptTokens) {
                errors.append(GlassLocalization.format(strings.fileUnsupportedFmt, ["name": name]))
                continue
            }
            if let maxSizeBytes, bytes > maxSizeBytes {
                let maxFormatted = GlassInputEngine.formatByteSize(maxSizeBytes)
                errors.append(GlassLocalization.format(strings.fileTooLargeFmt, ["name": name, "size": maxFormatted]))
                continue
            }
            if next.count >= maxFiles {
                errors.append(GlassLocalization.format(strings.fileLimitFmt, ["name": name, "limit": String(maxFiles)]))
                continue
            }
            next.append(GlassFileItem(url: url, name: name, mimeType: mime, sizeBytes: bytes))
        }

        files = next
        errorMessage = errors.isEmpty ? nil : errors.joined(separator: strings.listSep)
    }
}

public struct GlassDropZone: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var files: [GlassFileItem]
    private let label: String?
    private let hint: String?
    private let acceptTokens: [String]
    private let maxSizeBytes: Double?

    @State private var isTargeted = false

    public init(
        files: Binding<[GlassFileItem]>,
        label: String? = nil,
        hint: String? = nil,
        accept: String = "",
        maxSizeBytes: Double? = nil
    ) {
        self._files = files
        self.label = label
        self.hint = hint
        self.acceptTokens = accept.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        self.maxSizeBytes = maxSizeBytes
    }

    public var body: some View {
        let colors = theme.colors
        let strings = theme.strings

        VStack(spacing: GlassSpacing.s3) {
            GlassIcon(
                GlassGeneratedTokens.IconKey.upload,
                size: 22,
                color: isTargeted ? colors.accent : colors.textSecondary
            )
            Text(label ?? strings.dropHint)
                .font(GlassTypography.bodyMedium)
                .foregroundStyle(colors.textPrimary)
            Text(hint ?? strings.dropSubHint)
                .font(GlassTypography.callout)
                .foregroundStyle(colors.textSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, GlassSpacing.s8)
        .padding(.horizontal, GlassSpacing.s6)
        .background(
            isTargeted ? colors.accentSoft : colors.surfaceWell,
            in: RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.sm, style: .continuous)
                .strokeBorder(
                    isTargeted ? colors.accent : colors.lineStrong,
                    style: StrokeStyle(lineWidth: isTargeted ? 1.5 : 1, dash: [5, 4])
                )
        )
        .onDrop(of: [.fileURL], isTargeted: $isTargeted) { providers in
            for provider in providers {
                _ = provider.loadObject(ofClass: URL.self) { url, _ in
                    guard let url else { return }
                    let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentTypeKey])
                    let bytes = Double(values?.fileSize ?? 0)
                    let mime = values?.contentType?.preferredMIMEType ?? ""
                    let name = url.lastPathComponent
                    if !acceptTokens.isEmpty && !GlassInputEngine.matchesAccept(fileName: name, mimeType: mime, tokens: acceptTokens) {
                        return
                    }
                    if let maxSizeBytes, bytes > maxSizeBytes {
                        return
                    }
                    let item = GlassFileItem(url: url, name: name, mimeType: mime, sizeBytes: bytes)
                    DispatchQueue.main.async {
                        files.append(item)
                    }
                }
            }
            return true
        }
    }
}
