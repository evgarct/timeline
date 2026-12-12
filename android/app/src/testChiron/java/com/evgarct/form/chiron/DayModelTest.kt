package com.evgarct.form.chiron

import com.evgarct.form.data.models.MealType
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class DayModelTest {
    @Test
    fun splitSnacksInLocalTime() {
        val prague = ZoneId.of("Europe/Prague")
        assertEquals(Slot.Early, Slot.resolve(MealType.SNACK, "2026-06-01T09:59:00Z", prague))
        assertEquals(Slot.Late, Slot.resolve(MealType.SNACK, "2026-06-01T10:00:00Z", prague))
        assertEquals(Slot.Dinner, Slot.resolve(MealType.DINNER, "", prague))
    }

    @Test
    fun windowsHaveExclusiveEnds() {
        assertEquals(Slot.Lunch, Slot.now(720))
        assertEquals(Slot.Late, Slot.now(810))
        assertTrue(quiet(0, 1380, 450))
        assertFalse(quiet(450, 1380, 450))
        assertTrue(quiet(1380, 1380, 450))
    }

    @Test
    fun focusUsesPace() {
        assertEquals(Focus.OK, focus(0.0, 100, 420))
        assertEquals(Focus.MORE, focus(20.0, 100, 900))
        assertEquals(Focus.ENOUGH, focus(91.0, 100, 900))
        assertEquals(Focus.OK, focus(1.0, 0, 900))
    }

    @Test
    fun adviceExpiresAtWindowOrExplicitTtl() {
        val zone = ZoneId.of("UTC")
        val created = "2026-06-01T13:29:00Z"
        val end = Instant.parse("2026-06-01T13:30:00Z")
        assertTrue(freshAdvice(created, null, end.minusSeconds(1), zone))
        assertFalse(freshAdvice(created, null, end, zone))
        assertTrue(freshAdvice(created, 120, end, zone))
        assertFalse(freshAdvice(created, 60, end, zone))
        assertFalse(freshAdvice("", null, end, zone))
    }
}
