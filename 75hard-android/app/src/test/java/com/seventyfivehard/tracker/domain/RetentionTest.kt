package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.RetentionData
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RetentionTest {
    private val r = RetentionData()
    private val dec7 = LocalDate.of(2026, 12, 7)

    @Test fun day16OnDecember7() {
        assertEquals(1, Retention.currentDays(r, LocalDate.of(2026, 11, 22)))
        assertEquals(16, Retention.currentDays(r, dec7))
        assertEquals(16, Retention.longest(r, dec7))
        assertEquals(30, Retention.nextMilestone(16))
        assertEquals(2f / 16f, Retention.progress(16), 0.0001f)
        assertEquals(Retention.DayStatus.HELD, Retention.status(r, dec7))
        assertEquals(Retention.DayStatus.NONE, Retention.status(r, LocalDate.of(2026, 11, 21)))
    }

    @Test fun resetStartsANewStreakAndKeepsHistory() {
        val after = Retention.reset(r, dec7, "  tired, late night ")
        assertEquals(2, after.periods.size)
        val first = after.periods.first()
        assertEquals("2026-12-07", first.resetOn)
        assertEquals("tired, late night", first.note)
        assertEquals(15, Retention.length(first, dec7))
        assertEquals(0, Retention.currentDays(after, dec7))
        assertEquals(1, Retention.currentDays(after, dec7.plusDays(1)))
        assertEquals(15, Retention.longest(after, dec7.plusDays(1)))
        assertEquals(Retention.DayStatus.RESET, Retention.status(after, dec7))
        // A second reset the same day doesn't create another period.
        assertEquals(2, Retention.reset(after, dec7, "").periods.size)
        // Undo restores the streak.
        assertEquals(r, Retention.undoLastReset(after))
    }
}
