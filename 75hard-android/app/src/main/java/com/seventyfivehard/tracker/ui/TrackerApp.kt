package com.seventyfivehard.tracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import java.time.LocalDate

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    TODAY("Today", Icons.Outlined.WbSunny, Icons.Filled.WbSunny),
    TRAIN("Train", Icons.Outlined.FitnessCenter, Icons.Filled.FitnessCenter),
    FOOD("Food", Icons.Outlined.Restaurant, Icons.Filled.Restaurant),
    READ("Read", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
    PROGRESS("Progress", Icons.Outlined.Insights, Icons.Filled.Insights),
}

/** Detail screens open on top of the tabs. Routes are plain strings so they survive rotation. */
class Nav(val push: (String) -> Unit, val pop: () -> Unit, val goTab: (Tab) -> Unit = {})

val LocalNav = staticCompositionLocalOf { Nav({}, {}) }

object Routes {
    fun session(id: Long) = "session:$id"
    fun exercise(id: String) = "exercise:$id"
    fun posture(date: LocalDate) = "posture:$date"
    fun pelvic(date: LocalDate) = "pelvic:$date"
    fun review(monday: LocalDate) = "review:$monday"
    fun reader(bookId: Long) = "reader:$bookId"
    fun practice(id: String, date: LocalDate) = "practice:$id:$date"
    fun summary(sessionId: Long) = "summary:$sessionId"
    fun routine(id: String) = "routine:$id"
    fun routineEdit(id: String) = "routineedit:$id"
    /** The exercise library: browse, or pick for a routine ("r:<id>") or a workout in progress ("s:<id>"). */
    fun library(pickFor: String = "") = "exlibrary:$pickFor"
    fun newExercise(pickFor: String = "") = "newexercise:$pickFor"
    fun foodAdd(date: LocalDate, meal: com.seventyfivehard.tracker.data.Meal) = "foodadd:$date:${meal.name}"
    fun foodScan(date: LocalDate, meal: com.seventyfivehard.tracker.data.Meal) = "foodscan:$date:${meal.name}"
    fun calendar(date: LocalDate) = "calendar:$date"
    const val FOOD_SETTINGS = "foodsettings"
    const val MORE = "more"
    const val WHOOP = "whoop"
    const val RECORDS = "records"
    const val MUSCLES = "muscles"
    const val CHALLENGE = "challenge"
    const val HABITS = "habits"
    const val MILESTONES = "milestones"
    const val RETENTION = "retention"
    const val WEIGHT = "weight"
    const val SETTINGS = "settings"
    const val PLAN = "plan"
    const val CLOUD = "cloud"
    const val BODY_SCANS = "bodyscans"
    const val COACH = "coach"
    /** The coach opened from an area: "food", "training", "body" or "recovery" (suggested questions differ). */
    fun coach(topic: String) = "coach:$topic"
    fun bodyScan(id: Long) = "bodyscan:$id"
}

@Composable
fun TrackerApp(vm: TrackerViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val message by vm.messages.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var stack by rememberSaveable { mutableStateOf(listOf<String>()) }
    // Each open screen keeps its saved state (scroll position, open sections, chosen page) while it's
    // in the back stack, so going back returns exactly where you left. Dropped when the screen closes.
    val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun keyOf(depth: Int, route: String) = "$depth:$route"
    val nav = remember {
        Nav(
            push = { stack = stack + it },
            pop = {
                stack.lastOrNull()?.let { screens.removeState(keyOf(stack.size, it)) }
                stack = stack.dropLast(1)
            },
            goTab = { t ->
                stack.forEachIndexed { i, r -> screens.removeState(keyOf(i + 1, r)) }
                stack = emptyList(); tab = t
            },
        )
    }
    val snackbar = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        vm.onAppResume()
        // Leaving the app: back up what changed.
        onPauseOrDispose { vm.syncCloud(manual = false) }
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }
    BackHandler(enabled = stack.isNotEmpty() || tab != Tab.TODAY) {
        if (stack.isNotEmpty()) nav.pop() else tab = Tab.TODAY
    }

    val openRoute by vm.openRoute.collectAsStateWithLifecycle()
    LaunchedEffect(openRoute) {
        openRoute?.let { r -> if (stack.lastOrNull() != r) nav.push(r); vm.routeOpened() }
    }
    val conflict by vm.cloudConflict.collectAsStateWithLifecycle()
    conflict?.let { server ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Two different copies") },
            text = {
                Text("This phone and your cloud backup both changed since the last sync" +
                    (if (server.updated > 0) " (cloud copy from ${java.time.Instant.ofEpochSecond(server.updated).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm"))})" else "") +
                    ". Which one should both keep? The other is saved as an older version, so nothing is lost.")
            },
            confirmButton = { TextButton(onClick = { vm.syncCloud(manual = true, keepPhone = true) }) { Text("This phone") } },
            dismissButton = { TextButton(onClick = { vm.syncCloud(manual = true, keepPhone = false) }) { Text("Cloud copy") } },
        )
    }

    CompositionLocalProvider(LocalNav provides nav) {
        AppScaffold(
            tab = tab,
            onTab = { tab = it },
            showTabs = stack.isEmpty(),
            snackbar = snackbar,
        ) { modifier ->
            val route = stack.lastOrNull()
            val key = if (route != null) keyOf(stack.size, route) else "tab:${tab.name}"
            AnimatedContent(
                targetState = Triple(key, route, tab),
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "screen",
            ) { (k, r, t) ->
                screens.SaveableStateProvider(k) {
                    if (r != null) RouteScreen(r, vm, data, today, modifier) else TabScreen(t, vm, data, today, modifier)
                }
            }
        }
    }
}

