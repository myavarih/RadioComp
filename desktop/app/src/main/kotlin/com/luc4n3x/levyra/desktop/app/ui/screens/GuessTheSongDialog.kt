package com.luc4n3x.levyra.desktop.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.core.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val DESKTOP_SNIPPET_STAGES_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L)

private enum class DesktopGuessStatus { PLAYING, WON, GAVE_UP }

@Composable
internal fun GuessTheSongDialog(
    libraryTracks: List<Track>,
    onPlaySnippet: (Track, Long) -> Unit,
    onStopSnippet: () -> Unit,
    onPlayFull: (Track) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val pool = remember(libraryTracks) {
        libraryTracks.filter { it.title.isNotBlank() }
            .distinctBy { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }
    }
    var roundIndex by remember { mutableIntStateOf(0) }
    var stageIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(DesktopGuessStatus.PLAYING) }
    var multipleChoice by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }
    var snippetJob by remember { mutableStateOf<Job?>(null) }

    val target = remember(pool, roundIndex) { if (pool.isEmpty()) null else pool.random() }
    val choices = remember(pool, target) {
        if (target == null) emptyList()
        else (pool.filter { it.id != target.id }.shuffled().take(3) + target).shuffled()
    }

    fun triggerSnippet(durationMs: Long) {
        val song = target ?: return
        snippetJob?.cancel()
        val startMs = if (song.durationMs > 40_000L) (song.durationMs * 0.25f).toLong() else 0L
        onPlaySnippet(song, startMs)
        snippetJob = scope.launch {
            delay(durationMs + 450L)
            onStopSnippet()
        }
    }

    fun submit(candidate: Track) {
        val song = target ?: return
        if (status != DesktopGuessStatus.PLAYING) return
        val matched = candidate.id == song.id ||
            (candidate.title.equals(song.title, ignoreCase = true) &&
                candidate.artist.equals(song.artist, ignoreCase = true))
        if (matched) {
            snippetJob?.cancel()
            onStopSnippet()
            status = DesktopGuessStatus.WON
            streak++
            if (streak > bestStreak) bestStreak = streak
        } else {
            query = ""
            if (stageIndex < DESKTOP_SNIPPET_STAGES_MS.lastIndex) stageIndex++
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            snippetJob?.cancel()
            onStopSnippet()
        }
    }

    Dialog(onDismissRequest = {
        snippetJob?.cancel()
        onStopSnippet()
        onDismiss()
    }) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.width(520.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Guess the Song", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Streak: $streak · Best: $bestStreak", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { multipleChoice = !multipleChoice }) {
                            Text(if (multipleChoice) "4-Choice" else "Search Mode")
                        }
                        TextButton(onClick = {
                            snippetJob?.cancel()
                            onStopSnippet()
                            onDismiss()
                        }) { Text("Close") }
                    }
                }

                if (target == null) {
                    Text("Add local or downloaded songs to your library to play!", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val unlockedMs = DESKTOP_SNIPPET_STAGES_MS[stageIndex]
                    val unlockedSec = (unlockedMs / 1000L).toInt()
                    if (status != DesktopGuessStatus.PLAYING) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Artwork(url = target.artworkUrl, modifier = Modifier.size(72.dp), cornerRadius = 12.dp, iconSize = 28.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (status == DesktopGuessStatus.WON) "Correct in ${unlockedSec}s!" else "Answer Revealed",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (status == DesktopGuessStatus.WON) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Text(target.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(target.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { onPlayFull(target); onDismiss() }) { Text("Play Full") }
                            Button(onClick = {
                                stageIndex = 0
                                status = DesktopGuessStatus.PLAYING
                                query = ""
                                roundIndex++
                            }) { Text("Next Song") }
                        }
                    } else {
                        Text("Clip unlocked: ${unlockedSec}s / 15s", style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(
                            progress = { (stageIndex + 1).toFloat() / DESKTOP_SNIPPET_STAGES_MS.size.toFloat() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { triggerSnippet(unlockedMs) }) { Text("Play ${unlockedSec}s") }
                            if (stageIndex < DESKTOP_SNIPPET_STAGES_MS.lastIndex) {
                                val nextSec = (DESKTOP_SNIPPET_STAGES_MS[stageIndex + 1] / 1000L).toInt()
                                FilledTonalButton(onClick = {
                                    stageIndex++
                                    triggerSnippet(DESKTOP_SNIPPET_STAGES_MS[stageIndex])
                                }) { Text("+ ${nextSec}s") }
                            }
                            TextButton(onClick = {
                                snippetJob?.cancel()
                                onStopSnippet()
                                streak = 0
                                status = DesktopGuessStatus.GAVE_UP
                            }) { Text("Give Up", color = MaterialTheme.colorScheme.error) }
                        }
                        if (multipleChoice) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                choices.forEach { option ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { submit(option) }
                                    ) {
                                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                            Text(option.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(option.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("Search song title or artist…") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val suggestions = remember(query, pool) {
                                val q = query.trim().lowercase()
                                if (q.length < 2) emptyList()
                                else pool.filter { it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) }.take(8)
                            }
                            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(suggestions, key = { it.id }) { candidate ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { submit(candidate) }
                                    ) {
                                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                            Text(candidate.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(candidate.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
