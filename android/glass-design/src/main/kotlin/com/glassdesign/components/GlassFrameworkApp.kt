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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassdesign.glass.CrystalLayerBackdrop
import com.glassdesign.glass.GlassBackdropStage
import com.glassdesign.glass.LocalCrystalBackdrop
import com.glassdesign.glass.LocalGlassBackdropEpoch
import com.glassdesign.glass.rememberCrystalLayerBackdrop
import com.glassdesign.theme.ResolvedGlassTier
import kotlin.math.ceil
import kotlin.math.roundToInt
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
/**
 * Pure safe-area bottom computation: subtracts inner bottom padding that was already included in a
 * measured total once so `navBottom` is never counted twice, then adds a fixed spacing buffer.
 */
internal fun computeGlassBottomSafePadding(
    measuredTotalBarHeightDp: Dp,
    navBottom: Dp,
    innerBottomPaddingAlreadyIncluded: Dp,
): Dp = navBottom + (measuredTotalBarHeightDp - innerBottomPaddingAlreadyIncluded).coerceAtLeast(0.dp) + 24.dp

/**
 * Pure state snapshot for built-in nested-scroll bar minimization (no `scrollState` required).
 */
internal data class GlassBarAutoMinimizationState(
    val minimized: Boolean = false,
    val estimatedScrollPx: Float = 0f,
    val downTravelPx: Float = 0f,
)

/**
 * Pure update rule for `GlassFrameworkApp`'s internal bottom-bar minimization.
 *
 * - `scrollDeltaY` is `NestedScrollConnection.onPreScroll` `available.y`: positive = scrolling down
 *   content (finger moving up), negative = scrolling back up.
 * - Accumulated downward travel past `downTravelTriggerPx` (and above the near-top zone) minimizes.
 * - Any deliberate upward scroll or reaching the near-top zone immediately restores.
 * - `actualScrollPx` optionally supplies the known `ScrollState` position after this delta.
 */
internal fun computeGlassBarAutoMinimization(
    current: GlassBarAutoMinimizationState,
    scrollDeltaY: Float,
    actualScrollPx: Float? = null,
    nearTopPx: Float,
    downTravelTriggerPx: Float,
): GlassBarAutoMinimizationState {
    if (!scrollDeltaY.isFinite() || nearTopPx < 0f || downTravelTriggerPx <= 0f) return current
    val position = if (actualScrollPx != null && actualScrollPx.isFinite()) {
        actualScrollPx.coerceAtLeast(0f)
    } else {
        (current.estimatedScrollPx + scrollDeltaY).coerceAtLeast(0f)
    }
    val nextDownTravel = if (position <= nearTopPx || scrollDeltaY <= 0f) 0f else current.downTravelPx + scrollDeltaY
    val nextMinimized = when {
        position <= nearTopPx -> false
        scrollDeltaY < -2f -> false
        position > nearTopPx && nextDownTravel >= downTravelTriggerPx -> true
        else -> current.minimized
    }
    return GlassBarAutoMinimizationState(
        minimized = nextMinimized,
        estimatedScrollPx = position,
        downTravelPx = nextDownTravel,
    )
}

