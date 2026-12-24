package com.luc4n3x.levyra.ui.game

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

    val snippetStartMs = remember(targetTrack, roundIndex) {
        val dur = targetTrack?.durationMs ?: 0L
        if (dur > 40_000L) (dur * 0.25f).toLong().coerceAtMost(dur - 20_000L) else 0L
    }

    var snippetPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var stopJob by remember { mutableStateOf<Job?>(null) }

    fun stopSnippet() {
        stopJob?.cancel()
        stopJob = null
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
            if (snippetStartMs > 0L && snippetStartMs < mp.duration) {
                mp.seekTo(snippetStartMs.toInt())
            }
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
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 104.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Guess the Song",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Streak: $streak · Best: $bestStreak",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                }
                FilledTonalButton(onClick = { multipleChoiceMode = !multipleChoiceMode }) {
                    Text(if (multipleChoiceMode) "4-Choice" else "Search Mode")
                }
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = {
                    stopSnippet()
                    onClose()
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Spacer(Modifier.height(16.dp))

            if (targetTrack == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Download or scan local songs first to play Guess the Song!",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant
                    )
                }
                return@Column
            }

            val unlockedMs = SNIPPET_STAGES_MS[stageIndex]
            val unlockedSec = (unlockedMs / 1000L).toInt()

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (status != GuessRoundStatus.PLAYING) {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(16.dp))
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
                                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(44.dp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (status == GuessRoundStatus.WON) "Correct in ${unlockedSec}s!" else "Answer Revealed",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (status == GuessRoundStatus.WON) colors.primary else colors.error,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = targetTrack.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = targetTrack.artist.ifBlank { "Unknown Artist" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = {
                                stopSnippet()
                                onPlayFullTrack(targetTrack)
                                onClose()
                            }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Play Full")
                            }
                            Button(onClick = { nextRound() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Next Song")
                            }
                        }
                    } else {
                        Text(
                            text = "Clip unlocked: ${unlockedSec}s / 15s",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (stageIndex + 1).toFloat() / SNIPPET_STAGES_MS.size.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = {
                                    if (isPlayingSnippet) stopSnippet() else playSnippet(unlockedMs)
                                }
                            ) {
                                Icon(
                                    imageVector = if (isPlayingSnippet) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPlayingSnippet) "Stop" else "Play ${unlockedSec}s")
                            }
                            if (stageIndex < SNIPPET_STAGES_MS.lastIndex) {
                                val nextSec = (SNIPPET_STAGES_MS[stageIndex + 1] / 1000L).toInt()
                                FilledTonalButton(onClick = {
                                    stageIndex++
                                    playSnippet(SNIPPET_STAGES_MS[stageIndex])
                                }) {
                                    Text("+ ${nextSec}s")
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
                                Spacer(Modifier.width(4.dp))
                                Text("Give Up")
                            }
                        }
                    }
                }
            }

            if (wrongGuesses.isNotEmpty() && status == GuessRoundStatus.PLAYING) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Missed: ${wrongGuesses.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(14.dp))

            if (status == GuessRoundStatus.PLAYING) {
                if (multipleChoiceMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        choices.forEach { option ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainer,
                                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { submitGuess(option) }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    Text(option.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(option.artist.ifBlank { "Unknown Artist" }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = guessQuery,
                        onValueChange = { guessQuery = it },
                        placeholder = { Text("Search title or artist…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    val suggestions = remember(guessQuery, playablePool) {
                        val q = guessQuery.trim().lowercase()
                        if (q.length < 2) emptyList()
                        else playablePool.filter {
                            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
                        }.take(12)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(suggestions, key = { it.id }) { candidate ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { submitGuess(candidate) }
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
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
