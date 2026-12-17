package com.luc4n3x.levyra.desktop.app.ui.atelier

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luc4n3x.levyra.data.ArtworkTier
import com.luc4n3x.levyra.desktop.app.state.LyricsUiState
import com.luc4n3x.levyra.desktop.app.state.PlaybackUiState
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.app.ui.components.TrackActions
import com.luc4n3x.levyra.desktop.app.ui.icons.LevyraIcons
import com.luc4n3x.levyra.desktop.app.ui.theme.ArtworkPalette
import com.luc4n3x.levyra.desktop.app.ui.theme.AtelierAmbientBackdrop
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class AtelierRightTab { LYRICS, QUEUE }

@Composable
internal fun AtelierNowPlayingScreen(
    state: PlaybackUiState,
    playbackStateFlow: StateFlow<PlaybackUiState>,
    lyricsState: LyricsUiState,
    actions: TrackActions,
    onBack: () -> Unit,
    onJumpTo: (Int) -> Unit,
    outputLatencyOffsetMs: Int,
    modifier: Modifier = Modifier
) {
    val track = state.current
    val artworkUrl = track?.artworkUrl.orEmpty()
    val accent by produceState(Color(0xFF9C94F0), artworkUrl) {
        value = ArtworkPalette.accentFor(artworkUrl) ?: Color(0xFF9C94F0)
    }
    val animatedAccent by animateColorAsState(accent, tween(450))
    var rightTab by remember { mutableStateOf(AtelierRightTab.LYRICS) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val availableHeight = this.maxHeight
        AtelierAmbientBackdrop(
            primary = animatedAccent,
            secondary = Color(0xFF2A2556),
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(LevyraIcons.ChevronDown, contentDescription = "Back", tint = Color(0xFFF2F2F5))
                    }
                    Column {
                        Text(
                            text = "ATELIER · NOW PLAYING",
                            style = MaterialTheme.typography.labelSmall,
                            color = animatedAccent
                        )
                        if (state.streamLabel.isNotBlank()) {
                            Text(
                                text = state.streamLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF8C8B97)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    AtelierTabChip("LYRICS", rightTab == AtelierRightTab.LYRICS, animatedAccent) {
                        rightTab = AtelierRightTab.LYRICS
                    }
                    AtelierTabChip("UP NEXT (${state.queue.items.size})", rightTab == AtelierRightTab.QUEUE, animatedAccent) {
                        rightTab = AtelierRightTab.QUEUE
                    }
                }
            }

            HorizontalDivider(color = Color(0x1AFFFFFF), modifier = Modifier.padding(vertical = 14.dp))

            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    AtelierTurntableDeck(
                        artworkUrl = artworkUrl,
                        isPlaying = state.isPlaying,
                        accent = animatedAccent,
                        deckSize = (availableHeight * 0.50f).coerceIn(220.dp, 360.dp)
                    )
                    Spacer(Modifier.height(28.dp))
                    Text(
                        text = track?.title ?: "Nothing playing",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal),
                        color = Color(0xFFF2F2F5),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = track?.displaySubtitle.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFFA3A2AD),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xB80E0E10))
                        .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(4.dp))
                        .padding(24.dp)
                ) {
                    if (rightTab == AtelierRightTab.LYRICS) {
                        AtelierLyricsPane(
                            lyricsState = lyricsState,
                            playbackStateFlow = playbackStateFlow,
                            outputLatencyOffsetMs = outputLatencyOffsetMs,
                            accent = animatedAccent
                        )
                    } else {
                        AtelierQueuePane(
                            state = state,
                            accent = animatedAccent,
                            onJumpTo = onJumpTo
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AtelierTurntableDeck(
    artworkUrl: String,
    isPlaying: Boolean,
    accent: Color,
    deckSize: Dp
) {
    val spin = if (isPlaying) {
        val infinite = rememberInfiniteTransition(label = "atelier-vinyl")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(9_000, easing = LinearEasing), RepeatMode.Restart),
            label = "vinyl-rotation"
        ).value
    } else {
        0f
    }
    val armAngle by animateFloatAsState(
        targetValue = if (isPlaying) 24f else 4f,
        animationSpec = tween(420),
        label = "tonearm-angle"
    )

    Box(
        modifier = Modifier
            .size(width = deckSize + 56.dp, height = deckSize + 24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF0E0E10))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 22.dp)
                .size(deckSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = if (isPlaying) spin else 0f }
            ) {
                val r = size.minDimension / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF1A1A1E), Color(0xFF09090B), Color(0xFF131317), Color(0xFF050507)),
                        center = c,
                        radius = r
                    ),
                    radius = r,
                    center = c
                )
                for (step in 1..9) {
                    val grooveR = r * (0.44f + step * 0.055f)
                    drawCircle(
                        color = Color(0x16FFFFFF),
                        radius = grooveR,
                        center = c,
                        style = Stroke(width = 1f)
                    )
                }
                drawCircle(color = accent.copy(alpha = 0.25f), radius = r * 0.38f, center = c, style = Stroke(width = 2f))
            }

            Artwork(
                url = artworkUrl,
                modifier = Modifier
                    .size(deckSize * 0.42f)
                    .clip(CircleShape)
                    .border(2.dp, Color(0xFF070708), CircleShape)
                    .graphicsLayer { rotationZ = if (isPlaying) spin else 0f },
                cornerRadius = deckSize * 0.21f,
                artworkTier = ArtworkTier.Full
            )

            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF070708))
                    .border(1.dp, Color(0x66FFFFFF), CircleShape)
            )
        }

        Canvas(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 20.dp, end = 22.dp)
                .size(width = 64.dp, height = deckSize * 0.78f)
        ) {
            val pivot = Offset(size.width - 14f, 18f)
            drawCircle(color = Color(0xFF29292E), radius = 14f, center = pivot)
            drawCircle(color = Color(0x55FFFFFF), radius = 14f, center = pivot, style = Stroke(1.5f))
            val rad = Math.toRadians(armAngle.toDouble())
            val length = size.height * 0.84f
            val tip = Offset(
                x = pivot.x - (kotlin.math.sin(rad) * length).toFloat(),
                y = pivot.y + (kotlin.math.cos(rad) * length).toFloat()
            )
            drawLine(
                color = Color(0xFFD0D0D8),
                start = pivot,
                end = tip,
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
            drawCircle(color = accent, radius = 5f, center = tip)
        }
    }
}

