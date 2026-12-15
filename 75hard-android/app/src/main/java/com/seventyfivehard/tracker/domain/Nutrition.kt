package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyProfile
import com.seventyfivehard.tracker.data.FoodEntry
import com.seventyfivehard.tracker.data.Goal
import com.seventyfivehard.tracker.data.Macros
import com.seventyfivehard.tracker.data.Meal
import com.seventyfivehard.tracker.data.Sex
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

object Nutrition {
    /** Energy in 1 kg of body weight change, the usual rule of thumb. */
    const val KCAL_PER_KG = 7700.0

    /** Protein per meal that maximises muscle building, per kg of body weight. */
    const val PROTEIN_PER_MEAL_PER_KG = 0.4

    fun entries(d: AppData, date: LocalDate): List<FoodEntry> =
        d.nutrition.entries.filter { it.date == date.toString() }

    fun total(entries: List<FoodEntry>): Macros = entries.fold(Macros()) { acc, e -> acc + e.total }

    fun dayTotal(d: AppData, date: LocalDate): Macros = total(entries(d, date))

    fun byMeal(d: AppData, date: LocalDate): Map<Meal, List<FoodEntry>> =
        Meal.entries.associateWith { m -> entries(d, date).filter { it.meal == m } }

    /** Values for [grams] of a food given per 100 g. */
    fun scale(per100: Macros, grams: Double): Macros = per100 * (grams / 100.0)

    /** The meal that fits the clock: before 10:30 breakfast, before 15:00 lunch, before 17:00 a snack, then dinner. */
    fun mealFor(hour: Int, minute: Int): Meal {
        val t = hour * 60 + minute
        return when {
            t < 10 * 60 + 30 -> Meal.BREAKFAST
            t < 15 * 60 -> Meal.LUNCH
            t < 17 * 60 -> Meal.SNACK
            else -> Meal.DINNER
        }
    }

    // ------------------------------------------------------------ weight

    fun latestWeight(d: AppData, upTo: LocalDate): Double? =
        d.weighIns.filterKeys { !LocalDate.parse(it).isAfter(upTo) }.toSortedMap().values.lastOrNull()

    /**
     * Smoothed weight: an exponential moving average over the weigh-ins, so one salty dinner
     * doesn't move the line. Returns one point per weigh-in date.
     */
    fun trend(weighIns: Map<String, Double>, alpha: Double = 0.25): List<Pair<LocalDate, Double>> {
        var t: Double? = null
        return weighIns.toSortedMap().map { (date, kg) ->
            val next = t?.let { it + alpha * (kg - it) } ?: kg
            t = next
            LocalDate.parse(date) to next
        }
    }

