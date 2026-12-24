package com.glassdesign.gallery.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.glassdesign.components.AvatarSize
import com.glassdesign.components.AvatarStatus
import com.glassdesign.components.BadgeVariant
import com.glassdesign.components.ButtonVariant
import com.glassdesign.components.GlassAvatar
import com.glassdesign.components.GlassBadge
import com.glassdesign.components.GlassButton
import com.glassdesign.components.GlassCapsule
import com.glassdesign.components.GlassCard
import com.glassdesign.components.GlassCheckbox
import com.glassdesign.components.GlassChip
import com.glassdesign.components.GlassCombobox
import com.glassdesign.components.GlassDatePicker
import com.glassdesign.components.GlassDateRangePicker
import com.glassdesign.components.GlassDisclosure
import com.glassdesign.components.GlassField
import com.glassdesign.components.GlassForm
import com.glassdesign.components.GlassFormActions
import com.glassdesign.components.GlassFormField
import com.glassdesign.components.GlassIconButton
import com.glassdesign.components.GlassNumberField
import com.glassdesign.components.GlassRadioGroup
import com.glassdesign.components.GlassRadioOption
import com.glassdesign.components.GlassRangeSlider
import com.glassdesign.components.GlassSearchField
import com.glassdesign.components.GlassSectionTitle
import com.glassdesign.components.GlassSegmented
import com.glassdesign.components.GlassSegmentedOption
import com.glassdesign.components.GlassSelect
import com.glassdesign.components.GlassSlider
import com.glassdesign.components.GlassStepper
import com.glassdesign.components.GlassSwitch
import com.glassdesign.components.GlassTextArea
import com.glassdesign.components.GlassTimePicker
import com.glassdesign.components.GlassTimeRangePicker
import com.glassdesign.components.GlassTokenField
import com.glassdesign.components.IconButtonVariant
import com.glassdesign.components.LocalGlassToast
import com.glassdesign.components.SelectOption
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.gallery.GalleryFixtures
import com.glassdesign.gallery.tr
import com.glassdesign.glass.glassShape
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BasicsScreen(locale: GlassLocale) {
    val toast = LocalGlassToast.current
    val colors = GlassTheme.colors

    var switchOn by remember { mutableStateOf(true) }
    var checked by remember { mutableStateOf(true) }
    var selectedChip by remember { mutableStateOf("Backdrop") }
    var disclosureOpen by remember { mutableStateOf(true) }
    var iconQuery by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("按钮与液态玻璃胶囊", "Buttons & Liquid Capsules", locale))
        GlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                GlassButton(
                    label = tr("主要", "Primary", locale),
                    icon = GlassGeneratedTokens.IconKey.SPARKLES,
                    variant = ButtonVariant.Primary,
                    onClick = { toast?.show(tr("点击了主要按钮", "Primary clicked", locale)) },
                )
                GlassButton(label = tr("色调", "Tonal", locale), variant = ButtonVariant.Tonal, onClick = {})
                GlassButton(label = tr("默认", "Default", locale), variant = ButtonVariant.Default, onClick = {})
                GlassButton(label = tr("纯文本", "Plain", locale), variant = ButtonVariant.Plain, onClick = {})
                GlassButton(label = tr("危险", "Danger", locale), icon = GlassGeneratedTokens.IconKey.TRASH, variant = ButtonVariant.Danger, onClick = {})

                GlassCapsule {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.LAYERS, size = 14.dp, tint = colors.accent)
                    Text(
                        text = "Backdrop Capsule",
                        color = colors.textGlass1,
                        fontSize = GlassGeneratedTokens.Typography.fs12,
                        modifier = Modifier.padding(horizontal = GlassGeneratedTokens.Spacing.s3),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
                GlassIconButton(icon = GlassGeneratedTokens.IconKey.SEARCH, label = "Search", variant = IconButtonVariant.Default, onClick = {})
                GlassIconButton(icon = GlassGeneratedTokens.IconKey.SLIDERS, label = "Sliders", variant = IconButtonVariant.Tonal, onClick = {})
                GlassIconButton(icon = GlassGeneratedTokens.IconKey.STAR, label = "Star", variant = IconButtonVariant.On, onClick = {})
                GlassIconButton(icon = GlassGeneratedTokens.IconKey.MORE_VERTICAL, label = "More", variant = IconButtonVariant.Plain, onClick = {})
            }
        }

        GlassSectionTitle(tr("开关、徽章、芯片与头像", "Switches, Badges, Chips & Avatars", locale))
        GlassCard {
            GlassSwitch(
                checked = switchOn,
                onCheckedChange = { switchOn = it },
                label = tr("实时透镜折射", "Live Lens Refraction", locale),
            )
            GlassCheckbox(
                checked = checked,
                onCheckedChange = { checked = it },
                label = tr("遵循系统高对比度", "Follow High Contrast", locale),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                GlassBadge("Default")
                GlassBadge("Accent", variant = BadgeVariant.Accent)
                GlassBadge("Danger", variant = BadgeVariant.Danger)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                listOf("Backdrop", "Capsule", "UniFFI", "48dp Touch").forEach { tag ->
                    GlassChip(
                        label = tag,
                        icon = GlassGeneratedTokens.IconKey.CHECK,
                        selected = selectedChip == tag,
                        onClick = { selectedChip = tag },
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s5),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassAvatar("Ada Lovelace", size = AvatarSize.Sm, status = AvatarStatus.Online)
                GlassAvatar("Alan Kay", size = AvatarSize.Md, status = AvatarStatus.Busy)
                GlassAvatar("Kyant", size = AvatarSize.Lg, status = AvatarStatus.Away, square = true)
            }
        }

        GlassSectionTitle(tr("矢量图标目录 (Rust SVG)", "Vector Icons (Rust SVG)", locale))
        GlassCard {
            GlassDisclosure(
                title = tr("内置 SVG 图标浏览器", "Built-in Icon Browser", locale),
                open = disclosureOpen,
                onToggle = { disclosureOpen = it },
                hint = "${GlassCoreBridge.iconCount()} icons",
            ) {
                GlassSearchField(
                    value = iconQuery,
                    onValueChange = { iconQuery = it },
                    placeholder = tr("筛选图标名称...", "Filter icon key...", locale),
                )
                val keys = remember(iconQuery) {
                    GlassCoreBridge.allBuiltinIconKeys()
                        .filter { iconQuery.isBlank() || it.contains(iconQuery, ignoreCase = true) }
                        .take(16)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                    verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                ) {
                    keys.forEach { key ->
                        Row(
                            modifier = Modifier
                                .clip(glassShape(GlassGeneratedTokens.Radii.xs))
                                .background(colors.surfaceWell)
                                .padding(horizontal = GlassGeneratedTokens.Spacing.s4, vertical = GlassGeneratedTokens.Spacing.s2),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
                        ) {
                            GlassIcon(key = key, size = 15.dp, tint = colors.accent)
                            Text(text = key, color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs11)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FormsScreen(locale: GlassLocale) {
    val toast = LocalGlassToast.current

    var projectName by remember { mutableStateOf("GlassDesign Android") }
    var search by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("Edge-to-edge Compose components backed by Rust UniFFI.") }
    var numberVal by remember { mutableDoubleStateOf(24.0) }
    var stepVal by remember { mutableDoubleStateOf(4.0) }
    var sliderVal by remember { mutableDoubleStateOf(65.0) }
    var rangeVal by remember { mutableStateOf(20.0 to 80.0) }
    var tokens by remember { mutableStateOf(listOf("Kotlin", "Compose", "Backdrop")) }
    var comboVal by remember { mutableStateOf("dock") }
    var segVal by remember { mutableStateOf("agsl") }
    var radioVal by remember { mutableStateOf("smooth") }
    var selectVal by remember { mutableStateOf("panel") }
    var dateYmd by remember { mutableStateOf("2026-12-07") }
    var dateRange by remember { mutableStateOf("2026-12-01" to "2026-12-14") }
    var timeText by remember { mutableStateOf("09:30") }
    var timeRange by remember { mutableStateOf("22:00" to "06:30") }
    var formError by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("表单输入与验证", "Form Inputs & Validation", locale))
        GlassCard {
            GlassForm(error = formError) {
                GlassFormField(
                    label = tr("工程名称", "Project Name", locale),
                    required = true,
                    error = if (projectName.isBlank()) tr("请输入名称", "Required", locale) else null,
                ) {
                    GlassField(
                        value = projectName,
                        onValueChange = { projectName = it },
                        icon = GlassGeneratedTokens.IconKey.FILE_TEXT,
                        isError = projectName.isBlank(),
                    )
                }
                GlassFormField(label = tr("搜索", "Search", locale)) {
                    GlassSearchField(value = search, onValueChange = { search = it })
                }
                GlassFormField(label = tr("多行备注", "Notes", locale)) {
                    GlassTextArea(value = notes, onValueChange = { notes = it })
                }
                GlassFormField(label = tr("数值与步进器", "Number & Stepper", locale)) {
                    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
                        GlassNumberField(value = numberVal, onValueChange = { numberVal = it }, label = "dp")
                        GlassStepper(value = stepVal, onValueChange = { stepVal = it }, min = 1.0, max = 12.0, step = 1.0)
                    }
                }
                GlassFormField(label = tr("折射滑块 (GlassThumb)", "Sliders with GlassThumb", locale)) {
                    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3)) {
                        GlassSlider(
                            value = sliderVal,
                            onValueChange = { sliderVal = it },
                            min = 0.0,
                            max = 100.0,
                            step = 1.0,
                            ticks = listOf(0f, 50f, 100f),
                        )
                        GlassRangeSlider(
                            values = rangeVal,
                            onValuesChange = { rangeVal = it },
                            min = 0.0,
                            max = 100.0,
                            step = 2.0,
                            ticks = listOf(0f, 25f, 50f, 75f, 100f),
                        )
                    }
                }
                GlassFormField(label = tr("分词标签", "Tokens", locale)) {
                    GlassTokenField(
                        tokens = tokens,
                        onTokensChange = { tokens = it },
                        placeholder = tr("输入并按回车...", "Add tag...", locale),
                    )
                }
                GlassFormActions(
                    onSubmit = {
                        if (projectName.isBlank()) {
                            formError = tr("名称不能为空", "Name must not be empty", locale)
                        } else {
                            formError = null
                            toast?.show(tr("表单校验成功", "Form saved", locale))
                        }
                    },
                    onCancel = {
                        formError = null
                        projectName = "GlassDesign Android"
                    },
                )
            }
        }

        GlassSectionTitle(tr("分段、单选、下拉与组合框", "Segmented, Radio, Select & Combobox", locale))
        GlassCard {
            GlassSegmented(
                options = listOf(
                    GlassSegmentedOption("agsl", "AGSL Lens", GlassGeneratedTokens.IconKey.SPARKLES),
                    GlassSegmentedOption("blur", "RenderEffect"),
                    GlassSegmentedOption("solid", "Solid"),
                ),
                value = segVal,
                onValueChange = { segVal = it },
            )
            GlassRadioGroup(
                options = listOf(
                    GlassRadioOption("smooth", "G2 Continuous (K=1.15)"),
                    GlassRadioOption("round", "Circular (K=1.00)"),
                ),
                value = radioVal,
                onValueChange = { radioVal = it },
                horizontal = true,
            )
            GlassSelect(
                options = listOf(
                    SelectOption("panel", "Panel Surface"),
                    SelectOption("chrome", "Chrome Toolbar"),
                    SelectOption("dock", "Floating Dock"),
                ),
                value = selectVal,
                onValueChange = { selectVal = it },
                modifier = Modifier.fillMaxWidth(),
            )
            GlassCombobox(
                options = GalleryFixtures.comboboxOptions,
                value = comboVal,
                onValueChange = { comboVal = it },
                allowCustom = true,
            )
        }

        GlassSectionTitle(tr("日期与时间选择器 (Rust Epoch)", "Date & Time Pickers", locale))
        GlassCard {
            GlassDatePicker(value = dateYmd, onValueChange = { dateYmd = it })
            GlassDateRangePicker(range = dateRange, onRangeChange = { dateRange = it })
            GlassTimePicker(value = timeText, onValueChange = { timeText = it })
            GlassTimeRangePicker(
                start = timeRange.first,
                end = timeRange.second,
                onRangeChange = { timeRange = it },
            )
        }
    }
}
