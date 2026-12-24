package com.luc4n3x.levyra.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.luc4n3x.levyra.data.TrackRatingsStore
import com.luc4n3x.levyra.data.local.LevyraDatabase
import com.luc4n3x.levyra.data.local.LocalMediaEntity
import com.luc4n3x.levyra.domain.Track
import com.luc4n3x.levyra.ui.components.ArtistPickerDialog
import com.luc4n3x.levyra.ui.components.LevyraUtilityBackdrop
import com.luc4n3x.levyra.ui.components.LevyraUtilitySeed
import com.luc4n3x.levyra.ui.components.splitTrackArtists
import com.luc4n3x.levyra.ui.theme.LevyraInk
import com.luc4n3x.levyra.ui.theme.LevyraIsDefaultSkin
import com.luc4n3x.levyra.ui.theme.LevyraIsPureBlack
import java.util.Locale
import kotlinx.coroutines.launch

private const val TRACKS_PREFS = "levyra_tracks_tab_prefs"
private const val KEY_VIEW_MODE = "view_mode"
private const val KEY_SORT_MODE = "sort_mode"

internal enum class TracksViewMode(val label: String, val columns: Int) {
    List("List", 1),
    Grid2("Grid · 2 columns", 2),
    Grid3("Grid · 3 columns", 3),
    Grid4("Grid · 4 columns", 4)
}

internal enum class TracksSortMode(val label: String, val chipLabel: String) {
    DateAddedDesc("Date Added (Newest)", "Recent"),
    MostPlayed("Most Played", "Most Played"),
    HighestRated("Highest Rated (5★)", "Top Rated"),
    TitleAsc("Title (A → Z)", "A–Z"),
    TitleDesc("Title (Z → A)", "Z–A"),
    ArtistAsc("Artist (A → Z)", "Artist"),
    AlbumAsc("Album (A → Z)", "Album"),
    BitrateDesc("Quality / Bitrate", "Quality"),
    DateAddedAsc("Date Added (Oldest)", "Oldest"),
    DurationDesc("Duration (Longest)", "Longest"),
    DurationAsc("Duration (Shortest)", "Shortest"),
    YearDesc("Year (Newest)", "Year"),
    Random("Random", "Random")
}

private val QUICK_SORT_MODES = listOf(
    TracksSortMode.DateAddedDesc,
    TracksSortMode.MostPlayed,
    TracksSortMode.HighestRated,
    TracksSortMode.TitleAsc,
    TracksSortMode.ArtistAsc,
    TracksSortMode.AlbumAsc,
    TracksSortMode.BitrateDesc
)

internal enum class TracksFilterMode(val label: String) {
    All("All"),
    TopRated("4–5★"),
    Unplayed("Unplayed"),
    HighQuality("HQ / Lossless")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun TracksTabScreen(
    localSongs: List<Track>,
    mediaByUri: Map<String, LocalMediaEntity>,
    currentTrackId: String?,
    bottomInset: Dp,
    onPlayTracks: (List<Track>, Track) -> Unit,
    onPlayNext: (Track) -> Unit = {},
    onEnqueue: (Track) -> Unit = {},
    onTrackActions: (Track) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onSyncRatingFavorite: (Track, Int) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences(TRACKS_PREFS, Context.MODE_PRIVATE) }
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()

    LaunchedEffect(context) {
        TrackRatingsStore.loadSync(context)
    }

    val ratings by TrackRatingsStore.ratingsFlow.collectAsState()
    val fiveStarMode by TrackRatingsStore.fiveStarModeFlow.collectAsState()

    val playCountRows by remember(context) {
        LevyraDatabase.get(context).listenLifetimeDao().observeTrackPlayCounts()
    }.collectAsState(initial = emptyList())

    val playCountByKey = remember(playCountRows) {
        val map = HashMap<String, Int>(playCountRows.size * 2)
        playCountRows.forEach { row ->
            if (row.trackKey.isNotBlank()) {
                map[row.trackKey] = maxOf(map[row.trackKey] ?: 0, row.countedPlays)
            }
            val norm = TrackRatingsStore.ratingKey(row.artist, row.title)
            if (norm.length > 1) {
                map[norm] = maxOf(map[norm] ?: 0, row.countedPlays)
            }
        }
        map
    }

