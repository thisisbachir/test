package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyScan
import com.seventyfivehard.tracker.data.CoachData
import com.seventyfivehard.tracker.data.PostureFinding
import com.seventyfivehard.tracker.data.RetentionData
import com.seventyfivehard.tracker.data.RetentionDay
import com.seventyfivehard.tracker.data.WhoopData
import com.seventyfivehard.tracker.data.WhoopDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CoachTest {
    private val today = LocalDate.of(2026, 12, 15)

    private fun scan(id: Long, date: String, fat: Double, smm: Double, seg: Map<String, Double> = emptyMap(), posture: List<PostureFinding> = emptyList()) =
        BodyScan(id, "${date}T18:00:00+08:00", weight = 60.0, bodyFatPct = fat, skeletalMuscleKg = smm, segMuscle = seg, posture = posture)

    @Test fun fatUpMuscleDown() {
        val d = AppData(bodyScans = listOf(scan(1, "2026-10-14", 11.2, 29.0), scan(2, "2026-11-25", 14.5, 28.1)))
        val tip = Coach.insights(d, today).first()
        assertEquals("Fat up, muscle down", tip.title)
        assertTrue(tip.detail.contains("+3.3 points"))
        assertTrue(tip.detail.contains("−0.9 kg"))
        assertTrue(tip.detail.contains("108 g protein")) // 60 kg x 1.8
    }

    @Test fun recompositionIsGoodNews() {
        val d = AppData(bodyScans = listOf(scan(1, "2026-10-01", 15.0, 30.0), scan(2, "2026-11-20", 13.8, 30.6)))
        val tip = Coach.insights(d, today).single()
        assertTrue(tip.good)
    }

    @Test fun postureAndBalanceSuggestExercises() {
        val posture = listOf(
            PostureFinding("pelvis", "Anterior tilt of pelvis", 1, "Mild"),
            PostureFinding("uneven_shoulders", "Uneven shoulders", 2, "Moderate"),
            PostureFinding("leg_type", "X/O legs", 0, "Normal"),
        )
        val d = AppData(bodyScans = listOf(scan(2, "2026-11-25", 14.5, 28.1, mapOf("la" to 2.9, "ra" to 2.9, "ll" to 7.0, "rl" to 7.6), posture)))
        val tips = Coach.insights(d, today)
        assertTrue(tips.none { it.title.startsWith("X/O") }) // normal findings aren't tips
        val shoulders = tips.first { it.kind == InsightKind.POSTURE }
        assertEquals("Uneven shoulders: moderate", shoulders.title) // worse grade first
        assertTrue("one_arm_db_row" in shoulders.exercises)
        val balance = tips.first { it.kind == InsightKind.BALANCE }
        assertTrue(balance.detail.contains("legs (left weaker by 8%)"))
        assertTrue("bulgarian_split_squat" in balance.exercises)
    }

    @Test fun dismissedTipsStayHiddenUntilNewData() {
        val d = AppData(bodyScans = listOf(scan(1, "2026-10-14", 11.2, 29.0), scan(2, "2026-11-25", 14.5, 28.1)))
        val id = Coach.insights(d, today).first().id
        val hidden = d.copy(coach = CoachData(dismissed = mapOf(id to "2026-12-15")))
        assertTrue(Coach.insights(hidden, today).none { it.id == id })
        val newScan = hidden.copy(bodyScans = hidden.bodyScans + scan(3, "2026-12-14", 15.0, 28.0))
        assertTrue(Coach.insights(newScan, today).any { it.title == "Fat up, muscle down" })
    }

    @Test fun lowRecovery() {
        val days = (0..6).associate { today.minusDays(it.toLong()).toString() to WhoopDay(recovery = 30, sleepHours = 6.0) }
        val tip = Coach.insights(AppData(whoop = WhoopData(connected = true, days = days)), today).single()
        assertEquals(InsightKind.RECOVERY, tip.kind)
        assertTrue(tip.title.contains("30%"))
    }

    @Test fun contextLeavesOutPrivateThings() {
        val d = AppData(
            retention = RetentionData(label = "SecretLabel", daily = mapOf("2026-12-14" to RetentionDay(urge = 4, note = "private note"))),
            bodyScans = listOf(scan(2, "2026-11-25", 14.5, 28.1)),
        )
        val text = CoachContext.summary(d, today)
        assertFalse(text.contains("SecretLabel"))
        assertFalse(text.contains("private note"))
        assertFalse(text.contains("etention"))
        assertTrue(text.contains("2026-11-25: 60.0, 14.5%, 28.1"))
        assertTrue(text.contains("[id UPPER_A]"))
    }

    @Test fun readsTheCoachesSuggestions() {
        val reply = """Do glute work twice a week.

ADD: LOWER_A | Barbell hip thrust | 3 | 8-12
ADD: UPPER_B | Side plank | 3 | 30s
ADD: NOPE | Bench press | 3 | 5
ADD: LOWER_A | Some exercise nobody has heard of | 3 | 10"""
        assertEquals("Do glute work twice a week.", CoachAi.display(reply))
        val p = CoachAi.proposals(reply, setOf("LOWER_A", "UPPER_B"))
        assertEquals(listOf("hip_thrust", "side_plank"), p.map { it.exerciseId })
        assertEquals(8, p[0].item.repsMin)
        assertEquals(12, p[0].item.repsMax)
        assertTrue(p[1].item.seconds)
        assertEquals(30, p[1].item.repsMin)
    }
}

class CoachTargetsTest {
    @Test fun readsTargetsThatAddUp() {
        val t = CoachAi.targets("Eat a small surplus.\n\nTARGETS: 2600 | 140 | 330 | 75")!!
        assertEquals(2600, t.kcal); assertEquals(140, t.protein); assertEquals(330, t.carbs); assertEquals(75, t.fat)
        assertEquals("Eat a small surplus.", CoachAi.display("Eat a small surplus.\n\nTARGETS: 2600 | 140 | 330 | 75"))
        // Markdown bold and units are fine.
        assertEquals(2600, CoachAi.targets("**TARGETS:** 2600 kcal | 140 g | 330 g | 75 g")!!.kcal)
        // Numbers that don't add up, or silly ones, are not offered.
        assertEquals(null, CoachAi.targets("TARGETS: 2600 | 140 | 100 | 20"))
        assertEquals(null, CoachAi.targets("TARGETS: 800 | 40 | 100 | 10"))
        assertEquals(null, CoachAi.targets("no numbers here"))
    }

    @Test fun goalAndOwnMacrosFlowThrough() {
        val d = com.seventyfivehard.tracker.data.AppData(
            weighIns = mapOf("2026-12-14" to 60.4),
            nutrition = com.seventyfivehard.tracker.data.NutritionData(
                profile = com.seventyfivehard.tracker.data.BodyProfile(birthYear = 1995, heightCm = 165.0),
                goalWeightLow = 65.0, goalWeightHigh = 68.0, goalNote = "lean and athletic",
                manualKcal = 2600, manualProtein = 140, manualCarbs = 330, manualFat = 75,
            ),
        )
        val text = CoachContext.summary(d, java.time.LocalDate.of(2026, 12, 15))
        assertTrue(text.contains("GOAL: weight 65.0-68.0 kg, \"lean and athletic\"."))
        val t = Nutrition.targets(d, java.time.LocalDate.of(2026, 12, 15))!!
        assertEquals(330, t.carbs)
        assertEquals(75, t.fat)
    }
}