@Composable
private fun FrameworkUniformTopVeil(
    height: Dp,
    outputBackdrop: CrystalLayerBackdrop? = null,
    modifier: Modifier = Modifier,
) {
    if (height <= 0.dp) return
    val colors = GlassTheme.colors
    val crystalBackdrop = LocalCrystalBackdrop.current
    val needsBlur = GlassTheme.resolvedTier != ResolvedGlassTier.SolidFallback &&
        crystalBackdrop != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val tintColor = colors.surfaceWindow.copy(
        alpha = when {
            GlassTheme.resolvedTier == ResolvedGlassTier.SolidFallback -> 1f
            colors.isDark -> 0.50f
            else -> 0.58f
        },
    )
    val hairlineColor = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        if (needsBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurLayer = rememberGraphicsLayer()
            var selfCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            selfCoords = coords
                            outputBackdrop?.layerCoordinates = coords
                        }
                    }
                    .drawWithContent {
                        val dstCoords = selfCoords
                        if (dstCoords != null && dstCoords.isAttached &&
                            crystalBackdrop.layerCoordinates?.isAttached == true &&
                            !crystalBackdrop.isRecording &&
                            size.width > 1f && size.height > 1f
                        ) {
                            val blurPx = with(density) { 12.dp.toPx() }
                            val padPx = ceil(blurPx * 2f).coerceAtLeast(4f)
                            val paddedSize = IntSize(
                                width = (size.width + padPx * 2f).roundToInt().coerceAtLeast(2),
                                height = (size.height + padPx * 2f).roundToInt().coerceAtLeast(2),
                            )
                            val drawDensity = this
                            blurLayer.clip = false
                            blurLayer.record(paddedSize) {
                                val prevDensity = drawContext.density
                                drawContext.density = drawDensity
                                try {
                                    drawRect(colors.surfaceWindow)
                                    with(crystalBackdrop) {
                                        drawSourceAt(dstCoords, padPx)
                                    }
                                } finally {
                                    drawContext.density = prevDensity
                                }
                            }
                            blurLayer.renderEffect = RenderEffect.createBlurEffect(
                                blurPx,
                                blurPx,
                                Shader.TileMode.CLAMP,
                            ).asComposeRenderEffect()

                            // Composite the ALREADY-blurred + tinted top veil (plus bottom hairline)
                            // into `outputBackdrop` so topBar capsules strictly sample the post-veil
                            // optical layer rather than piercing through to raw unblurred page text.
                            if (outputBackdrop != null) {
                                val veilIntSize = IntSize(
                                    width = size.width.roundToInt().coerceAtLeast(1),
                                    height = size.height.roundToInt().coerceAtLeast(1),
                                )
                                outputBackdrop.isRecording = true
                                try {
                                    outputBackdrop.graphicsLayer.record(veilIntSize) {
                                        val prevDensity = drawContext.density
                                        drawContext.density = drawDensity
                                        try {
                                            drawRect(colors.surfaceWindow)
                                            translate(left = -padPx, top = -padPx) {
                                                drawLayer(blurLayer)
                                            }
                                            drawRect(tintColor)
                                            val hairPx = with(density) { 0.5.dp.toPx() }
                                            drawRect(
                                                color = hairlineColor,
                                                topLeft = Offset(0f, size.height - hairPx),
                                                size = androidx.compose.ui.geometry.Size(size.width, hairPx),
                                            )
                                        } finally {
                                            drawContext.density = prevDensity
                                        }
                                    }
                                } finally {
                                    outputBackdrop.isRecording = false
                                }
                            }

                            clipRect {
                                translate(left = -padPx, top = -padPx) {
                                    drawLayer(blurLayer)
                                }
                                drawRect(tintColor)
                            }
                        } else {
                            drawRect(tintColor)
                        }
                    },
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(tintColor))
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(0.5.dp)
                .background(hairlineColor),
        )
    }
}

/**
 * Lightweight in-window overlay registry hosted by [GlassFrameworkApp] inside its
 * [GlassBackdropStage] `overlayContent`, allowing controls such as [GlassTimePicker]
 * to present real GPU-refracted `AppleGlass-17` sheets/popovers without leaving the window.
 */
class GlassOverlayHost {
    internal val entries = mutableStateMapOf<Any, @Composable BoxScope.() -> Unit>()

    fun put(key: Any, content: @Composable BoxScope.() -> Unit) {
        entries[key] = content
    }

    fun remove(key: Any) {
        entries.remove(key)
    }
}

