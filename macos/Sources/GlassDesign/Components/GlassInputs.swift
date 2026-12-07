import GlassCore
import SwiftUI

// MARK: - Text Field

public struct GlassTextField: View {
    @Environment(\.glassTheme) private var theme
    @FocusState private var isFocused: Bool

    @Binding private var text: String
    private let placeholder: String
    private let iconKey: String?
    private let error: String?
    private let width: CGFloat?
    private let onSubmit: (() -> Void)?

    public init(
        text: Binding<String>,
        placeholder: String = "",
        icon: String? = nil,
        error: String? = nil,
        width: CGFloat? = nil,
        onSubmit: (() -> Void)? = nil
    ) {
        self._text = text
        self.placeholder = placeholder
        self.iconKey = icon
        self.error = error
        self.width = width
        self.onSubmit = onSubmit
    }

    public var body: some View {
        let colors = theme.colors
        let hasError = !(error?.isEmpty ?? true)
        let borderColor: Color = hasError ? colors.danger : (isFocused ? colors.accent : colors.line)

        VStack(alignment: .leading, spacing: GlassSpacing.s2) {
            HStack(spacing: GlassSpacing.s3) {
                if let iconKey {
                    GlassIcon(iconKey, size: 14, color: colors.textSecondary)
                }

                TextField(placeholder, text: $text)
                    .textFieldStyle(.plain)
                    .font(GlassTypography.body)
                    .foregroundStyle(colors.textPrimary)
                    .focused($isFocused)
                    .onSubmit {
                        onSubmit?()
                    }

                if !text.isEmpty {
                    Button {
                        text = ""
                    } label: {
                        GlassIcon(GlassGeneratedTokens.IconKey.xCircle, size: 13, color: colors.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(theme.strings.clear)
                }
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .frame(width: width)
            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                    .strokeBorder(borderColor, lineWidth: isFocused || hasError ? 1.5 : 1)
            )

            if let error, !error.isEmpty {
                Text(error)
                    .font(GlassTypography.caption)
                    .foregroundStyle(colors.danger)
            }
        }
    }
}

// MARK: - Search Field

public struct GlassSearchField: View {
    @Environment(\.glassTheme) private var theme
    @FocusState private var isFocused: Bool

    @Binding private var text: String
    private let placeholder: String?
    private let width: CGFloat?
    private let onSubmit: (() -> Void)?

    public init(
        text: Binding<String>,
        placeholder: String? = nil,
        width: CGFloat? = nil,
        onSubmit: (() -> Void)? = nil
    ) {
        self._text = text
        self.placeholder = placeholder
        self.width = width
        self.onSubmit = onSubmit
    }

    public var body: some View {
        let colors = theme.colors
        let resolvedPlaceholder = placeholder ?? theme.strings.searchPlaceholder

        HStack(spacing: GlassSpacing.s3) {
            GlassIcon(GlassGeneratedTokens.IconKey.search, size: 13, color: colors.textSecondary)

            TextField(resolvedPlaceholder, text: $text)
                .textFieldStyle(.plain)
                .font(GlassTypography.body)
                .focused($isFocused)
                .onSubmit {
                    onSubmit?()
                }

            if !text.isEmpty {
                Button {
                    text = ""
                } label: {
                    GlassIcon(GlassGeneratedTokens.IconKey.xCircle, size: 13, color: colors.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(theme.strings.clear)
            }
        }
        .padding(.horizontal, GlassSpacing.s4)
        .frame(height: GlassMetrics.controlHeightMd)
        .frame(width: width)
        .background(colors.surfaceWell, in: Capsule())
        .overlay(
            Capsule().strokeBorder(isFocused ? colors.accent : colors.lineSoft, lineWidth: isFocused ? 1.5 : 1)
        )
    }
}

// MARK: - Text Area

public struct GlassTextArea: View {
    @Environment(\.glassTheme) private var theme
    @FocusState private var isFocused: Bool

    @Binding private var text: String
    private let placeholder: String
    private let minHeight: CGFloat
    private let onCommandSubmit: (() -> Void)?

    public init(
        text: Binding<String>,
        placeholder: String = "",
        minHeight: CGFloat = 88,
        onCommandSubmit: (() -> Void)? = nil
    ) {
        self._text = text
        self.placeholder = placeholder
        self.minHeight = minHeight
        self.onCommandSubmit = onCommandSubmit
    }

    public var body: some View {
        let colors = theme.colors

        ZStack(alignment: .topLeading) {
            TextEditor(text: $text)
                .font(GlassTypography.body)
                .scrollContentBackground(.hidden)
                .focused($isFocused)
                .padding(GlassSpacing.s3)

            if text.isEmpty && !placeholder.isEmpty {
                Text(placeholder)
                    .font(GlassTypography.body)
                    .foregroundStyle(colors.textTertiary)
                    .padding(.horizontal, GlassSpacing.s5)
                    .padding(.vertical, GlassSpacing.s4)
                    .allowsHitTesting(false)
            }

            if let onCommandSubmit {
                Button("") {
                    onCommandSubmit()
                }
                .keyboardShortcut(.return, modifiers: .command)
                .opacity(0)
                .frame(width: 0, height: 0)
                .accessibilityHidden(true)
            }
        }
        .frame(minHeight: minHeight)
        .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                .strokeBorder(isFocused ? colors.accent : colors.line, lineWidth: isFocused ? 1.5 : 1)
        )
    }
}

// MARK: - Number Field & Stepper

public struct GlassNumberField: View {
    @Environment(\.glassTheme) private var theme
    @FocusState private var isFocused: Bool

    @Binding private var value: Double
    private let min: Double
    private let max: Double
    private let step: Double
    private let label: String
    private let width: CGFloat?

    @State private var draft: String = ""

    public init(
        value: Binding<Double>,
        min: Double = 0,
        max: Double = 100,
        step: Double = 1,
        label: String = "Value",
        width: CGFloat? = 132
    ) {
        self._value = value
        self.min = min
        self.max = max
        self.step = step
        self.label = label
        self.width = width
    }

    public var body: some View {
        let colors = theme.colors

        HStack(spacing: GlassSpacing.s2) {
            TextField(label, text: $draft)
                .textFieldStyle(.plain)
                .font(GlassTypography.body)
                .monospacedDigit()
                .focused($isFocused)
                .onSubmit { commitDraft() }
                .onChange(of: isFocused) { _, focused in
                    if !focused { commitDraft() }
                }

            GlassStepper(value: $value, min: min, max: max, step: step, label: label)
        }
        .padding(.leading, GlassSpacing.s4)
        .padding(.trailing, GlassSpacing.s1)
        .frame(height: GlassMetrics.controlHeightMd)
        .frame(width: width)
        .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                .strokeBorder(isFocused ? colors.accent : colors.line, lineWidth: isFocused ? 1.5 : 1)
        )
        .onAppear { syncDraft(from: value) }
        .onChange(of: value) { _, newValue in
            if !isFocused { syncDraft(from: newValue) }
        }
    }

    private func syncDraft(from val: Double) {
        if val.rounded() == val {
            draft = String(Int(val))
        } else {
            draft = String(format: "%.2f", val)
        }
    }

    private func commitDraft() {
        if let parsed = Double(draft.trimmingCharacters(in: .whitespaces)) {
            let quantized = GlassInputEngine.quantize(parsed, min: min, max: max, step: step)
            value = quantized
            syncDraft(from: quantized)
        } else {
            syncDraft(from: value)
        }
    }
}

public struct GlassStepper: View {
    @Environment(\.glassTheme) private var theme

    @Binding private var value: Double
    private let min: Double
    private let max: Double
    private let step: Double
    private let label: String

    public init(
        value: Binding<Double>,
        min: Double = 0,
        max: Double = 100,
        step: Double = 1,
        label: String = "Stepper"
    ) {
        self._value = value
        self.min = min
        self.max = max
        self.step = step
        self.label = label
    }

    public var body: some View {
        let colors = theme.colors

        HStack(spacing: 1) {
            Button {
                value = GlassInputEngine.quantize(value - step, min: min, max: max, step: step)
            } label: {
                GlassIcon(GlassGeneratedTokens.IconKey.minus, size: 12)
                    .frame(width: 24, height: 22)
            }
            .buttonStyle(.plain)
            .disabled(value <= min)
            .opacity(value <= min ? 0.35 : 1)
            .accessibilityLabel("Decrease \(label)")

            Rectangle()
                .fill(colors.lineSoft)
                .frame(width: 1, height: 14)

            Button {
                value = GlassInputEngine.quantize(value + step, min: min, max: max, step: step)
            } label: {
                GlassIcon(GlassGeneratedTokens.IconKey.plus, size: 12)
                    .frame(width: 24, height: 22)
            }
            .buttonStyle(.plain)
            .disabled(value >= max)
            .opacity(value >= max ? 0.35 : 1)
            .accessibilityLabel("Increase \(label)")
        }
        .background(colors.surfaceControl, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 6, style: .continuous)
                .strokeBorder(colors.lineSoft, lineWidth: 1)
        )
    }
}

// MARK: - Slider & Range Slider

/// Continuous slider with restrained Liquid Glass thumb and Rust quantization.
public struct GlassSlider: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.isEnabled) private var isEnabled

    @Binding private var value: Double
    private let min: Double
    private let max: Double
    private let step: Double
    private let label: String

    @State private var isDragging = false

    public init(
        value: Binding<Double>,
        min: Double = 0,
        max: Double = 100,
        step: Double = 1,
        label: String = "Slider"
    ) {
        self._value = value
        self.min = min
        self.max = max
        self.step = step
        self.label = label
    }

    public var body: some View {
        let colors = theme.colors
        let span = Swift.max(1e-9, max - min)
        let progress = Swift.min(1, Swift.max(0, (value - min) / span))
        let thumbWidth: CGFloat = isDragging ? 26 : 22
        let thumbHeight: CGFloat = isDragging ? 18 : 16

        GeometryReader { geo in
            let usableWidth = Swift.max(1, geo.size.width - thumbWidth)
            let thumbX = usableWidth * progress

            ZStack(alignment: .leading) {
                Capsule()
                    .fill(colors.surfaceControl)
                    .frame(height: 5)

                Capsule()
                    .fill(colors.accent)
                    .frame(width: thumbX + thumbWidth * 0.5, height: 5)

                Capsule()
                    .fill(isDragging ? Color.clear : colors.surfaceControlSolid)
                    .frame(width: thumbWidth, height: thumbHeight)
                    .glassSurface(.thumb, in: Capsule(), interactive: true, shadowEnabled: true)
                    .overlay(
                        Capsule().strokeBorder(colors.lineStrong.opacity(0.6), lineWidth: 0.75)
                    )
                    .offset(x: thumbX)
            }
            .frame(height: 22)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { gesture in
                        isDragging = true
                        let ratio = Swift.min(1, Swift.max(0, (gesture.location.x - thumbWidth * 0.5) / usableWidth))
                        let raw = min + Double(ratio) * span
                        value = GlassInputEngine.quantize(raw, min: min, max: max, step: step)
                    }
                    .onEnded { _ in
                        isDragging = false
                    }
            )
        }
        .frame(height: 22)
        .opacity(isEnabled ? 1 : 0.45)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(String(format: "%.2f", value))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment:
                value = GlassInputEngine.quantize(value + step, min: min, max: max, step: step)
            case .decrement:
                value = GlassInputEngine.quantize(value - step, min: min, max: max, step: step)
            @unknown default:
                break
            }
        }
    }
}