@Composable
private fun AtelierLyricsPane(
    lyricsState: LyricsUiState,
    playbackStateFlow: StateFlow<PlaybackUiState>,
    outputLatencyOffsetMs: Int,
    accent: Color
) {
    val listState = rememberLazyListState()
    val lyrics = lyricsState.lyrics
    val activeIndex by remember(lyrics, playbackStateFlow, outputLatencyOffsetMs) {
        playbackStateFlow.map {
            lyrics?.activeIndex((it.positionMs - outputLatencyOffsetMs).coerceAtLeast(0L)) ?: -1
        }.distinctUntilChanged()
    }.collectAsState(
        initial = lyrics?.activeIndex((playbackStateFlow.value.positionMs - outputLatencyOffsetMs).coerceAtLeast(0L)) ?: -1
    )

    if (lyricsState.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("LOADING LYRICS...", style = MaterialTheme.typography.labelMedium, color = Color(0xFF8C8B97))
        }
        return
    }

    if (lyrics == null || lyrics.lines.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("NO LYRICS AVAILABLE", style = MaterialTheme.typography.labelMedium, color = Color(0xFF6D6C78))
        }
        return
    }

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && !listState.isScrollInProgress) {
            runCatching { listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0)) }
        }
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(vertical = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(lyrics.lines, key = { index, line -> "$index-${line.timeMs}" }) { idx, line ->
            val isCurrent = idx == activeIndex
            Text(
                text = line.text,
                style = if (isCurrent) {
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                } else {
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal)
                },
                color = if (isCurrent) accent else Color(0xFF6D6C78),
                lineHeight = 30.sp
            )
        }
    }
}

@Composable
private fun AtelierQueuePane(
    state: PlaybackUiState,
    accent: Color,
    onJumpTo: (Int) -> Unit
) {
    val tracks = state.queue.items
    if (tracks.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("QUEUE IS EMPTY", style = MaterialTheme.typography.labelMedium, color = Color(0xFF6D6C78))
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(tracks, key = { index, track -> "$index-${track.id}" }) { index, track ->
            val current = index == state.queue.index
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onJumpTo(index) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "%02d".format(index + 1),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (current) accent else Color(0xFF6D6C78),
                    modifier = Modifier.width(28.dp)
                )
                Artwork(url = track.artworkUrl, modifier = Modifier.size(40.dp), cornerRadius = 3.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (current) accent else Color(0xFFF2F2F5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFA3A2AD),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = Color(0x14FFFFFF))
        }
    }
}

@Composable
private fun AtelierTabChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else Color(0xFF8C8B97)
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(2.dp)
                .background(if (selected) accent else Color.Transparent)
        )
    }
}
