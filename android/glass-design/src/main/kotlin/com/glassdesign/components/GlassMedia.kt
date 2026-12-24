package com.glassdesign.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glassdesign.ffi.FfiLyricLineState
import com.glassdesign.ffi.FfiPlayMode
import com.glassdesign.ffi.GlassCoreBridge
import com.glassdesign.glass.SurfaceKind
import com.glassdesign.glass.glassCapsuleShape
import com.glassdesign.glass.glassShape
import com.glassdesign.glass.LocalInsideGlassSurface
import com.glassdesign.glass.glassSurface
import com.glassdesign.icons.GlassIcon
import com.glassdesign.theme.GlassTheme
import com.glassdesign.tokens.GlassGeneratedTokens
import kotlinx.coroutines.delay
import kotlin.math.sin

enum class CoverArtSize(val dp: Dp) {
    Sm(44.dp),
    Md(64.dp),
    Lg(112.dp),
}

@Composable
fun GlassCoverArt(
    title: String,
    modifier: Modifier = Modifier,
    size: CoverArtSize = CoverArtSize.Md,
    accentColor: Color = GlassTheme.colors.accent,
    playing: Boolean = false,
) {
    val colors = GlassTheme.colors
    val corner = when (size) {
        CoverArtSize.Sm -> 10.dp
        CoverArtSize.Md -> 14.dp
        CoverArtSize.Lg -> GlassGeneratedTokens.Radii.md
    }
    val shape = glassShape(corner)
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accentColor.copy(alpha = 0.85f),
                        colors.success.copy(alpha = 0.65f),
                    ),
                ),
                shape,
            )
            .border(0.5.dp, colors.lineHighlight, shape),
        contentAlignment = Alignment.Center,
    ) {
        GlassIcon(
            key = if (playing) GlassGeneratedTokens.MediaIconKey.DISC else GlassGeneratedTokens.MediaIconKey.MUSIC,
            size = size.dp * 0.45f,
            tint = Color.White,
        )
    }
}

@Composable
fun GlassMediaTile(
    title: String,
    artist: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val colors = GlassTheme.colors
    val shape = glassShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clip(shape)
            .background(if (active) colors.accent.copy(alpha = 0.92f) else colors.surfaceWell, shape)
            .border(0.5.dp, if (active) Color.White.copy(alpha = 0.24f) else colors.lineSoft, shape)
            .clickable(onClick = onClick)
            .padding(GlassGeneratedTokens.Spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
    ) {
        GlassCoverArt(title = title, size = CoverArtSize.Sm, playing = active)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = if (active) colors.textOnAccent else colors.textPrimary,
                fontSize = GlassGeneratedTokens.Typography.fs13,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artist,
                color = if (active) colors.textOnAccent.copy(alpha = 0.80f) else colors.textTertiary,
                fontSize = GlassGeneratedTokens.Typography.fs11,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) {
            GlassAudioSpectrum(active = true, size = SpectrumSize.Sm, tint = colors.textOnAccent)
        }
    }
}

enum class SpectrumSize(val width: Dp, val height: Dp) {
    Sm(22.dp, 16.dp),
    Md(40.dp, 24.dp),
}