/// Dual-thumb range slider normalized via Rust `normalizeRangeValues`.
public struct GlassRangeSlider: View {
    @Environment(\.glassTheme) private var theme

    @Binding private var range: ClosedRange<Double>
    private let min: Double
    private let max: Double
    private let step: Double
    private let label: String

    @State private var activeThumb: ActiveThumb?

    private enum ActiveThumb {
        case lower
        case upper
    }

    public init(
        range: Binding<ClosedRange<Double>>,
        min: Double = 0,
        max: Double = 100,
        step: Double = 1,
        label: String = "Range"
    ) {
        self._range = range
        self.min = min
        self.max = max
        self.step = step
        self.label = label
    }

    public var body: some View {
        let colors = theme.colors
        let span = Swift.max(1e-9, max - min)
        let loProgress = Swift.min(1, Swift.max(0, (range.lowerBound - min) / span))
        let hiProgress = Swift.min(1, Swift.max(0, (range.upperBound - min) / span))
        let thumbW: CGFloat = 18

        GeometryReader { geo in
            let usable = Swift.max(1, geo.size.width - thumbW)
            let loX = usable * loProgress
            let hiX = usable * hiProgress

            ZStack(alignment: .leading) {
                Capsule()
                    .fill(colors.surfaceControl)
                    .frame(height: 5)

                Capsule()
                    .fill(colors.accent)
                    .frame(width: Swift.max(4, hiX - loX), height: 5)
                    .offset(x: loX + thumbW * 0.5)

                thumbView(active: activeThumb == .lower, colors: colors)
                    .offset(x: loX)

                thumbView(active: activeThumb == .upper, colors: colors)
                    .offset(x: hiX)
            }
            .frame(height: 22)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { gesture in
                        let ratio = Swift.min(1, Swift.max(0, (gesture.location.x - thumbW * 0.5) / usable))
                        let raw = min + Double(ratio) * span
                        if activeThumb == nil {
                            let dLo = abs(raw - range.lowerBound)
                            let dHi = abs(raw - range.upperBound)
                            activeThumb = dLo <= dHi ? .lower : .upper
                        }
                        let pair: FfiRangePair = switch activeThumb {
                        case .lower:
                            GlassInputEngine.normalizeRange(raw, range.upperBound, min: min, max: max, step: step)
                        case .upper, .none:
                            GlassInputEngine.normalizeRange(range.lowerBound, raw, min: min, max: max, step: step)
                        }
                        range = pair.lo...pair.hi
                    }
                    .onEnded { _ in
                        activeThumb = nil
                    }
            )
        }
        .frame(height: 22)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue("\(range.lowerBound) – \(range.upperBound)")
    }

    private func thumbView(active: Bool, colors: GlassResolvedColors) -> some View {
        Circle()
            .fill(colors.surfaceControlSolid)
            .frame(width: active ? 20 : 18, height: active ? 20 : 18)
            .glassSurface(.thumb, in: Circle(), interactive: true, shadowEnabled: true)
            .overlay(Circle().strokeBorder(colors.lineStrong.opacity(0.65), lineWidth: 0.75))
    }
}

