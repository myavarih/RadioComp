package com.luc4n3x.levyra.desktop.core.share

import com.luc4n3x.levyra.data.network.CloudflareWorkerConfig
import com.luc4n3x.levyra.desktop.core.model.DesktopSettings
import com.luc4n3x.levyra.desktop.core.model.Track
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object DesktopShareFormatter {
    fun playableLink(track: Track): String {
        val id = track.id.trim()
        if (id.isBlank() || id.startsWith("local:")) {
            return "${track.title} — ${track.artist}"
        }
        val configured = CloudflareWorkerConfig.current().normalizedBaseUrl
        val base = if (configured.startsWith("https://")) configured else DesktopSettings.DEFAULT_CLOUDFLARE_WORKER_URL
        val t = URLEncoder.encode(track.title, StandardCharsets.UTF_8.name())
        val a = URLEncoder.encode(track.artist, StandardCharsets.UTF_8.name())
        val v = URLEncoder.encode(id, StandardCharsets.UTF_8.name())
        return "$base/play?t=$t&a=$a&v=$v"
    }

    fun shareCaption(track: Track): String {
        val link = playableLink(track)
        return "${track.title} — ${track.artist}\n$link"
    }

    fun lyricsQuote(track: Track, selectedLines: List<String>): String {
        val body = selectedLines.map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        return buildString {
            append("\"").append(body).append("\"\n")
            append("— ").append(track.title)
            if (track.artist.isNotBlank()) {
                append(" · ").append(track.artist)
            }
            append("\nRadioComp")
        }
    }
}
