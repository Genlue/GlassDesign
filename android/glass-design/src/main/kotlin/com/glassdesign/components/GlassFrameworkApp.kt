package com.glassdesign.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import com.glassdesign.theme.GlassResourceConsent
import com.glassdesign.theme.GlassRolloutChannel
import com.glassdesign.tokens.GlassGeneratedTokens
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.GlassBackdropStage
import com.glassdesign.theme.GlassResourceManager
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.LocalGlassResources
import com.glassdesign.theme.rememberGlassResourceManager

/**
 * High-level declarative Framework entry for Android applications.
 *
 * Isolates all underlying Backdrop / Compose / WindowInsets boilerplate so business apps
 * declare only title, navigation, toolbar actions, and content—getting Edge-to-Edge
 * unbounded vertical continuity, floating Liquid Glass capsules, tablet/phone adaptive
 * navigation, and Runtime Resources out of the box.
 */
@Composable
fun GlassFrameworkApp(
    modifier: Modifier = Modifier,
    resourceManager: GlassResourceManager = rememberGlassResourceManager(),
    showAmbientOrbs: Boolean = true,
    topBar: (@Composable BoxScope.() -> Unit)? = null,
    bottomNav: (@Composable BoxScope.() -> Unit)? = null,
    tabletRail: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.(contentPadding: PaddingValues) -> Unit,
) {
    CompositionLocalProvider(LocalGlassResources provides resourceManager) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val isExpandedTablet = maxWidth >= 600.dp && tabletRail != null
            val safePadding = PaddingValues(
                top = statusTop + if (topBar != null) 72.dp else 16.dp,
                bottom = navBottom + if (!isExpandedTablet && bottomNav != null) 96.dp else 24.dp,
                start = if (isExpandedTablet) 88.dp else 0.dp,
            )

            GlassBackdropStage(
                modifier = Modifier.fillMaxSize(),
                showAmbientOrbs = showAmbientOrbs,
                overlayContent = {
                    if (topBar != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = statusTop),
                        ) {
                            topBar()
                        }
                    }

                    if (isExpandedTablet) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .padding(start = 14.dp, top = statusTop + 16.dp, bottom = navBottom + 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            tabletRail?.invoke()
                        }
                    } else if (bottomNav != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = navBottom + 14.dp),
                        ) {
                            bottomNav()
                        }
                    }
                },
                backgroundContent = {
                    content(safePadding)
                },
            )
        }
    }
}

/**
 * Declarative grouped settings section eliminating layout boilerplate on Android.
 */
@Composable
fun GlassSettingsGroup(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GlassTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s1)) {
            Text(
                text = title,
                fontSize = GlassGeneratedTokens.Typography.fs15,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                    color = colors.textSecondary,
                )
            }
        }
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
                content = content,
            )
        }
    }
}

/**
 * Ready-to-drop-in Settings control for managing Runtime Resources consent, channel, and rollback.
 */
@Composable
fun GlassRuntimeResourcesSetting(
    modifier: Modifier = Modifier,
    title: String = "视觉资源热更新（Runtime Resources）",
) {
    val resources = GlassTheme.resources
    val colors = GlassTheme.colors
    val activeVer = resources.activeVersion

    GlassSettingsGroup(
        title = title,
        modifier = modifier,
        description = "无需重打包即可经授权更新设计令牌、光学参数与矢量图标，异常时自动回滚至内置默认。",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (activeVer != null) "Runtime v$activeVer" else "SDK 内置 v${resources.sdkVersion}",
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.Medium,
                color = if (activeVer != null) colors.accent else colors.textSecondary,
            )
            if (activeVer != null) {
                GlassButton(
                    label = "回滚默认",
                    onClick = { resources.rollback() },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            GlassButton(
                label = "仅离线",
                variant = if (resources.consent == GlassResourceConsent.Disabled) ButtonVariant.Primary else ButtonVariant.Default,
                onClick = { resources.consent = GlassResourceConsent.Disabled },
            )
            GlassButton(
                label = "仅通知",
                variant = if (resources.consent == GlassResourceConsent.NotifyOnly) ButtonVariant.Primary else ButtonVariant.Default,
                onClick = { resources.consent = GlassResourceConsent.NotifyOnly },
            )
            GlassButton(
                label = "自动更新",
                variant = if (resources.consent == GlassResourceConsent.AutoApplyCompatible) ButtonVariant.Primary else ButtonVariant.Default,
                onClick = { resources.consent = GlassResourceConsent.AutoApplyCompatible },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            GlassRolloutChannel.entries.forEach { ch ->
                GlassButton(
                    label = ch.name,
                    variant = if (resources.channel == ch) ButtonVariant.Tonal else ButtonVariant.Plain,
                    onClick = { resources.channel = ch },
                )
                Spacer(modifier = Modifier.width(GlassGeneratedTokens.Spacing.s1))
            }
        }
    }
}