// MARK: - Token Field & Combobox

public struct GlassTokenField: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var tokens: [String]
    private let label: String
    private let placeholder: String
    private let maxTokens: Int

    @State private var draft = ""

    public init(
        tokens: Binding<[String]>,
        label: String = "Tags",
        placeholder: String = "Add token…",
        maxTokens: Int = 8
    ) {
        self._tokens = tokens
        self.label = label
        self.placeholder = placeholder
        self.maxTokens = maxTokens
    }

    public var body: some View {
        let colors = theme.colors

        VStack(alignment: .leading, spacing: GlassSpacing.s3) {
            if !tokens.isEmpty {
                GlassFlowLayout(spacing: GlassSpacing.s2) {
                    ForEach(tokens, id: \.self) { token in
                        GlassChip(token, selected: true, size: .sm, onRemove: {
                            tokens.removeAll { $0 == token }
                        })
                    }
                }
            }

            HStack(spacing: GlassSpacing.s3) {
                TextField(placeholder, text: $draft)
                    .textFieldStyle(.plain)
                    .font(GlassTypography.body)
                    .onChange(of: draft) { _, newValue in
                        if newValue.contains(",") {
                            commitDraft()
                        }
                    }
                    .onSubmit {
                        commitDraft()
                    }

                if !tokens.isEmpty {
                    Button {
                        if !tokens.isEmpty {
                            tokens.removeLast()
                        }
                    } label: {
                        GlassIcon(GlassGeneratedTokens.IconKey.arrowLeft, size: 12, color: colors.textSecondary)
                    }
                    .buttonStyle(.plain)
                    .help("Remove last token")
                    .accessibilityLabel("Remove last token")
                }
            }
            .padding(.horizontal, GlassSpacing.s4)
            .frame(height: GlassMetrics.controlHeightMd)
            .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                    .strokeBorder(colors.line, lineWidth: 1)
            )
        }
        .accessibilityLabel(label)
    }

    private func commitDraft() {
        let next = GlassInputEngine.mergeTokens(existing: tokens, raw: draft, max: maxTokens)
        tokens = next
        draft = ""
    }
}