@Composable
fun GlassAudioSpectrum(
    active: Boolean,
    modifier: Modifier = Modifier,
    size: SpectrumSize = SpectrumSize.Md,
    barCount: Int = 5,
    tint: Color = GlassTheme.colors.accent,
) {
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active) {
        while (active) {
            phase += 0.35f
            delay(60L)
        }
    }

    Canvas(modifier = modifier.size(size.width, size.height)) {
        val gap = 2.dp.toPx()
        val totalGap = gap * (barCount - 1)
        val barW = ((this.size.width - totalGap) / barCount).coerceAtLeast(2f)
        for (i in 0 until barCount) {
            val raw = if (active) (0.5f + 0.45f * sin(phase + i * 1.1f)) else 0.06f
            val level = GlassCoreBridge.normalizeSpectrum(raw, active)
            val barH = this.size.height * level
            val x = i * (barW + gap)
            val y = this.size.height - barH
            drawRoundRect(
                color = tint,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

data class LyricLineItem(
    val timestampMs: Long,
    val text: String,
    val translation: String? = null,
)

@Composable
fun GlassLyricView(
    lines: List<LyricLineItem>,
    activeIndex: Int?,
    onSelectLine: (Int) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 220.dp,
) {
    val colors = GlassTheme.colors
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s2),
    ) {
        itemsIndexed(lines) { idx, line ->
            val state = GlassCoreBridge.lyricLineState(idx, activeIndex)
            val active = state == FfiLyricLineState.ACTIVE
            val targetAlpha = when (state) {
                FfiLyricLineState.ACTIVE -> 1.0f
                FfiLyricLineState.PAST -> 0.50f
                FfiLyricLineState.FUTURE -> 0.72f
            }
            val alpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = spring(stiffness = 105f, dampingRatio = Spring.DampingRatioNoBouncy),
                label = "lyricAlpha",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                    .background(if (active) colors.accent.copy(alpha = 0.92f) else Color.Transparent)
                    .clickable { onSelectLine(idx) }
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s4, vertical = GlassGeneratedTokens.Spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                Text(
                    text = GlassCoreBridge.formatLyricTimestamp(line.timestampMs),
                    color = if (active) colors.textOnAccent.copy(alpha = 0.82f) else colors.textTertiary,
                    fontSize = GlassGeneratedTokens.Typography.fs11,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = line.text,
                        color = (if (active) colors.textOnAccent else colors.textPrimary).copy(alpha = alpha),
                        fontSize = if (active) GlassGeneratedTokens.Typography.fs15 else GlassGeneratedTokens.Typography.fs13,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    )
                    if (!line.translation.isNullOrBlank()) {
                        Text(
                            text = line.translation,
                            color = colors.textSecondary.copy(alpha = alpha),
                            fontSize = GlassGeneratedTokens.Typography.fs11,
                        )
                    }
                }
            }
        }
    }
}