val LocalGlassOverlayHost = staticCompositionLocalOf<GlassOverlayHost?> { null }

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
    bottomAccessory: (@Composable () -> Unit)? = null,
    bottomMinimization: GlassBarMinimizationState? = null,
    toolbarActions: List<GlassToolbarAction> = emptyList(),
    scrollState: androidx.compose.foundation.ScrollState? = null,
    trustedEd25519Keys: Map<String, String> = emptyMap(),
    manifestUrl: String? = null,
    bottomMinimizationEnabled: Boolean = true,
    overlays: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.(contentPadding: PaddingValues) -> Unit,
) {
    LaunchedEffect(resourceManager, trustedEd25519Keys, manifestUrl) {
        if (manifestUrl != null) resourceManager.manifestUrl = manifestUrl
        trustedEd25519Keys.forEach { (keyId, pubKeyHex) ->
            resourceManager.addTrustedEd25519Key(keyId, pubKeyHex)
        }
    }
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
            var tabletAccessoryHeightDp by remember { mutableStateOf(0.dp) }
            var railWidthDp by remember { mutableStateOf(0.dp) }

            LaunchedEffect(topBar == null) {
                if (topBar == null) topBarHeightDp = 0.dp
            }
            LaunchedEffect(bottomNav == null, bottomAccessory == null) {
                if (bottomNav == null && bottomAccessory == null) bottomNavHeightDp = 0.dp
            }
            LaunchedEffect(bottomAccessory == null) {
                if (bottomAccessory == null) tabletAccessoryHeightDp = 0.dp
            }
            LaunchedEffect(tabletRail == null) {
                if (tabletRail == null) railWidthDp = 0.dp
            }
            // Built-in bottom bar minimization: when the caller did not supply a state (and did not
            // disable minimization), observe any descendant LazyColumn / verticalScroll via nested
            // scroll without requiring a `scrollState` parameter.
            val builtInMinimization = remember { GlassBarMinimizationState() }
            var backdropEpoch by remember { mutableLongStateOf(0L) }
            val useBuiltInMinimization = bottomMinimization == null && bottomMinimizationEnabled
            val effectiveMinimization = bottomMinimization ?: if (bottomMinimizationEnabled) builtInMinimization else null

            val nearTopPx = with(density) { (if (scrollState != null) 4.dp else 12.dp).toPx() }
            val downTravelTriggerPx = with(density) { 56.dp.toPx() }
            val autoScrollConnection = remember(
                useBuiltInMinimization,
                scrollState,
                nearTopPx,
                downTravelTriggerPx,
            ) {
                object : NestedScrollConnection {
                    private var autoState = GlassBarAutoMinimizationState(
                        minimized = builtInMinimization.minimized,
                        estimatedScrollPx = scrollState?.value?.toFloat() ?: 0f,
                    )

                    private fun update(deltaY: Float, isFling: Boolean = false) {
                        if (!deltaY.isFinite()) return
                        if (kotlin.math.abs(deltaY) > 6f || isFling) {
                            backdropEpoch++
                        }
                        if (!useBuiltInMinimization) return
                        if (isFling && deltaY < -8f) {
                            autoState = autoState.copy(minimized = false, downTravelPx = 0f)
                        } else {
                            val actual = scrollState?.let { (it.value + deltaY).coerceAtLeast(0f) }
                            autoState = computeGlassBarAutoMinimization(
                                current = autoState,
                                scrollDeltaY = deltaY,
                                actualScrollPx = actual,
                                nearTopPx = nearTopPx,
                                downTravelTriggerPx = downTravelTriggerPx,
                            )
                        }
                        builtInMinimization.minimized = autoState.minimized
                    }

                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        // In Compose NestedScroll, scrolling down content yields negative available.y.
                        update(-available.y)
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        // Catch post-child fling frames via consumed delta so momentum also updates.
                        update(-consumed.y)
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        update(-available.y, isFling = true)
                        return Velocity.Zero
                    }
                }
            }

            val bottomBarScale by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (effectiveMinimization?.minimized == true) 0.95f else 1f,
                animationSpec = androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                ),
                label = "frameworkBottomBarMinimization",
            )

            val overlayHost = remember { GlassOverlayHost() }
            CompositionLocalProvider(
                LocalGlassBarMinimization provides effectiveMinimization,
                LocalGlassOverlayHost provides overlayHost,
                LocalGlassBackdropEpoch provides backdropEpoch,
            ) {
                BoxWithConstraints(
                modifier = modifier
                    .fillMaxSize()
                    .nestedScroll(autoScrollConnection),
            ) {
                val isExpandedTablet = maxWidth >= 600.dp && tabletRail != null
                val safePadding = PaddingValues(
                    top = statusTop + if (topBar != null) {
                        (if (topBarHeightDp > 0.dp) topBarHeightDp + 12.dp else 72.dp)
                    } else {
                        16.dp
                    },
                    bottom = when {
                        !isExpandedTablet && (bottomNav != null || bottomAccessory != null) ->
                            if (bottomNavHeightDp > 0.dp) {
                                computeGlassBottomSafePadding(bottomNavHeightDp, navBottom, 0.dp)
                            } else {
                                navBottom + 96.dp
                            }
                        isExpandedTablet && bottomAccessory != null ->
                            if (tabletAccessoryHeightDp > 0.dp) {
                                computeGlassBottomSafePadding(tabletAccessoryHeightDp, navBottom, 0.dp)
                            } else {
                                navBottom + 80.dp
                            }
                        else -> navBottom + 24.dp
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
                            val veilHeight = statusTop + if (topBarHeightDp > 0.dp) topBarHeightDp else 64.dp
                            val topVeilBackdrop = rememberCrystalLayerBackdrop()
                            val hasStageBlur = GlassTheme.resolvedTier != ResolvedGlassTier.SolidFallback &&
                                LocalCrystalBackdrop.current != null &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            FrameworkUniformTopVeil(
                                height = veilHeight,
                                outputBackdrop = if (hasStageBlur) topVeilBackdrop else null,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                            // Route topBar capsules to sample `topVeilBackdrop` (the ALREADY
                            // blurred & tinted uniform veil layer), never raw page content underneath.
                            CompositionLocalProvider(
                                LocalCrystalBackdrop provides if (hasStageBlur) topVeilBackdrop else LocalCrystalBackdrop.current,
                            ) {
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
                        }

                        if (isExpandedTablet) {
                            val railTopPad = statusTop + if (topBar != null) {
                                (if (topBarHeightDp > 0.dp) topBarHeightDp + 8.dp else 68.dp)
                            } else {
                                16.dp
                            }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .padding(start = 14.dp, top = railTopPad, bottom = navBottom + 16.dp)
                                    .onSizeChanged { size ->
                                        railWidthDp = with(density) { size.width.toDp() }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                tabletRail()
                            }

                            if (bottomAccessory != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = navBottom + 14.dp)
                                        .onSizeChanged { size ->
                                            tabletAccessoryHeightDp = with(density) { size.height.toDp() }
                                        },
                                ) {
                                    bottomAccessory()
                                }
                            }
                        } else if (bottomNav != null || bottomAccessory != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth(),
                            ) {
                                if (scrollState != null && bottomNav != null) {
                                    com.glassdesign.glass.GlassScrollEdgeEffect(
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                        style = com.glassdesign.glass.GlassScrollEdgeStyle.Automatic,
                                        position = com.glassdesign.glass.GlassScrollEdgePosition.Bottom,
                                        height = 96.dp,
                                        visible = scrollState.value > 24,
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = navBottom + 14.dp)
                                        .onSizeChanged { size ->
                                            // Measured AFTER inner bottom padding is applied to child constraints:
                                            // this is the pure bar content height without navBottom.
                                            bottomNavHeightDp = with(density) { size.height.toDp() }
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    if (bottomAccessory != null) {
                                        Box(
                                            modifier = Modifier
                                                .padding(bottom = 8.dp)
                                                .graphicsLayer {
                                                    val s = if (effectiveMinimization?.minimized == true) 0.94f else 1f
                                                    scaleX = s
                                                    scaleY = s
                                                },
                                        ) {
                                            bottomAccessory()
                                        }
                                    }
                                    if (bottomNav != null) {
                                        // Pass minimization down via state instead of uniformly shrinking the whole bar.
                                        Box { bottomNav() }
                                    }
                                }
                            }
                        }

                        if (toolbarActions.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = statusTop + 12.dp, end = 16.dp),
                            ) {
                                GlassToolbarActions(actions = toolbarActions)
                            }
                        }

                        // In-window overlays (GlassDrawer, GlassCommandPalette, GlassToastHost)
                        // mounted inside GlassBackdropStage's overlayContent so they inherit live
                        // GPU `stageCrystalBackdrop` and render real frosted AppleGlass-17 blur.
                        overlays?.invoke(this)
                        overlayHost.entries.values.forEach { entry ->
                            entry(this)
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
        "Signed Ed25519 manifests and bundles persist locally and re-verify on launch. New bundles pass an 8s live health window or roll back on repeated render failures. Offline mode immediately removes runtime overrides."
    } else {
        "经 Ed25519 签名的清单与资源包本地持久化并在重启后重新验签；新包进入 8 秒渲染观察窗，连续异常自动回滚，切到仅离线立即撤销远程覆盖。"
    }

    GlassSettingsGroup(
        title = resolvedTitle,
        modifier = modifier,
        description = description,
    ) {
        val statusLabel = when (resources.status) {
            com.glassdesign.theme.GlassResourceStatus.Checking -> if (isEn) "Checking for updates…" else "正在检查更新…"
            com.glassdesign.theme.GlassResourceStatus.Downloading -> if (isEn) "Downloading verified bundle…" else "正在下载已验证资源…"
            com.glassdesign.theme.GlassResourceStatus.PendingApproval -> if (isEn) "v${resources.pendingManifestVersion} ready for review" else "v${resources.pendingManifestVersion} 待确认安装"
            com.glassdesign.theme.GlassResourceStatus.Updated -> if (isEn) "Updated and persisted" else "已更新并持久化保存"
            com.glassdesign.theme.GlassResourceStatus.UpToDate -> if (isEn) "Up to date" else "已是最新版本"
            com.glassdesign.theme.GlassResourceStatus.Error -> if (isEn) "Update error: ${resources.lastErrorCode ?: "unknown"}" else "更新异常：${resources.lastErrorCode ?: "未知"}"
            else -> null
        }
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
        if (statusLabel != null) {
            Text(text = statusLabel, fontSize = GlassGeneratedTokens.Typography.fs12, color = colors.textSecondary)
        }
        var manifestUrlInput by remember(resources.manifestUrl) { mutableStateOf(resources.manifestUrl ?: "") }
        GlassField(
            value = manifestUrlInput,
            onValueChange = { manifestUrlInput = it },
            placeholder = if (isEn) "Manifest URL (https://…/manifest.json)" else "清单地址（https://…/manifest.json）",
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
        ) {
            GlassButton(
                label = if (isEn) "Check Now" else "立即检查",
                variant = ButtonVariant.Tonal,
                onClick = {
                    val target = manifestUrlInput.trim().ifEmpty { resources.manifestUrl }
                    if (target != null) resources.manifestUrl = target
                    resources.checkForUpdatesAsync(target)
                },
            )
            if (resources.pendingManifestVersion != null) {
                GlassButton(
                    label = if (isEn) "Apply v${resources.pendingManifestVersion}" else "安装 v${resources.pendingManifestVersion}",
                    variant = ButtonVariant.Primary,
                    onClick = { resources.applyPendingUpdateAsync() },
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
