package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyScan
import com.seventyfivehard.tracker.program.Library
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

enum class InsightKind(val label: String) { BODY("Body"), POSTURE("Posture"), BALANCE("Balance"), TRAINING("Training"), RECOVERY("Recovery"), FOOD("Food") }

/**
 * One piece of coaching from your own data. [id] changes when the data behind it changes, so a
 * dismissed tip comes back only when something new shows up. [exercises] can be added to a routine.
 */
data class Insight(
    val id: String,
    val kind: InsightKind,
    val title: String,
    val detail: String,
    val priority: Int,
    val exercises: List<String> = emptyList(),
    val good: Boolean = false,
)

/** Rule-based coaching from body scans, training, recovery and food. No network, no AI. */
object Coach {
    private val day = DateTimeFormatter.ofPattern("d MMM")
    private fun fmt(v: Double, d: Int = 1) = "%.${d}f".format(v)
    private fun signed(v: Double, d: Int = 1) = (if (v >= 0) "+" else "−") + fmt(abs(v), d)

    /** Corrective work for each posture finding the scanner reports. */
    private val postureFixes: Map<String, Pair<String, List<String>>> = mapOf(
        "pelvis" to ("Strong glutes and abs hold the pelvis level; tight hip flexors tip it forward. Add glute and core work and stretch the front of the hips." to
            listOf("hip_thrust", "dead_bug", "Kneeling_Hip_Flexor")),
        "pelvis_right" to ("A tucked-under pelvis usually comes with tight hamstrings and a weak lower back. Stretch the hamstrings and train the back extensors." to
            listOf("Hamstring_Stretch", "Superman")),
        "pelvis_flank" to ("One hip sits higher. Single-leg work and side planks even out the hip muscles." to
            listOf("bulgarian_split_squat", "side_plank")),
        "cervical_spine_front" to ("The head drifts ahead of the shoulders. Chin tucks in the posture routine plus upper-back pulling bring it back." to
            listOf("face_pull", "Band_Pull_Apart")),
        "round_shouldered_hunchback" to ("Tight chest, weak upper back. Pull more than you push and open the chest." to
            listOf("face_pull", "reverse_fly", "Dynamic_Chest_Stretch")),
        "uneven_shoulders" to ("One shoulder sits higher. One-arm carries and rows train each side on its own; start with the lower side." to
            listOf("Farmers_Walk", "one_arm_db_row", "side_plank")),
        "hyperextended_knee" to ("Knees lock back when standing. Strengthen the hamstrings and keep a soft knee in standing lifts." to
            listOf("lying_leg_curl")),
        "leg_type" to ("Knees drift in or out. Strengthen the outer hips and keep knees over toes in squats." to
            listOf("Thigh_Abductor", "side_plank")),
    )

    fun insights(d: AppData, today: LocalDate): List<Insight> {
        val out = mutableListOf<Insight>()
        val scans = d.bodyScans.sortedBy { it.time }
        val latest = scans.lastOrNull()
        if (latest != null) {
            body(scans, latest, d, today)?.let(out::add)
            latest.visceralFat?.takeIf { it >= 10 }?.let { v ->
                out += Insight("visceral:${latest.id}", InsightKind.BODY, "Visceral fat is high ($v)",
                    "Fat around the organs goes down fastest with a small calorie deficit plus daily walking (8-10k steps) and enough sleep.", 75)
            }
            balance(latest)?.let(out::add)
            latest.posture.filter { it.grade > 0 }.forEach { f ->
                val fix = postureFixes[f.key]
                out += Insight(
                    "posture:${f.key}:${latest.id}", InsightKind.POSTURE,
                    "${f.name}: ${f.gradeName.ifBlank { "found" }.lowercase()}",
                    (fix?.first ?: "Keep doing the posture routine on your off days.") +
                        if (f.key in BodyScans.routineCovers) " Your posture routine covers this too." else "",
                    55 + f.grade * 10,
                    fix?.second.orEmpty(),
                )
            }
        }
        training(d, today)?.let(out::add)
        recovery(d, today)?.let(out::add)
        food(d, today)?.let(out::add)
        return out.filter { it.id !in d.coach.dismissed }.sortedByDescending { it.priority }
    }

    /** Fat and muscle change against a scan 3-10 weeks earlier (or the earliest). */
    private fun body(scans: List<BodyScan>, latest: BodyScan, d: AppData, today: LocalDate): Insight? {
        val latestDate = LocalDate.parse(latest.date)
        val earlier = scans.filter { it.time < latest.time && LocalDate.parse(it.date).isBefore(latestDate.minusDays(20)) }
        val ref = earlier.lastOrNull { !LocalDate.parse(it.date).isBefore(latestDate.minusWeeks(10)) } ?: earlier.lastOrNull() ?: return null
        val df = (latest.bodyFatPct ?: return null) - (ref.bodyFatPct ?: return null)
        val dm = (latest.skeletalMuscleKg ?: return null) - (ref.skeletalMuscleKg ?: return null)
        val since = LocalDate.parse(ref.date).format(day)
        val change = "Body fat ${signed(df)} points, skeletal muscle ${signed(dm)} kg since $since."
        val weight = latest.weight ?: Nutrition.latestWeight(d, today) ?: 70.0
        val protein = (weight * 1.8).roundToInt()
        val id = "body:${latest.id}"
        return when {
            df >= 1.0 && dm <= -0.3 -> Insight(id, InsightKind.BODY, "Fat up, muscle down",
                "$change That usually means too little protein or training, with calories above what you burn. Eat about $protein g protein a day, " +
                    "keep every planned set, and trim about 200 kcal a day until the next scan.", 90)
            df <= -0.5 && dm >= 0.2 -> Insight(id, InsightKind.BODY, "Recomposition is working",
                "$change You're losing fat and gaining muscle at the same time. Keep the plan as it is.", 40, good = true)
            df <= -0.5 && dm <= -0.5 -> Insight(id, InsightKind.BODY, "Losing muscle with the fat",
                "$change Slow the cut to about 0.5% of body weight a week, eat ${(weight * 2.2).roundToInt()} g protein, and keep the heavy compound lifts.", 85)
            df >= 1.0 && dm >= 0.3 -> Insight(id, InsightKind.BODY, "Gaining, partly as fat",
                "$change A smaller surplus (about 200 kcal) keeps more of the gain as muscle.", 60)
            else -> Insight(id, InsightKind.BODY, "Body composition steady", "$change Small changes; the next scans will show the trend.", 20, good = true)
        }
    }

