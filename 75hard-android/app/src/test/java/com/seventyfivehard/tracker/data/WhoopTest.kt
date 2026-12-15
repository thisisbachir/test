package com.seventyfivehard.tracker.data

import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.SessionDay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Records shaped like the samples in WHOOP's API v2 docs. */
class WhoopTest {
    private fun records(s: String): List<JsonObject> = Json.parseToJsonElement(s).jsonObject["records"]!!.jsonArray.map { it.jsonObject }

    private val sleeps = records("""
        {"records":[
          {"id":"s-1","cycle_id":93845,"user_id":10129,"created_at":"2026-12-15T07:30:00.000Z","updated_at":"2026-12-15T07:30:00.000Z",
           "start":"2026-12-14T15:10:00.000Z","end":"2026-12-14T23:40:00.000Z","timezone_offset":"+08:00","nap":false,"score_state":"SCORED",
           "score":{"stage_summary":{"total_in_bed_time_milli":30600000,"total_awake_time_milli":1800000,"total_no_data_time_milli":0,
             "total_light_sleep_time_milli":14905851,"total_slow_wave_sleep_time_milli":6630370,"total_rem_sleep_time_milli":5879573,
             "sleep_cycle_count":3,"disturbance_count":12},"respiratory_rate":16.1,"sleep_performance_percentage":92,
             "sleep_consistency_percentage":90,"sleep_efficiency_percentage":91.7}},
          {"id":"s-nap","start":"2026-12-15T06:00:00.000Z","end":"2026-12-15T06:40:00.000Z","timezone_offset":"+08:00","nap":true,"score_state":"SCORED",
           "score":{"stage_summary":{"total_in_bed_time_milli":2400000,"total_awake_time_milli":0},"sleep_performance_percentage":10}}
        ],"next_token":null}
    """)

    private val recoveries = records("""
        {"records":[{"cycle_id":93845,"sleep_id":"s-1","user_id":10129,"created_at":"2026-12-14T23:45:00.000Z","updated_at":"2026-12-14T23:50:00.000Z",
          "score_state":"SCORED","score":{"user_calibrating":false,"recovery_score":28,"resting_heart_rate":61,"hrv_rmssd_milli":38.46,
          "spo2_percentage":95.6875,"skin_temp_celsius":33.7}}]}
    """)

    private val cycles = records("""
        {"records":[{"id":93845,"user_id":10129,"created_at":"2026-12-14T23:45:00.000Z","updated_at":"2026-12-15T14:00:00.000Z",
          "start":"2026-12-14T23:40:00.000Z","timezone_offset":"+08:00","score_state":"SCORED",
          "score":{"strain":12.36,"kilojoule":10460.0,"average_heart_rate":72,"max_heart_rate":171}}]}
    """)

    private val workouts = records("""
        {"records":[{"id":"w-1","v1_id":1043,"user_id":9012,"created_at":"2026-12-15T12:00:00.000Z","updated_at":"2026-12-15T12:00:00.000Z",
          "start":"2026-12-15T10:30:00.000Z","end":"2026-12-15T12:00:00.000Z","timezone_offset":"+08:00","sport_name":"soccer",
          "score_state":"SCORED","score":{"strain":14.2,"average_heart_rate":151,"max_heart_rate":186,"kilojoule":3138.0,"percent_recorded":100},
          "sport_id":7}]}
    """)

    @Test fun mergesIntoLocalDays() {
        val days = Whoop.merge(emptyMap(), Whoop.Fetched(sleeps, recoveries, cycles, workouts))
        // Woke at 07:40 on the 15th in UTC+8: sleep and recovery belong to the 15th.
        val d = days.getValue("2026-12-15")
        assertEquals(28, d.recovery)
        assertEquals(38.5, d.hrv!!, 0.001)
        assertEquals(61, d.restingHr)
        assertEquals(8.0, d.sleepHours!!, 0.001) // 8.5 h in bed - 0.5 h awake; the nap is ignored
        assertEquals(92, d.sleepPerformance)
        assertEquals(12.4, d.strain!!, 0.001)
        assertEquals(2500, d.kcal) // 10,460 kJ / 4.184
        val w = d.workouts.single()
        assertEquals("soccer", w.sport)
        assertEquals(90, w.minutes)
        assertEquals("2026-12-15T18:30", w.start)
        assertEquals(750, w.kcal)
        assertNull(days["2026-12-14"])
    }

    @Test fun syncingAgainUpdatesWithoutDuplicates() {
        val once = Whoop.merge(emptyMap(), Whoop.Fetched(sleeps, recoveries, cycles, workouts))
        val twice = Whoop.merge(once, Whoop.Fetched(sleeps, recoveries, cycles, workouts))
        assertEquals(once, twice)
        assertEquals(1, twice.getValue("2026-12-15").workouts.size)
    }

    @Test fun zonesAndSports() {
        assertEquals(Whoop.Zone.GREEN, Whoop.zone(67))
        assertEquals(Whoop.Zone.YELLOW, Whoop.zone(34))
        assertEquals(Whoop.Zone.RED, Whoop.zone(33))
        assertTrue(Whoop.isFootball("soccer"))
        assertTrue(Whoop.isFootball("Football"))
        assertFalse(Whoop.isFootball("american football"))
        assertFalse(Whoop.isFootball("running"))
    }

    @Test fun signInUrlAndTokens() {
        val url = Whoop.authUrl("my-client", "abcd1234")
        assertTrue(url.startsWith("https://api.prod.whoop.com/oauth/oauth2/auth?response_type=code&client_id=my-client"))
        assertTrue(url.contains("redirect_uri=baxmax%3A%2F%2Fwhoop%2Fcallback"))
        assertTrue(url.contains("scope=offline+read%3Arecovery"))
        assertEquals(8, Whoop.newState().length)
        val t = Whoop.parseTokens("""{"access_token":"a","expires_in":3600,"refresh_token":"r","scope":"offline","token_type":"bearer"}""", 1_000_000)
        assertEquals("r", t.refresh)
        assertEquals(1_000_000 + 3540_000L, t.expiresAt)
    }

    @Test fun whoopSleepTicksTheSleepHabit() {
        val habit = Habit("sleep", "Sleep 7+ hours")
        val day = LocalDate.of(2026, 12, 15)
        val good = AppData(whoop = WhoopData(days = mapOf("2026-12-15" to WhoopDay(sleepHours = 7.2))))
        val short = AppData(whoop = WhoopData(days = mapOf("2026-12-15" to WhoopDay(sleepHours = 6.4))))
        assertTrue(Life.habitDone(good, habit, day))
        assertFalse(Life.habitDone(short, habit, day))
    }

    @Test fun lighterSessionDropsOneSetFromUntouchedExercises() {
        val s = Training.newSession(1, LocalDate.of(2026, 12, 16), SessionDay.LOWER_A, 2)
        val started = s.copy(exercises = s.exercises.mapIndexed { i, l -> if (i == 0) l.copy(sets = l.sets.mapIndexed { j, x -> if (j == 0) x.copy(done = true) else x }) else l })
        val light = Training.lighten(started)
        assertTrue(light.lightened)
        assertEquals(started.exercises[0].sets.size, light.exercises[0].sets.size) // already started: untouched
        assertEquals(started.exercises[1].sets.size - 1, light.exercises[1].sets.size) // 3 -> 2
        assertTrue(light.exercises.all { it.sets.size >= 2 || it == started.exercises.first { o -> o.exerciseId == it.exerciseId } })
    }
}
