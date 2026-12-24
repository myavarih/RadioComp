package com.luc4n3x.levyra.desktop.core.unison

import com.luc4n3x.levyra.desktop.core.model.Track
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopRemoteUnisonProtocolTest {

    @Test
    fun parsesRoomSecretAndJamUrl() {
        assertEquals("AB12CD" to "deadbeef", DesktopRemoteUnisonClient.parseRoomCode("ab12cd-DEADBEEF"))
        assertEquals(
            "XY99ZZ" to "0123456789abcdef",
            DesktopRemoteUnisonClient.parseRoomCode("https://example.workers.dev/jam/xy99zz/0123456789ABCDEF")
        )
    }

    @Test
    fun jamAuthProofsMatchAndroidContextStrings() {
        val secret = "0123456789abcdef0123456789abcdef"
        val hostNonce = "aaaa"
        val guestNonce = "bbbb"
        val guestProof = DesktopRemoteUnisonClient.computeGuestProof(secret, hostNonce, guestNonce)
        val hostProof = DesktopRemoteUnisonClient.computeHostProof(secret, hostNonce, guestNonce)
        assertTrue(DesktopRemoteUnisonClient.verifyProof(guestProof, guestProof))
        assertTrue(DesktopRemoteUnisonClient.verifyProof(hostProof, hostProof))
        assertTrue(guestProof != hostProof)
    }

    @Test
    fun jamStateMessageRoundTripsToUnisonPlaybackSync() {
        val client = DesktopRemoteUnisonClient()
        val track = Track(
            id = "dQw4w9WgXcQ",
            title = "Midnight Echoes",
            artist = "Aurora Synth",
            artworkUrl = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            durationMs = 210_000L,
            videoUrl = "https://music.youtube.com/watch?v=dQw4w9WgXcQ"
        )
        val encoded = client.buildJamStateMessage(track, positionMs = 42_500L, isPlaying = true)
        val decoded = DesktopRemoteUnisonClient.decodeJamStateToSync(JSONObject(encoded))
        assertEquals("dQw4w9WgXcQ", decoded?.trackId)
        assertEquals("Midnight Echoes", decoded?.title)
        assertEquals("Aurora Synth", decoded?.artist)
        assertEquals(42_500L, decoded?.positionMs)
        assertEquals(true, decoded?.isPlaying)
    }
}
