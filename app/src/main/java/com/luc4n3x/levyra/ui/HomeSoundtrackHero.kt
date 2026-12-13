package com.luc4n3x.levyra.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.luc4n3x.levyra.data.AppleArtistArtworkRepository
import com.luc4n3x.levyra.data.LocalTasteProfileStore
import com.luc4n3x.levyra.data.SpotifyArtistArtworkRepository
import com.luc4n3x.levyra.domain.HomeSpotlightCandidate
import com.luc4n3x.levyra.domain.LevyraPersonalOrbit
import com.luc4n3x.levyra.domain.Track
import com.luc4n3x.levyra.ui.i18n.LocalLevyraStrings
import java.util.Locale

private val homeSoundtrackArtistSeparators = listOf(",", " & ", " feat. ", " feat ", " featuring ", " x ")

internal fun homeSoundtrackPrimaryArtist(rawArtist: String): String {
    var value = rawArtist.trim()
    if (value.isBlank()) return value
    homeSoundtrackArtistSeparators.forEach { separator ->
        val index = value.indexOf(separator, ignoreCase = true)
        if (index > 0) value = value.substring(0, index).trim()
    }
    return value
}

internal data class HomeSpotlightHero(
    val candidate: HomeSpotlightCandidate,
    val artistArtworkUrl: String,
    val artists: List<String>,
    val companionArtworkUrls: List<String>
)

internal fun homeSoundtrackCompanions(
    tracks: List<Track>,
    artistPool: List<Triple<String, String, String>>,
    heroArtistName: String
): List<String> {
    val heroKey = heroArtistName.trim().lowercase(Locale.ROOT)
    val trackArtists = HomeSoundtrackArtistKeys.fromTracks(tracks)
    return artistPool.asSequence()
        .filter { artist -> homeArtistPortraitUrlEligible(artist.third) }
        .filter { artist -> homeSoundtrackPrimaryArtist(artist.first).lowercase(Locale.ROOT) != heroKey }
        .filter { artist -> trackArtists.containsArtist(artist.first, artist.second) }
        .distinctBy { artist -> homeSoundtrackPrimaryArtist(artist.first).lowercase(Locale.ROOT) }
        .map { artist -> artist.third.trim() }
        .take(HOME_HERO_COMPANION_LIMIT)
        .toList()
}

internal class HomeSoundtrackArtistKeys private constructor(
    private val browseIds: Set<String>,
    private val names: Set<String>
) {
    fun containsArtist(artistName: String, browseId: String): Boolean {
        if (artistName.isBlank()) return false
        if (browseId.isNotBlank() && browseId.lowercase(Locale.ROOT) in browseIds) return true
        return artistName.trim().lowercase(Locale.ROOT) in names
    }

    fun containsTrackArtist(track: Track): Boolean =
        track.artistBrowseIds.any { it.lowercase(Locale.ROOT) in browseIds } ||
            homeSoundtrackPrimaryArtist(track.artist).lowercase(Locale.ROOT) in names

    companion object {
        fun fromTracks(tracks: List<Track>): HomeSoundtrackArtistKeys {
            val browseIds = HashSet<String>()
            val names = HashSet<String>()
            tracks.forEach { track ->
                track.artistBrowseIds.forEach { browseIds += it.lowercase(Locale.ROOT) }
                names += homeSoundtrackPrimaryArtist(track.artist).lowercase(Locale.ROOT)
            }
            return HomeSoundtrackArtistKeys(browseIds, names)
        }

        fun fromPortraitPool(artistPool: List<Triple<String, String, String>>): HomeSoundtrackArtistKeys {
            val browseIds = HashSet<String>()
            val names = HashSet<String>()
            artistPool.forEach { (name, browseId, portraitUrl) ->
                if (name.isBlank() || !homeArtistPortraitUrlEligible(portraitUrl)) return@forEach
                if (browseId.isNotBlank()) browseIds += browseId.lowercase(Locale.ROOT)
                names += name.trim().lowercase(Locale.ROOT)
            }
            return HomeSoundtrackArtistKeys(browseIds, names)
        }
    }
}

internal fun homeSoundtrackArtists(tracks: List<Track>, heroTrack: Track): List<String> {
    return sequenceOf(heroTrack)
        .plus(tracks.asSequence())
        .map { homeSoundtrackPrimaryArtist(it.artist) }
        .filter(String::isNotBlank)
        .distinctBy { it.lowercase(Locale.ROOT) }
        .take(3)
        .toList()
}

