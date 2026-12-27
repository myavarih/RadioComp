package com.luc4n3x.levyra.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareStatsSyncLogicTest {

    @Test
    fun basePlayCountDoesNotInflateAcrossRepeatedMultiDeviceSyncs() {
        // Initial Android track: 2 local plays, 0 legacy base
        val initialBase = CloudflareStatsSync.resolveExportBasePlayCount(
            storedBaseCount = null,
            totalCountedPlays = 2,
            localDevicePlays = 2
        )
        assertEquals(0, initialBase)

        // Worker returns combined Desktop(5) + Android(2) = 7 with baseCount = 0
        val mergedAfterFirstSync = CloudflareStatsSync.resolveMergedPlayCount(
            remoteCount = 7,
            remoteBaseCount = 0,
            byDeviceCounts = mapOf("desktop-1" to 5, "android-1" to 2),
            localDeviceId = "android-1",
            localDevicePlays = 2
        )
        assertEquals(7, mergedAfterFirstSync)

        // On next sync, Android passes storedBaseCount = 0 even though Room totalCountedPlays = 7
        val nextExportBase = CloudflareStatsSync.resolveExportBasePlayCount(
            storedBaseCount = initialBase,
            totalCountedPlays = mergedAfterFirstSync,
            localDevicePlays = 2
        )
        assertEquals(0, nextExportBase)

        // Android plays track once more locally (localDevicePlays = 3) before remote knows
        val mergedWithExtraLocal = CloudflareStatsSync.resolveMergedPlayCount(
            remoteCount = 7,
            remoteBaseCount = 0,
            byDeviceCounts = mapOf("desktop-1" to 5, "android-1" to 2),
            localDeviceId = "android-1",
            localDevicePlays = 3
        )
        assertEquals(8, mergedWithExtraLocal)
    }

    @Test
    fun syncIdValidationAndGeneration() {
        val generated = CloudflareStatsSync.generateSyncId()
        assertTrue(CloudflareStatsSync.isValidSyncId(generated))
        assertFalse(CloudflareStatsSync.isValidSyncId("short"))
        assertFalse(CloudflareStatsSync.isValidSyncId("bad id with spaces"))
    }
}
