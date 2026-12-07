package com.glassdesign.gallery.sections

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.glassdesign.components.ButtonVariant
import com.glassdesign.components.GlassBadge
import com.glassdesign.components.GlassButton
import com.glassdesign.components.GlassCard
import com.glassdesign.components.GlassChip
import com.glassdesign.components.GlassSectionTitle
import com.glassdesign.components.GlassSlider
import com.glassdesign.components.LocalGlassToast
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.gallery.tr
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.crystalBackdropSource
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.glassSurface
import com.glassdesign.glass.rememberCrystalLayerBackdrop
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassOpticsRegistry
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TunerScreen(
    locale: GlassLocale,
    opticsRegistry: GlassOpticsRegistry,
    onOpticsRegistryChange: (GlassOpticsRegistry) -> Unit,
) {
    val toast = LocalGlassToast.current
    val colors = GlassTheme.colors
    var selectedSurface by remember { mutableStateOf(SurfaceKind.Capsule) }
    val optics = opticsRegistry.opticsFor(selectedSurface)
    val tier = opticsRegistry.tierFor(selectedSurface)
    val dispScale = remember(optics) { GlassCoreBridge.computeDisplacementScale(optics) }
    val blurDp = remember(tier, opticsRegistry.glassIntensity, optics.blurK) {
        GlassCoreBridge.computeTierBlur(tier, opticsRegistry.glassIntensity.toDouble(), optics.blurK)
    }

    Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s6)) {
        GlassSectionTitle(tr("AndroidLiquidGlass 光学测试舞台", "AndroidLiquidGlass Stage", locale))

        val stageBackdrop = rememberLayerBackdrop()
        val stageCrystalBackdrop = rememberCrystalLayerBackdrop()
        val stageContainerShape = glassShape(GlassGeneratedTokens.Radii.lg)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(stageContainerShape)
                .border(0.5.dp, colors.lineSoft, stageContainerShape),
        ) {
            // Vivid backdrop layer recorded by CrystalLayerBackdrop for Aria-parity AGSL refraction preview
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .crystalBackdropSource(stageCrystalBackdrop)
                    .layerBackdrop(stageBackdrop),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                colors.accent.copy(alpha = 0.72f),
                                Color(0xFF8B5CF6).copy(alpha = 0.62f),
                                Color(0xFF06B6D4).copy(alpha = 0.65f),
                            ),
                        ),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.35f),
                        radius = size.minDimension * 0.28f,
                        center = Offset(size.width * 0.22f, size.height * 0.42f),
                    )
                    drawCircle(
                        color = colors.warning.copy(alpha = 0.55f),
                        radius = size.minDimension * 0.22f,
                        center = Offset(size.width * 0.78f, size.height * 0.55f),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.84f)
                    .glassSurface(
                        surface = selectedSurface,
                        opticsOverride = optics,
                        backdrop = stageBackdrop,
                        crystalBackdrop = stageCrystalBackdrop,
                        cornerRadius = GlassGeneratedTokens.Radii.lg,
                    )
                    .padding(GlassGeneratedTokens.Spacing.s7),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                ) {
                    GlassIcon(key = GlassGeneratedTokens.IconKey.SPARKLES, size = 18.dp, tint = colors.accent)
                    Text(
                        text = "${selectedSurface.name} · ${GlassTheme.resolvedTier.name}",
                        color = colors.textGlass1,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    GlassBadge(label = "disp=${"%.1f".format(dispScale)}")
                }
                Text(
                    text = "blur=${"%.1f".format(blurDp)}dp · band=${"%.1f".format(optics.band)} · amount=${"%.1f".format(optics.amount)} · cornerK=${"%.2f".format(optics.cornerK)}",
                    color = colors.textGlass2,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                )
            }
        }

        GlassCard {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            ) {
                SurfaceKind.entries.forEach { surface ->
                    GlassChip(
                        label = surface.name,
                        selected = surface == selectedSurface,
                        onClick = { selectedSurface = surface },
                    )
                }
            }

            OpticsSliderRow("band (lens height)", optics.band, 0.0..48.0, 0.5) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(band = v)))
            }
            OpticsSliderRow("amount (refraction)", optics.amount, 0.0..48.0, 0.5) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(amount = v)))
            }
            OpticsSliderRow("dispersion (chromatic)", optics.dispersion, 0.0..1.0, 0.02) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(dispersion = v)))
            }
            OpticsSliderRow("vibrancy", optics.vibrancy, 0.5..2.2, 0.05) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(vibrancy = v)))
            }
            OpticsSliderRow("coating", optics.coating, 0.0..1.8, 0.05) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(coating = v)))
            }
            OpticsSliderRow("strokeAlpha", optics.strokeAlpha, 0.0..1.0, 0.02) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(strokeAlpha = v)))
            }
            OpticsSliderRow("bloom", optics.bloom, 0.0..1.0, 0.02) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(bloom = v)))
            }
            OpticsSliderRow("cornerK", optics.cornerK, 0.8..1.6, 0.01) { v ->
                onOpticsRegistryChange(opticsRegistry.withSurfaceOptics(selectedSurface, optics.copy(cornerK = v)))
            }
            OpticsSliderRow("glassIntensity", opticsRegistry.glassIntensity.toDouble(), 0.2..2.0, 0.05) { v ->
                onOpticsRegistryChange(opticsRegistry.copy(glassIntensity = v.toFloat()))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4)) {
                GlassButton(
                    label = tr("重置全部光学参数", "Reset All Optics", locale),
                    variant = ButtonVariant.Danger,
                    onClick = {
                        onOpticsRegistryChange(GlassOpticsRegistry.default())
                        toast?.show(tr("已恢复 Rust 默认光学参数", "Restored Rust defaults", locale))
                    },
                )
            }
        }
    }
}

@Composable
private fun OpticsSliderRow(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    onChange: (Double) -> Unit,
) {
    val colors = GlassTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, color = colors.textPrimary, fontSize = GlassGeneratedTokens.Typography.fs12)
            Text(text = "%.2f".format(value), color = colors.textSecondary, fontSize = GlassGeneratedTokens.Typography.fs12)
        }
        GlassSlider(
            value = value,
            onValueChange = onChange,
            min = range.start,
            max = range.endInclusive,
            step = step,
        )
    }
}
