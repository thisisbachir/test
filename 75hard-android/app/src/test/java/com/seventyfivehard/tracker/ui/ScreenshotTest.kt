package com.seventyfivehard.tracker.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Book
import com.seventyfivehard.tracker.data.BookFormat
import com.seventyfivehard.tracker.data.HabitsData
import com.seventyfivehard.tracker.data.Milestone
import com.seventyfivehard.tracker.data.ReadingData
import com.seventyfivehard.tracker.data.RetentionDay
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Lift
import com.seventyfivehard.tracker.program.Program
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Renders the main screens to PNGs (build/screenshots) so the design can be reviewed without a phone.
 * Runs on the JVM with Robolectric; CI publishes the images next to the APK.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1900dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 12, 16)

    private fun shot(name: String, dark: Boolean, fresh: Boolean = false, content: @Composable (TrackerViewModel, AppData) -> Unit) {
        val vm = TrackerViewModel(ApplicationProvider.getApplicationContext<Application>())
        // fresh: what someone sees on first install, before logging anything.
        vm.update { if (fresh) AppData() else SampleData.build(today) }
        // Live clocks (workout timer) tick forever; drive time by hand so waitForIdle can settle.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            TrackerTheme(dark = dark) {
                val data by vm.data.collectAsState()
                CompositionLocalProvider(LocalNav provides Nav({}, {})) { content(vm, data) }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/${name}_${if (dark) "dark" else "light"}.png")
    }

    private fun tab(name: String, tab: Tab, dark: Boolean) = shot(name, dark) { vm, d ->
        AppScaffold(tab, {}, showTabs = true) { m -> TabScreen(tab, vm, d, today, m) }
    }

    private fun freshTab(name: String, tab: Tab) = shot(name, false, fresh = true) { vm, d ->
        AppScaffold(tab, {}, showTabs = true) { m -> TabScreen(tab, vm, d, today, m) }
    }

    private fun freshRoute(name: String, route: String) = shot(name, false, fresh = true) { vm, d ->
        AppScaffold(Tab.TODAY, {}, showTabs = false) { m -> RouteScreen(route, vm, d, today, m) }
    }

    @Test fun freshToday() = freshTab("f01_today", Tab.TODAY)
    @Test fun freshTrain() = freshTab("f02_train", Tab.TRAIN)
    @Test fun freshFood() = freshTab("f03_food", Tab.FOOD)
    @Test fun freshRead() = freshTab("f04_read", Tab.READ)
    @Test fun freshProgress() = freshTab("f05_progress", Tab.PROGRESS)
    @Test fun freshMore() = freshRoute("f06_more", Routes.MORE)
    @Test fun freshBodyScans() = freshRoute("f07_body_scans", Routes.BODY_SCANS)
    @Test fun freshPlan() = freshRoute("f08_plan", Routes.PLAN)
    @Test fun freshFoodSettings() = freshRoute("f09_food_settings", Routes.FOOD_SETTINGS)
    @Test fun freshChallenge() = freshRoute("f10_challenge", Routes.CHALLENGE)
    @Test fun freshHabits() = freshRoute("f11_habits", Routes.HABITS)
    @Test fun freshRoutine() = freshRoute("f12_routine", Routes.routine("UPPER_A"))
    @Test fun freshSession() = shot("f13_session", false, fresh = true) { vm, d ->
        val id = androidx.compose.runtime.remember { vm.openSession(today, "UPPER_A") }
        AppScaffold(Tab.TODAY, {}, showTabs = false) { m -> RouteScreen(Routes.session(id), vm, d, today, m) }
    }
    @Test fun freshRetention() = freshRoute("f14_retention", Routes.RETENTION)
    @Test fun freshWeight() = freshRoute("f15_weight", Routes.WEIGHT)
    @Test fun freshMilestones() = freshRoute("f16_milestones", Routes.MILESTONES)

    private fun route(name: String, route: (AppData) -> String, dark: Boolean) = shot(name, dark) { vm, d ->
        AppScaffold(Tab.TODAY, {}, showTabs = false) { m -> RouteScreen(route(d), vm, d, today, m) }
    }

    @Test fun todayLight() = tab("01_today", Tab.TODAY, false)
    @Test fun todayDark() = tab("01_today", Tab.TODAY, true)
    @Test fun trainLight() = tab("02_train", Tab.TRAIN, false)
    @Test fun trainDark() = tab("02_train", Tab.TRAIN, true)
    @Test fun readLight() = tab("03_read", Tab.READ, false)
    @Test fun readDark() = tab("03_read", Tab.READ, true)
    @Test fun progressLight() = tab("04_progress", Tab.PROGRESS, false)
    @Test fun progressDark() = tab("04_progress", Tab.PROGRESS, true)
    @Test fun moreLight() = route("05_more", { Routes.MORE }, false)
    @Test fun foodLight() = tab("17_food", Tab.FOOD, false)
    @Test fun foodDark() = tab("17_food", Tab.FOOD, true)
    @Test fun foodAddLight() = route("18_food_add", { Routes.foodAdd(today, com.seventyfivehard.tracker.data.Meal.DINNER) }, false)
    @Test fun foodScanDark() = route("19_food_scan", { Routes.foodScan(today, com.seventyfivehard.tracker.data.Meal.DINNER) }, true)
    @Test fun foodSettingsLight() = route("20_food_settings", { Routes.FOOD_SETTINGS }, false)
    @Test fun musclesDark() = route("21_muscles", { Routes.MUSCLES }, true)
    @Test fun recordsLight() = route("22_records", { Routes.RECORDS }, false)
    @Test fun whoopLight() = route("25_whoop", { Routes.WHOOP }, false)
    @Test fun calendarDark() = route("23_calendar", { Routes.calendar(today.minusDays(2)) }, true)
    @Test fun swappedSessionLight() = shot("24_session_swapped", false) { vm, d ->
        val s = d.training.sessions.last()
        androidx.compose.runtime.LaunchedEffect(Unit) { vm.swapExercise(s.id, "romanian_deadlift", "db_romanian_deadlift", always = false) }
        AppScaffold(Tab.TODAY, {}, showTabs = false) { m -> RouteScreen(Routes.session(s.id), vm, d, today, m) }
    }

    @Test fun sessionLight() = route("06_session", { d -> Routes.session(d.training.sessions.last().id) }, false)
    @Test fun sessionDark() = route("06_session", { d -> Routes.session(d.training.sessions.last().id) }, true)
    @Test fun pelvicLight() = route("07_pelvic", { Routes.pelvic(today) }, false)
    @Test fun exerciseLight() = route("08_exercise", { Routes.exercise("bench_press") }, false)
    @Test fun settingsLight() = route("09_settings", { Routes.SETTINGS }, false)
    @Test fun retentionLight() = route("10_retention", { Routes.RETENTION }, false)
    @Test fun postureLight() = route("11_posture", { Routes.posture(today) }, false)
    @Test fun reviewLight() = route("12_review", { Routes.review(today.minusDays(2)) }, false)
    @Test fun summaryLight() = route("13_summary", { d -> Routes.summary(d.training.sessions.last { it.finished }.id) }, false)
    @Test fun summaryDark() = route("13_summary", { d -> Routes.summary(d.training.sessions.last { it.finished }.id) }, true)
    @Test fun routineLight() = route("14_routine", { Routes.routine("UPPER_B") }, false)
    @Test fun planLight() = route("26_plan", { Routes.PLAN }, false)
    @Test fun planDark() = route("26_plan", { Routes.PLAN }, true)
    @Test fun routineEditLight() = route("27_routine_edit", { Routes.routineEdit("LOWER_A") }, false)
    @Test fun libraryLight() = route("28_library", { Routes.library("r:UPPER_A") }, false)
    @Test fun libraryDark() = route("28_library", { Routes.library() }, true)
    @Test fun shareCards() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        java.io.File("build/screenshots").mkdirs()
        listOf(false to "35_share_post", true to "36_share_story").forEach { (story, name) ->
            val b = ShareCard.render(ctx, ShareCard.Spec("Dues paid", "Upper A", "Wednesday 16 December",
                listOf("52 min" to "time", "7,248" to "kg lifted", "3" to "new records"),
                "New record: Barbell bench press 85 kg × 8", story))
            java.io.FileOutputStream("build/screenshots/$name.png").use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        val long = ShareCard.render(ctx, ShareCard.Spec("One more in the bank", "Lower B: hinge and single-leg focus", "Sunday 13 December",
            listOf("1h 05m" to "time", "12.3" to "tonnes lifted", "4" to "new records"), "New record: Romanian deadlift 120 kg × 8", false))
        java.io.FileOutputStream("build/screenshots/37_share_long.png").use { long.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        // A stand-in "photo": a bright, busy picture, to check the words stay readable over it.
        val fake = android.graphics.Bitmap.createBitmap(1200, 1600, android.graphics.Bitmap.Config.ARGB_8888)
        val fc = android.graphics.Canvas(fake)
        fc.drawColor(0xFFE8D5B0.toInt())
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        listOf(0xFF2E7D32, 0xFF1565C0, 0xFFF9A825, 0xFFC62828, 0xFFFFFFFF).forEachIndexed { i, col ->
            p.color = col.toInt(); fc.drawCircle(200f + i * 220f, 300f + (i % 2) * 900f, 260f, p)
        }
        listOf(false to "38_share_photo_post", true to "39_share_photo_story").forEach { (story, name) ->
            val b = ShareCard.render(ctx, ShareCard.Spec("Earned it", "Lower A", "Wednesday 16 December",
                listOf("48 min" to "time", "5,120" to "kg lifted", "1" to "new record"), "New record: Back squat 90 kg × 6", story, fake))
            java.io.FileOutputStream("build/screenshots/$name.png").use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun coachLight() = route("34_coach", { Routes.COACH }, false)
    @Test fun foodCoachLight() = route("40_coach_food", { Routes.coach("food") }, false)
    @Test fun coachDark() = route("34_coach", { Routes.COACH }, true)
    @Test fun bodyScansLight() = route("32_body_scans", { Routes.BODY_SCANS }, false)
    @Test fun bodyScanLight() = route("33_body_scan", { d -> Routes.bodyScan(d.bodyScans.last().id) }, false)
    @Test fun bodyScanDark() = route("33_body_scan", { d -> Routes.bodyScan(d.bodyScans.last().id) }, true)
    @Test fun cloudLight() = route("31_cloud", { Routes.CLOUD }, false)
    @Test fun newExerciseLight() = route("29_new_exercise", { Routes.newExercise() }, false)
    @Test fun rotationPlanLight() = shot("30_train_rotation", false) { vm, d ->
        androidx.compose.runtime.LaunchedEffect(Unit) { vm.usePlan(com.seventyfivehard.tracker.program.Plans.starters[1], today) }
        AppScaffold(Tab.TRAIN, {}, showTabs = true) { m -> TabScreen(Tab.TRAIN, vm, d, today, m) }
    }
    @Test fun practiceLight() = route("15_practice", { Routes.practice("cool_draw", today) }, false)
    @Test fun controlLight() = route("16_control", { Routes.practice("control_practice", today) }, false)
    @Test fun pelvicDark() = route("07_pelvic", { Routes.pelvic(today) }, true)
}

private typealias M = com.seventyfivehard.tracker.data.Macros

private fun food(date: LocalDate, meal: com.seventyfivehard.tracker.data.Meal, name: String, grams: Double, per100: M,
    source: com.seventyfivehard.tracker.data.FoodSource = com.seventyfivehard.tracker.data.FoodSource.DATABASE) =
    com.seventyfivehard.tracker.data.FoodEntry(name.hashCode().toLong() + meal.ordinal, date.toString(), meal, name, grams, per100,
        per100 * (grams / 100.0), source, "x")

/** Made-up body scans for the screenshots. */
private fun sampleScans(): List<com.seventyfivehard.tracker.data.BodyScan> {
    val r = { lo: Double, hi: Double -> com.seventyfivehard.tracker.data.ScanRange(lo, hi) }
    val ranges = mapOf("weight" to r(70.0, 85.0), "bodyFatPct" to r(10.0, 20.0), "fatKg" to r(8.0, 16.0), "skeletalMuscleKg" to r(31.0, 37.0),
        "visceralFat" to r(1.0, 9.0), "bmr" to r(1600.0, 1750.0), "bmi" to r(18.5, 24.0), "waistHipRatio" to r(0.8, 0.9))
    val points = listOf(
        Triple("2026-09-01T18:00:00+08:00", 84.0, 21.5), Triple("2026-10-01T18:00:00+08:00", 83.1, 20.4),
        Triple("2026-11-01T18:00:00+08:00", 82.2, 19.6), Triple("2026-12-01T18:00:00+08:00", 81.7, 18.8),
    )
    return points.mapIndexed { i, (t, w, f) ->
        com.seventyfivehard.tracker.data.BodyScan(
            id = 900L + i, time = t, weight = w, bodyFatPct = f, fatKg = w * f / 100, skeletalMuscleKg = 35.0 + i * 0.3,
            muscleKg = 60.0 + i * 0.4, leanMassKg = w * (1 - f / 100), waterKg = 47.0, proteinKg = 12.8, mineralKg = 4.3,
            bmr = 1690 + i * 6, visceralFat = 9 - i, bmi = 25.9 - i * 0.3, bodyAge = 34.0 - i, waistHipRatio = 0.92 - i * 0.01,
            score = 74 + i * 2, ranges = ranges,
            segMuscle = mapOf("la" to 3.4, "ra" to 3.7, "tr" to 27.5, "ll" to 9.6, "rl" to 9.7),
            segFat = mapOf("la" to 0.9, "ra" to 0.9, "tr" to 8.5, "ll" to 2.6, "rl" to 2.6),
            girth = if (i == 3) mapOf("chest" to 101.0, "waist" to 88.0, "hip" to 99.0, "la" to 33.5, "ra" to 34.0, "lt" to 57.0, "rt" to 57.5) else emptyMap(),
            posture = if (i == 3) listOf(
                com.seventyfivehard.tracker.data.PostureFinding("pelvis", "Anterior tilt of pelvis", 2, "Moderate", 12.0, "°",
                    reason = "Long hours of sitting and weak glutes.", discomfort = "Lower back tightness."),
                com.seventyfivehard.tracker.data.PostureFinding("cervical_spine_front", "Neck forward", 1, "Mild", 7.0, "°",
                    reason = "Looking down at screens.", discomfort = "Neck and shoulder tension."),
                com.seventyfivehard.tracker.data.PostureFinding("leg_type", "X/O legs", 0, "Normal", 178.0, "°"),
            ) else emptyList(),
        )
    }
}

/** Two weeks into the program with some history, used for screenshots. */
object SampleData {
    fun build(today: LocalDate): AppData {
        val start = LocalDate.of(2026, 12, 7)
        var id = 1L
        val sessions = (0 until (today.toEpochDay() - start.toEpochDay() + 1).toInt()).mapNotNull { offset ->
            val date = start.plusDays(offset.toLong())
            val day = Training.gymDay(com.seventyfivehard.tracker.data.TrainingData(), date, today) ?: return@mapNotNull null
            val week = offset / 7 + 1
            val isToday = date == today
            val s = Training.newSession(id++, date, day, week, com.seventyfivehard.tracker.data.TrainingData())
            val logs = s.exercises.map { log ->
                val ex = Training.exerciseFor(com.seventyfivehard.tracker.data.TrainingData(), day, log)
                val base = when (ex.lift) {
                    Lift.UPPER -> 30.0
                    Lift.HEAVY_LOWER -> 80.0
                    Lift.LOWER -> 45.0
                    Lift.BODYWEIGHT -> null
                } ?.let { it + (week - 1) * ex.increment }
                log.copy(sets = log.sets.mapIndexed { i, set ->
                    // Today: only the first exercise is under way.
                    if (isToday && (log != s.exercises.first() || i > 1)) set
                    else SetLog(kg = base, reps = ex.repsMin + (week - 1) + (if (i == 0) 1 else 0), done = true)
                })
            }
            val startedAt = date.atTime(18, 5).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            s.copy(
                exercises = logs, finished = !isToday,
                startedAt = if (isToday) System.currentTimeMillis() - 23 * 60_000L else startedAt,
                finishedAt = if (isToday) null else startedAt + (52 + offset % 9) * 60_000L,
                note = if (offset == 9) "Felt strong. Left knee a bit stiff on the split squats." else "",
            )
        }
        val days = (0..9).map { today.minusDays(it.toLong()).toString() }
        return AppData(
            habits = HabitsData(done = days.associateWith { if (it == today.toString()) setOf("sleep") else setOf("sleep", "nutrition", "read") }),
            training = com.seventyfivehard.tracker.data.TrainingData(
                programStart = start.toString(),
                sessions = sessions,
                posture = setOf("2026-12-08", "2026-12-10", "2026-12-12", "2026-12-15"),
                pelvic = days.associateWith { if (it == today.toString()) 1 else 2 },
                football = setOf("2026-12-10", "2026-12-12"),
                practices = mapOf(today.toString() to setOf("belly_breathing", "pc_pullups")),
            ),
            retention = com.seventyfivehard.tracker.data.RetentionData(
                daily = days.take(8).mapIndexed { i, d -> d to RetentionDay(urge = listOf(2, 3, 2, 4, 1, 2, 3, 2)[i]) }.toMap(),
            ),
            weighIns = mapOf("2026-12-04" to 82.4, "2026-12-11" to 81.9, "2026-12-16" to 81.6),
            bodyScans = sampleScans(),
            milestones = listOf(Milestone(1, "Launch landing page", targetDate = "2026-12-20"), Milestone(2, "First 10 customers", targetDate = "2027-01-31")),
            nutrition = com.seventyfivehard.tracker.data.NutritionData(
                profile = com.seventyfivehard.tracker.data.BodyProfile(birthYear = 1996, heightCm = 178.0,
                    goal = com.seventyfivehard.tracker.data.Goal.LOSE_SLOW),
                entries = listOf(
                    food(today, com.seventyfivehard.tracker.data.Meal.BREAKFAST, "Egg, whole, cooked, hard-boiled", 100.0, M(155.0, 12.6, 1.1, 10.6)),
                    food(today, com.seventyfivehard.tracker.data.Meal.BREAKFAST, "Soy milk, unsweetened 豆浆(无糖)", 250.0, M(31.0, 3.0, 1.2, 1.6)),
                    food(today, com.seventyfivehard.tracker.data.Meal.BREAKFAST, "Steamed bun, plain (mantou) 馒头", 100.0, M(223.0, 7.0, 47.0, 1.1)),
                    food(today, com.seventyfivehard.tracker.data.Meal.LUNCH, "Steamed white rice 米饭", 200.0, M(116.0, 2.6, 25.9, 0.3)),
                    food(today, com.seventyfivehard.tracker.data.Meal.LUNCH, "Kung pao chicken (宫保鸡丁)", 260.0, M(160.0, 13.0, 8.0, 9.0),
                        com.seventyfivehard.tracker.data.FoodSource.AI),
                    food(today, com.seventyfivehard.tracker.data.Meal.SNACK, "Yogurt, Greek, plain, nonfat", 170.0, M(61.0, 10.3, 3.6, 0.4)),
                ),
                myFoods = listOf(com.seventyfivehard.tracker.data.CustomFood("my1", "Whey shake (1 scoop + water)", M(380.0, 75.0, 10.0, 5.0), 32.0, "1 scoop")),
            ),
            whoop = com.seventyfivehard.tracker.data.WhoopData(
                connected = true,
                lastSync = System.currentTimeMillis(),
                days = (0..13).associate { i ->
                    today.minusDays(i.toLong()).toString() to com.seventyfivehard.tracker.data.WhoopDay(
                        recovery = listOf(28, 64, 81, 55, 72, 40, 90, 66, 58, 77, 31, 69, 84, 61)[i],
                        hrv = 40.0 + i * 1.5, restingHr = 58 + i % 4, sleepHours = 6.2 + (i % 5) * 0.45, sleepPerformance = 70 + i * 2,
                        strain = 8.0 + (i % 6) * 1.4, kcal = 2400 + i * 30,
                        workouts = if (i == 2) listOf(com.seventyfivehard.tracker.data.WhoopWorkout("w$i", "soccer", "${today.minusDays(2)}T19:00", 90, 14.2, 750, 151)) else emptyList(),
                    )
                },
            ),
            reading = ReadingData(
                books = listOf(
                    Book(1, "Atomic Habits", "James Clear", BookFormat.EPUB, "1", pages = 214, position = 6, offset = 0.4f,
                        chapterChars = List(20) { 16000 }, chapters = List(20) { "c$it.xhtml" }, addedOn = "2026-12-01", lastOpened = "2026-12-15",
                        bookmarks = listOf(com.seventyfivehard.tracker.data.Bookmark(3, 0.2f, "The 1% rule · 18%", "2026-12-10"))),
                    Book(2, "Deep Work", "Cal Newport", BookFormat.PDF, "2.pdf", pages = 296, position = 41, addedOn = "2026-11-20", lastOpened = "2026-12-02"),
                    Book(3, "The Lean Startup", "Eric Ries", BookFormat.EPUB, "3", pages = 260, finished = true, addedOn = "2026-10-01",
                        chapterChars = List(10) { 39000 }, chapters = List(10) { "c$it.xhtml" }),
                ),
                pagesByDay = mapOf(today.toString() to 6, today.minusDays(1).toString() to 12, today.minusDays(2).toString() to 10),
            ),
        )
    }
}
