package com.luc4n3x.levyra.ui.game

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
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.luc4n3x.levyra.domain.Track

private val LYRIC_REVEAL_STAGES = listOf(1, 2, 4, 6)

private enum class LyricsRoundStatus { LOADING, PLAYING, WON, GAVE_UP, EMPTY }

@Composable
internal fun GuessTheLyricsOverlay(
    libraryTracks: List<Track>,
    fetchLyricsLines: suspend (Track) -> List<String>,
    onPlayFullTrack: (Track) -> Unit,
    onClose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val pool = remember(libraryTracks) {
        libraryTracks.filter { it.title.isNotBlank() && it.artist.isNotBlank() }
            .distinctBy { "${it.artist.trim().lowercase()}|${it.title.trim().lowercase()}" }
    }

    var roundIndex by remember { mutableIntStateOf(0) }
    var stageIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(LyricsRoundStatus.LOADING) }
    var multipleChoiceMode by remember { mutableStateOf(false) }
    var guessQuery by remember { mutableStateOf("") }
    var wrongGuesses by remember { mutableStateOf<List<String>>(emptyList()) }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }
    var targetTrack by remember { mutableStateOf<Track?>(null) }
    var snippetLines by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(roundIndex, pool) {
        if (pool.isEmpty()) {
            status = LyricsRoundStatus.EMPTY
            return@LaunchedEffect
        }
        status = LyricsRoundStatus.LOADING
        stageIndex = 0
        guessQuery = ""
        wrongGuesses = emptyList()
        targetTrack = null
        snippetLines = emptyList()

        val candidates = pool.shuffled().take(10)
        var picked: Pair<Track, List<String>>? = null
        for (candidate in candidates) {
            val rawLines = try {
                fetchLyricsLines(candidate)
            } catch (_: Exception) {
                emptyList()
            }
            val clean = rawLines
                .map { it.trim() }
                .filter { line ->
                    line.length >= 6 &&
                        !line.startsWith("[") &&
                        !line.equals("♪", ignoreCase = true) &&
                        !line.contains("instrumental", ignoreCase = true)
                }
            if (clean.size >= 4) {
                val maxStart = (clean.size - 6).coerceAtLeast(0)
                val titleLower = candidate.title.trim().lowercase()
                val preferredStart = (0..maxStart).shuffled().firstOrNull { idx ->
                    titleLower.length < 4 || !clean[idx].lowercase().contains(titleLower)
                } ?: (0..maxStart).random()
                val window = clean.drop(preferredStart).take(6)
                picked = candidate to window
                break
            }
        }
        if (picked != null) {
            targetTrack = picked.first
            snippetLines = picked.second
            status = LyricsRoundStatus.PLAYING
        } else {
            status = LyricsRoundStatus.EMPTY
        }
    }

    val choices = remember(pool, targetTrack) {
        val t = targetTrack ?: return@remember emptyList()
        val distractors = pool.filter { it.id != t.id }.shuffled().take(3)
        (distractors + t).shuffled()
    }

    fun submitGuess(candidate: Track) {
        val target = targetTrack ?: return
        if (status != LyricsRoundStatus.PLAYING) return
        val matched = candidate.id == target.id ||
            (candidate.title.equals(target.title, ignoreCase = true) &&
                candidate.artist.equals(target.artist, ignoreCase = true))
        if (matched) {
            status = LyricsRoundStatus.WON
            streak++
            if (streak > bestStreak) bestStreak = streak
        } else {
            wrongGuesses = wrongGuesses + "${candidate.artist} - ${candidate.title}"
            guessQuery = ""
            if (stageIndex < LYRIC_REVEAL_STAGES.lastIndex) stageIndex++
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
                        text = "Guess the Lyrics",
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
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Spacer(Modifier.height(16.dp))

            when (status) {
                LyricsRoundStatus.LOADING -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text("Finding lyrics from your library…", color = colors.onSurfaceVariant)
                        }
                    }
                }
                LyricsRoundStatus.EMPTY -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("No lyrics found for sampled library tracks.", color = colors.onSurfaceVariant)
                            Button(onClick = { roundIndex++ }) { Text("Try Another Song") }
                        }
                    }
                }
                LyricsRoundStatus.WON, LyricsRoundStatus.GAVE_UP -> {
                    val target = targetTrack ?: return@Column
                    val revealedCount = LYRIC_REVEAL_STAGES[stageIndex].coerceAtMost(snippetLines.size)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(112.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                if (target.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = target.thumbnailUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(40.dp))
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (status == LyricsRoundStatus.WON) "Correct in $revealedCount line(s)!" else "Answer Revealed",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (status == LyricsRoundStatus.WON) colors.primary else colors.error,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(target.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(target.artist, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { onPlayFullTrack(target); onClose() }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play Full")
                                }
                                Button(onClick = { roundIndex++ }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Next Song")
                                }
                            }
                        }
                    }
                }
                LyricsRoundStatus.PLAYING -> {
                    val revealedCount = LYRIC_REVEAL_STAGES[stageIndex].coerceAtMost(snippetLines.size)
                    val shownLines = snippetLines.take(revealedCount)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.FormatQuote, contentDescription = null, tint = colors.primary)
                                Text(
                                    text = "Lines revealed: $revealedCount / ${snippetLines.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (stageIndex + 1).toFloat() / LYRIC_REVEAL_STAGES.size.toFloat() },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                                shownLines.forEach { line ->
                                    Text(
                                        text = "“$line”",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        fontStyle = FontStyle.Italic,
                                        color = colors.onSurface
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (stageIndex < LYRIC_REVEAL_STAGES.lastIndex && revealedCount < snippetLines.size) {
                                    val nextLines = LYRIC_REVEAL_STAGES[stageIndex + 1].coerceAtMost(snippetLines.size)
                                    FilledTonalButton(onClick = { stageIndex++ }) {
                                        Text("Show $nextLines lines")
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        streak = 0
                                        status = LyricsRoundStatus.GAVE_UP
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

                    if (wrongGuesses.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Missed: ${wrongGuesses.joinToString(" · ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    if (multipleChoiceMode) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            choices.forEach { option ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainer,
                                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { submitGuess(option) }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                        Text(option.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(option.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        val suggestions = remember(guessQuery, pool) {
                            val q = guessQuery.trim().lowercase()
                            if (q.length < 2) emptyList()
                            else pool.filter {
                                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
                            }.take(10)
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(suggestions, key = { it.id }) { candidate ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { submitGuess(candidate) }
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                        Text(candidate.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(candidate.artist, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
