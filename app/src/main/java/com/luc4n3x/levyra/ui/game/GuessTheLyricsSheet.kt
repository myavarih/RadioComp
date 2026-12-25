package com.luc4n3x.levyra.ui.game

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
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.LocalFireDepartment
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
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
            val window = selectLyricsGameExcerpt(rawLines, candidate.title, windowSize = 6)
            if (window.size >= 4) {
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
                        text = "Guess the Lyrics",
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
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Spacer(Modifier.height(if (imeVisible) 10.dp else 14.dp))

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
                            Text(
                                text = "No lyrics found for sampled library tracks.",
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = { roundIndex++ }, shape = RoundedCornerShape(14.dp)) {
                                Text("Try Another Song")
                            }
                        }
                    }
                }
                LyricsRoundStatus.WON, LyricsRoundStatus.GAVE_UP -> {
                    val target = targetTrack ?: return@Column
                    val revealedCount = LYRIC_REVEAL_STAGES[stageIndex].coerceAtMost(snippetLines.size)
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
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(124.dp)
                                    .clip(RoundedCornerShape(20.dp))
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
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(44.dp))
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Surface(
                                shape = CircleShape,
                                color = if (status == LyricsRoundStatus.WON) colors.primaryContainer else colors.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (status == LyricsRoundStatus.WON) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                    Text(
                                        text = if (status == LyricsRoundStatus.WON) "Solved in $revealedCount line(s)!" else "Answer Revealed",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (status == LyricsRoundStatus.WON) colors.onPrimaryContainer else colors.onErrorContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = target.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = target.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { onPlayFullTrack(target); onClose() },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Play Full")
                                }
                                Button(
                                    onClick = { roundIndex++ },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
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
                    val lyricsBoxMaxHeight = when {
                        !multipleChoiceMode && imeVisible -> 104.dp
                        !multipleChoiceMode && guessQuery.isNotBlank() -> 132.dp
                        else -> 196.dp
                    }
                    val cardBrush = Brush.linearGradient(
                        listOf(
                            colors.surfaceContainerHigh,
                            colors.primaryContainer.copy(alpha = 0.2f)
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
                                .padding(horizontal = 16.dp, vertical = if (imeVisible) 10.dp else 16.dp),
                            verticalArrangement = Arrangement.spacedBy(if (imeVisible) 8.dp else 10.dp)
                        ) {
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
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.FormatQuote,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "$revealedCount / ${snippetLines.size} lines",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onSurface
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    LYRIC_REVEAL_STAGES.forEachIndexed { idx, count ->
                                        val unlocked = idx <= stageIndex
                                        val active = idx == stageIndex
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = when {
                                                active -> colors.primary
                                                unlocked -> colors.primaryContainer
                                                else -> colors.surfaceContainerHighest
                                            }
                                        ) {
                                            Text(
                                                text = "$count",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                color = when {
                                                    active -> colors.onPrimary
                                                    unlocked -> colors.onPrimaryContainer
                                                    else -> colors.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = lyricsBoxMaxHeight)
                                    .verticalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height((shownLines.size * 26).coerceAtLeast(32).dp)
                                        .clip(CircleShape)
                                        .background(colors.primary.copy(alpha = 0.7f))
                                )
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    shownLines.forEach { line ->
                                        Text(
                                            text = "“$line”",
                                            style = if (imeVisible) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            fontStyle = FontStyle.Italic,
                                            color = colors.onSurface
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (stageIndex < LYRIC_REVEAL_STAGES.lastIndex && revealedCount < snippetLines.size) {
                                    val nextLines = LYRIC_REVEAL_STAGES[stageIndex + 1].coerceAtMost(snippetLines.size)
                                    FilledTonalButton(
                                        onClick = { stageIndex++ },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Show $nextLines lines")
                                    }
                                }
                                Spacer(Modifier.weight(1f))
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
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Missed: ${wrongGuesses.joinToString(" · ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.height(10.dp))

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
                                            Text(option.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                        val suggestions = remember(guessQuery, pool) {
                            filterAndRankGameTracks(pool, guessQuery, limit = 15)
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
    }
}
