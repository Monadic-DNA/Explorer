package com.monadicdna.explorer

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DigestScheduleTest {
    @Test fun cleanupOnlyRemovesDiscoveryImages() {
        val cache = java.nio.file.Files.createTempDirectory("discovery-cache").toFile()
        try {
            val directory = cache.resolve("discoveries").apply { mkdirs() }
            val shared = directory.resolve("discovery-123.png").apply { createNewFile() }
            val unrelated = directory.resolve("other.png").apply { createNewFile() }
            clearDiscoveryShares(cache)
            assertFalse(shared.exists())
            assertTrue(unrelated.exists())
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test fun sundayRefreshAndOptOut() {
        val sunday = ZonedDateTime.parse("2026-12-20T09:00:00-05:00[America/New_York]")
        assertEquals(sunday,TraitNotifications.nextDelivery(sunday.minusMinutes(1)))
        assertEquals(sunday.plusDays(1),TraitNotifications.nextDelivery(sunday))
        assertTrue(TraitNotifications.shouldSchedule(sunday,false,true))
        assertFalse(TraitNotifications.shouldSchedule(sunday.plusDays(1),false,true))
        assertFalse(TraitNotifications.shouldSchedule(sunday,false,false))
        assertTrue(TraitNotifications.deliversDigest(sunday,true))
        assertFalse(TraitNotifications.deliversDigest(sunday,false))
        assertFalse(TraitNotifications.deliversDigest(sunday.plusDays(1),true))
    }
}