    /** Left-right muscle differences of 5% or more. */
    private fun balance(s: BodyScan): Insight? {
        fun gap(l: String, r: String): Pair<Double, String>? {
            val a = s.segMuscle[l] ?: return null
            val b = s.segMuscle[r] ?: return null
            val g = abs(a - b) / maxOf(a, b)
            return if (g >= 0.05) g to (if (a < b) "left" else "right") else null
        }
        val arms = gap("la", "ra")
        val legs = gap("ll", "rl")
        if (arms == null && legs == null) return null
        val parts = listOfNotNull(
            arms?.let { "arms (${it.second} weaker by ${(it.first * 100).roundToInt()}%)" },
            legs?.let { "legs (${it.second} weaker by ${(it.first * 100).roundToInt()}%)" },
        )
        val ex = (if (arms != null) listOf("one_arm_db_row", "Dumbbell_One-Arm_Shoulder_Press") else emptyList()) +
            (if (legs != null) listOf("bulgarian_split_squat", "Single_Leg_Glute_Bridge") else emptyList())
        return Insight("balance:${s.id}", InsightKind.BALANCE, "Left and right differ",
            "Your ${parts.joinToString(" and ")}. Add single-side sets: start with the weaker side and do the same reps on the other.", 70, ex)
    }

    /** Last full week against the plan: muscles that got under half their planned sets. */
    private fun training(d: AppData, today: LocalDate): Insight? {
        val t = d.training
        val lastMonday = Life.weekStart(today).minusWeeks(1)
        val recent = Training.finishedSessions(t, today.minusDays(13), today)
        if (t.sessions.any { it.finished } && recent.isEmpty()) {
            return Insight("idle:${Life.weekStart(today)}", InsightKind.TRAINING, "No workouts in two weeks",
                "Start with one easy session this week: your usual routine at about 80% of the weights.", 80)
        }
        if (Training.finishedSessions(t, lastMonday, lastMonday.plusDays(6)).isEmpty()) return null
        val done = Training.muscleSets(t, lastMonday)
        val planned = Training.plannedMuscleSets(t)
        val short = planned.filter { (m, p) -> p >= 6 && (done[m] ?: 0.0) < p * 0.5 }.keys.sortedByDescending { planned[it] }
        if (short.isEmpty()) return null
        val names = short.take(3).joinToString(", ") { it.label.lowercase() }
        return Insight("volume:$lastMonday", InsightKind.TRAINING, "Short on sets last week",
            "Under half the planned sets for $names. Finishing every planned set matters more than adding new exercises.", 50)
    }

    /** WHOOP: a low week of recovery or sleep. */
    private fun recovery(d: AppData, today: LocalDate): Insight? {
        val days = (0..6).mapNotNull { d.whoop.days[today.minusDays(it.toLong()).toString()] }
        val rec = days.mapNotNull { it.recovery }
        val sleep = days.mapNotNull { it.sleepHours }
        if (rec.size >= 4 && rec.average() < 45) {
            return Insight("recovery:${Life.weekStart(today)}", InsightKind.RECOVERY, "Low recovery this week (${rec.average().roundToInt()}%)",
                "Lighten the next workouts (one set fewer, same weights) and protect sleep. Hard training on low recovery adds fatigue, not muscle.", 75)
        }
        if (sleep.size >= 4 && sleep.average() < 7.0) {
            return Insight("sleep:${Life.weekStart(today)}", InsightKind.RECOVERY, "Sleep under 7 hours (${fmt(sleep.average())} h)",
                "Muscle is built while you sleep. A fixed bedtime and no screens for the last 30 minutes are the easiest wins.", 55)
        }
        return null
    }

    /** Protein in the last 7 days against the target. */
    private fun food(d: AppData, today: LocalDate): Insight? {
        val target = Nutrition.targets(d, today)?.protein ?: return null
        val logged = (1..7).map { Nutrition.dayTotal(d, today.minusDays(it.toLong())) }.filter { it.kcal > 0 }
        if (logged.size < 4) return null
        val avg = logged.map { it.protein }.average()
        if (avg >= target * 0.85) return null
        return Insight("protein:${Life.weekStart(today)}", InsightKind.FOOD, "Protein short (${avg.roundToInt()} of $target g)",
            "Add a protein source to each meal: eggs, Greek yogurt, tofu, chicken, fish or a shake.", 65)
    }

    /** Exercises worth showing for a tip, skipping any the library doesn't have. */
    fun exerciseNames(ids: List<String>, d: AppData): List<Pair<String, String>> =
        ids.mapNotNull { id -> Library.entry(id, d.training.customExercises)?.let { id to it.name } }
}
