package com.luc4n3x.levyra.desktop.core.sync

import com.luc4n3x.levyra.desktop.core.model.Track
import com.luc4n3x.levyra.desktop.core.storage.HistoryEntry
import com.luc4n3x.levyra.desktop.core.storage.LibraryData
import com.luc4n3x.levyra.desktop.core.storage.LocalPlaylist
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareStatsSyncTest {

    @Test
    fun `merges play counts by max and ratings playlists favorites by timestamp`() {
        val t1 = Track(id = "t1", title = "Song One", artist = "Artist A", videoUrl = "https://music.youtube.com/watch?v=t1")
        val local = LibraryData(
            favorites = listOf(t1),
            playlists = listOf(LocalPlaylist(id = "p1", name = "Old Name", createdAt = 100L, tracks = listOf(t1), updatedAt = 200L)),
            history = listOf(HistoryEntry(track = t1, playedAt = 500L, playCount = 3)),
            ratings = mapOf("artist a|song one" to 4),
            ratingUpdatedAt = mapOf("artist a|song one" to 1_000L),
            favoriteUpdatedAt = mapOf("t1" to 1_000L)
        )

        val remote = JSONObject()
            .put("version", 1)
            .put("updatedAt", 2_000L)
            .put(
                "playCounts",
                JSONObject().put(
                    "t1",
                    JSONObject().put("count", 9).put("lastPlayedAt", 1_500L).put("title", "Song One").put("artist", "Artist A")
                )
            )
            .put(
                "ratings",
                JSONObject().put("artist a|song one", JSONObject().put("stars", 5).put("updatedAt", 2_000L))
            )
            .put(
                "favorites",
                JSONObject().put(
                    "t2",
                    JSONObject().put("active", true).put("updatedAt", 2_000L).put("title", "Song Two").put("artist", "Artist B")
                )
            )
            .put(
                "playlists",
                JSONObject().put(
                    "p1",
                    JSONObject()
                        .put("id", "p1")
                        .put("name", "Renamed on Phone")
                        .put("createdAt", 100L)
                        .put("updatedAt", 2_000L)
                        .put("deleted", false)
                        .put("tracks", JSONArray().put(JSONObject().put("id", "t1").put("title", "Song One").put("artist", "Artist A")))
                )
            )

        val merged = CloudflareStatsSyncEngine.mergeSnapshotIntoLibrary(local, remote)

        assertEquals(9, merged.history.first { it.track.id == "t1" }.playCount)
        assertEquals(1_500L, merged.history.first { it.track.id == "t1" }.playedAt)
        assertEquals(5, merged.ratings["artist a|song one"])
        assertEquals(2, merged.favorites.size)
        assertEquals("Renamed on Phone", merged.playlists.first { it.id == "p1" }.name)
    }

    @Test
    fun `syncNow posts snapshot to worker and applies merged response`() = runBlocking {
        val t1 = Track(id = "t1", title = "Track", artist = "Artist", videoUrl = "https://music.youtube.com/watch?v=t1")
        val local = LibraryData(history = listOf(HistoryEntry(t1, playedAt = 100L, playCount = 2)))
        var capturedPath = ""
        var capturedToken = ""

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedPath = chain.request().url.encodedPath
                capturedToken = chain.request().header("X-Levyra-Token").orEmpty()
                val echoSnapshot = CloudflareStatsSyncEngine.exportSnapshot(local, 500L)
                val body = JSONObject().put("ok", true).put("snapshot", echoSnapshot).toString()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody())
                    .build()
            }
            .build()

        val result = CloudflareStatsSyncEngine.syncNow(
            workerBaseUrl = "https://worker.example.workers.dev",
            token = "tok123",
            syncId = "rc-sync-test-01",
            localLibrary = local,
            httpClient = client
        )

        assertTrue(result.ok)
        assertEquals("/sync/rc-sync-test-01", capturedPath)
        assertEquals("tok123", capturedToken)
        assertEquals(2, result.mergedLibrary?.history?.first()?.playCount)
    }

    @Test
    fun `exports and merges playlist deletion and artist tombstones without resurrection`() {
        val artist = com.luc4n3x.levyra.desktop.core.model.CollectionRef(
            id = "UC123",
            kind = com.luc4n3x.levyra.desktop.core.model.CollectionKind.ARTIST,
            title = "Artist One",
            url = "https://music.youtube.com/channel/UC123"
        )
        val local = LibraryData(
            playlists = emptyList(),
            deletedPlaylists = mapOf("p-del" to 5_000L),
            followedArtists = emptyList(),
            followedArtistUpdatedAt = mapOf("UC123" to 5_000L),
            excludedArtists = emptyMap(),
            excludedArtistUpdatedAt = mapOf("UC999" to 5_000L)
        )

        val exported = CloudflareStatsSyncEngine.exportSnapshot(local, nowMillis = 6_000L)
        val exportedPl = exported.getJSONObject("playlists").getJSONObject("p-del")
        assertTrue(exportedPl.getBoolean("deleted"))
        assertEquals(5_000L, exportedPl.getLong("updatedAt"))
        assertEquals(false, exported.getJSONObject("followedArtists").getJSONObject("UC123").getBoolean("active"))
        assertEquals(false, exported.getJSONObject("excludedArtists").getJSONObject("UC999").getBoolean("active"))

        // Older remote active entries must not resurrect locally deleted playlist or unfollowed/unexcluded artists
        val olderRemote = JSONObject()
            .put("playlists", JSONObject().put("p-del", JSONObject().put("id", "p-del").put("name", "Old").put("createdAt", 100L).put("updatedAt", 3_000L).put("deleted", false).put("tracks", JSONArray())))
            .put("followedArtists", JSONObject().put("UC123", JSONObject().put("artistKey", "UC123").put("browseId", "UC123").put("name", artist.title).put("updatedAt", 3_000L).put("active", true)))
            .put("excludedArtists", JSONObject().put("UC999", JSONObject().put("artistKey", "UC999").put("browseId", "UC999").put("name", "Blocked").put("updatedAt", 3_000L).put("active", true)))

        val merged = CloudflareStatsSyncEngine.mergeSnapshotIntoLibrary(local, olderRemote)
        assertTrue(merged.playlists.none { it.id == "p-del" })
        assertTrue(merged.followedArtists.none { it.id == "UC123" })
        assertTrue("UC999" !in merged.excludedArtists)
    }
}