data class TrackItemData(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

@Composable
fun GlassTrackList(
    tracks: List<TrackItemData>,
    activeTrackId: String?,
    onSelectTrack: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        tracks.forEachIndexed { idx, track ->
            val active = track.id == activeTrackId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(glassShape(GlassGeneratedTokens.Radii.sm))
                    .background(if (active) colors.accent.copy(alpha = 0.92f) else Color.Transparent)
                    .clickable { onSelectTrack(track.id) }
                    .padding(horizontal = GlassGeneratedTokens.Spacing.s4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
            ) {
                if (active) {
                    GlassAudioSpectrum(active = true, size = SpectrumSize.Sm, tint = colors.textOnAccent)
                } else {
                    Text(
                        text = "${idx + 1}",
                        color = colors.textTertiary,
                        fontSize = GlassGeneratedTokens.Typography.fs12,
                        modifier = Modifier.width(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = if (active) colors.textOnAccent else colors.textPrimary,
                        fontSize = GlassGeneratedTokens.Typography.fs13,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    Text(
                        text = track.artist,
                        color = if (active) colors.textOnAccent.copy(alpha = 0.80f) else colors.textTertiary,
                        fontSize = GlassGeneratedTokens.Typography.fs11,
                    )
                }
                Text(
                    text = GlassCoreBridge.formatDuration(track.durationMs),
                    color = colors.textSecondary,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                )
            }
            if (idx < tracks.lastIndex) GlassDivider()
        }
    }
}

enum class PlayMode {
    Sequential,
    LoopList,
    LoopOne,
    Shuffle;

    fun toFfi(): FfiPlayMode = when (this) {
        Sequential -> FfiPlayMode.SEQUENTIAL
        LoopList -> FfiPlayMode.LOOP_LIST
        LoopOne -> FfiPlayMode.LOOP_ONE
        Shuffle -> FfiPlayMode.SHUFFLE
    }

    fun next(): PlayMode = when (GlassCoreBridge.cyclePlayMode(toFfi())) {
        FfiPlayMode.SEQUENTIAL -> Sequential
        FfiPlayMode.LOOP_LIST -> LoopList
        FfiPlayMode.LOOP_ONE -> LoopOne
        FfiPlayMode.SHUFFLE -> Shuffle
    }

    fun iconKey(): String = GlassCoreBridge.playModeIcon(toFfi())

    companion object {
        fun fromFfi(mode: FfiPlayMode): PlayMode = when (mode) {
            FfiPlayMode.SEQUENTIAL -> Sequential
            FfiPlayMode.LOOP_LIST -> LoopList
            FfiPlayMode.LOOP_ONE -> LoopOne
            FfiPlayMode.SHUFFLE -> Shuffle
        }
    }
}

data class PlayerTrackInfo(
    val title: String,
    val artist: String,
    val durationMs: Long,
)

@Composable
fun GlassPlayerBar(
    track: PlayerTrackInfo,
    positionMs: Long,
    playing: Boolean,
    playMode: PlayMode,
    liked: Boolean,
    onTogglePlay: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GlassTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glassSurface(surface = SurfaceKind.Panel, cornerRadius = 16.dp)
            .padding(GlassGeneratedTokens.Spacing.s5),
        verticalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
    ) {
        CompositionLocalProvider(LocalInsideGlassSurface provides true) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s4),
        ) {
            GlassCoverArt(title = track.title, size = CoverArtSize.Sm, playing = playing)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = colors.textGlass1,
                    fontSize = GlassGeneratedTokens.Typography.fs15,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = colors.textGlass3,
                    fontSize = GlassGeneratedTokens.Typography.fs12,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassIconButton(
                icon = if (liked) GlassGeneratedTokens.MediaIconKey.HEART_FILLED else GlassGeneratedTokens.IconKey.HEART,
                label = "Like",
                variant = if (liked) IconButtonVariant.Tonal else IconButtonVariant.Plain,
                onClick = onToggleLike,
            )
            GlassIconButton(
                icon = playMode.iconKey(),
                label = "Play mode",
                variant = IconButtonVariant.Plain,
                onClick = onCyclePlayMode,
            )
        }

        GlassSlider(
            value = positionMs.toDouble(),
            min = 0.0,
            max = track.durationMs.coerceAtLeast(1000L).toDouble(),
            step = 1000.0,
            onValueChange = { onSeekMs(it.toLong()) },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = GlassCoreBridge.formatDuration(positionMs),
                color = colors.textGlass3,
                fontSize = GlassGeneratedTokens.Typography.fs11,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassGeneratedTokens.Spacing.s3),
            ) {
                GlassIconButton(
                    icon = GlassGeneratedTokens.MediaIconKey.SKIP_BACK,
                    label = "Previous",
                    variant = IconButtonVariant.Plain,
                    onClick = onPrev,
                )
                GlassIconButton(
                    icon = if (playing) GlassGeneratedTokens.IconKey.PAUSE else GlassGeneratedTokens.IconKey.PLAY,
                    label = if (playing) "Pause" else "Play",
                    variant = IconButtonVariant.On,
                    onClick = onTogglePlay,
                )
                GlassIconButton(
                    icon = GlassGeneratedTokens.MediaIconKey.SKIP_FORWARD,
                    label = "Next",
                    variant = IconButtonVariant.Plain,
                    onClick = onNext,
                )
            }
            Text(
                text = GlassCoreBridge.formatDuration(track.durationMs),
                color = colors.textGlass3,
                fontSize = GlassGeneratedTokens.Typography.fs11,
            )
        }
        }
    }
}
