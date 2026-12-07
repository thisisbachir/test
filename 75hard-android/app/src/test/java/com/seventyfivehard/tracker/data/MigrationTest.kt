package com.seventyfivehard.tracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationTest {
    /** A v1 file as the 75 Hard app wrote it, with an active attempt, history and settings. */
    private val v1 = """
        {"schemaVersion":1,
         "current":{"number":2,"startDate":"2026-11-01","days":{
            "2026-11-01":{"workout1":{"done":true,"activity":"Gym"},"waterMl":4000,"pagesRead":12,"photoFile":"day-1.jpg","note":"good"},
            "2026-11-02":{"dietFollowed":true}},
           "dietPlan":"High protein"},
         "history":[{"number":1,"startDate":"2026-10-01","days":{},"endDate":"2026-10-05","endReason":"FAILED"}],
         "settings":{"waterUnit":"OZ","reminderEnabled":true,"reminderHour":21,"reminderMinute":15,"appLock":true}}
    """.trimIndent()

    @Test fun detectsVersion() {
        assertEquals(1, Migration.versionOf(v1))
        assertEquals(1, Migration.versionOf("""{"current":null}"""))
        assertEquals(2, Migration.versionOf(Migration.json.encodeToString(AppData.serializer(), AppData())))
    }

    @Test fun v1DataSurvivesIntact() {
        val d = Migration.migrate(v1)
        assertEquals(SCHEMA_VERSION, d.schemaVersion)
        val cur = d.challenge.current
        assertNotNull(cur)
        assertEquals(2, cur!!.number)
        assertEquals("High protein", cur.dietPlan)
        val day1 = cur.days.getValue("2026-11-01")
        assertTrue(day1.workout1.done)
        assertEquals("Gym", day1.workout1.activity)
        assertEquals(4000, day1.waterMl)
        assertEquals("day-1.jpg", day1.photoFile)
        assertTrue(cur.days.getValue("2026-11-02").dietFollowed)
        assertEquals(EndReason.FAILED, d.challenge.history.single().endReason)
        assertEquals(WaterUnit.OZ, d.settings.waterUnit)
        assertEquals(21, d.settings.reminderHour)
        assertTrue(d.settings.appLock)
        // New sections arrive with their defaults.
        assertEquals("2026-12-07", d.training.programStart)
        assertEquals("2026-11-22", d.retention.periods.single().start)
        assertEquals(6, d.habits.list.size)
        assertFalse(d.settings.backupIncludesRetention)
    }

    @Test fun v2RoundTrips() {
        val d = Migration.migrate(v1).copy(weighIns = mapOf("2026-12-04" to 78.4))
        val text = Migration.json.encodeToString(AppData.serializer(), d)
        assertEquals(d, Migration.migrate(text))
    }

    @Test fun retentionCanBeLeftOutOfBackups() {
        val text = Migration.json.encodeToString(AppData.serializer(), AppData())
        val stripped = Migration.withoutKey(text, "retention")
        assertTrue(Migration.hasKey(text, "retention"))
        assertFalse(Migration.hasKey(stripped, "retention"))
        // Still loads; retention falls back to defaults (the importer keeps the phone's own).
        assertEquals(AppData().training, Migration.migrate(stripped).training)
    }

    @Test(expected = IllegalStateException::class)
    fun refusesNewerSchemas() {
        Migration.migrate("""{"schemaVersion":99}""")
    }
}
