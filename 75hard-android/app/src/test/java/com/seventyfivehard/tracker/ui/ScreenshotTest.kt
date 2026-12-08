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
import com.seventyfivehard.tracker.program.SessionDay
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

    private fun shot(name: String, dark: Boolean, content: @Composable (TrackerViewModel, AppData) -> Unit) {
        val vm = TrackerViewModel(ApplicationProvider.getApplicationContext<Application>())
        vm.update { SampleData.build(today) }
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
    @Test fun moreLight() = tab("05_more", Tab.MORE, false)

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
    @Test fun routineLight() = route("14_routine", { Routes.routine(com.seventyfivehard.tracker.program.SessionDay.UPPER_B) }, false)
    @Test fun practiceLight() = route("15_practice", { Routes.practice("cool_draw", today) }, false)
    @Test fun controlLight() = route("16_control", { Routes.practice("control_practice", today) }, false)
    @Test fun pelvicDark() = route("07_pelvic", { Routes.pelvic(today) }, true)
}

/** Two weeks into the program with some history, used for screenshots. */
object SampleData {
    fun build(today: LocalDate): AppData {
        val start = LocalDate.of(2026, 12, 7)
        var id = 1L
        val sessions = (0 until (today.toEpochDay() - start.toEpochDay() + 1).toInt()).mapNotNull { offset ->
            val date = start.plusDays(offset.toLong())
            val day = Training.gymDay(date) ?: return@mapNotNull null
            val week = offset / 7 + 1
            val isToday = date == today
            val s = Training.newSession(id++, date, day, week)
            val logs = s.exercises.map { log ->
                val ex = Program.exercise(log.exerciseId)!!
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
                exercises = logs, finished = !isToday, absRounds = if (isToday) 1 else 3,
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
            milestones = listOf(Milestone(1, "Launch landing page", targetDate = "2026-12-20"), Milestone(2, "First 10 customers", targetDate = "2027-01-31")),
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