    /** Least-squares slope in kg per day, or null with fewer than two points. */
    fun slopePerDay(points: List<Pair<LocalDate, Double>>): Double? {
        if (points.size < 2) return null
        val x0 = points.first().first
        val xs = points.map { ChronoUnit.DAYS.between(x0, it.first).toDouble() }
        val ys = points.map { it.second }
        val mx = xs.average()
        val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den == 0.0) return null
        return xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den
    }

    // ------------------------------------------------------------ targets

    /** Mifflin-St Jeor resting energy. */
    fun bmr(p: BodyProfile, weightKg: Double, age: Int): Double =
        10 * weightKg + 6.25 * p.heightCm - 5 * age + if (p.sex == Sex.MALE) 5 else -161

    enum class TdeeSource { FORMULA, YOUR_DATA }

    data class Tdee(val kcal: Double, val source: TdeeSource, val formula: Double, val loggedDays: Int, val weightChangePerWeek: Double?,
        /** True when the formula starts from a recent body scan's measured BMR. */
        val bmrFromScan: Boolean = false)

    /** Days needed with food logged, in the last 21, before your own data replaces the formula. */
    const val ADAPTIVE_MIN_DAYS = 10

    /**
     * Daily energy use. Starts from the formula; once you've logged food on enough days and
     * weighed in across at least 10 days, it switches to what your data shows:
     * average intake minus the energy behind your weight change. Kept within 25% of the formula.
     */
    fun tdee(d: AppData, today: LocalDate): Tdee? {
        val p = d.nutrition.profile ?: return null
        val weight = latestWeight(d, today) ?: return null
        // A recent body scan measured your resting energy; that beats the formula's estimate.
        val scanBmr = BodyScans.recentBmr(d, today)
        val formula = (scanBmr?.toDouble() ?: bmr(p, weight, today.year - p.birthYear)) * p.activity.factor
        val from = today.minusDays(21)
        val to = today.minusDays(1)
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        val intakes = days.map { dayTotal(d, it).kcal }.filter { it > 0 }
        val weights = d.weighIns
            .filterKeys { LocalDate.parse(it).let { x -> !x.isBefore(from) && !x.isAfter(today) } }
            .toSortedMap().map { (k, v) -> LocalDate.parse(k) to v }
        val span = if (weights.size >= 2) ChronoUnit.DAYS.between(weights.first().first, weights.last().first) else 0
        val slope = if (span >= 10) slopePerDay(weights) else null
        if (intakes.size < ADAPTIVE_MIN_DAYS || slope == null) {
            return Tdee(formula, TdeeSource.FORMULA, formula, intakes.size, slope?.times(7), bmrFromScan = scanBmr != null)
        }
        val observed = intakes.average() - slope * KCAL_PER_KG
        return Tdee(observed.coerceIn(formula * 0.75, formula * 1.25), TdeeSource.YOUR_DATA, formula, intakes.size, slope * 7, bmrFromScan = scanBmr != null)
    }

    data class Targets(
        val kcal: Int,
        val protein: Int,
        val carbs: Int,
        val fat: Int,
        val tdee: Tdee?,
        val manualKcal: Boolean,
        val manualProtein: Boolean,
    )

    /** Protein per kg of body weight: higher while losing fat to keep muscle. */
    fun proteinPerKg(goal: Goal): Double = if (goal == Goal.LOSE || goal == Goal.LOSE_SLOW) 2.2 else 1.8

    /** Daily targets, or null when there's neither a profile with a weigh-in nor manual numbers. */
    fun targets(d: AppData, today: LocalDate): Targets? {
        val n = d.nutrition
        val t = tdee(d, today)
        val weight = latestWeight(d, today)
        val autoKcal = t?.let { it.kcal + (n.profile?.goal?.kcalDelta ?: 0) }
        val kcal = n.manualKcal?.toDouble() ?: autoKcal ?: return null
        val autoProtein = if (weight != null && n.profile != null) weight * proteinPerKg(n.profile.goal) else null
        val protein = n.manualProtein?.toDouble() ?: autoProtein ?: kcal * 0.25 / 4
        val fat = n.manualFat?.toDouble() ?: (kcal * 0.25 / 9)
        val carbs = n.manualCarbs?.toDouble() ?: ((kcal - protein * 4 - fat * 9) / 4).coerceAtLeast(0.0)
        return Targets(kcal.roundToInt(), protein.roundToInt(), carbs.roundToInt(), fat.roundToInt(), t, n.manualKcal != null, n.manualProtein != null)
    }

    /** Ticks the "Hit protein and calories" habit: protein within 10% of target and calories between 75% and 110%. */
    fun hitTargets(d: AppData, date: LocalDate): Boolean {
        val t = targets(d, date) ?: return false
        val day = dayTotal(d, date)
        return day.protein >= t.protein * 0.9 && day.kcal >= t.kcal * 0.75 && day.kcal <= t.kcal * 1.10
    }

    /** Grams of protein a meal should reach, from body weight; null without a weigh-in. */
    fun proteinPerMeal(d: AppData, date: LocalDate): Int? = latestWeight(d, date)?.let { (it * PROTEIN_PER_MEAL_PER_KG).roundToInt() }

    // ------------------------------------------------------------ sanity

    /** Energy from the macros: 4 kcal per gram of protein and carbs, 9 per gram of fat. */
    fun kcalFromMacros(m: Macros): Double = m.protein * 4 + m.carbs * 4 + m.fat * 9

    /**
     * Cleans up an estimate: negative numbers become 0, and when the stated calories disagree with
     * the macros by more than 25% the macros win. Food can't be denser than pure fat (9 kcal/g),
     * so calories above 9.5 per gram are capped.
     */
    fun guard(m: Macros, grams: Double?): Macros {
        var x = Macros(m.kcal.coerceAtLeast(0.0), m.protein.coerceAtLeast(0.0), m.carbs.coerceAtLeast(0.0), m.fat.coerceAtLeast(0.0))
        val fromMacros = kcalFromMacros(x)
        if (fromMacros > 0 && (x.kcal == 0.0 || kotlin.math.abs(x.kcal - fromMacros) / fromMacros > 0.25)) x = x.copy(kcal = fromMacros)
        if (grams != null && grams > 0 && x.kcal / grams > 9.5) {
            val f = grams * 9.5 / x.kcal
            x = x * f
        }
        return x
    }
}