internal fun homeArtistPortraitUrlEligible(url: String): Boolean {
    val clean = url.trim()
    if (!clean.startsWith("https://", ignoreCase = true)) return false
    if (LevyraPersonalOrbit.isVideoFrameArtworkUrl(clean)) return false
    val lower = clean.lowercase(Locale.ROOT)
    if (lower.contains("i.scdn.co/")) {
        return lower.contains("ab676161")
    }
    return true
}

internal fun homeArtistPortraitSourceRank(url: String): Int {
    val lower = url.trim().lowercase(Locale.ROOT)
    return when {
        lower.contains("mzstatic.com/") -> 0
        lower.contains("i.scdn.co/") && lower.contains("ab676161") -> 1
        lower.contains("googleusercontent.com/") || lower.contains("ggpht.com/") -> 2
        else -> 3
    }
}

internal fun highResolutionHomeArtistArtworkUrl(url: String): String {
    val upgraded = highResolutionPlayerArtworkUrl(url)
    if (!upgraded.contains("i.scdn.co/", ignoreCase = true)) return upgraded
    return upgraded
        .replace("ab67616100005174", "ab6761610000e5eb", ignoreCase = true)
        .replace("ab6761610000f178", "ab6761610000e5eb", ignoreCase = true)
}

internal fun buildFavoriteHeroArtistPool(
    preferredArtists: List<String>,
    localTopArtists: List<String>,
    recentArtists: List<String> = emptyList(),
    limit: Int = 15
): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>(limit)
    fun addCandidate(raw: String) {
        if (out.size >= limit) return
        val cleaned = homeSoundtrackPrimaryArtist(raw).trim()
        if (cleaned.length < 2) return
        val key = cleaned.lowercase(Locale.ROOT)
        if (key in HERO_GENERIC_ARTIST_NAMES) return
        if (seen.add(key)) out += cleaned
    }
    // Prioritize local library top artists and followed/favorited artists first
    // so a single random recent play (e.g. Ariana Grande) never hijacks Your Sound Today
    localTopArtists.forEach(::addCandidate)
    preferredArtists.forEach(::addCandidate)
    if (out.isEmpty()) {
        recentArtists.forEach(::addCandidate)
    }
    return out
}

private val HERO_GENERIC_ARTIST_NAMES = setOf(
    "unknown", "unknown artist", "various", "various artists", "va", "soundtrack", "original soundtrack", "ost"
)