public struct GlassComboboxOption: Identifiable, Hashable, Sendable {
    public let id: String
    public let label: String
    public let hint: String?

    public init(id: String, label: String, hint: String? = nil) {
        self.id = id
        self.label = label
        self.hint = hint
    }
}

public struct GlassCombobox: View {
    @Environment(\.glassTheme) private var theme
    @Binding private var selection: String
    private let options: [GlassComboboxOption]
    private let label: String
    private let placeholder: String
    private let allowCustom: Bool

    @State private var query: String = ""
    @State private var isPopoverOpen = false

    public init(
        options: [GlassComboboxOption],
        selection: Binding<String>,
        label: String = "Select",
        placeholder: String = "Search…",
        allowCustom: Bool = false
    ) {
        self.options = options
        self._selection = selection
        self.label = label
        self.placeholder = placeholder
        self.allowCustom = allowCustom
    }

    public var body: some View {
        let colors = theme.colors
        let filtered = filteredOptions

        HStack(spacing: GlassSpacing.s3) {
            TextField(placeholder, text: $query)
                .textFieldStyle(.plain)
                .font(GlassTypography.body)
                .onChange(of: query) { _, newValue in
                    if !newValue.isEmpty && newValue != selectedLabel {
                        isPopoverOpen = true
                    }
                }
                .onSubmit {
                    if allowCustom && !query.trimmingCharacters(in: .whitespaces).isEmpty {
                        selection = query.trimmingCharacters(in: .whitespaces)
                        isPopoverOpen = false
                    } else if let first = filtered.first {
                        select(first)
                    }
                }

            Button {
                isPopoverOpen.toggle()
            } label: {
                GlassIcon(GlassGeneratedTokens.IconKey.chevronDown, size: 13, color: colors.textSecondary)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(label)
        }
        .padding(.horizontal, GlassSpacing.s4)
        .frame(height: GlassMetrics.controlHeightMd)
        .background(colors.surfaceControlSolid, in: RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: theme.radii.xs, style: .continuous)
                .strokeBorder(colors.line, lineWidth: 1)
        )
        .popover(isPresented: $isPopoverOpen, arrowEdge: .bottom) {
            VStack(alignment: .leading, spacing: 2) {
                if filtered.isEmpty {
                    Text(allowCustom ? theme.strings.enterToUse : theme.strings.noResults)
                        .font(GlassTypography.callout)
                        .foregroundStyle(colors.textSecondary)
                        .padding(.horizontal, GlassSpacing.s5)
                        .padding(.vertical, GlassSpacing.s4)
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 2) {
                            ForEach(filtered) { option in
                                Button {
                                    select(option)
                                } label: {
                                    HStack {
                                        Text(option.label)
                                            .font(GlassTypography.body)
                                            .foregroundStyle(colors.textPrimary)
                                        Spacer(minLength: GlassSpacing.s4)
                                        if let hint = option.hint {
                                            Text(hint)
                                                .font(GlassTypography.caption)
                                                .foregroundStyle(colors.textTertiary)
                                        }
                                        if option.id == selection {
                                            GlassIcon(GlassGeneratedTokens.IconKey.check, size: 13, color: colors.accent)
                                        }
                                    }
                                    .padding(.horizontal, GlassSpacing.s4)
                                    .padding(.vertical, GlassSpacing.s3)
                                    .background(
                                        option.id == selection ? colors.accentSoft : Color.clear,
                                        in: RoundedRectangle(cornerRadius: 6, style: .continuous)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(GlassSpacing.s2)
                    }
                    .frame(maxHeight: 220)
                }
            }
            .frame(width: 240)
        }
        .onAppear {
            if query.isEmpty {
                query = selectedLabel
            }
        }
        .onChange(of: selection) { _, _ in
            query = selectedLabel
        }
    }

    private var selectedLabel: String {
        options.first(where: { $0.id == selection })?.label ?? selection
    }

    private var filteredOptions: [GlassComboboxOption] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if q.isEmpty || q == selectedLabel.lowercased() {
            return options
        }
        return options.filter {
            $0.label.lowercased().contains(q)
                || ($0.hint?.lowercased().contains(q) ?? false)
                || $0.id.lowercased().contains(q)
        }
    }

    private func select(_ option: GlassComboboxOption) {
        selection = option.id
        query = option.label
        isPopoverOpen = false
    }
}

// MARK: - Form Orchestration

public struct GlassForm<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let error: String?
    private let content: Content

