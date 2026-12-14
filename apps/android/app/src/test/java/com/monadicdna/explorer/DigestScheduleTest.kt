package com.monadicdna.explorer

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DigestScheduleTest {
    @Test fun sundayRefreshAndOptOut() {
        val sunday = ZonedDateTime.parse("2026-12-20T09:00:00-05:00[America/New_York]")
        assertEquals(sunday,TraitNotifications.nextDelivery(sunday.minusMinutes(1)))
        assertEquals(sunday.plusDays(1),TraitNotifications.nextDelivery(sunday))
        assertTrue(TraitNotifications.deliversDigest(sunday,true))
        assertFalse(TraitNotifications.deliversDigest(sunday,false))
        assertFalse(TraitNotifications.deliversDigest(sunday.plusDays(1),true))
    }
}
