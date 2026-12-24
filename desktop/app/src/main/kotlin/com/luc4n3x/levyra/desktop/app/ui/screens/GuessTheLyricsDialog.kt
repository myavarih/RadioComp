package com.luc4n3x.levyra.desktop.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.luc4n3x.levyra.desktop.app.ui.components.Artwork
import com.luc4n3x.levyra.desktop.core.model.Track

private val DESKTOP_LYRIC_STAGES = listOf(1, 2, 4, 6)

private enum class DesktopLyricsGameStatus { LOADING, PLAYING, WON, GAVE_UP, EMPTY }

@Composable
internal fun GuessTheLyricsDialog(
    libraryTracks: List<Track>,
    fetchLyricsLines: suspend (Track) -> List<String>,
    onPlayFull: (Track) -> Unit,
    onDismiss: () -> Unit
) {
    val pool = remember(libraryTracks) {
        libraryTracks.filter { it.title.isNotBlank() && it.artist.isNotBlank() }
            .distinctBy { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }
    }
    var roundIndex by remember { mutableIntStateOf(0) }
    var stageIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(DesktopLyricsGameStatus.LOADING) }
    var multipleChoice by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<Track?>(null) }
    var snippetLines by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(roundIndex, pool) {
        if (pool.isEmpty()) {
            status = DesktopLyricsGameStatus.EMPTY
            return@LaunchedEffect
        }
        status = DesktopLyricsGameStatus.LOADING
        stageIndex = 0
        query = ""
        target = null
        snippetLines = emptyList()
        var picked: Pair<Track, List<String>>? = null
        for (candidate in pool.shuffled().take(10)) {
            val raw = try {
                fetchLyricsLines(candidate)
            } catch (_: Exception) {
                emptyList()
            }
            val clean = raw.map { it.trim() }.filter { it.length >= 6 && !it.startsWith("[") }
            if (clean.size >= 4) {
                val maxStart = (clean.size - 6).coerceAtLeast(0)
                val start = (0..maxStart).random()
                picked = candidate to clean.drop(start).take(6)
                break
            }
        }
        if (picked != null) {
            target = picked.first
            snippetLines = picked.second
            status = DesktopLyricsGameStatus.PLAYING
        } else {
            status = DesktopLyricsGameStatus.EMPTY
        }
    }

    val choices = remember(pool, target) {
        val song = target ?: return@remember emptyList()
        (pool.filter { it.id != song.id }.shuffled().take(3) + song).shuffled()
    }

    fun submit(candidate: Track) {
        val song = target ?: return
        if (status != DesktopLyricsGameStatus.PLAYING) return
        val matched = candidate.id == song.id ||
            (candidate.title.equals(song.title, ignoreCase = true) &&
                candidate.artist.equals(song.artist, ignoreCase = true))
        if (matched) {
            status = DesktopLyricsGameStatus.WON
            streak++
            if (streak > bestStreak) bestStreak = streak
        } else {
            query = ""
            if (stageIndex < DESKTOP_LYRIC_STAGES.lastIndex) stageIndex++
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.width(540.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Guess the Lyrics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Streak: $streak · Best: $bestStreak", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { multipleChoice = !multipleChoice }) {
                            Text(if (multipleChoice) "4-Choice" else "Search Mode")
                        }
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                }

                when (status) {
                    DesktopLyricsGameStatus.LOADING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text("Finding lyrics from your library…")
                    }
                    DesktopLyricsGameStatus.EMPTY -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("No lyrics found for sampled library tracks.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = { roundIndex++ }) { Text("Try Another Song") }
                    }
                    DesktopLyricsGameStatus.WON, DesktopLyricsGameStatus.GAVE_UP -> {
                        val song = target ?: return@Column
                        val revealed = DESKTOP_LYRIC_STAGES[stageIndex].coerceAtMost(snippetLines.size)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Artwork(url = song.artworkUrl, modifier = Modifier.size(72.dp), cornerRadius = 12.dp, iconSize = 28.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (status == DesktopLyricsGameStatus.WON) "Correct in $revealed line(s)!" else "Answer Revealed",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (status == DesktopLyricsGameStatus.WON) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                )
                                Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { onPlayFull(song); onDismiss() }) { Text("Play Full") }
                            Button(onClick = { roundIndex++ }) { Text("Next Song") }
                        }
                    }
                    DesktopLyricsGameStatus.PLAYING -> {
                        val revealed = DESKTOP_LYRIC_STAGES[stageIndex].coerceAtMost(snippetLines.size)
                        Text("Lines revealed: $revealed / ${snippetLines.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(
                            progress = { (stageIndex + 1).toFloat() / DESKTOP_LYRIC_STAGES.size.toFloat() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            snippetLines.take(revealed).forEach { line ->
                                Text("“$line”", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (stageIndex < DESKTOP_LYRIC_STAGES.lastIndex && revealed < snippetLines.size) {
                                val next = DESKTOP_LYRIC_STAGES[stageIndex + 1].coerceAtMost(snippetLines.size)
                                FilledTonalButton(onClick = { stageIndex++ }) { Text("Show $next lines") }
                            }
                            TextButton(onClick = {
                                streak = 0
                                status = DesktopLyricsGameStatus.GAVE_UP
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
                            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
