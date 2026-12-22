package com.glassdesign.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.GlassBackdropStage
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassEffectsTier
import com.glassdesign.theme.GlassLocale
import com.glassdesign.theme.GlassResourceConsent
import com.glassdesign.theme.GlassResourceManager
import com.glassdesign.theme.GlassRolloutChannel
import com.glassdesign.theme.GlassTheme
import com.glassdesign.theme.LocalGlassResources
import com.glassdesign.theme.ThemeMode
import com.glassdesign.theme.rememberGlassResourceManager
import com.glassdesign.tokens.GlassGeneratedTokens

/**
 * High-level declarative Framework entry for Android applications.
 *
 * Provides `LocalGlassResources` ABOVE `GlassTheme` so runtime resource bundles always take
 * effect immediately, measures floating bar chrome dynamically for accurate safe content padding,
 * and unites Edge-to-Edge Liquid Glass layout with tablet/phone adaptive navigation.
 */
@Composable
fun GlassFrameworkApp(
    modifier: Modifier = Modifier,
    resourceManager: GlassResourceManager = rememberGlassResourceManager(),
    themeMode: ThemeMode = GlassTheme.themeMode,
    accentHex: String? = null,
    effectsTier: GlassEffectsTier = GlassTheme.effectsTier,
    locale: GlassLocale = GlassTheme.locale,
    showAmbientOrbs: Boolean = true,
    topBar: (@Composable BoxScope.() -> Unit)? = null,
    bottomNav: (@Composable BoxScope.() -> Unit)? = null,
    tabletRail: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.(contentPadding: PaddingValues) -> Unit,
) {
    CompositionLocalProvider(LocalGlassResources provides resourceManager) {
        GlassTheme(
            themeMode = themeMode,
            accentHex = accentHex,
            effectsTier = effectsTier,
            locale = locale,
        ) {
            val density = LocalDensity.current
            val topSafeInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
            val bottomSafeInsets = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues()
            val statusTop = topSafeInsets.calculateTopPadding()
            val navBottom = bottomSafeInsets.calculateBottomPadding()

            var topBarHeightDp by remember { mutableStateOf(0.dp) }
            var bottomNavHeightDp by remember { mutableStateOf(0.dp) }
            var railWidthDp by remember { mutableStateOf(0.dp) }

            LaunchedEffect(topBar == null) {
                if (topBar == null) topBarHeightDp = 0.dp
            }
            LaunchedEffect(bottomNav == null) {
                if (bottomNav == null) bottomNavHeightDp = 0.dp
            }
            LaunchedEffect(tabletRail == null) {
                if (tabletRail == null) railWidthDp = 0.dp
            }

            BoxWithConstraints(modifier = modifier.fillMaxSize()) {
                val isExpandedTablet = maxWidth >= 600.dp && tabletRail != null
                val safePadding = PaddingValues(
                    top = statusTop + if (topBar != null) {
                        (if (topBarHeightDp > 0.dp) topBarHeightDp + 12.dp else 72.dp)
                    } else {
                        16.dp
                    },
                    bottom = navBottom + if (!isExpandedTablet && bottomNav != null) {
                        (if (bottomNavHeightDp > 0.dp) bottomNavHeightDp + 24.dp else 96.dp)
                    } else {
                        24.dp
                    },
                    start = if (isExpandedTablet) {
                        (if (railWidthDp > 0.dp) railWidthDp + 20.dp else 88.dp)
                    } else {
                        0.dp
                    },
                )

                GlassBackdropStage(
                    modifier = Modifier.fillMaxSize(),
                    showAmbientOrbs = showAmbientOrbs,
                    overlayContent = {
                        if (topBar != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = statusTop)
                                    .onSizeChanged { size ->
                                        topBarHeightDp = with(density) { size.height.toDp() }
                                    },
                            ) {
                                topBar()
                            }
                        }

                        if (isExpandedTablet) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .padding(start = 14.dp, top = statusTop + 16.dp, bottom = navBottom + 16.dp)
                                    .onSizeChanged { size ->
                                        railWidthDp = with(density) { size.width.toDp() }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                tabletRail?.invoke()
                            }
                        } else if (bottomNav != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = navBottom + 14.dp)
                                    .onSizeChanged { size ->
                                        bottomNavHeightDp = with(density) { size.height.toDp() }
                                    },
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GlassRuntimeResourcesSetting(
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val resources = GlassTheme.resources
    val colors = GlassTheme.colors
    val isEn = GlassTheme.locale == GlassLocale.En
    val activeVer = resources.activeVersion
    val resolvedTitle = title ?: if (isEn) "Runtime Visual Resources" else "视觉资源热更新（Runtime Resources）"
    val description = if (isEn) {
        "Update design tokens, glass optics, and icons with explicit consent without repackaging; rolls back automatically on failure."
    } else {
        "无需重打包即可经授权更新设计令牌、光学参数与矢量图标，异常时自动回滚至内置默认。"
    }

    GlassSettingsGroup(
        title = resolvedTitle,
        modifier = modifier,
        description = description,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (activeVer != null) {
                    "Runtime v$activeVer"
                } else if (isEn) {
                    "Embedded SDK v${resources.sdkVersion}"
                } else {
                    "SDK 内置 v${resources.sdkVersion}"
                },
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.Medium,
                color = if (activeVer != null) colors.accent else colors.textSecondary,
            )
            if (activeVer != null) {
                GlassButton(
                    label = if (isEn) "Rollback" else "回滚默认",
                    onClick = { resources.rollback() },
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            GlassButton(
                label = if (isEn) "Offline Only" else "仅离线",
                variant = if (resources.consent == GlassResourceConsent.Disabled) ButtonVariant.Primary else ButtonVariant.Default,
                onClick = { resources.updateConsent(GlassResourceConsent.Disabled) },
            )
            GlassButton(
                label = if (isEn) "Notify Only" else "仅通知",
                variant = if (resources.consent == GlassResourceConsent.NotifyOnly) ButtonVariant.Primary else ButtonVariant.Default,
                onClick = { resources.updateConsent(GlassResourceConsent.NotifyOnly) },
            )
            GlassButton(
                label = if (isEn) "Auto Update" else "自动更新",
                variant = if (resources.consent == GlassResourceConsent.AutoApplyCompatible) ButtonVariant.Primary else ButtonVariant.Default,
                onClick = { resources.updateConsent(GlassResourceConsent.AutoApplyCompatible) },
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
            verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            GlassRolloutChannel.entries.forEach { ch ->
                GlassButton(
                    label = ch.name,
                    variant = if (resources.channel == ch) ButtonVariant.Tonal else ButtonVariant.Plain,
                    onClick = { resources.updateChannel(ch) },
                )
            }
        }
    }
}

/**
 * Declarative error state with icon, message, and optional retry action.
 */
@Composable
fun GlassErrorState(
    title: String? = null,
    message: String? = null,
    modifier: Modifier = Modifier,
    retryLabel: String = GlassTheme.strings.raw.retry,
    onRetry: (() -> Unit)? = null,
) {
    val colors = GlassTheme.colors
    val isEn = GlassTheme.locale == GlassLocale.En
    val resolvedTitle = title ?: if (isEn) "Failed to load" else "加载失败"
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = GlassGeneratedTokens.Spacing.s8, horizontal = GlassGeneratedTokens.Spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        GlassIcon(
            key = GlassGeneratedTokens.IconKey.TRIANGLE_ALERT,
            size = 28.dp,
            tint = colors.danger,
        )
        Text(
            text = resolvedTitle,
            color = colors.textPrimary,
            fontSize = GlassGeneratedTokens.Typography.fs15,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (!message.isNullOrBlank()) {
            Text(
                text = message,
                color = colors.textTertiary,
                fontSize = GlassGeneratedTokens.Typography.fs12,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null) {
            GlassButton(
                label = retryLabel,
                variant = ButtonVariant.Primary,
                onClick = onRetry,
            )
        }
    }
}

/**
 * Unified async content state for declarative data-driven screens.
 */
sealed interface GlassLoadableState<out T> {
    data object Loading : GlassLoadableState<Nothing>
    data object Empty : GlassLoadableState<Nothing>
    data class Error(val message: String) : GlassLoadableState<Nothing>
    data class Ready<T>(val data: T) : GlassLoadableState<T>
}

/**
 * Declarative state switcher rendering loading, empty, error (with retry), or ready content
 * automatically with GlassDesign's default visual hierarchy.
 */
@Composable
fun <T> GlassLoadable(
    state: GlassLoadableState<T>,
    modifier: Modifier = Modifier,
    emptyTitle: String = GlassTheme.strings.raw.emptyDefault,
    emptyDescription: String? = null,
    onRetry: (() -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        is GlassLoadableState.Loading -> {
            val loadingLabel = GlassTheme.strings.raw.loading
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = GlassGeneratedTokens.Spacing.s9)
                    .semantics { contentDescription = loadingLabel },
                contentAlignment = Alignment.Center,
            ) {
                GlassSpinner()
            }
        }
        is GlassLoadableState.Empty -> {
            GlassEmpty(
                title = emptyTitle,
                description = emptyDescription,
                modifier = modifier,
            )
        }
        is GlassLoadableState.Error -> {
            GlassErrorState(
                message = state.message,
                modifier = modifier,
                onRetry = onRetry,
            )
        }
        is GlassLoadableState.Ready -> content(state.data)
    }
}
