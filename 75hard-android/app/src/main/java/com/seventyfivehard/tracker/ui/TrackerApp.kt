package com.seventyfivehard.tracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

private enum class Tab(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Filled.Today),
    TRAIN("Train", Icons.Filled.FitnessCenter),
    PROGRESS("Progress", Icons.Filled.GridView),
    MORE("More", Icons.Filled.Menu),
}

/** Detail screens open on top of the tabs. Routes are plain strings so they survive rotation. */
class Nav(val push: (String) -> Unit, val pop: () -> Unit)

val LocalNav = staticCompositionLocalOf { Nav({}, {}) }

object Routes {
    fun session(id: Long) = "session:$id"
    fun exercise(id: String) = "exercise:$id"
    fun posture(date: LocalDate) = "posture:$date"
    fun pelvic(date: LocalDate) = "pelvic:$date"
    fun review(monday: LocalDate) = "review:$monday"
    const val CHALLENGE = "challenge"
    const val HABITS = "habits"
    const val MILESTONES = "milestones"
    const val RETENTION = "retention"
    const val WEIGHT = "weight"
    const val SETTINGS = "settings"
    const val PROGRAM = "program"
}

@Composable
fun TrackerApp(vm: TrackerViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val message by vm.messages.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var stack by rememberSaveable { mutableStateOf(listOf<String>()) }
    val nav = remember { Nav(push = { stack = stack + it }, pop = { stack = stack.dropLast(1) }) }
    val snackbar = remember { SnackbarHostState() }

    LifecycleResumeEffect(Unit) {
        vm.refreshToday()
        onPauseOrDispose { }
    }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }
    BackHandler(enabled = stack.isNotEmpty()) { nav.pop() }

    CompositionLocalProvider(LocalNav provides nav) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (stack.isEmpty()) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { tab = t },
                                icon = { Icon(t.icon, contentDescription = null) },
                                label = { Text(t.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            val modifier = Modifier.padding(padding)
            val route = stack.lastOrNull()
            if (route != null) {
                RouteScreen(route, vm, data, today, modifier)
            } else {
                when (tab) {
                    Tab.TODAY -> HomeScreen(vm, data, today, modifier)
                    Tab.TRAIN -> TrainScreen(vm, data, today, modifier)
                    Tab.PROGRESS -> LifeProgressScreen(data, today, modifier)
                    Tab.MORE -> MoreScreen(data, today, modifier)
                }
            }
        }
    }
}

@Composable
private fun RouteScreen(route: String, vm: TrackerViewModel, data: com.seventyfivehard.tracker.data.AppData, today: LocalDate, modifier: Modifier) {
    val (name, arg) = route.substringBefore(':') to route.substringAfter(':', "")
    when (name) {
        "session" -> SessionScreen(vm, data, arg.toLong(), modifier)
        "exercise" -> ExerciseScreen(vm, data, arg, modifier)
        "posture" -> PostureScreen(vm, data, LocalDate.parse(arg), modifier)
        "pelvic" -> PelvicTimerScreen(vm, data, LocalDate.parse(arg), modifier)
        "review" -> ReviewScreen(vm, data, LocalDate.parse(arg), today, modifier)
        Routes.CHALLENGE -> ChallengeScreen(vm, data, today, modifier)
        Routes.HABITS -> HabitsScreen(vm, data, modifier)
        Routes.MILESTONES -> MilestonesScreen(vm, data, today, modifier)
        Routes.RETENTION -> RetentionScreen(vm, data, today, modifier)
        Routes.WEIGHT -> WeightScreen(vm, data, today, modifier)
        Routes.SETTINGS -> SettingsScreen(vm, data, modifier)
        Routes.PROGRAM -> ProgramScreen(vm, data, today, modifier)
        else -> {
            val nav = LocalNav.current
            LaunchedEffect(route) { nav.pop() }
        }
    }
}

/** Header with a back arrow for screens opened on top of the tabs. */
@Composable
fun DetailHeader(title: String, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = nav.pop) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
    }
}

/** A scrolling detail screen: header plus padded content. */
@Composable
fun DetailScreen(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        DetailHeader(title, subtitle, actions)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            content = {
                content()
                Spacer(Modifier.height(32.dp))
            },
        )
    }
}

/** Scrolling tab page with a big title. */
@Composable
fun TabPage(title: String, modifier: Modifier = Modifier, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp))
        if (subtitle != null) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            Icon(Icons.Filled.Lock, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("BAXMAX", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text("Locked", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}
