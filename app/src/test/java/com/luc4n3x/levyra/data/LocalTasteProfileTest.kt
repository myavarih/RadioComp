package com.luc4n3x.levyra.data

import com.luc4n3x.levyra.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTasteProfileTest {
    private fun track(title: String, artist: String, energy: Int = 0, tags: Set<String> = emptySet()) = Track(
        id = "t-$title-$artist",
        title = title,
        artist = artist,
        album = "",
        durationMs = 200_000L,
        streamUrl = "",
        videoUrl = "",
        thumbnailUrl = "",
        largeThumbnailUrl = "",
        source = "test",
        moodTags = tags,
        energy = energy,
        vocal = 50,
        replayScore = 0,
        cacheScore = 0,
        accentStart = 0,
        accentEnd = 0
    )

    private val profile = LocalTasteProfile(
        analyzedKeys = setOf("radiohead|creep"),
        artistWeights = mapOf("radiohead" to 26f, "eminem" to 14f, "rare artist" to 1f),
        genreWeights = mapOf("alternative" to 220f, "rap/hip hop" to 76f),
        scriptWeights = mapOf("latin" to 1684f, "persian" to 11f),
        totalTracksAnalyzed = 1698
    )

    @Test
    fun knownLocalArtistOutranksUnknownArtist() {
        val known = profile.bonusScoreFor(track("No Surprises", "Radiohead"), hourOfDay = 14)
        val unknown = profile.bonusScoreFor(track("No Surprises", "Totally Unknown Band"), hourOfDay = 14)
        assertTrue("known=$known unknown=$unknown", known > unknown)
        assertTrue(known >= 18)
    }

    @Test
    fun heavierLocalArtistGetsBiggerBoostThanLightOne() {
        val heavy = profile.bonusScoreFor(track("a", "Radiohead"), hourOfDay = 14)
        val light = profile.bonusScoreFor(track("a", "Rare Artist"), hourOfDay = 14)
        assertTrue("heavy=$heavy light=$light", heavy > light)
    }

    @Test
    fun featuredArtistsAreSplitAndMatched() {
        val bonus = profile.bonusScoreFor(track("Lose Yourself", "Someone feat. Eminem"), hourOfDay = 14)
        assertTrue(bonus > 0)
    }

    @Test
    fun genreAffinityAddsBonus() {
        val withGenre = profile.bonusScoreFor(track("x", "Nobody", tags = setOf("Alternative")), hourOfDay = 14)
        val without = profile.bonusScoreFor(track("x", "Nobody"), hourOfDay = 14)
        assertTrue(withGenre > without)
    }

    @Test
    fun timeOfDayBucketsAreMapped() {
        assertEquals("morning", LocalTasteProfile.timeBucketForHour(8))
        assertEquals("afternoon", LocalTasteProfile.timeBucketForHour(14))
        assertEquals("evening", LocalTasteProfile.timeBucketForHour(20))
        assertEquals("night", LocalTasteProfile.timeBucketForHour(2))
    }

    @Test
    fun timeOfDayArtistAffinityBoostsOnlyInThatBucket() {
        val withBuckets = profile.copy(timeBucketArtistWeights = mapOf("night" to mapOf("radiohead" to 10f)))
        val night = withBuckets.bonusScoreFor(track("a", "Radiohead"), hourOfDay = 2)
        val day = withBuckets.bonusScoreFor(track("a", "Radiohead"), hourOfDay = 14)
        assertTrue("night=$night day=$day", night > day)
    }

    @Test
    fun scriptAndDecadeDetection() {
        assertEquals("persian", LocalTasteProfile.detectScript("نگارانِ من"))
        assertEquals("latin", LocalTasteProfile.detectScript("Hello World"))
        assertEquals("cyrillic", LocalTasteProfile.detectScript("Привет мир"))
        assertEquals("2010s", LocalTasteProfile.decadeLabel(2016))
        assertEquals("", LocalTasteProfile.decadeLabel(0))
    }

    @Test
    fun emptyProfileGivesNoBonus() {
        assertEquals(0, LocalTasteProfile.Empty.bonusScoreFor(track("a", "Radiohead")))
    }
}
