package com.luc4n3x.levyra.domain

object ListenPlayPolicy {

    const val MIN_EVENT_MS = 5_000L
    const val COUNTED_PLAY_MS = 30_000L
    const val HALF_TRACK_NUMERATOR = 1L
    const val HALF_TRACK_DENOMINATOR = 2L
    const val SHORT_TRACK_COMPLETION_NUMERATOR = 1L
    const val SHORT_TRACK_COMPLETION_DENOMINATOR = 2L
    const val SIGNIFICANT_PROGRESS_NUMERATOR = 4L
    const val SIGNIFICANT_PROGRESS_DENOMINATOR = 5L

    fun isRecordableEvent(listenedMs: Long): Boolean = listenedMs >= MIN_EVENT_MS

    fun isCountedPlay(listenedMs: Long, trackDurationMs: Long, completed: Boolean): Boolean {
        if (listenedMs < MIN_EVENT_MS) return false
        if (trackDurationMs > 0L) {
            return listenedMs * HALF_TRACK_DENOMINATOR >= trackDurationMs * HALF_TRACK_NUMERATOR
        }
        return listenedMs >= COUNTED_PLAY_MS || completed
    }

    // Significant progress (taste profile / SmartOrbit seeding) uses a lower
    // bar than a counted play: 30s listened, or 80% of a known-duration track.
    fun isSignificantProgress(listenedMs: Long, trackDurationMs: Long): Boolean {
        if (listenedMs < MIN_EVENT_MS) return false
        if (listenedMs >= COUNTED_PLAY_MS) return true
        return trackDurationMs > 0L &&
            listenedMs * SIGNIFICANT_PROGRESS_DENOMINATOR >=
            trackDurationMs * SIGNIFICANT_PROGRESS_NUMERATOR
    }

    fun isCountedPlay(event: ListenEvent): Boolean =
        isCountedPlay(event.listenedMs, event.trackDurationMs, event.completed)
}

object ListenIdentity {

    fun trackKey(trackId: String, title: String, artist: String): String {
        val id = trackId.trim()
        if (id.isNotEmpty()) return id
        return "${title.trim().lowercase()}|${artist.trim().lowercase()}"
    }

    fun trackKey(event: ListenEvent): String = trackKey(event.trackId, event.title, event.artist)

    fun artistKey(artist: String): String = artist.trim().lowercase()
}
