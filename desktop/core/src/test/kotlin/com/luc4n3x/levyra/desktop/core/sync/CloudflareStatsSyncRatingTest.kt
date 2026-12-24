package com.luc4n3x.levyra.desktop.core.sync

import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CloudflareStatsSyncRatingTest {

    @Test
    fun newerLocalRatingIsNotOverwrittenByOlderRemoteRating() {
        val local = LibraryData(
            ratings = mapOf("artist|song" to 5),
            ratingUpdatedAt = mapOf("artist|song" to 2_000L)
        )
        val remote = JSONObject().put(
            "ratings",
            JSONObject().put(
                "artist|song",
                JSONObject().put("stars", 3).put("updatedAt", 1_000L)
            )
        )

        val merged = CloudflareStatsSyncEngine.mergeSnapshotIntoLibrary(local, remote)
        assertEquals(5, merged.ratings["artist|song"])
        assertEquals(2_000L, merged.ratingUpdatedAt["artist|song"])
    }

    @Test
    fun untimestampedLegacyRatingExportsZeroNotNow() {
        val legacy = LibraryData(
            ratings = mapOf("artist|legacy" to 4),
            ratingUpdatedAt = emptyMap()
        )
        val snapshot = CloudflareStatsSyncEngine.exportSnapshot(legacy, nowMillis = 999_999L)
        val entry = snapshot.getJSONObject("ratings").getJSONObject("artist|legacy")
        assertEquals(4, entry.getInt("stars"))
        assertEquals(0L, entry.getLong("updatedAt"))
    }

    @Test
    fun newerRemoteZeroStarTombstoneClearsLocalRating() {
        val local = LibraryData(
            ratings = mapOf("artist|song" to 4),
            ratingUpdatedAt = mapOf("artist|song" to 1_000L)
        )
        val remote = JSONObject().put(
            "ratings",
            JSONObject().put(
                "artist|song",
                JSONObject().put("stars", 0).put("updatedAt", 3_000L)
            )
        )

        val merged = CloudflareStatsSyncEngine.mergeSnapshotIntoLibrary(local, remote)
        assertFalse("artist|song" in merged.ratings)
        assertEquals(3_000L, merged.ratingUpdatedAt["artist|song"])
    }
}
