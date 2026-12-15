package com.seventyfivehard.tracker.data

import com.seventyfivehard.tracker.domain.BodyScans
import com.seventyfivehard.tracker.domain.Nutrition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

/** A made-up report in the shape Youjiu's API returns (no real person's data). */
private val REPORT = """
{"code":0,"message":"","result":{
 "Client":{"name":"Gym"},
 "measurement":{"id":5002,"start_time":"2026-11-20T18:00:00+08:00","email":"someone@example.com","phone":"123",
   "score_constitute":{"score":80}},
 "Composition":{
   "weight":{"value":70.5,"prv":[60,75]},"pbf":{"value":15.2,"prv":[10,20]},"fat":{"value":10.7,"prv":[7,14]},
   "smm":{"value":33.1,"prv":[29,35]},"muscle":{"value":56.0,"prv":[52,60]},"ffm":{"value":59.8,"prv":[55,62]},
   "tbw":{"value":43.0,"prv":[40,46]},"protein":{"value":12.0,"prv":[11,13]},"mineral":{"value":4.1,"prv":[3.8,4.4]},
   "bmr":{"value":1650,"prv":[1550,1700]},"vfi":{"value":5,"prv":[1,9]},"bmi":{"value":23.0,"prv":[18.5,24]},
   "body_age":{"value":29.0},"whfr":{"value":0.86,"prv":[0.8,0.9]},
   "segmental_muscle":{"la":{"value":3.2},"ra":{"value":3.4},"tr":{"value":25.0},"ll":{"value":9.0},"rl":{"value":9.1},"arm":{"value":6.6}},
   "segmental_fat":{"la":{"value":0.5},"ra":{"value":0.5},"tr":{"value":5.0},"ll":{"value":1.8},"rl":{"value":1.8}}},
 "Girth":{"girth_dis":{"chest":98.0,"waist":80.5,"hip":95.0,"shoulder":0,"la":31.0,"ra":31.5,"lt":55.0,"rt":55.2,"whr":0.85}},
 "Posture":{"items":{
   "cervical_spine_front":{"name":"Neck forward","grade":1,"grade_name":"Mild","value":7.0,"unit":"°",
     "describe":{"name":"Neck forward","reason":"Looking down at a phone.","discomfort":"Neck pain.","suggest_children":"Parents should..."}},
   "leg_type":{"name":"X/O legs","grade":0,"grade_name":"Normal","value":178.0,"unit":"°","describe":{}}}},
 "MeasTrend":[
   {"id":5001,"start_time":"2026-10-20T18:00:00+08:00","weight":71.5,"pbf":17.0,"smm":32.5,"body_age":30.0,
    "detail":{"pbf":{"value":17.0,"prv":[10,20]},"smm":{"value":32.5},"bmr":{"value":1630},"vfi":{"value":6}}},
   {"id":5002,"start_time":"2026-11-20T18:00:00+08:00","weight":70.5}
 ]}}
""".trimIndent()

class YoujiuTest {
    @Test fun findsTheLinkInText() {
        val l = Youjiu.parseLink("Your report: https://mini-fit-butler-client.youjiuhealth.com/index.html#/subPack/report/body-resume/body-resume?type=u-plus&id=5002&token=youjiu.5002.1.abc&lang=zh&timezone= thanks")!!
        assertEquals("mini-fit-butler-client.youjiuhealth.com", l.host)
        assertEquals(5002L, l.id)
        assertEquals("youjiu.5002.1.abc", l.token)
        assertEquals("u-plus", l.type)
        assertNull(Youjiu.parseLink("https://example.com/?id=1&token=x"))
        assertNull(Youjiu.parseLink("https://mini-fit-butler-client.youjiuhealth.com/index.html#/x?id=5002"))
    }

    @Test fun parsesReportAndTrend() {
        val scans = Youjiu.parse(REPORT)
        assertEquals(listOf(5001L, 5002L), scans.map { it.id })
        val s = scans.last()
        assertEquals(70.5, s.weight)
        assertEquals(15.2, s.bodyFatPct)
        assertEquals(33.1, s.skeletalMuscleKg)
        assertEquals(1650, s.bmr)
        assertEquals(5, s.visceralFat)
        assertEquals(80, s.score)
        assertEquals("2026-11-20", s.date)
        assertEquals(10.0, s.ranges.getValue("bodyFatPct").low, 0.0)
        assertEquals(setOf("la", "ra", "tr", "ll", "rl"), s.segMuscle.keys)
        assertEquals(80.5, s.girth["waist"])
        assertTrue("shoulder" !in s.girth) // zero means not measured
        // Findings sorted worst first; texts written for parents are not used.
        assertEquals("Neck forward", s.posture.first().name)
        assertEquals("", s.posture.first().advice)
        assertEquals("Neck pain.", s.posture.first().discomfort)
        // The trend entry keeps its own details and summary numbers.
        val old = scans.first()
        assertEquals(71.5, old.weight)
        assertEquals(17.0, old.bodyFatPct)
        assertEquals(1630, old.bmr)
        assertTrue(old.posture.isEmpty())
    }

    @Test fun errorsAreReadable() {
        try { Youjiu.parse("""{"code":-1,"message":"field \"agent_id\" is not set"}"""); fail() } catch (e: YoujiuException) { assertTrue(e.message!!.contains("agent_id")) }
        try { Youjiu.parse("<html>"); fail() } catch (e: YoujiuException) { }
    }

    @Test fun importAddsWeighInsAndFeedsFoodTargets() {
        val scans = Youjiu.parse(REPORT)
        val start = AppData(weighIns = mapOf("2026-11-20" to 70.0))
        val r = BodyScans.import(start, scans)
        assertEquals(2, r.added)
        assertEquals(70.0, r.data.weighIns["2026-11-20"]) // your own weigh-in wins
        assertEquals(71.5, r.data.weighIns["2026-10-20"])
        // Importing again adds nothing new and keeps the full scan's posture.
        val again = BodyScans.import(r.data, listOf(scans.last().copy(posture = emptyList())))
        assertEquals(0, again.added)
        assertEquals(2, again.data.bodyScans.last().posture.size)
        assertEquals(1650, BodyScans.recentBmr(r.data, LocalDate.of(2026, 12, 15)))
        assertNull(BodyScans.recentBmr(r.data, LocalDate.of(2027, 3, 1)))
        // The measured BMR replaces the formula's.
        val withProfile = r.data.copy(nutrition = NutritionData(profile = BodyProfile(birthYear = 1995, heightCm = 178.0)))
        val tdee = Nutrition.tdee(withProfile, LocalDate.of(2026, 12, 15))!!
        assertTrue(tdee.bmrFromScan)
        assertEquals(1650 * withProfile.nutrition.profile!!.activity.factor, tdee.formula, 0.01)
    }

    @Test fun rangePositions() {
        assertEquals(-1, BodyScans.position(5.0, 6.0, 10.0))
        assertEquals(0, BodyScans.position(8.0, 6.0, 10.0))
        assertEquals(1, BodyScans.position(11.0, 6.0, 10.0))
        assertNull(BodyScans.position(8.0, null, 10.0))
    }
}
