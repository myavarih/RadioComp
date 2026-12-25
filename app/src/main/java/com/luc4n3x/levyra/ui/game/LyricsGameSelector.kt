package com.luc4n3x.levyra.ui.game

import com.luc4n3x.levyra.domain.Track
import kotlin.random.Random

private val SECTION_TAG_REGEX = Regex("^\\[([^\\]]+)]$")
private val CHORUS_TAG_REGEX = Regex("\\b(chorus|refrain|hook|post-chorus|pre-chorus)\\b", RegexOption.IGNORE_CASE)
private val TITLE_SUFFIX_REGEX = Regex("\\s*(?:\\([^)]*\\)|\\[[^]]*]|\\s+-\\s+.*)\$")
private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
private val MULTI_SPACE_REGEX = Regex("\\s+")

private val TITLE_STOP_WORDS = setOf(
    "the", "and", "for", "you", "with", "that", "this", "from", "your",
    "have", "just", "like", "what", "when", "where", "into", "dont",
    "cant", "wont", "aint", "all", "not", "are", "but", "out", "one",
    "two", "its", "her", "his", "she", "him", "our", "out", "now", "way"
)

private data class AnnotatedLyricLine(
    val text: String,
    val normalized: String,
    val inChorusSection: Boolean
)

internal fun normalizeGameText(text: String): String =
    NON_ALNUM_REGEX.replace(text.lowercase(), " ")
        .let { MULTI_SPACE_REGEX.replace(it, " ") }
        .trim()

internal fun extractNormalizedTitleCore(songTitle: String): String {
    var core = songTitle.trim()
    while (true) {
        val stripped = TITLE_SUFFIX_REGEX.replace(core, "").trim()
        if (stripped == core || stripped.isEmpty()) break
        core = stripped
    }
    return normalizeGameText(core)
}

internal fun selectLyricsGameExcerpt(
    rawLines: List<String>,
    songTitle: String,
    windowSize: Int = 6,
    random: Random = Random.Default
): List<String> {
    var inChorus = false
    val annotated = ArrayList<AnnotatedLyricLine>(rawLines.size)
    for (raw in rawLines) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        val tagMatch = SECTION_TAG_REGEX.matchEntire(trimmed)
        if (tagMatch != null) {
            inChorus = CHORUS_TAG_REGEX.containsMatchIn(tagMatch.groupValues[1])
            continue
        }
        if (trimmed.length < 6 ||
            trimmed.startsWith("[") ||
            trimmed.equals("♪", ignoreCase = true) ||
            trimmed.contains("instrumental", ignoreCase = true)
        ) {
            continue
        }
        val normalized = normalizeGameText(trimmed)
        if (normalized.length < 4) continue
        annotated += AnnotatedLyricLine(
            text = trimmed,
            normalized = normalized,
            inChorusSection = inChorus
        )
    }

    if (annotated.size < 4) return emptyList()
    val actualWindow = windowSize.coerceAtMost(annotated.size)
    val maxStart = (annotated.size - actualWindow).coerceAtLeast(0)

    val lineFrequency = HashMap<String, Int>()
    for (entry in annotated) {
        lineFrequency[entry.normalized] = (lineFrequency[entry.normalized] ?: 0) + 1
    }
    val bigramFrequency = HashMap<String, Int>()
    for (i in 0 until annotated.lastIndex) {
        val key = "${annotated[i].normalized}|${annotated[i + 1].normalized}"
        bigramFrequency[key] = (bigramFrequency[key] ?: 0) + 1
    }

    val titleCore = extractNormalizedTitleCore(songTitle)
    val titleKeywords = titleCore
        .split(' ')
        .filter { it.length >= 3 && it !in TITLE_STOP_WORDS }
        .distinct()

    val scoredStarts = (0..maxStart).map { start ->
        var penalty = 0.0
        for (offset in 0 until actualWindow) {
            val idx = start + offset
            val entry = annotated[idx]
            val earlyWeight = if (offset < 2) 1.5 else 1.0
            var linePenalty = 0.0

            if (titleCore.length >= 3 && entry.normalized.contains(titleCore)) {
                linePenalty += 32.0
            } else if (titleKeywords.isNotEmpty()) {
                val words = entry.normalized.split(' ').toSet()
                val hits = titleKeywords.count { it in words }
                val significantMatch = when {
                    titleKeywords.size == 1 -> hits == 1 && titleKeywords[0].length >= 5
                    else -> hits >= 2 || hits.toDouble() / titleKeywords.size >= 0.6
                }
                if (significantMatch) {
                    linePenalty += 14.0
                }
            }

            if (entry.inChorusSection) {
                linePenalty += 20.0
            }

            val freq = lineFrequency[entry.normalized] ?: 1
            if (freq >= 3) {
                linePenalty += 18.0
            } else if (freq == 2) {
                linePenalty += 10.0
            }

            if (idx < annotated.lastIndex) {
                val bigramKey = "${entry.normalized}|${annotated[idx + 1].normalized}"
                if ((bigramFrequency[bigramKey] ?: 1) >= 2) {
                    linePenalty += 10.0
                }
            }

            val uniqueWords = entry.normalized.split(' ').filter { it.isNotEmpty() }.toSet().size
            if (entry.normalized.length < 12 || uniqueWords <= 2) {
                linePenalty += 5.0
            }

            penalty += linePenalty * earlyWeight
        }
        start to penalty
    }

    val minPenalty = scoredStarts.minOf { it.second }
    val topCandidates = scoredStarts
        .filter { it.second <= minPenalty + 4.0 }
        .map { it.first }
    val chosenStart = topCandidates[random.nextInt(topCandidates.size)]
    return annotated.subList(chosenStart, chosenStart + actualWindow).map { it.text }
}

internal fun filterAndRankGameTracks(
    pool: List<Track>,
    query: String,
    limit: Int = 12
): List<Track> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    return pool
        .mapNotNull { track ->
            val title = track.title.lowercase()
            val artist = track.artist.lowercase()
            val rank = when {
                title.startsWith(q) -> 0
                title.split(' ', '-', '(', '[').any { it.startsWith(q) } -> 1
                title.contains(q) -> 2
                artist.startsWith(q) -> 3
                artist.contains(q) -> 4
                else -> return@mapNotNull null
            }
            rank to track
        }
        .sortedWith(compareBy<Pair<Int, Track>> { it.first }.thenBy { it.second.title.lowercase() })
        .take(limit)
        .map { it.second }
}
