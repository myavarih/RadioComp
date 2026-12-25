package com.luc4n3x.levyra.ui.game

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.luc4n3x.levyra.domain.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SNIPPET_STAGES_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L)

private enum class GuessRoundStatus { PLAYING, WON, GAVE_UP }

@Composable
internal fun GuessTheSongOverlay(
    libraryTracks: List<Track>,
    onPauseMainPlayer: () -> Unit,
    onPlayFullTrack: (Track) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val playablePool = remember(libraryTracks) {
        libraryTracks.filter {
            it.title.isNotBlank() &&
                (it.streamUrl.startsWith("content://", ignoreCase = true) ||
                    it.streamUrl.startsWith("file://", ignoreCase = true))
        }.distinctBy { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }
    }

    var roundIndex by remember { mutableIntStateOf(0) }
    var stageIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(GuessRoundStatus.PLAYING) }
    var multipleChoiceMode by remember { mutableStateOf(false) }
    var guessQuery by remember { mutableStateOf("") }
    var wrongGuesses by remember { mutableStateOf<List<String>>(emptyList()) }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }
    var isPlayingSnippet by remember { mutableStateOf(false) }
    val playbackProgress = remember { Animatable(0f) }

    val targetTrack = remember(playablePool, roundIndex) {
        if (playablePool.isEmpty()) null else playablePool.random()
    }

    val choices = remember(playablePool, targetTrack) {
        if (targetTrack == null) emptyList()
        else {
            val distractors = playablePool.filter { it.id != targetTrack.id }.shuffled().take(3)
            (distractors + targetTrack).shuffled()
        }
    }

    var snippetPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var stopJob by remember { mutableStateOf<Job?>(null) }
    var progressJob by remember { mutableStateOf<Job?>(null) }

    fun stopSnippet() {
        stopJob?.cancel()
        stopJob = null
        progressJob?.cancel()
        progressJob = null
        try {
            snippetPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            snippetPlayer?.release()
        } catch (_: Exception) {
        }
        snippetPlayer = null
        isPlayingSnippet = false
        scope.launch { playbackProgress.snapTo(0f) }
    }

    fun playSnippet(durationMs: Long) {
        val target = targetTrack ?: return
        onPauseMainPlayer()
        stopSnippet()
        val uri = runCatching { Uri.parse(target.streamUrl) }.getOrNull() ?: return
        val mp = MediaPlayer()
        val ok = runCatching {
            mp.setDataSource(context, uri)
            mp.prepare()
            mp.seekTo(0)
            mp.start()
            true
        }.getOrDefault(false)
        if (!ok) {
            try {
                mp.release()
            } catch (_: Exception) {
            }
            return
        }
        snippetPlayer = mp
        isPlayingSnippet = true
        progressJob = scope.launch {
            playbackProgress.snapTo(0f)
            playbackProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs.toInt(), easing = LinearEasing)
            )
        }
        stopJob = scope.launch {
            delay(durationMs)
            stopSnippet()
        }
    }

    fun submitGuess(candidate: Track) {
        val target = targetTrack ?: return
        if (status != GuessRoundStatus.PLAYING) return
        val match = candidate.id == target.id ||
            (candidate.title.equals(target.title, ignoreCase = true) &&
                candidate.artist.equals(target.artist, ignoreCase = true))
        if (match) {
            stopSnippet()
            status = GuessRoundStatus.WON
            streak++
            if (streak > bestStreak) bestStreak = streak
        } else {
            wrongGuesses = wrongGuesses + "${candidate.artist} - ${candidate.title}"
            guessQuery = ""
            if (stageIndex < SNIPPET_STAGES_MS.lastIndex) {
                stageIndex++
            }
        }
    }

    fun nextRound() {
        stopSnippet()
        stageIndex = 0
        status = GuessRoundStatus.PLAYING
        guessQuery = ""
        wrongGuesses = emptyList()
        roundIndex++
    }

    DisposableEffect(Unit) {
        onDispose { stopSnippet() }
    }

    LaunchedEffect(targetTrack) {
        if (targetTrack != null && status == GuessRoundStatus.PLAYING) {
            delay(250L)
            playSnippet(SNIPPET_STAGES_MS[0])
        }
    }

    Surface(color = colors.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = 12.dp,
                    bottom = if (imeVisible) 10.dp else 20.dp
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Guess the Song",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = CircleShape,
                        color = colors.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalFireDepartment,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Streak $streak · Best $bestStreak",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = { multipleChoiceMode = !multipleChoiceMode },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (multipleChoiceMode) "4-Choice" else "Search")
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = {
                    stopSnippet()
                    onClose()
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Spacer(Modifier.height(if (imeVisible) 10.dp else 16.dp))

            if (targetTrack == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Download or scan local songs first to play Guess the Song!",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                return@Column
            }

            val unlockedMs = SNIPPET_STAGES_MS[stageIndex]
            val unlockedSec = (unlockedMs / 1000L).toInt()
            val cardBrush = Brush.linearGradient(
                listOf(
                    colors.surfaceContainerHigh,
                    colors.primaryContainer.copy(alpha = 0.22f)
                )
            )

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .background(cardBrush)
                        .padding(horizontal = 18.dp, vertical = if (imeVisible) 12.dp else 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (status != GuessRoundStatus.PLAYING) {
                        Box(
                            modifier = Modifier
                                .size(132.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(colors.surfaceContainerHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            if (targetTrack.thumbnailUrl.isNotBlank()) {
                                AsyncImage(
                                    model = targetTrack.thumbnailUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(48.dp))
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = CircleShape,
                            color = if (status == GuessRoundStatus.WON) colors.primaryContainer else colors.errorContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (status == GuessRoundStatus.WON) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Text(
                                    text = if (status == GuessRoundStatus.WON) "Solved in ${unlockedSec}s!" else "Answer Revealed",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (status == GuessRoundStatus.WON) colors.onPrimaryContainer else colors.onErrorContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = targetTrack.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = targetTrack.artist.ifBlank { "Unknown Artist" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    stopSnippet()
                                    onPlayFullTrack(targetTrack)
                                    onClose()
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Play Full")
                            }
                            Button(
                                onClick = { nextRound() },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Next Song")
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = colors.primary.copy(alpha = 0.14f),
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "From 0:00 · ${unlockedSec}s unlocked",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "${stageIndex + 1}/${SNIPPET_STAGES_MS.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SNIPPET_STAGES_MS.forEachIndexed { idx, ms ->
                                val sec = (ms / 1000L).toInt()
                                val unlocked = idx <= stageIndex
                                val active = idx == stageIndex
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = when {
                                        active -> colors.primary
                                        unlocked -> colors.primaryContainer
                                        else -> colors.surfaceContainerHighest
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "${sec}s",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            active -> colors.onPrimary
                                            unlocked -> colors.onPrimaryContainer
                                            else -> colors.onSurfaceVariant
                                        },
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 5.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { if (isPlayingSnippet) playbackProgress.value else 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            trackColor = colors.surfaceContainerHighest
                        )
                        Spacer(Modifier.height(if (imeVisible) 10.dp else 14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    if (isPlayingSnippet) stopSnippet() else playSnippet(unlockedMs)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (isPlayingSnippet) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPlayingSnippet) "Stop" else "Play ${unlockedSec}s")
                            }
                            if (stageIndex < SNIPPET_STAGES_MS.lastIndex) {
                                val nextSec = (SNIPPET_STAGES_MS[stageIndex + 1] / 1000L).toInt()
                                FilledTonalButton(
                                    onClick = {
                                        stageIndex++
                                        playSnippet(SNIPPET_STAGES_MS[stageIndex])
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("+${nextSec}s")
                                }
                            }
                            TextButton(
                                onClick = {
                                    stopSnippet()
                                    streak = 0
                                    status = GuessRoundStatus.GAVE_UP
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = colors.error)
                            ) {
                                Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("Give Up")
                            }
                        }
                    }
                }
            }

            if (wrongGuesses.isNotEmpty() && status == GuessRoundStatus.PLAYING) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Missed: ${wrongGuesses.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))

            if (status == GuessRoundStatus.PLAYING) {
                if (multipleChoiceMode) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        choices.forEach { option ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { submitGuess(option) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.primaryContainer.copy(alpha = 0.6f),
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.MusicNote,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(option.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(option.artist.ifBlank { "Unknown Artist" }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = guessQuery,
                        onValueChange = { guessQuery = it },
                        placeholder = { Text("Type song title or artist…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = if (guessQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { guessQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surfaceContainerLow,
                            unfocusedContainerColor = colors.surfaceContainerLow
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    val suggestions = remember(guessQuery, playablePool) {
                        filterAndRankGameTracks(playablePool, guessQuery, limit = 15)
                    }
                    if (guessQuery.trim().isNotEmpty() && suggestions.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .heightIn(min = 80.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Text(
                                text = "No matching songs in your library",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .heightIn(min = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(suggestions, key = { it.id }) { candidate ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainer,
                                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.3f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { submitGuess(candidate) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MusicNote,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(candidate.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(candidate.artist.ifBlank { "Unknown Artist" }, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