/** The scaffold with the bottom navigation, shared with the screenshot tests. */
@Composable
fun AppScaffold(
    tab: Tab,
    onTab: (Tab) -> Unit,
    showTabs: Boolean,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (Modifier) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
    AuroraBackground()
    Scaffold(
        containerColor = Color.Transparent,
        // A transparent container has no matching text colour, so set it explicitly.
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showTabs) {
                NavigationBar(containerColor = MaterialTheme.tones.glass, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { onTab(t) },
                            icon = { Icon(if (tab == t) t.selectedIcon else t.icon, contentDescription = null) },
                            label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding -> content(Modifier.padding(padding)) }
    }
}

@Composable
fun TabScreen(tab: Tab, vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier) {
    when (tab) {
        Tab.TODAY -> HomeScreen(vm, data, today, modifier)
        Tab.TRAIN -> TrainScreen(vm, data, today, modifier)
        Tab.READ -> LibraryScreen(vm, data, today, modifier)
        Tab.FOOD -> FoodScreen(vm, data, today, modifier)
        Tab.PROGRESS -> LifeProgressScreen(data, today, modifier)
    }
}

@Composable
fun RouteScreen(route: String, vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier) {
    val (name, arg) = route.substringBefore(':') to route.substringAfter(':', "")
    when (name) {
        "session" -> SessionScreen(vm, data, arg.toLong(), modifier)
        "exercise" -> ExerciseScreen(vm, data, arg, modifier)
        "posture" -> PostureScreen(vm, data, LocalDate.parse(arg), modifier)
        "pelvic" -> PelvicTimerScreen(vm, data, LocalDate.parse(arg), modifier)
        "review" -> ReviewScreen(vm, data, LocalDate.parse(arg), today, modifier)
        "reader" -> ReaderScreen(vm, data, arg.toLong(), today, modifier)
        "practice" -> PracticeScreen(vm, data, arg.substringBefore(':'), LocalDate.parse(arg.substringAfter(':')), modifier)
        "summary" -> WorkoutSummaryScreen(vm, data, arg.toLong(), modifier)
        "foodadd" -> FoodAddScreen(vm, data, LocalDate.parse(arg.substringBefore(':')),
            com.seventyfivehard.tracker.data.Meal.valueOf(arg.substringAfter(':')), modifier)
        "foodscan" -> FoodScanScreen(vm, data, LocalDate.parse(arg.substringBefore(':')),
            com.seventyfivehard.tracker.data.Meal.valueOf(arg.substringAfter(':')), modifier)
        Routes.FOOD_SETTINGS -> FoodSettingsScreen(vm, data, today, modifier)
        "calendar" -> CalendarScreen(vm, data, LocalDate.parse(arg), today, modifier)
        Routes.MORE -> MoreScreen(data, today, modifier)
        Routes.WHOOP -> WhoopScreen(vm, data, today, modifier)
        Routes.RECORDS -> RecordsScreen(data, modifier)
        Routes.MUSCLES -> MuscleMapScreen(data, today, modifier)
        "routine" -> RoutineScreen(vm, data, arg, today, modifier)
        "routineedit" -> RoutineEditScreen(vm, data, arg, modifier)
        "exlibrary" -> ExerciseLibraryScreen(vm, data, arg, modifier)
        "newexercise" -> NewExerciseScreen(vm, data, arg, modifier)
        Routes.CHALLENGE -> ChallengeScreen(vm, data, today, modifier)
        Routes.HABITS -> HabitsScreen(vm, data, modifier)
        Routes.MILESTONES -> MilestonesScreen(vm, data, today, modifier)
        Routes.RETENTION -> RetentionScreen(vm, data, today, modifier)
        Routes.WEIGHT -> WeightScreen(vm, data, today, modifier)
        Routes.SETTINGS -> SettingsScreen(vm, data, modifier)
        Routes.PLAN -> PlanScreen(vm, data, today, modifier)
        Routes.CLOUD -> CloudScreen(vm, modifier)
        Routes.BODY_SCANS -> BodyScansScreen(vm, data, modifier)
        "coach" -> CoachScreen(vm, data, today, modifier, topic = arg)
        "bodyscan" -> BodyScanScreen(vm, data, arg.toLong(), modifier)
        else -> {
            val nav = LocalNav.current
            LaunchedEffect(route) { nav.pop() }
        }
    }
}

/** Top bar with a back arrow for screens opened on top of the tabs. */
@Composable
fun DetailHeader(title: String, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = nav.pop) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

/** A scrolling detail screen: top bar plus padded content. */
@Composable
fun DetailScreen(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        DetailHeader(title, subtitle, actions)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            content = {
                content()
                Spacer(Modifier.height(32.dp))
            },
        )
        bottomBar()
    }
}

/** Scrolling tab page with a large title and an optional action on the right. */
@Composable
fun TabPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(title, style = MaterialTheme.typography.headlineLarge.copy(brush = MaterialTheme.tones.titleBrush))
            }
            action()
        }
        content()
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center) { IconBubble(Icons.Filled.Lock, MaterialTheme.colorScheme.primary, size = 80.dp) }
            Spacer(Modifier.height(20.dp))
            Text("BaxMax", style = MaterialTheme.typography.headlineLarge)
            Text("Locked", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))
            Button(onClick = onUnlock, modifier = Modifier.height(52.dp).width(200.dp)) { Text("Unlock") }
        }
    }
}

