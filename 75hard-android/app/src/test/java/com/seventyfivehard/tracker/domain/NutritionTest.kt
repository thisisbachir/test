package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyProfile
import com.seventyfivehard.tracker.data.FoodEntry
import com.seventyfivehard.tracker.data.FoodSource
import com.seventyfivehard.tracker.data.Goal
import com.seventyfivehard.tracker.data.Macros
import com.seventyfivehard.tracker.data.Meal
import com.seventyfivehard.tracker.data.NutritionData
import com.seventyfivehard.tracker.data.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NutritionTest {
    private val today = LocalDate.of(2026, 12, 10)
    private val profile = BodyProfile(Sex.MALE, birthYear = 1996, heightCm = 180.0, goal = Goal.MAINTAIN)

    private fun entry(date: LocalDate, kcal: Double, protein: Double = 0.0, meal: Meal = Meal.LUNCH) =
        FoodEntry(date.toEpochDay(), date.toString(), meal, "food", total = Macros(kcal, protein, 0.0, 0.0), source = FoodSource.QUICK)

    @Test fun mifflinStJeor() {
        // 10*80 + 6.25*180 - 5*30 + 5 = 1780
        assertEquals(1780.0, Nutrition.bmr(profile, 80.0, 30), 0.001)
        assertEquals(1614.0, Nutrition.bmr(profile.copy(sex = Sex.FEMALE), 80.0, 30) + 0.0, 1.0)
    }

    @Test fun noTargetsWithoutProfileOrWeight() {
        assertNull(Nutrition.targets(AppData(), today))
        assertNull(Nutrition.targets(AppData(nutrition = NutritionData(profile = profile)), today))
        // Manual numbers work on their own.
        val manual = Nutrition.targets(AppData(nutrition = NutritionData(manualKcal = 2400, manualProtein = 180)), today)!!
        assertEquals(2400, manual.kcal)
        assertEquals(180, manual.protein)
    }

    @Test fun formulaTargetsWithAWeighIn() {
        val d = AppData(weighIns = mapOf("2026-12-09" to 80.0), nutrition = NutritionData(profile = profile))
        val t = Nutrition.targets(d, today)!!
        // age 30, moderate 1.55: 1780 * 1.55 = 2759
        assertEquals(2759, t.kcal)
        assertEquals(144, t.protein) // 1.8 g/kg
        assertEquals(Nutrition.TdeeSource.FORMULA, t.tdee!!.source)
        val cut = Nutrition.targets(d.copy(nutrition = d.nutrition.copy(profile = profile.copy(goal = Goal.LOSE))), today)!!
        assertEquals(2259, cut.kcal)
        assertEquals(176, cut.protein) // 2.2 g/kg
    }

    @Test fun adaptiveTdeeFromYourOwnData() {
        // 14 days eating 2500 kcal while losing 0.5 kg a week: 2500 + 0.5*7700/7 = 3050.
        val days = (1..14).map { today.minusDays(it.toLong()) }
        val weighIns = (0..14).associate { i -> today.minusDays(i.toLong()).toString() to 80.0 - (14 - i) * (0.5 / 7) }
        val d = AppData(
            weighIns = weighIns,
            nutrition = NutritionData(profile = profile, entries = days.map { entry(it, 2500.0) }),
        )
        val t = Nutrition.tdee(d, today)!!
        assertEquals(Nutrition.TdeeSource.YOUR_DATA, t.source)
        assertEquals(3050.0, t.kcal, 5.0)
        assertEquals(-0.5, t.weightChangePerWeek!!, 0.01)
    }

    @Test fun adaptiveNeedsEnoughDays() {
        val d = AppData(
            weighIns = mapOf(today.minusDays(14).toString() to 80.0, today.toString() to 79.5),
            nutrition = NutritionData(profile = profile, entries = (1..5).map { entry(today.minusDays(it.toLong()), 2500.0) }),
        )
        assertEquals(Nutrition.TdeeSource.FORMULA, Nutrition.tdee(d, today)!!.source)
    }

    @Test fun hittingTargetsTicksTheHabit() {
        val base = AppData(nutrition = NutritionData(manualKcal = 2000, manualProtein = 150))
        assertFalse(Nutrition.hitTargets(base, today))
        val ok = base.copy(nutrition = base.nutrition.copy(entries = listOf(entry(today, 1900.0, 140.0))))
        assertTrue(Nutrition.hitTargets(ok, today))
        val over = base.copy(nutrition = base.nutrition.copy(entries = listOf(entry(today, 2400.0, 160.0))))
        assertFalse(Nutrition.hitTargets(over, today))
        val habit = com.seventyfivehard.tracker.data.Habit("nutrition", "Hit protein and calories")
        assertTrue(Life.habitDone(ok, habit, today))
    }

    @Test fun guardFixesImpossibleNumbers() {
        // Claimed 200 kcal but 30 g protein + 50 g carbs + 20 g fat = 500 kcal: macros win.
        assertEquals(500.0, Nutrition.guard(Macros(200.0, 30.0, 50.0, 20.0), 300.0).kcal, 0.001)
        // Close enough: kept.
        assertEquals(480.0, Nutrition.guard(Macros(480.0, 30.0, 50.0, 20.0), 300.0).kcal, 0.001)
        // 10 g can't hold 500 kcal: capped at 9.5 kcal/g.
        assertEquals(95.0, Nutrition.guard(Macros(500.0, 0.0, 0.0, 55.0), 10.0).kcal, 0.5)
        assertEquals(0.0, Nutrition.guard(Macros(-5.0, -1.0, 0.0, 0.0), null).protein, 0.0)
    }

    @Test fun trendSmoothsAndSlopeFits() {
        val pts = Nutrition.trend(mapOf("2026-12-01" to 80.0, "2026-12-02" to 82.0))
        assertEquals(80.5, pts.last().second, 0.001)
        val line = (0..10).map { today.plusDays(it.toLong()) to 80.0 - it * 0.1 }
        assertEquals(-0.1, Nutrition.slopePerDay(line)!!, 1e-9)
    }

    @Test fun mealsFollowTheClock() {
        assertEquals(Meal.BREAKFAST, Nutrition.mealFor(8, 0))
        assertEquals(Meal.LUNCH, Nutrition.mealFor(12, 30))
        assertEquals(Meal.SNACK, Nutrition.mealFor(16, 0))
        assertEquals(Meal.DINNER, Nutrition.mealFor(19, 0))
    }

    @Test fun searchPutsPlainFoodsFirstAndReadsChinese() {
        val foods = listOf(
            FoodItem("1", "Rice, white, long-grain, enriched, parboiled, cooked", "Grains", Macros(123.0)),
            FoodItem("2", "Rice, white, cooked", "Grains", Macros(130.0)),
            FoodItem("3", "Crackers, rice", "Snacks", Macros(390.0)),
            FoodItem("4", "Kung pao chicken 宫保鸡丁", "Chinese dishes", Macros(160.0)),
            FoodItem("5", "Chicken breast, grilled", "Poultry", Macros(165.0)),
        )
        assertEquals(listOf("2", "1", "3"), FoodSearch.search(foods, "rice").map { it.id })
        assertEquals(listOf("4"), FoodSearch.search(foods, "宫保").map { it.id })
        assertEquals("5", FoodSearch.search(foods, "chicken").first().id)
        assertEquals(listOf("4"), FoodSearch.search(foods, "kung chick").map { it.id })
        assertTrue(FoodSearch.search(foods, "  ").isEmpty())
        val line = FoodSearch.parseLine("u123\tEgg, whole, boiled\tEggs\t155\t12.6\t1.1\t10.6\t50\t1 large egg")
        assertNotNull(line)
        assertEquals(50.0, line!!.servingGrams!!, 0.0)
        assertEquals("1 large egg", line.servingName)
    }
}