    public init(error: String? = nil, @ViewBuilder content: () -> Content) {
        self.error = error
        self.content = content()
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: GlassSpacing.s5) {
            if let error, !error.isEmpty {
                GlassInlineMessage(tone: .danger, title: error)
            }
            content
        }
    }
}

public struct GlassFormField<Content: View>: View {
    @Environment(\.glassTheme) private var theme
    private let label: String?
    private let hint: String?
    private let error: String?
    private let required: Bool
    private let content: Content

    public init(
        label: String? = nil,
        hint: String? = nil,
        error: String? = nil,
        required: Bool = false,
        @ViewBuilder content: () -> Content
    ) {
        self.label = label
        self.hint = hint
        self.error = error
        self.required = required
        self.content = content()
    }

    public var body: some View {
        let colors = theme.colors

        VStack(alignment: .leading, spacing: GlassSpacing.s2) {
            if let label, !label.isEmpty {
                HStack(spacing: GlassSpacing.s2) {
                    Text(label)
                        .font(GlassTypography.bodyMedium)
                        .foregroundStyle(colors.textPrimary)
                    if required {
                        Text("*")
                            .font(GlassTypography.bodyMedium)
                            .foregroundStyle(colors.danger)
                    }
                    if let hint, !hint.isEmpty {
                        Text(hint)
                            .font(GlassTypography.callout)
                            .foregroundStyle(colors.textSecondary)
                    }
                }
            }
            content
            if let error, !error.isEmpty {
                Text(error)
                    .font(GlassTypography.caption)
                    .foregroundStyle(colors.danger)
            }
        }
    }
}

public struct GlassFormActions: View {
    @Environment(\.glassTheme) private var theme
    private let submitLabel: String
    private let cancelLabel: String?
    private let onSubmit: () -> Void
    private let onCancel: (() -> Void)?

    public init(
        submitLabel: String? = nil,
        cancelLabel: String? = nil,
        onSubmit: @escaping () -> Void,
        onCancel: (() -> Void)? = nil
    ) {
        self.submitLabel = submitLabel ?? "Submit"
        self.cancelLabel = cancelLabel
        self.onSubmit = onSubmit
        self.onCancel = onCancel
    }

    public var body: some View {
        HStack(spacing: GlassSpacing.s3) {
            Spacer(minLength: 0)
            if let cancelLabel, let onCancel {
                GlassButton(cancelLabel, variant: .plain, action: onCancel)
            }
            GlassButton(submitLabel, variant: .primary, action: onSubmit)
        }
    }
}

// MARK: - Lightweight Flow Layout for Chips / Tokens

public struct GlassFlowLayout: Layout {
    private let spacing: CGFloat

    public init(spacing: CGFloat = 6) {
        self.spacing = spacing
    }

    public func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }

        return CGSize(width: proposal.width ?? x, height: y + rowHeight)
    }

    public func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}