    fun playCountOf(track: Track): Int {
        val byId = playCountByKey[track.id] ?: 0
        val byMeta = playCountByKey[TrackRatingsStore.ratingKey(track)] ?: 0
        return maxOf(byId, byMeta)
    }

    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(TracksFilterMode.All) }
    var selectedTrackIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDeleteTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var scrubberActiveLabel by remember { mutableStateOf<String?>(null) }
    var viewMode by remember {
        mutableStateOf(
            TracksViewMode.entries.firstOrNull { it.name == prefs.getString(KEY_VIEW_MODE, null) }
                ?: TracksViewMode.List
        )
    }
    var sortMode by remember {
        mutableStateOf(
            TracksSortMode.entries.firstOrNull { it.name == prefs.getString(KEY_SORT_MODE, null) }
                ?: TracksSortMode.DateAddedDesc
        )
    }
    var randomSeed by remember { mutableIntStateOf(1) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var viewMenuOpen by remember { mutableStateOf(false) }
    var ratingsMenuOpen by remember { mutableStateOf(false) }
    var artistPickerCandidates by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingDeleteTrack by remember { mutableStateOf<Track?>(null) }

    val deleteConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val deleted = pendingDeleteTrack
        pendingDeleteTrack = null
        if (result.resultCode == android.app.Activity.RESULT_OK && deleted != null) {
            com.luc4n3x.levyra.data.locallibrary.LocalLibraryRepository
                .get(context)
                .requestScan(com.luc4n3x.levyra.data.locallibrary.LocalScanMode.Quick, force = true)
            Toast.makeText(context, "Deleted \"${deleted.title}\" from device", Toast.LENGTH_SHORT).show()
        }
    }

    fun executeDeleteTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val mediaStoreUris = mutableListOf<android.net.Uri>()
        val directTargets = mutableListOf<Pair<Track, android.net.Uri>>()
        tracks.forEach { track ->
            val uri = runCatching { android.net.Uri.parse(track.streamUrl.trim()) }.getOrNull() ?: return@forEach
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
                uri.scheme.equals("content", ignoreCase = true) &&
                uri.authority == android.provider.MediaStore.AUTHORITY
            ) {
                mediaStoreUris += uri
            } else {
                directTargets += track to uri
            }
        }
        if (mediaStoreUris.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val req = runCatching {
                android.provider.MediaStore.createDeleteRequest(context.contentResolver, mediaStoreUris)
            }.getOrNull()
            if (req != null) {
                pendingDeleteTrack = tracks.first()
                deleteConsentLauncher.launch(
                    androidx.activity.result.IntentSenderRequest.Builder(req.intentSender).build()
                )
            }
        }
        if (directTargets.isNotEmpty()) {
            var deletedCount = 0
            directTargets.forEach { (_, uri) ->
                val ok = runCatching {
                    if (uri.scheme.equals("file", ignoreCase = true)) {
                        java.io.File(uri.path.orEmpty()).delete()
                    } else {
                        context.contentResolver.delete(uri, null, null) > 0
                    }
                }.getOrDefault(false)
                if (ok) deletedCount++
            }
            if (deletedCount > 0) {
                com.luc4n3x.levyra.data.locallibrary.LocalLibraryRepository
                    .get(context)
                    .requestScan(com.luc4n3x.levyra.data.locallibrary.LocalScanMode.Quick, force = true)
                val msg = if (deletedCount == 1) "Deleted \"${directTargets.first().first.title}\" from device"
                else "Deleted $deletedCount tracks from device"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } else if (mediaStoreUris.isEmpty()) {
                Toast.makeText(context, "Could not delete file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun requestDeleteFromDevice(track: Track) {
        val uri = runCatching { android.net.Uri.parse(track.streamUrl.trim()) }.getOrNull() ?: return
        val usesSystemDialog = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
            uri.scheme.equals("content", ignoreCase = true) &&
            uri.authority == android.provider.MediaStore.AUTHORITY
        if (usesSystemDialog) {
            executeDeleteTracks(listOf(track))
        } else {
            confirmDeleteTracks = listOf(track)
        }
    }

    val exportLibraryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val exported = com.luc4n3x.levyra.data.playlistexport.LibraryCatalogExportAndM3u.exportLibraryForAi(
                    tracks = localSongs,
                    ratings = ratings,
                    playCounts = playCountByKey,
                    mediaByUri = mediaByUri
                )
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(exported.toByteArray(Charsets.UTF_8))
                        }
                        true
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "Exported ${localSongs.size} tracks for Claude/AI" else "Could not export library",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val importM3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    Toast.makeText(context, "Could not read M3U file", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported Playlist"
                val result = com.luc4n3x.levyra.data.playlistexport.LibraryCatalogExportAndM3u.parseAndMatchM3uPlaylist(
                    content = text,
                    fallbackName = fallbackName,
                    libraryTracks = localSongs,
                    mediaByUri = mediaByUri
                )
                if (result.matchedTracks.isEmpty()) {
                    Toast.makeText(context, "No matching tracks found in M3U (${result.totalEntries} entries)", Toast.LENGTH_LONG).show()
                } else {
                    com.luc4n3x.levyra.data.PlaylistStore(context).createForStudio(
                        name = result.playlistName,
                        tracks = result.matchedTracks
                    )
                    Toast.makeText(
                        context,
                        "Imported \"${result.playlistName}\" (${result.matchedTracks.size}/${result.totalEntries} tracks)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    val powerampFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = TrackRatingsStore.importFromUri(context, uri, localSongs, mediaByUri)
                if (TrackRatingsStore.isFiveStarMode()) {
                    result.fourAndFiveStarTracks.forEach { onSyncRatingFavorite(it, TrackRatingsStore.ratingFor(it)) }
                }
                val summary = when {
                    result.importedCount > 0 && result.importedPlayCounts > 0 ->
                        "Imported ${result.importedCount} ratings & ${result.importedPlayCounts} play counts from ${result.sourceLabel}"
                    result.importedCount > 0 ->
                        "Imported ${result.importedCount} ratings from ${result.sourceLabel}"
                    result.importedPlayCounts > 0 ->
                        "Imported ${result.importedPlayCounts} play counts from ${result.sourceLabel}"
                    else -> "No ratings found in selected file"
                }
                Toast.makeText(context, summary, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openArtistForTrack(track: Track) {
        val artists = splitTrackArtists(track.artist)
        when {
            artists.isEmpty() -> Unit
            artists.size == 1 -> onOpenArtistByName(artists.first())
            else -> artistPickerCandidates = artists
        }
    }

    val filteredAndSorted = remember(
        localSongs, mediaByUri, searchQuery, filterMode, sortMode, randomSeed, ratings, playCountByKey
    ) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val byFilter = when (filterMode) {
            TracksFilterMode.All -> localSongs
            TracksFilterMode.TopRated -> localSongs.filter { (ratings[TrackRatingsStore.ratingKey(it)] ?: 0) >= 4 }
            TracksFilterMode.Unplayed -> localSongs.filter { playCountOf(it) == 0 }
            TracksFilterMode.HighQuality -> localSongs.filter { track ->
                val meta = mediaByUri[track.streamUrl]
                val mime = meta?.mimeType.orEmpty().lowercase(Locale.ROOT)
                val name = meta?.displayName.orEmpty().lowercase(Locale.ROOT)
                (meta?.bitrate ?: 0) >= 300_000 ||
                    mime.contains("flac") || mime.contains("wav") || mime.contains("alac") ||
                    name.endsWith(".flac") || name.endsWith(".wav") || name.endsWith(".alac")
            }
        }
        val filtered = if (q.isEmpty()) {
            byFilter
        } else {
            val tokens = q.split(Regex("\\s+")).filter(String::isNotBlank)
            byFilter.filter { track ->
                val meta = mediaByUri[track.streamUrl]
                val haystack = buildString {
                    append(track.title).append(' ')
                    append(track.artist).append(' ')
                    append(track.album).append(' ')
                    append(track.albumArtist).append(' ')
                    append(track.year).append(' ')
                    if (meta != null) {
                        append(meta.genre).append(' ')
                        append(meta.relativePath).append(' ')
                        append(meta.displayName).append(' ')
                    }
                }.lowercase(Locale.ROOT)
                tokens.all { token -> haystack.contains(token) }
            }
        }

        when (sortMode) {
            TracksSortMode.TitleAsc -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
            TracksSortMode.TitleDesc -> filtered.sortedByDescending { it.title.lowercase(Locale.ROOT) }
            TracksSortMode.ArtistAsc -> filtered.sortedWith(
                compareBy<Track> { it.artist.lowercase(Locale.ROOT) }.thenBy { it.title.lowercase(Locale.ROOT) }
            )
            TracksSortMode.AlbumAsc -> filtered.sortedWith(
                compareBy<Track> { it.album.lowercase(Locale.ROOT) }.thenBy { it.title.lowercase(Locale.ROOT) }
            )
            TracksSortMode.DateAddedDesc -> filtered.sortedByDescending { mediaByUri[it.streamUrl]?.dateAddedMs ?: 0L }
            TracksSortMode.DateAddedAsc -> filtered.sortedBy { mediaByUri[it.streamUrl]?.dateAddedMs ?: 0L }
            TracksSortMode.MostPlayed -> filtered.sortedWith(
                compareByDescending<Track> { playCountOf(it) }.thenBy { it.title.lowercase(Locale.ROOT) }
            )
            TracksSortMode.HighestRated -> filtered.sortedWith(
                compareByDescending<Track> { ratings[TrackRatingsStore.ratingKey(it)] ?: 0 }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            TracksSortMode.DurationDesc -> filtered.sortedByDescending { it.durationMs }
            TracksSortMode.DurationAsc -> filtered.sortedBy { it.durationMs }
            TracksSortMode.YearDesc -> filtered.sortedByDescending { it.year.toIntOrNull() ?: 0 }
            TracksSortMode.BitrateDesc -> filtered.sortedByDescending { mediaByUri[it.streamUrl]?.bitrate ?: 0 }
            TracksSortMode.Random -> filtered.shuffled(kotlin.random.Random(randomSeed))
        }
    }

    val totalDurationLabel = remember(filteredAndSorted) {
        val totalMs = filteredAndSorted.sumOf { it.durationMs.coerceAtLeast(0L) }
        val totalMin = totalMs / 60_000L
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        when {
            hours > 0 -> "${hours}h ${mins}m"
            mins > 0 -> "${mins}m"
            else -> ""
        }
    }

    if (confirmDeleteTracks.isNotEmpty()) {
        val targets = confirmDeleteTracks
        val title = if (targets.size == 1) "Delete \"${targets.first().title}\"?" else "Delete ${targets.size} tracks?"
        AlertDialog(
            onDismissRequest = { confirmDeleteTracks = emptyList() },
            title = { Text(title) },
            text = { Text("This will permanently delete the audio file(s) from your device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteTracks = emptyList()
                    selectedTrackIds = emptySet()
                    executeDeleteTracks(targets)
                }) {
                    Text("Delete", color = colors.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteTracks = emptyList() }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (artistPickerCandidates.isNotEmpty()) {
        ArtistPickerDialog(
            artists = artistPickerCandidates,
            onSelect = onOpenArtistByName,
            onDismiss = { artistPickerCandidates = emptyList() }
        )
    }

    Surface(color = LevyraInk, modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (LevyraIsDefaultSkin && !LevyraIsPureBlack) {
                LevyraUtilityBackdrop(accent = LevyraUtilitySeed, strength = 0.45f)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                if (selectedTrackIds.isNotEmpty()) {
                    val selectedTracks = filteredAndSorted.filter { it.id in selectedTrackIds }
                    Surface(
                        color = colors.primaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { selectedTrackIds = emptySet() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear selection", tint = colors.onPrimaryContainer)
                            }
                            Text(
                                text = "${selectedTracks.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                selectedTrackIds = if (selectedTrackIds.size == filteredAndSorted.size) {
                                    emptySet()
                                } else {
                                    filteredAndSorted.map { it.id }.toSet()
                                }
                            }) {
                                Icon(Icons.Rounded.SelectAll, contentDescription = "Select all", tint = colors.onPrimaryContainer)
                            }
                            IconButton(onClick = {
                                selectedTracks.asReversed().forEach(onPlayNext)
                                Toast.makeText(context, "Playing ${selectedTracks.size} next", Toast.LENGTH_SHORT).show()
                                selectedTrackIds = emptySet()
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "Play next", tint = colors.onPrimaryContainer)
                            }
                            IconButton(onClick = {
                                selectedTracks.forEach(onEnqueue)
                                Toast.makeText(context, "Added ${selectedTracks.size} to queue", Toast.LENGTH_SHORT).show()
                                selectedTrackIds = emptySet()
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Add to queue", tint = colors.onPrimaryContainer)
                            }
                            IconButton(onClick = {
                                confirmDeleteTracks = selectedTracks
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete selected", tint = colors.error)
                            }
                        }
                    }
                } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tracks",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh
                    ) {
                        val countText = if (searchQuery.isBlank() && filterMode == TracksFilterMode.All) {
                            "${localSongs.size}"
                        } else {
                            "${filteredAndSorted.size}/${localSongs.size}"
                        }
                        Text(
                            text = if (totalDurationLabel.isNotBlank()) "$countText · $totalDurationLabel" else countText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))

                    // Accent Shuffle Pill
                    Surface(
                        shape = CircleShape,
                        color = colors.primary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = filteredAndSorted.isNotEmpty()) {
                                val shuffled = filteredAndSorted.shuffled()
                                onPlayTracks(shuffled, shuffled.first())
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = "Shuffle all",
                                tint = colors.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Shuffle",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimary
                            )
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // View mode button (List / Grid 2 / 3 / 4)
                    Box {
                        Surface(
                            shape = CircleShape,
                            color = colors.surfaceContainerHigh,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { viewMenuOpen = true }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (viewMode == TracksViewMode.List) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                    contentDescription = "View mode",
                                    tint = colors.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        DropdownMenu(expanded = viewMenuOpen, onDismissRequest = { viewMenuOpen = false }) {
                            TracksViewMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = mode.label,
                                            fontWeight = if (mode == viewMode) FontWeight.Bold else FontWeight.Normal,
                                            color = if (mode == viewMode) colors.primary else colors.onSurface
                                        )
                                    },
                                    onClick = {
                                        viewMode = mode
                                        prefs.edit().putString(KEY_VIEW_MODE, mode.name).apply()
                                        viewMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(6.dp))

                    // 5-Star Ratings & Poweramp import menu
                    Box {
                        Surface(
                            shape = CircleShape,
                            color = if (fiveStarMode) Color(0xFFFFC107).copy(alpha = 0.18f) else colors.surfaceContainerHigh,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { ratingsMenuOpen = true }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (fiveStarMode) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "Ratings & Poweramp Import",
                                    tint = if (fiveStarMode) Color(0xFFFFC107) else colors.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        DropdownMenu(expanded = ratingsMenuOpen, onDismissRequest = { ratingsMenuOpen = false }) {
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("5-Star Favorites Mode", fontWeight = FontWeight.Medium)
                                            Text(
                                                "4★ & 5★ songs become Favorites",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Switch(
                                            checked = fiveStarMode,
                                            onCheckedChange = { enabled ->
                                                TrackRatingsStore.setFiveStarMode(context, enabled)
                                                if (enabled) {
                                                    localSongs.forEach { song ->
                                                        val r = TrackRatingsStore.ratingFor(song)
                                                        if (r >= 4) onSyncRatingFavorite(song, r)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                },
                                onClick = {
                                    val next = !fiveStarMode
                                    TrackRatingsStore.setFiveStarMode(context, next)
                                    if (next) {
                                        localSongs.forEach { song ->
                                            val r = TrackRatingsStore.ratingFor(song)
                                            if (r >= 4) onSyncRatingFavorite(song, r)
                                        }
                                    }
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Import Poweramp Ratings (.poweramp-backup / .m3u8)") },
                                onClick = {
                                    ratingsMenuOpen = false
                                    powerampFilePicker.launch(arrayOf("*/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Scan Embedded File Ratings (POPM / RATING)") },
                                onClick = {
                                    ratingsMenuOpen = false
                                    scope.launch {
                                        val res = TrackRatingsStore.scanEmbeddedLocalRatings(context, localSongs)
                                        if (TrackRatingsStore.isFiveStarMode()) {
                                            res.fourAndFiveStarTracks.forEach { onSyncRatingFavorite(it, TrackRatingsStore.ratingFor(it)) }
                                        }
                                        Toast.makeText(
                                            context,
                                            if (res.importedCount > 0) "Found ${res.importedCount} embedded ratings"
                                            else "No embedded POPM/RATING tags found",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Export Library for AI / Claude (.txt)") },
                                onClick = {
                                    ratingsMenuOpen = false
                                    exportLibraryLauncher.launch("radiocomp_library_for_ai.txt")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Import M3U / M3U8 Playlist") },
                                onClick = {
                                    ratingsMenuOpen = false
                                    importM3uLauncher.launch(arrayOf("*/*"))
                                }
                            )
                        }
                    }
                }
                }

                // Sleek pill-shaped translucent search bar (local-only)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceContainerHigh.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .height(44.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search local songs, artists, albums, genres…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                                cursorBrush = SolidColor(colors.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { searchQuery = "" }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TracksFilterMode.entries.forEach { mode ->
                        val active = filterMode == mode
                        Surface(
                            shape = CircleShape,
                            color = if (active) colors.secondaryContainer else colors.surfaceContainerHigh.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (active) colors.secondary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { filterMode = mode }
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                // Horizontal sleek quick-sort pill bar + "More" sort dropdown
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QUICK_SORT_MODES.forEach { mode ->
                        val selected = sortMode == mode
                        Surface(
                            shape = CircleShape,
                            color = if (selected) colors.primary.copy(alpha = 0.18f) else colors.surfaceContainerHigh.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) colors.primary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    sortMode = mode
                                    prefs.edit().putString(KEY_SORT_MODE, mode.name).apply()
                                }
                        ) {
                            Text(
                                text = mode.chipLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Box {
                        val extraSelected = sortMode !in QUICK_SORT_MODES
                        Surface(
                            shape = CircleShape,
                            color = if (extraSelected) colors.primary.copy(alpha = 0.18f) else colors.surfaceContainerHigh.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (extraSelected) colors.primary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { sortMenuOpen = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "All sorts",
                                    tint = if (extraSelected) colors.primary else colors.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (extraSelected) sortMode.chipLabel else "More",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (extraSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (extraSelected) colors.primary else colors.onSurfaceVariant
                                )
                            }
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            TracksSortMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = mode.label,
                                            fontWeight = if (mode == sortMode) FontWeight.Bold else FontWeight.Normal,
                                            color = if (mode == sortMode) colors.primary else colors.onSurface
                                        )
                                    },
                                    onClick = {
                                        sortMode = mode
                                        if (mode == TracksSortMode.Random) randomSeed++
                                        prefs.edit().putString(KEY_SORT_MODE, mode.name).apply()
                                        sortMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (filteredAndSorted.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomInset),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(44.dp),
                                tint = colors.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = if (searchQuery.isBlank()) "No local tracks found" else "No local tracks match \"$searchQuery\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                } else if (viewMode == TracksViewMode.List) {
                    val fastScrollLetters = remember(filteredAndSorted, sortMode) {
                        val map = LinkedHashMap<String, Int>()
                        filteredAndSorted.forEachIndexed { idx, track ->
                            val raw = when (sortMode) {
                                TracksSortMode.ArtistAsc -> track.artist
                                TracksSortMode.AlbumAsc -> track.album
                                else -> track.title
                            }.trim()
                            val ch = raw.firstOrNull()?.uppercaseChar()
                            val label = if (ch != null && ch.isLetter()) ch.toString() else "#"
                            map.putIfAbsent(label, idx)
                        }
                        map
                    }
                    val showAlphaRail = filteredAndSorted.size >= 30 &&
                        (sortMode == TracksSortMode.TitleAsc || sortMode == TracksSortMode.TitleDesc ||
                            sortMode == TracksSortMode.ArtistAsc || sortMode == TracksSortMode.AlbumAsc)
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = if (showAlphaRail) 26.dp else 12.dp,
                                top = 2.dp,
                                bottom = bottomInset + 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(filteredAndSorted, key = { idx, t -> "${t.id}:$idx" }) { _, track ->
                                val rating = ratings[TrackRatingsStore.ratingKey(track)] ?: 0
                                val plays = playCountOf(track)
                                val meta = mediaByUri[track.streamUrl]
                                val qualityBadge = remember(meta) {
                                    val mime = meta?.mimeType.orEmpty().lowercase(Locale.ROOT)
                                    val name = meta?.displayName.orEmpty().lowercase(Locale.ROOT)
                                    val kbps = (meta?.bitrate ?: 0) / 1000
                                    when {
                                        mime.contains("flac") || name.endsWith(".flac") -> "FLAC"
                                        mime.contains("wav") || name.endsWith(".wav") -> "WAV"
                                        mime.contains("alac") || name.endsWith(".alac") -> "ALAC"
                                        kbps >= 300 -> "${kbps}k"
                                        else -> ""
                                    }
                                }
                                val isSelected = track.id in selectedTrackIds
                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        when (value) {
                                            SwipeToDismissBoxValue.StartToEnd -> {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onPlayNext(track)
                                                Toast.makeText(context, "Playing \"${track.title}\" next", Toast.LENGTH_SHORT).show()
                                            }
                                            SwipeToDismissBoxValue.EndToStart -> {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onEnqueue(track)
                                                Toast.makeText(context, "Added \"${track.title}\" to queue", Toast.LENGTH_SHORT).show()
                                            }
                                            SwipeToDismissBoxValue.Settled -> Unit
                                        }
                                        false
                                    }
                                )
                                SwipeToDismissBox(
                                    state = dismissState,
                                    enableDismissFromStartToEnd = selectedTrackIds.isEmpty(),
                                    enableDismissFromEndToStart = selectedTrackIds.isEmpty(),
                                    backgroundContent = {
                                        val dir = dismissState.dismissDirection
                                        val bgColor = when (dir) {
                                            SwipeToDismissBoxValue.StartToEnd -> colors.primary.copy(alpha = 0.22f)
                                            SwipeToDismissBoxValue.EndToStart -> colors.secondary.copy(alpha = 0.22f)
                                            SwipeToDismissBoxValue.Settled -> Color.Transparent
                                        }
                                        val align = if (dir == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(bgColor)
                                                .padding(horizontal = 20.dp),
                                            contentAlignment = align
                                        ) {
                                            if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "Play Next", tint = colors.primary)
                                                    Text("Play Next", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.primary)
                                                }
                                            } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text("Add to Queue", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = colors.secondary)
                                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = "Add to Queue", tint = colors.secondary)
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    LocalTrackListRow(
                                        track = track,
                                        isPlaying = track.id == currentTrackId,
                                        isSelected = isSelected,
                                        selectionMode = selectedTrackIds.isNotEmpty(),
                                        playCount = plays,
                                        rating = rating,
                                        qualityBadge = qualityBadge,
                                        showStars = fiveStarMode || rating > 0,
                                        onPlay = {
                                            if (selectedTrackIds.isNotEmpty()) {
                                                selectedTrackIds = if (isSelected) selectedTrackIds - track.id else selectedTrackIds + track.id
                                            } else {
                                                onPlayTracks(filteredAndSorted, track)
                                            }
                                        },
                                        onLongPress = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            selectedTrackIds = if (isSelected) selectedTrackIds - track.id else selectedTrackIds + track.id
                                        },
                                        onPlayNext = {
                                            onPlayNext(track)
                                            Toast.makeText(context, "Playing \"${track.title}\" next", Toast.LENGTH_SHORT).show()
                                        },
                                        onEnqueue = {
                                            onEnqueue(track)
                                            Toast.makeText(context, "Added \"${track.title}\" to queue", Toast.LENGTH_SHORT).show()
                                        },
                                        onArtistClick = { openArtistForTrack(track) },
                                        onRate = { stars ->
                                            val next = if (stars == rating) 0 else stars
                                            TrackRatingsStore.setRating(context, track, next)
                                            if (TrackRatingsStore.isFiveStarMode()) {
                                                onSyncRatingFavorite(track, next)
                                            }
                                        },
                                        onMore = { onTrackActions(track) },
                                        onDeleteFromDevice = { requestDeleteFromDevice(track) }
                                    )
                                }
                            }
                        }

                        if (showAlphaRail && fastScrollLetters.size > 1) {
                            val keys = remember(fastScrollLetters) { fastScrollLetters.keys.toList() }
                            var railHeightPx by remember { mutableIntStateOf(1) }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 2.dp, bottom = bottomInset + 16.dp)
                                    .width(22.dp)
                                    .fillMaxHeight(0.78f)
                                    .onSizeChanged { railHeightPx = it.height.coerceAtLeast(1) }
                                    .pointerInput(keys) {
                                        detectVerticalDragGestures(
                                            onDragEnd = { scrubberActiveLabel = null },
                                            onDragCancel = { scrubberActiveLabel = null }
                                        ) { change, _ ->
                                            change.consume()
                                            val fraction = (change.position.y / railHeightPx.toFloat()).coerceIn(0f, 1f)
                                            val idx = (fraction * (keys.size - 1)).toInt().coerceIn(0, keys.lastIndex)
                                            val label = keys[idx]
                                            scrubberActiveLabel = label
                                            val target = fastScrollLetters[label] ?: return@detectVerticalDragGestures
                                            scope.launch { listState.scrollToItem(target) }
                                        }
                                    },
                                verticalArrangement = Arrangement.SpaceEvenly,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                val step = (keys.size / 26).coerceAtLeast(1)
                                keys.forEachIndexed { index, letter ->
                                    if (index % step == 0 || index == keys.lastIndex) {
                                        Text(
                                            text = letter,
                                            fontSize = 9.sp,
                                            fontWeight = if (scrubberActiveLabel == letter) FontWeight.Bold else FontWeight.Medium,
                                            color = if (scrubberActiveLabel == letter) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.65f),
                                            modifier = Modifier.clickable {
                                                val target = fastScrollLetters[letter] ?: return@clickable
                                                scope.launch { listState.scrollToItem(target) }
                                            }
                                        )
                                    }
                                }
                            }
                            scrubberActiveLabel?.let { activeLetter ->
                                Surface(
                                    shape = CircleShape,
                                    color = colors.primary,
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = activeLetter,
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.onPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(viewMode.columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 4.dp,
                            bottom = bottomInset + 16.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(filteredAndSorted, key = { idx, t -> "grid:${t.id}:$idx" }) { _, track ->
                            val rating = ratings[TrackRatingsStore.ratingKey(track)] ?: 0
                            val plays = playCountOf(track)
                            val isSelected = track.id in selectedTrackIds
                            LocalTrackGridCard(
                                track = track,
                                compact = viewMode.columns >= 3,
                                isPlaying = track.id == currentTrackId,
                                isSelected = isSelected,
                                playCount = plays,
                                rating = rating,
                                showStars = fiveStarMode || rating > 0,
                                onPlay = {
                                    if (selectedTrackIds.isNotEmpty()) {
                                        selectedTrackIds = if (isSelected) selectedTrackIds - track.id else selectedTrackIds + track.id
                                    } else {
                                        onPlayTracks(filteredAndSorted, track)
                                    }
                                },
                                onLongPress = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedTrackIds = if (isSelected) selectedTrackIds - track.id else selectedTrackIds + track.id
                                },
                                onPlayNext = {
                                    onPlayNext(track)
                                    Toast.makeText(context, "Playing \"${track.title}\" next", Toast.LENGTH_SHORT).show()
                                },
                                onEnqueue = {
                                    onEnqueue(track)
                                    Toast.makeText(context, "Added \"${track.title}\" to queue", Toast.LENGTH_SHORT).show()
                                },
                                onMore = { onTrackActions(track) },
                                onDeleteFromDevice = { requestDeleteFromDevice(track) },
                                onArtistClick = { openArtistForTrack(track) },
                                onRate = { stars ->
                                    val next = if (stars == rating) 0 else stars
                                    TrackRatingsStore.setRating(context, track, next)
                                    if (TrackRatingsStore.isFiveStarMode()) {
                                        onSyncRatingFavorite(track, next)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTrackDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val totalSec = ms / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalTrackListRow(
    track: Track,
    isPlaying: Boolean,
    isSelected: Boolean,
    selectionMode: Boolean,
    playCount: Int,
    rating: Int,
    qualityBadge: String,
    showStars: Boolean,
    onPlay: () -> Unit,
    onLongPress: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onArtistClick: () -> Unit,
    onRate: (Int) -> Unit,
    onMore: () -> Unit,
    onDeleteFromDevice: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val durationLabel = remember(track.durationMs) { formatTrackDuration(track.durationMs) }
    var rowMenuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            isSelected -> colors.primaryContainer.copy(alpha = 0.5f)
            isPlaying -> colors.primary.copy(alpha = 0.12f)
            else -> Color.Transparent
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onPlay, onLongClick = onLongPress)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                var artFailed by remember(track.id, track.thumbnailUrl) { mutableStateOf(false) }
                if (track.thumbnailUrl.isNotBlank() && !artFailed) {
                    AsyncImage(
                        model = track.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onError = { artFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isPlaying) colors.primary else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = track.artist.ifBlank { "Unknown Artist" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable(onClick = onArtistClick)
                    )
                    if (durationLabel.isNotBlank()) {
                        Text(
                            text = "· $durationLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant.copy(alpha = 0.65f)
                        )
                    }
                    if (qualityBadge.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = colors.primary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = qualityBadge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                if (showStars) {
                    Row(
                        modifier = Modifier.padding(top = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (star in 1..5) {
                            Icon(
                                imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Rate $star stars",
                                tint = if (star <= rating) Color(0xFFFFC107) else colors.onSurfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .size(15.dp)
                                    .clickable { onRate(star) }
                            )
                        }
                    }
                }
            }

            if (playCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh,
                    modifier = Modifier.padding(end = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = colors.primary
                        )
                        Text(
                            text = "$playCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            if (selectionMode) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.padding(horizontal = 8.dp).size(22.dp)
                )
            } else {
            Box {
                IconButton(onClick = { rowMenuOpen = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = colors.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = rowMenuOpen, onDismissRequest = { rowMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Play Next") },
                        onClick = {
                            rowMenuOpen = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Queue") },
                        onClick = {
                            rowMenuOpen = false
                            onEnqueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Track options") },
                        onClick = {
                            rowMenuOpen = false
                            onMore()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Go to artist") },
                        onClick = {
                            rowMenuOpen = false
                            onArtistClick()
                        }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete from device", color = colors.error, fontWeight = FontWeight.Medium) },
                        onClick = {
                            rowMenuOpen = false
                            onDeleteFromDevice()
                        }
                    )
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalTrackGridCard(
    track: Track,
    compact: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    playCount: Int,
    rating: Int,
    showStars: Boolean,
    onPlay: () -> Unit,
    onLongPress: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onMore: () -> Unit,
    onDeleteFromDevice: () -> Unit,
    onArtistClick: () -> Unit,
    onRate: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val corner = if (compact) 11.dp else 15.dp
    var cardMenuOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onPlay, onLongClick = onLongPress)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(corner))
                .background(colors.surfaceContainerHigh)
                .then(
                    when {
                        isSelected -> Modifier.border(2.5.dp, colors.primary, RoundedCornerShape(corner))
                        isPlaying -> Modifier.border(2.dp, colors.primary, RoundedCornerShape(corner))
                        else -> Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            var gridArtFailed by remember(track.id, track.thumbnailUrl) { mutableStateOf(false) }
            if (track.thumbnailUrl.isNotBlank() && !gridArtFailed) {
                AsyncImage(
                    model = track.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { gridArtFailed = true },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.size(if (compact) 24.dp else 32.dp)
                )
            }
            // Subtle bottom vignette for polish
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable { cardMenuOpen = true }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Track options",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                DropdownMenu(expanded = cardMenuOpen, onDismissRequest = { cardMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Play Next") }, onClick = { cardMenuOpen = false; onPlayNext() })
                    DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { cardMenuOpen = false; onEnqueue() })
                    DropdownMenuItem(text = { Text("Track options") }, onClick = { cardMenuOpen = false; onMore() })
                    DropdownMenuItem(text = { Text("Go to artist") }, onClick = { cardMenuOpen = false; onArtistClick() })
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete from device", color = colors.error, fontWeight = FontWeight.Medium) },
                        onClick = { cardMenuOpen = false; onDeleteFromDevice() }
                    )
                }
            }
            if (playCount > 0 || rating > 0) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = buildString {
                            if (rating > 0) append("${rating}★")
                            if (rating > 0 && playCount > 0) append(" ")
                            if (playCount > 0) append("▶$playCount")
                        },
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isPlaying) colors.primary else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist.ifBlank { "Unknown Artist" },
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onArtistClick)
        )
        if (showStars) {
            Row(
                modifier = Modifier.padding(top = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (star in 1..5) {
                    Icon(
                        imageVector = if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Rate $star stars",
                        tint = if (star <= rating) Color(0xFFFFC107) else colors.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier
                            .size(if (compact) 12.dp else 15.dp)
                            .clickable { onRate(star) }
                    )
                }
            }
        }
    }
}
