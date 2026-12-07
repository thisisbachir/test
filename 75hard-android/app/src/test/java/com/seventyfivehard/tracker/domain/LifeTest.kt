package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class LifeTest {
    private val dec7 = LocalDate.of(2026, 12, 7)

    @Test fun habitsMixManualAndAutomatic() {
        var d = AppData()
        assertEquals(0 to 6, Life.habitScore(d, dec7))
        d = Life.toggleHabit(d, "sleep", dec7)
        d = d.copy(training = d.training.copy(
            sessions = listOf(WorkoutSession(1, "2026-12-07", "UPPER_A", 1, finished = true)),
            pelvic = mapOf("2026-12-07" to 2),
        ))
        assertEquals(3 to 6, Life.habitScore(d, dec7))
        d = Life.toggleHabit(d, "sleep", dec7)
        assertEquals(2 to 6, Life.habitScore(d, dec7))
    }

    @Test fun readingInTheAppTicksTheReadHabit() {
        var d = AppData()
        val read = d.habits.list.first { it.id == "read" }
        assertEquals(false, Life.habitDone(d, read, dec7))
        d = d.copy(reading = d.reading.copy(pagesByDay = mapOf("2026-12-07" to 9)))
        assertEquals(false, Life.habitDone(d, read, dec7))
        d = d.copy(reading = d.reading.copy(pagesByDay = mapOf("2026-12-07" to 10)))
        assertEquals(true, Life.habitDone(d, read, dec7))
        assertEquals(1f, Life.chainValue(d, Life.ChainRow.READING, dec7, dec7))
    }

    @Test fun chainCells() {
        val d = AppData(training = AppData().training.copy(football = setOf("2026-12-08")))
        assertEquals(0f, Life.chainValue(d, Life.ChainRow.GYM, dec7, dec7))
        assertNull(Life.chainValue(d, Life.ChainRow.GYM, dec7.plusDays(1), dec7.plusDays(3)))
        assertEquals(1f, Life.chainValue(d, Life.ChainRow.FOOTBALL, dec7.plusDays(1), dec7.plusDays(3)))
        assertEquals(1f, Life.chainValue(d, Life.ChainRow.RETENTION, dec7, dec7))
        assertNull(Life.chainValue(d, Life.ChainRow.HABITS, dec7.plusDays(1), dec7))
    }

    @Test fun weekSummary() {
        val d = AppData(
            weighIns = mapOf("2026-12-04" to 80.0, "2026-12-11" to 79.4),
            training = AppData().training.copy(
                sessions = listOf(WorkoutSession(1, "2026-12-07", "UPPER_A", 1, finished = true)),
                posture = setOf("2026-12-08", "2026-12-10"),
                pelvic = mapOf("2026-12-07" to 2, "2026-12-08" to 1),
            ),
        )
        val s = Life.weekSummary(d, dec7, dec7.plusDays(6))
        assertEquals(1, s.gymSessions)
        assertEquals(2, s.postureOffDays)
        assertEquals(2, s.pelvicDays)
        assertEquals(-0.6, s.weightChange!!, 0.001)
        assertEquals(22, s.retentionDays)
        assertEquals(Life.weekStart(dec7.plusDays(6)), dec7)
    }
}