@Composable
internal fun rememberHomeHeroPortrait(
    hero: HomeSpotlightHero?,
    searchSongs: suspend (String, Int) -> List<Track>,
    preferredArtists: List<String> = emptyList()
): HomeSpotlightHero? {
    val context = LocalContext.current
    val spotifyRepository = remember(context) { SpotifyArtistArtworkRepository.get(context) }
    val appleRepository = remember(context) { AppleArtistArtworkRepository.get(context) }
    val languageCode = LocalLevyraStrings.current.code
    val localTaste by LocalTasteProfileStore.profileFlow.collectAsState()
    LaunchedEffect(context) {
        LocalTasteProfileStore.loadSync(context)
    }
    val epochDay = remember { java.time.LocalDate.now().toEpochDay() }
    val orderedCandidates = remember(preferredArtists, localTaste.topArtists, languageCode, epochDay) {
        val favorites = buildFavoriteHeroArtistPool(preferredArtists, localTaste.topArtists)
        if (favorites.isNotEmpty()) {
            val offset = Math.floorMod(epochDay, favorites.size.toLong()).toInt()
            favorites.drop(offset) + favorites.take(offset)
        } else {
            listOf(HomeSoundtrackPortraits.artistForDay(languageCode, epochDay))
        }
    }
    val primaryCandidate = orderedCandidates.firstOrNull().orEmpty()
    val candidatesKey = remember(orderedCandidates) { orderedCandidates.take(4).joinToString("|") }

    var resolvedArtistName by rememberSaveable(candidatesKey) { mutableStateOf(primaryCandidate) }
    var externalPortraitUrl by rememberSaveable(candidatesKey) {
        val fixed = HomeSoundtrackPortraits.fixedPortrait(primaryCandidate)
        val cached = if (fixed == null && HomeSoundtrackPortraits.tidalArtistId(primaryCandidate) == null) {
            appleRepository.cachedArtistPortrait(primaryCandidate)
                .takeIf(String::isNotBlank)
                ?.let(::highResolutionHomeArtistArtworkUrl)
                .orEmpty()
        } else {
            ""
        }
        mutableStateOf(fixed ?: cached)
    }
    var portraitLookupComplete by rememberSaveable(candidatesKey) {
        val fixed = HomeSoundtrackPortraits.fixedPortrait(primaryCandidate)
        val qobuz = HomeSoundtrackPortraits.qobuzPortraitPage(primaryCandidate)
        val tidal = HomeSoundtrackPortraits.tidalArtistId(primaryCandidate)
        mutableStateOf(
            primaryCandidate.isBlank() || fixed != null ||
                (externalPortraitUrl.isNotBlank() && qobuz == null && tidal == null)
        )
    }
    LaunchedEffect(candidatesKey, spotifyRepository, appleRepository) {
        if (portraitLookupComplete) return@LaunchedEffect
        for (candidate in orderedCandidates.take(4)) {
            val fixed = HomeSoundtrackPortraits.fixedPortrait(candidate)
            val tidalPortrait = HomeSoundtrackPortraits.tidalArtistId(candidate)
                ?.let { id -> com.luc4n3x.levyra.data.ArtistPortraitFallbackRepository.get(context).tidalArtistPortrait(candidate, id) }
                .orEmpty()
            val qobuzPortrait = HomeSoundtrackPortraits.qobuzPortraitPage(candidate)
                ?.let { page -> com.luc4n3x.levyra.data.qobuz.QobuzEditorialRepository.get(context).artistPortrait(page) }
                .orEmpty()
            val portrait = fixed.orEmpty()
                .ifBlank { tidalPortrait }
                .ifBlank { qobuzPortrait }
                .ifBlank { appleRepository.cachedArtistPortrait(candidate) }
                .ifBlank { appleRepository.resolveArtistPortrait(candidate) }
                .ifBlank { spotifyRepository.resolveArtistPortrait(candidate) }
            if (portrait.isNotBlank()) {
                resolvedArtistName = candidate
                externalPortraitUrl = highResolutionHomeArtistArtworkUrl(portrait)
                break
            }
        }
        portraitLookupComplete = true
    }
    val artistName = resolvedArtistName.ifBlank { primaryCandidate }
    val leadArtist = remember(artistName) { homeSoundtrackPrimaryArtist(artistName) }
    var leadTrack by remember(artistName) { mutableStateOf(homeSoundtrackLeadTracks[artistName]) }
    var leadLookupComplete by remember(artistName) { mutableStateOf(artistName.isBlank() || leadTrack != null) }
    LaunchedEffect(artistName) {
        if (leadLookupComplete) return@LaunchedEffect
        leadTrack = searchSongs(artistName, HOME_SOUNDTRACK_LEAD_SEARCH_LIMIT)
            .firstOrNull { track -> homeSoundtrackMatchesArtist(track, leadArtist, "") }
            ?.also { track -> homeSoundtrackLeadTracks[artistName] = track }
        leadLookupComplete = true
    }
    val lead = leadTrack
    return remember(hero, externalPortraitUrl, portraitLookupComplete, lead, leadLookupComplete) {
        when {
            hero == null -> null
            !portraitLookupComplete && externalPortraitUrl.isBlank() || !leadLookupComplete ->
                hero.copy(artistArtworkUrl = "", artists = emptyList())
            externalPortraitUrl.isBlank() || lead == null -> hero
            else -> {
                val heroTrack = hero.candidate.track
                val track = if (homeSoundtrackMatchesArtist(heroTrack, leadArtist, "")) heroTrack else lead
                hero.copy(
                    candidate = hero.candidate.copy(track = track),
                    artistArtworkUrl = externalPortraitUrl,
                    artists = listOf(artistName)
                )
            }
        }
    }
}

private val homeSoundtrackLeadTracks = java.util.concurrent.ConcurrentHashMap<String, Track>()
private const val HOME_SOUNDTRACK_LEAD_SEARCH_LIMIT = 10

internal fun homeSoundtrackQueue(tracks: List<Track>, lead: Track): List<Track> =
    if (tracks.any { it.id == lead.id }) tracks else listOf(lead) + tracks

internal fun homeSoundtrackMatchesArtist(track: Track, artistName: String, browseId: String): Boolean {
    if (artistName.isBlank()) return false
    if (browseId.isNotBlank() && track.artistBrowseIds.any { it.equals(browseId, ignoreCase = true) }) return true
    val primary = homeSoundtrackPrimaryArtist(track.artist)
    return primary.equals(artistName.trim(), ignoreCase = true)
}
