import GlassCore
import GlassDesign
import SwiftUI

struct FormsSectionView: View {
    @Environment(\.glassTheme) private var theme
    @Environment(\.glassToastCenter) private var toastCenter

    @State private var projectName: String = "GlassDesign Cross-Platform"
    @State private var searchText: String = ""
    @State private var notes: String = "Shared tokens in spec/design-tokens.json drive Windows CSS, SwiftUI, and Compose."
    @State private var amount: Double = 42
    @State private var stepValue: Double = 4
    @State private var sliderValue: Double = 64
    @State private var rangeValue: ClosedRange<Double> = 24...76
    @State private var tokens: [String] = ["Windows", "macOS", "Android"]
    @State private var comboboxValue: String = "capsule"
    @State private var segmentValue: String = "native"
    @State private var radioValue: String = "smooth"
    @State private var selectSurface: String = "chrome"
    @State private var selectedDate: String = "2026-12-07"
    @State private var rangeStart: String = "2026-12-01"
    @State private var rangeEnd: String = "2026-12-14"
    @State private var selectedTime: String = "09:30"
    @State private var timeStart: String = "22:00"
    @State private var timeEnd: String = "06:30"
    @State private var formError: String?

    var body: some View {
        let locale = theme.locale

        VStack(alignment: .leading, spacing: GlassSpacing.s8) {
            GlassSection(localized("文本、数值与令牌输入", "Text, Numeric & Token Inputs", locale: locale)) {
                GlassForm(error: formError) {
                    GlassFormField(label: localized("项目名称", "Project Title", locale: locale), required: true) {
                        GlassTextField(
                            text: $projectName,
                            placeholder: localized("输入名称", "Enter name", locale: locale),
                            icon: GlassGeneratedTokens.IconKey.fileText,
                            error: projectName.trimmingCharacters(in: .whitespaces).isEmpty ? localized("名称不能为空", "Name is required", locale: locale) : nil,
                            width: 320
                        )
                    }

                    GlassFormField(label: localized("搜索过滤器", "Search Filter", locale: locale)) {
                        GlassSearchField(text: $searchText, width: 320)
                    }

                    GlassFormField(label: localized("跨端备注", "Notes", locale: locale)) {
                        GlassTextArea(text: $notes, placeholder: "Command+Return to submit") {
                            toastCenter.show("Submitted via Cmd+Return", tone: .success)
                        }
                        .frame(maxWidth: 460)
                    }

                    HStack(alignment: .top, spacing: GlassSpacing.s8) {
                        GlassFormField(label: localized("数值步进", "Number Field", locale: locale)) {
                            GlassNumberField(value: $amount, min: 0, max: 200, step: 5, label: "Opacity Base")
                        }
                        GlassFormField(label: localized("分段步进器", "Stepper", locale: locale)) {
                            GlassStepper(value: $stepValue, min: 1, max: 12, step: 1, label: "Grid Columns")
                        }
                    }

                    GlassFormField(label: localized("连续滑块与双端范围", "Slider & Range Slider", locale: locale)) {
                        VStack(alignment: .leading, spacing: GlassSpacing.s4) {
                            GlassSlider(value: $sliderValue, min: 0, max: 100, step: 1, label: localized("折射强度", "Refraction %", locale: locale))
                                .frame(maxWidth: 420)
                            GlassRangeSlider(range: $rangeValue, min: 0, max: 100, step: 2, label: localized("响应区间", "Active Window", locale: locale))
                                .frame(maxWidth: 420)
                        }
                    }

                    GlassFormField(label: localized("标签分词", "Token Field", locale: locale)) {
                        GlassTokenField(
                            tokens: $tokens,
                            label: "Targets",
                            placeholder: localized("输入后回车或逗号添加…", "Comma or Enter to add…", locale: locale)
                        )
                        .frame(maxWidth: 460)
                    }

                    GlassFormActions(
                        submitLabel: localized("保存表单", "Save Form", locale: locale),
                        cancelLabel: localized("重置", "Reset", locale: locale),
                        onSubmit: {
                            if projectName.trimmingCharacters(in: .whitespaces).isEmpty {
                                formError = localized("请填写必填字段后重试。", "Please complete required fields.", locale: locale)
                            } else {
                                formError = nil
                                toastCenter.show(localized("表单校验通过并提交", "Form validated and saved", locale: locale), tone: .success)
                            }
                        },
                        onCancel: {
                            formError = nil
                            projectName = "GlassDesign Cross-Platform"
                            sliderValue = 64
                            rangeValue = 24...76
                        }
                    )
                }
            }

            GlassSection(localized("选择器、分段控件与组合框", "Segmented, Radio, Select & Combobox", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    GlassSegmented(
                        options: [
                            GlassSegmentedOption(id: "native", label: "SwiftUI Native", icon: GlassGeneratedTokens.IconKey.sparkles),
                            GlassSegmentedOption(id: "ffi", label: "Rust FFI", icon: GlassGeneratedTokens.IconKey.layers),
                            GlassSegmentedOption(id: "css", label: "Web WASM", icon: GlassGeneratedTokens.IconKey.globe),
                        ],
                        selection: $segmentValue
                    )

                    GlassRadioGroup(
                        options: [
                            GlassRadioOption(id: "smooth", label: "Smooth (K=1.15)"),
                            GlassRadioOption(id: "round", label: "Circular (K=1.00)"),
                        ],
                        selection: $radioValue
                    )

                    HStack(alignment: .top, spacing: GlassSpacing.s8) {
                        GlassSelect(
                            options: [
                                GlassSelectOption(id: "chrome", label: "Chrome Surface", icon: GlassGeneratedTokens.IconKey.panelLeft),
                                GlassSelectOption(id: "panel", label: "Panel Surface", icon: GlassGeneratedTokens.IconKey.layers),
                                GlassSelectOption(id: "dock", label: "Dock Surface", icon: GlassGeneratedTokens.IconKey.compass),
                            ],
                            selection: $selectSurface,
                            width: 220
                        )

                        GlassCombobox(
                            options: GallerySampleData.comboboxOptions,
                            selection: $comboboxValue,
                            label: localized("表面层级", "Surface Tier", locale: locale),
                            allowCustom: true
                        )
                        .frame(maxWidth: 280)
                    }
                }
            }

            GlassSection(localized("日期与时间选择器 (Rust 日历引擎)", "Date & Time Pickers (Rust Epoch Calendar)", locale: locale)) {
                VStack(alignment: .leading, spacing: GlassSpacing.s5) {
                    HStack(spacing: GlassSpacing.s6) {
                        GlassDatePicker(dateYmd: $selectedDate, label: localized("发布日期", "Release Date", locale: locale))
                        GlassDateRangePicker(startYmd: $rangeStart, endYmd: $rangeEnd, label: localized("Sprint 周期", "Sprint Range", locale: locale))
                    }
                    HStack(spacing: GlassSpacing.s6) {
                        GlassTimePicker(timeText: $selectedTime, label: localized("同步时间", "Sync Time", locale: locale))
                        GlassTimeRangePicker(startTime: $timeStart, endTime: $timeEnd)
                    }
                }
            }
        }
    }
}
