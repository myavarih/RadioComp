package com.luc4n3x.levyra.ui.player

import com.luc4n3x.levyra.ui.i18n.SHARE_MOMENT_TIME_TOKEN
import java.net.URLEncoder
import java.util.Locale

internal const val SHARE_MOMENT_MIN_POSITION_MS = 5_000L
private const val PLAY_LINK_BASE = "https://levyra-mornye-proxy.myavarih.workers.dev/play"

internal fun buildPlayableShareUrl(
    title: String,
    artist: String,
    videoId: String = "",
    seconds: Long = 0L
): String {
    val params = buildList {
        if (title.isNotBlank()) add("t" to title)
        if (artist.isNotBlank()) add("a" to artist)
        if (videoId.isNotBlank()) add("v" to videoId)
        if (seconds > 0L) add("s" to seconds.toString())
    }
    if (params.isEmpty()) return PLAY_LINK_BASE
    return params.joinToString(separator = "&", prefix = "$PLAY_LINK_BASE?") { (key, value) ->
        "$key=${encodeQueryParameter(value)}"
    }
}

private fun encodeQueryParameter(value: String): String =
    URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

internal fun shareMomentSeconds(positionMs: Long, durationMs: Long): Long? {
    if (positionMs < SHARE_MOMENT_MIN_POSITION_MS) return null
    if (durationMs > 0L && positionMs >= durationMs) return null
    return positionMs / 1_000L
}

internal fun shareMomentUrl(videoId: String, seconds: Long): String =
    buildPlayableShareUrl(title = "", artist = "", videoId = videoId, seconds = seconds)

internal fun formatShareMomentTimestamp(seconds: Long): String {
    val hours = seconds / 3_600L
    val minutes = seconds % 3_600L / 60L
    val secs = seconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, secs)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, secs)
    }
}

internal fun shareMomentSubject(title: String, artist: String): String =
    if (artist.isBlank()) title else "$title — $artist"

internal fun shareMomentText(
    title: String,
    artist: String,
    videoId: String,
    seconds: Long,
    fromTemplate: String
): String = buildString {
    append(shareMomentSubject(title, artist))
    append(" (")
    append(fromTemplate.replace(SHARE_MOMENT_TIME_TOKEN, formatShareMomentTimestamp(seconds)))
    append(')')
    append("\n").append(buildPlayableShareUrl(title, artist, videoId, seconds))
}
