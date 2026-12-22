package com.glassdesign.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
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
