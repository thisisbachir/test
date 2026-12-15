package com.seventyfivehard.tracker.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.program.Plans
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.ExerciseLog
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.domain.Hint
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.AbsCircuit
import com.seventyfivehard.tracker.program.Exercise
import com.seventyfivehard.tracker.program.Program
import com.seventyfivehard.tracker.program.RepUnit
import com.seventyfivehard.tracker.program.SessionDay
import kotlinx.coroutines.delay
import java.time.LocalDate

/** Keeps the screen awake while a timer-driven screen is showing. */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** Steps of a workout in focus mode: warm-up, each lift, abs, cool-down. */
private sealed interface Step {
    data object WarmUp : Step
    data class Lift(val index: Int) : Step
    data object Abs : Step
    data object CoolDown : Step
}

@Composable
fun SessionScreen(vm: TrackerViewModel, data: AppData, sessionId: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val session = data.training.sessions.firstOrNull { it.id == sessionId }
    if (session == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val t = data.training
    val plan = Plans.active(t)
    val title = Plans.routineName(t, session.day, session.name)
    // Workouts from before editable plans logged the abs circuit as rounds.
    val legacyAbs = SessionDay.entries.firstOrNull { it.name == session.day }?.let { Program.sessions[it]?.abs }
        ?.takeIf { abs -> session.exercises.none { it.exerciseId == abs.a.id || it.exerciseId == abs.b.id } }
    val date = LocalDate.parse(session.date)
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    val doneSets = Training.doneSetCount(session)
    val allSets = Training.totalSetCount(session)
    val current = Training.currentExercise(session)
    // What's actually done in each slot, in the workout's own order: the planned lift, or the backup swapped in.
    val lifts = session.exercises.map { Training.exerciseFor(t, session.day, it) }
    val steps: List<Step> = listOf(Step.WarmUp) + lifts.indices.map { Step.Lift(it) } + (if (legacyAbs != null) listOf(Step.Abs) else emptyList()) + Step.CoolDown
    // Open where you left off: the first lift with a set to do, else abs, else the cool-down.
    var page by rememberSaveable(sessionId) {
        mutableIntStateOf(
            when {
                doneSets == 0 -> 0
                current != null -> 1 + lifts.indexOfFirst { it.id == current }.coerceAtLeast(0)
                legacyAbs != null && session.absRounds < legacyAbs.rounds -> steps.lastIndex - 1
                else -> steps.lastIndex
            },
        )
    }
    KeepScreenOn()
    fun finish() {
        vm.finishSession(session.id)
        nav.pop()
        nav.push(Routes.summary(session.id))
    }
    fun askFinish() {
        if (doneSets < allSets) confirmFinish = true else finish()
    }

    Column(modifier.fillMaxSize()) {
        DetailHeader(
            title = title,
            subtitle = "${date.format(shortDay)} · week ${session.week}${plan.weeks?.let { " of $it" } ?: ""}${if (session.deload) " · deload" else ""}",
            actions = {
                IconButton(onClick = { vm.updateTraining { it.copy(focusMode = !it.focusMode) } }) {
                    Icon(if (t.focusMode) Icons.Filled.ViewAgenda else Icons.Filled.ViewCarousel,
                        if (t.focusMode) "Show all exercises in one list" else "One exercise at a time")
                }
                if (doneSets == 0) {
                    IconButton(onClick = { confirmDiscard = true }) { Icon(Icons.Filled.DeleteOutline, "Discard session") }
                } else if (!session.finished) {
                    Button(onClick = ::askFinish, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Finish") }
                }
            },
        )
        WorkoutStats(session, doneSets, allSets)

        if (t.focusMode) {
            StepChips(steps, page, session, lifts, postureDone = session.date in t.posture) { page = it }
            val scroll = rememberScrollState()
            LaunchedEffect(page) { scroll.scrollTo(0) }
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))
                when (val step = steps[page.coerceIn(0, steps.lastIndex)]) {
                    Step.WarmUp -> WarmUpStep(vm, data, session, date, lifts.firstOrNull())
                    is Step.Lift -> {
                        val ex = lifts[step.index]
                        val log = session.exercises[step.index]
                        val next = lifts.getOrNull(step.index + 1)
                        ExerciseCard(vm, data, session, ex, log, nextName = if (ex.supersetWithNext) next?.name else null,
                            number = step.index + 1, of = lifts.size, isCurrent = false, focus = true)
                        if (log.sets.isNotEmpty() && log.sets.all { it.done } && page < steps.lastIndex) {
                            val label = (steps[page + 1] as? Step.Lift)?.let { "Next: ${lifts[it.index].name}" } ?: if (steps[page + 1] == Step.Abs) "Next: abs finisher" else "Next: cool down"
                            BigButton(label, { page += 1 }, icon = Icons.AutoMirrored.Filled.ArrowForward)
                        }
                    }
                    Step.Abs -> {
                        StepTitle("Abs finisher")
                        legacyAbs?.let { abs ->
                            AbsBlock(vm, session, abs)
                            if (session.absRounds >= abs.rounds) BigButton("Next: cool down", { page += 1 }, icon = Icons.AutoMirrored.Filled.ArrowForward)
                        }
                    }
                    Step.CoolDown -> CoolDownStep(data, session, date, doneSets, allSets, onFinish = ::askFinish)
                }
                Spacer(Modifier.height(24.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { page -= 1 }, enabled = page > 0) {
                    Icon(Icons.Filled.ChevronLeft, null); Text("Prev")
                }
                Text("Step ${page + 1} of ${steps.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                TextButton(onClick = { page += 1 }, enabled = page < steps.lastIndex) {
                    Text("Next"); Icon(Icons.Filled.ChevronRight, null)
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                StepHeader(1, "Warm up")
                WarmUpStep(vm, data, session, date, null)
                StepHeader(2, "Main lifts")
                lifts.forEachIndexed { index, ex ->
                    val log = session.exercises[index]
                    val next = lifts.getOrNull(index + 1)
                    ExerciseCard(vm, data, session, ex, log, nextName = if (ex.supersetWithNext) next?.name else null,
                        number = index + 1, of = lifts.size, isCurrent = !session.finished && ex.id == current, focus = false)
                }
                legacyAbs?.let { abs ->
                    StepHeader(3, "Abs finisher")
                    AbsBlock(vm, session, abs)
                }
                StepHeader(if (legacyAbs != null) 4 else 3, "Cool down")
                CoolDownStep(data, session, date, doneSets, allSets, onFinish = ::askFinish)
                Spacer(Modifier.height(24.dp))
            }
        }
        RestBar(vm)
    }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish the workout?") },
            text = { Text("${allSets - doneSets} of $allSets sets aren't ticked. They'll be saved as skipped.") },
            confirmButton = { TextButton(onClick = { confirmFinish = false; finish() }) { Text("Finish") } },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep going") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this workout?") },
            text = { Text("Nothing has been logged in it yet.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; vm.deleteSession(session.id); nav.pop() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep") } },
        )
    }
}

@Composable
private fun StepTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
}

/** One chip per step; done steps are filled, the open one is outlined. */
@Composable
private fun StepChips(steps: List<Step>, page: Int, session: WorkoutSession, lifts: List<Exercise>, postureDone: Boolean, onPage: (Int) -> Unit) {
    val scroll = rememberScrollState()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        steps.forEachIndexed { i, step ->
            val done = when (step) {
                Step.WarmUp -> postureDone
                is Step.Lift -> session.exercises.getOrNull(step.index)?.sets?.let { s -> s.isNotEmpty() && s.all { it.done } } == true
                Step.Abs -> session.absRounds > 0
                Step.CoolDown -> session.finished
            }
            val selected = i == page
            val bg = when {
                done -> MaterialTheme.tones.success
                selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .border(if (selected) 2.dp else 0.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                    .clickable { onPage(i) },
                contentAlignment = Alignment.Center,
            ) {
                val fg = if (done) Color.White else if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                when (step) {
                    Step.WarmUp -> Icon(Icons.Filled.SelfImprovement, "Warm up", tint = fg, modifier = Modifier.size(20.dp))
                    is Step.Lift -> Text("${step.index + 1}", style = MaterialTheme.typography.titleSmall, color = fg)
                    Step.Abs -> Text("Abs", style = MaterialTheme.typography.labelMedium, color = fg)
                    Step.CoolDown -> Icon(Icons.Filled.Flag, "Cool down and finish", tint = fg, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun WarmUpStep(vm: TrackerViewModel, data: AppData, session: WorkoutSession, date: LocalDate, firstLift: Exercise?) {
    val nav = LocalNav.current
    val plan = Plans.active(data.training)
    if (firstLift != null) StepTitle(if (plan.postureWarmup) "Warm up" else "Before you start")
    if (session.deload) InfoBanner(Icons.Filled.Info, "Deload week: about 60% of the weight and half the sets. The grey numbers are already scaled.", MaterialTheme.tones.warningText)
    if (date.minusDays(1).toString() in data.training.football && Training.trainsLegs(data.training, session.day)) {
        InfoBanner(Icons.Filled.SportsSoccer, "Football yesterday: remove one set from each leg exercise.", MaterialTheme.tones.infoText)
    }
    if (session.deload || date.minusDays(1).toString() in data.training.football) Spacer(Modifier.height(8.dp))
    if (!session.finished && Training.doneSetCount(session) == 0) {
        RecoveryAdvice(vm, data, date, session.id)
        Spacer(Modifier.height(8.dp))
    }
    if (plan.postureWarmup) Panel(padding = 8.dp) {
        ListRow(
            "Posture warm-up",
            subtitle = "About 10 minutes: loosens the hips, upper back and shoulders",
            icon = Icons.Filled.SelfImprovement,
            tint = MaterialTheme.tones.calm,
            onClick = { nav.push(Routes.posture(date)) },
            trailing = { if (session.date in data.training.posture) CheckDot(true) else Chevron() },
        )
    }
    if (firstLift != null) {
        Text("Then ramp up on ${firstLift.name.lowercase()}: the warm-up sets are on its page.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CoolDownStep(data: AppData, session: WorkoutSession, date: LocalDate, doneSets: Int, allSets: Int, onFinish: () -> Unit) {
    val nav = LocalNav.current
    if (!session.finished) {
        OutlinedButton(onClick = { nav.push(Routes.library("s:${session.id}")) }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add an exercise to this workout")
        }
    }
    if (Plans.active(data.training).pelvicCooldown) Panel(padding = 8.dp) {
        val sets = Training.pelvicSets(data.training, date)
        ListRow(
            "Pelvic floor set",
            subtitle = "$sets of ${Program.PELVIC_SETS_TARGET} sets today",
            icon = Icons.Filled.Timer,
            tint = MaterialTheme.tones.info,
            onClick = { nav.push(Routes.pelvic(date)) },
            trailing = { if (sets > 0) CheckDot(true) else Chevron() },
        )
    }
    Spacer(Modifier.height(8.dp))
    if (session.finished) {
        Panel(color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CheckDot(true)
                Spacer(Modifier.width(12.dp))
                Text("Workout finished", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                TextButton(onClick = { nav.push(Routes.summary(session.id)) }) { Text("Summary") }
            }
        }
    } else {
        BigButton("Finish workout", onFinish, icon = Icons.Filled.Flag, enabled = doneSets > 0)
        Text(
            if (doneSets == 0) "Tick at least one set to finish." else "$doneSets of $allSets sets done.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Time, weight lifted and sets: the numbers that tell you how the workout is going. */
@Composable
private fun WorkoutStats(session: WorkoutSession, doneSets: Int, allSets: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session.startedAt, session.finishedAt) {
        while (session.startedAt != null && session.finishedAt == null) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsed = session.startedAt?.let { ((session.finishedAt ?: now) - it).coerceAtLeast(0) / 1000 }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Stat(elapsed?.let { if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60) } ?: "0:00",
                "Duration", Modifier.weight(1f))
            Stat(formatVolume(Training.volume(session)), "Lifted", Modifier.weight(1f))
            Stat("$doneSets/$allSets", "Sets", Modifier.weight(1f))
        }
        Bar(if (allSets == 0) 0f else doneSets.toFloat() / allSets, color = MaterialTheme.tones.success, height = 4.dp)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

@Composable
private fun StepHeader(n: Int, title: String) {
    Row(Modifier.padding(top = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface), contentAlignment = Alignment.Center) {
            Text("$n", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.surface)
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun InfoBanner(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, color: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(color.copy(alpha = 0.10f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** Why today's target is what it is, in one line. */
private fun progressionReason(hint: Hint?, ex: Exercise): Pair<String, String> = when (hint) {
    is Hint.AddWeight -> "Go up" to "Every set reached ${ex.repsMax} reps last time, so +${Training.formatKg(hint.increment)} kg."
    is Hint.DropWeight -> "Reset" to "Same weight for 3 sessions without more reps: drop 10% and build back up."
    Hint.MakeHarder -> "Make it harder" to "Every set hit the top of the range: slow it down, pause, or use a harder version."
    null -> "Build reps" to "Aim for ${if (ex.repsMin == ex.repsMax) "${ex.repsMin}" else "${ex.repsMin}-${ex.repsMax}"}${if (ex.unit == RepUnit.SECONDS) " s" else ""}; when every set reaches ${ex.repsMax}, the weight goes up."
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseCard(
    vm: TrackerViewModel,
    data: AppData,
    session: WorkoutSession,
    ex: Exercise,
    log: ExerciseLog,
    nextName: String?,
    number: Int,
    of: Int,
    isCurrent: Boolean,
    focus: Boolean,
) {
    val nav = LocalNav.current
    val t = data.training
    val placeholders = remember(t.sessions.size, session.id, log.sets.size) { Training.placeholders(t, ex, session) }
    val hint = remember(t.sessions.size, session.id) { if (session.deload) null else Training.hint(t, ex, session) }
    val history = remember(t.sessions.size, session.id) { Training.history(t, ex.id, session) }
    val best = remember(t.sessions.size, session.id) { history.mapNotNull { Training.bestSet(it.second) }.maxWithOrNull(compareBy({ it.kg ?: Double.NEGATIVE_INFINITY }, { it.reps ?: 0 })) }
    val last = history.lastOrNull()?.second?.let { Training.doneSets(it) }.orEmpty()
    val allDone = log.sets.isNotEmpty() && log.sets.all { it.done }
    val work = com.seventyfivehard.tracker.program.Library.work(ex.id, t.customExercises)
    // The weight you're about to lift: the next set's typed number, else last time's.
    val nextIndex = log.sets.indexOfFirst { !it.done }
    var swapping by remember { mutableStateOf(false) }
    if (swapping) {
        SwapSheet(
            data = data,
            session = session,
            slot = Training.slotOf(log),
            currentId = ex.id,
            onPick = { id, always -> vm.swapExercise(session.id, Training.slotOf(log), id, always); swapping = false },
            onDismiss = { swapping = false },
        )
    }
    val workKg = log.sets.getOrNull(nextIndex)?.kg ?: placeholders.getOrNull(nextIndex.coerceAtLeast(0))?.kg
        ?: log.sets.firstOrNull()?.kg ?: placeholders.firstOrNull()?.kg

    Panel(padding = 14.dp, highlight = if (isCurrent) MaterialTheme.colorScheme.primary else null) {
        Row(verticalAlignment = Alignment.Top) {
            if (work != null) {
                val ratios = (work.primary.associateWith { 1f } + work.secondary.associateWith { 0.5f })
                BodyMap(ratios, Modifier.width(if (focus) 76.dp else 56.dp).clipToBounds(), showLabels = false)
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { nav.push(Routes.exercise(ex.id)) }) {
                Text(
                    if (isCurrent) "Now · exercise $number of $of" else "Exercise $number of $of",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(ex.name, style = if (focus) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 4.dp)) {
                    work?.primary?.take(2)?.forEach { Badge(it.label, MaterialTheme.colorScheme.onSurfaceVariant) }
                    best?.let { Badge("Best ${setText(it, ex)}", MaterialTheme.tones.warningText) }
                }
            }
            if (allDone) CheckDot(true, Modifier.padding(start = 4.dp))
            val slot = Training.slotOf(log)
            if (log.sets.none { it.done } && !session.finished && Plans.alternatives(t, session.day, slot).isNotEmpty()) {
                IconButton(onClick = { swapping = true }) {
                    Icon(Icons.Filled.SwapHoriz, "Swap ${ex.name} for another exercise", tint = MaterialTheme.colorScheme.primary)
                }
            }
            IconButton(onClick = { nav.push(Routes.exercise(ex.id)) }) {
                Icon(Icons.Filled.Info, "How to do it", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Plan: ${log.sets.size} × ${if (ex.repsMin == ex.repsMax) "${ex.repsMin}" else "${ex.repsMin}-${ex.repsMax}"}" +
                (if (ex.unit == RepUnit.SECONDS) " s" else "") + (if (ex.perSide) " per side" else "") +
                when {
                    nextName != null -> " · superset with $nextName"
                    ex.restSec >= 60 -> " · rest ${ex.restSec / 60}:${"%02d".format(ex.restSec % 60)}"
                    ex.restSec > 0 -> " · rest ${ex.restSec} s"
                    else -> ""
                },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (last.isNotEmpty()) {
            Text("Last time: " + last.joinToString(", ") { setText(it, ex) + (it.rir?.let { r -> " (RIR $r)" } ?: "") },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!session.deload) {
            val (label, why) = progressionReason(hint, ex)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    when (hint) { is Hint.DropWeight -> Icons.Filled.TrendingDown; else -> Icons.Filled.TrendingUp },
                    null,
                    tint = if (hint is Hint.DropWeight) MaterialTheme.tones.warningText else MaterialTheme.tones.successText,
                    modifier = Modifier.size(18.dp).padding(top = 2.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(label) }
                        append(" · $why")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hint is Hint.DropWeight) MaterialTheme.tones.warningText else MaterialTheme.tones.successText,
                )
            }
            val newKg = (hint as? Hint.AddWeight)?.newKg ?: (hint as? Hint.DropWeight)?.newKg
            if (newKg != null && log.sets.any { !it.done && it.kg != newKg }) {
                AssistChip(
                    onClick = { log.sets.forEachIndexed { i, s -> if (!s.done) vm.updateSet(session.id, ex.id, i) { it.copy(kg = newKg) } } },
                    label = { Text("Use ${Training.formatKg(newKg)} kg for today's sets") },
                    leadingIcon = { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (ex.cue.isNotBlank()) {
            Text("Cue: ${ex.cue}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.tones.warningText,
                modifier = Modifier.padding(top = 4.dp))
        }
        if (ex.barbell && workKg != null) {
            Training.plates(workKg, t.barKg, t.plates)?.let { p ->
                Text(
                    "Plates per side for ${Training.formatKg(workKg)} kg: " +
                        (if (p.perSide.isEmpty()) "none" else p.perSide.joinToString(" + ") { Training.formatKg(it) }) +
                        (if (p.leftover > 0) " (${Training.formatKg(p.leftover)} kg short with your plates)" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (log.sets.none { it.done } && !session.deload) WarmupSets(session.id, ex.id, workKg, t.barKg)
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.labelMedium
            val c = MaterialTheme.colorScheme.onSurfaceVariant
            Text("Set", Modifier.width(30.dp), style = style, color = c)
            if (ex.weighted) Text("kg", Modifier.weight(1f), style = style, color = c, textAlign = TextAlign.Center)
            Text(if (ex.unit == RepUnit.SECONDS) "Sec" else "Reps", Modifier.weight(1f), style = style, color = c, textAlign = TextAlign.Center)
            if (t.trackRir) Text("RIR", Modifier.width(44.dp), style = style, color = c, textAlign = TextAlign.Center)
            Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) { if (t.trackRir) TermInfo("rir") }
        }
        log.sets.forEachIndexed { i, set ->
            SetRow(vm, t, session, ex, i, set, placeholders.getOrNull(i), nextName, t.trackRir)
        }
        Row(Modifier.padding(top = 4.dp)) {
            TextButton(onClick = { vm.changeSetCount(session.id, ex.id, +1) }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Add set")
            }
            if (log.sets.size > 1) {
                TextButton(onClick = { vm.changeSetCount(session.id, ex.id, -1) }) {
                    Icon(Icons.Filled.Remove, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Remove set")
                }
            }
        }
    }
}

/** Machine taken? Pick a backup for this slot: today only, or from now on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwapSheet(data: AppData, session: WorkoutSession, slot: String, currentId: String, onPick: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    val nav = LocalNav.current
    val t = data.training
    val original = libraryExercise(t, slot)
    // Each exercise once per workout: skip backups another slot already uses.
    val usedElsewhere = session.exercises.filter { Training.slotOf(it) != slot }.map { it.exerciseId }.toSet()
    val options = (listOf(original) + Plans.alternatives(t, session.day, slot).map { libraryExercise(t, it) }).filter { it.id !in usedElsewhere }
    var always by remember { mutableStateOf(data.training.swaps[slot] != null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text("Swap ${original.name.lowercase()}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 4.dp))
            Text("Same sets, reps and rest. Each exercise keeps its own history and records.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            options.forEach { option ->
                val selected = option.id == currentId
                val best = remember(data.training.sessions, option.id) { Training.exerciseHistory(data.training, option.id).lastOrNull() }
                val work = com.seventyfivehard.tracker.program.Library.work(option.id, t.customExercises)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onPick(option.id, always) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (work != null) {
                        BodyMap(work.primary.associateWith { 1f } + work.secondary.associateWith { 0.5f }, Modifier.width(44.dp), showLabels = false)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(option.name + if (option.id == slot) " (planned)" else "", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            listOfNotNull(work?.primary?.joinToString { it.label }, best?.let { "last ${setText(it.best, option)}" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { nav.push(Routes.exercise(option.id)) }) {
                        Icon(Icons.Filled.PlayCircle, "How to do ${option.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) Icon(Icons.Filled.CheckCircle, "Current", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { always = !always }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = always, onCheckedChange = { always = it })
                Column {
                    Text("Use it in every future workout", style = MaterialTheme.typography.bodyLarge)
                    Text("For a lift your gym doesn't have. Change it back here any time.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Ramp-up sets before the first work set. Ticks are only for you; they aren't logged. */
@Composable
private fun WarmupSets(sessionId: Long, exerciseId: String, workKg: Double, barKg: Double) {
    val sets = Training.warmups(workKg, barKg)
    if (sets.isEmpty()) return
    val ticked = rememberSaveable(sessionId, exerciseId) { mutableStateOf(listOf<Int>()) }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(10.dp),
    ) {
        Text("Warm-up sets (not logged)", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sets.forEachIndexed { i, s ->
                val done = i in ticked.value
                FilterChip(
                    selected = done,
                    onClick = { ticked.value = if (done) ticked.value - i else ticked.value + i },
                    label = { Text(if (s.kg == barKg) "Bar × ${s.reps}" else "${Training.formatKg(s.kg!!)} × ${s.reps}") },
                    leadingIcon = if (done) { { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) } } else null,
                )
            }
        }
    }
}

private val rirColors = listOf(Color(0xFFF43F5E), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF38A8F8), Color(0xFF8E8BA8))

@Composable
private fun SetRow(
    vm: TrackerViewModel,
    t: TrainingData,
    session: WorkoutSession,
    ex: Exercise,
    index: Int,
    set: SetLog,
    placeholder: SetLog?,
    nextName: String?,
    showRir: Boolean,
) {
    var kgText by remember(session.id, ex.id, index, set.done, set.kg) { mutableStateOf(set.kg?.let { Training.formatKg(it) } ?: "") }
    var repsText by remember(session.id, ex.id, index, set.done, set.reps) { mutableStateOf(set.reps?.toString() ?: "") }
    val records = remember(t.sessions, session.id, index) { Training.setRecords(t, session, ex.id, index) }
    val doneBg = MaterialTheme.tones.success.copy(alpha = if (MaterialTheme.tones.dark) 0.16f else 0.10f)
    fun setKg(v: Double?) {
        kgText = v?.let { Training.formatKg(it) } ?: ""
        vm.updateSet(session.id, ex.id, index) { it.copy(kg = v) }
    }
    fun setReps(v: Int?) {
        repsText = v?.toString() ?: ""
        vm.updateSet(session.id, ex.id, index) { it.copy(reps = v) }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (set.done) doneBg else Color.Transparent)
            .padding(horizontal = 2.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(
                    if (set.done) MaterialTheme.tones.success else MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text("${index + 1}", style = MaterialTheme.typography.labelLarge,
                    color = if (set.done) Color.White else MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(4.dp))
            if (ex.weighted) {
                Stepper(
                    value = kgText,
                    placeholder = placeholder?.kg?.let { Training.formatKg(it) } ?: "kg",
                    // Assisted pull-ups are logged as negative kg, so that keypad needs a minus sign.
                    keyboard = if (ex.id == "pull_up") KeyboardType.Phone else KeyboardType.Decimal,
                    onType = { v ->
                        kgText = v.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }.take(6)
                        vm.updateSet(session.id, ex.id, index) { it.copy(kg = kgText.toDoubleOrNull()) }
                    },
                    onStep = { dir ->
                        val cur = kgText.toDoubleOrNull() ?: placeholder?.kg ?: 0.0
                        setKg(Training.roundTo(cur + dir * ex.increment, 0.25))
                    },
                    contentLabel = "weight",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(4.dp))
            }
            Stepper(
                value = repsText,
                placeholder = placeholder?.reps?.toString() ?: "${ex.repsMin}",
                keyboard = KeyboardType.Number,
                onType = { v ->
                    repsText = v.filter { it.isDigit() }.take(3)
                    vm.updateSet(session.id, ex.id, index) { it.copy(reps = repsText.toIntOrNull()) }
                },
                onStep = { dir ->
                    val cur = repsText.toIntOrNull() ?: placeholder?.reps ?: ex.repsMin
                    val step = if (ex.unit == RepUnit.SECONDS) 5 else 1
                    setReps((cur + dir * step).coerceAtLeast(0))
                },
                contentLabel = if (ex.unit == RepUnit.SECONDS) "seconds" else "reps",
                modifier = Modifier.weight(1f),
            )
            if (showRir) {
                Spacer(Modifier.width(4.dp))
                RirButton(set.rir) { r -> vm.updateSet(session.id, ex.id, index) { it.copy(rir = r) } }
            }
            Spacer(Modifier.width(4.dp))
            FilledIconButton(
                onClick = {
                    if (set.done) {
                        vm.updateSet(session.id, ex.id, index) { it.copy(done = false) }
                    } else {
                        // Empty fields take last session's numbers: one tap logs a repeat set.
                        val kg = if (ex.weighted) kgText.toDoubleOrNull() ?: placeholder?.kg else null
                        val reps = repsText.toIntOrNull() ?: placeholder?.reps ?: ex.repsMin
                        vm.updateSet(session.id, ex.id, index) { it.copy(kg = kg, reps = reps, done = true) }
                        val ticked = set.copy(kg = kg, reps = reps, done = true)
                        val updated = session.copy(exercises = session.exercises.map { l ->
                            if (l.exerciseId != ex.id) l else l.copy(sets = l.sets.mapIndexed { i, s -> if (i == index) ticked else s })
                        })
                        val kinds = Training.setRecords(t.copy(sessions = t.sessions.map { if (it.id == session.id) updated else it }), updated, ex.id, index)
                        if (kinds.isNotEmpty()) vm.showMessage("Record! ${ex.name} ${setText(ticked, ex)} · ${kinds.joinToString(" · ") { it.label }}")
                        if (nextName == null) vm.startRest(ex.restSec, ex.name)
                    }
                },
                modifier = Modifier.size(44.dp),
                shape = MaterialTheme.shapes.small,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (set.done) MaterialTheme.tones.success else MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (set.done) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) { Icon(Icons.Filled.Check, if (set.done) "Set ${index + 1} done" else "Mark set ${index + 1} done") }
        }
        if (set.done && records.isNotEmpty()) {
            Row(Modifier.padding(start = 30.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EmojiEvents, null, tint = MaterialTheme.tones.warning, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Record! ") }
                        append(records.joinToString(" · ") { it.label })
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.tones.warningText,
                )
            }
        }
    }
}

/** − value +, with the number still typeable. Empty shows last time's number in grey. */
@Composable
private fun Stepper(
    value: String,
    placeholder: String,
    keyboard: KeyboardType,
    onType: (String) -> Unit,
    onStep: (Int) -> Unit,
    contentLabel: String,
    modifier: Modifier,
) {
    Row(
        modifier.height(44.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(30.dp).fillMaxHeight().clickable { onStep(-1) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Remove, "Less $contentLabel", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BasicTextField(
            value = value,
            onValueChange = onType,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            textStyle = MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), textAlign = TextAlign.Center)
                    }
                    inner()
                }
            },
        )
        Box(Modifier.width(30.dp).fillMaxHeight().clickable { onStep(+1) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, "More $contentLabel", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Reps in reserve: tap to pick 0-4, each with a plain-language meaning. */
@Composable
private fun RirButton(rir: Int?, onPick: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(width = 44.dp, height = 44.dp).clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                rir?.let { if (it >= 4) "4+" else "$it" } ?: "RIR",
                style = if (rir == null) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall,
                color = rir?.let { rirColors[it.coerceIn(0, 4)] } ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("Reps in reserve", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            (0..4).forEach { r ->
                DropdownMenuItem(
                    text = { Text(Training.rirLabel(r)) },
                    leadingIcon = { Text(if (r >= 4) "4+" else "$r", style = MaterialTheme.typography.titleMedium, color = rirColors[r]) },
                    onClick = { onPick(r); open = false },
                )
            }
            if (rir != null) DropdownMenuItem(text = { Text("Clear") }, onClick = { onPick(null); open = false })
        }
    }
}

@Composable
private fun AbsBlock(vm: TrackerViewModel, session: WorkoutSession, circuit: AbsCircuit) {
    val nav = LocalNav.current
    val total = circuit.rounds * 2
    var step by rememberSaveable(session.id) { mutableIntStateOf((session.absRounds * 2).coerceAtMost(total)) }
    fun target(e: Exercise) = "${if (e.repsMin == e.repsMax) "${e.repsMin}" else "${e.repsMin}-${e.repsMax}"}" +
        (if (e.unit == RepUnit.SECONDS) " s" else "") + (if (e.perSide) " per side" else "")
    Panel(padding = 14.dp) {
        Text("${circuit.rounds} rounds of A then B, ${circuit.restSec} s rest between rounds",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        listOf("A" to circuit.a, "B" to circuit.b).forEachIndexed { i, (letter, e) ->
            val current = step < total && (step % 2 == i)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .background(if (current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { nav.push(Routes.exercise(e.id)) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(letter, Modifier.width(24.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(e.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = if (current) FontWeight.SemiBold else null)
                Text(target(e), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(10.dp))
        // Round dots
        Row(verticalAlignment = Alignment.CenterVertically) {
            repeat(circuit.rounds) { r ->
                Box(
                    Modifier.padding(end = 6.dp).size(10.dp).clip(CircleShape)
                        .background(if (step >= (r + 1) * 2) MaterialTheme.tones.success else MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                if (step >= total) "All rounds done" else "Round ${step / 2 + 1} of ${circuit.rounds}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (step >= total) TextButton(onClick = { step = 0; vm.updateSession(session.id) { it.copy(absRounds = 0) } }) { Text("Redo") }
        }
        if (step < total) {
            Spacer(Modifier.height(10.dp))
            BigButton(if (step % 2 == 0) "Done with A" else "Done with B", {
                step += 1
                if (step % 2 == 0) {
                    vm.updateSession(session.id) { it.copy(absRounds = step / 2) }
                    if (step < total) vm.startRest(circuit.restSec, "Abs round ${step / 2 + 1}")
                }
            })
        }
    }
}

/** Countdown bar pinned to the bottom of the session while resting. */
@Composable
fun RestBar(vm: TrackerViewModel) {
    val rest by vm.rest.collectAsStateWithLifecycle()
    val r = rest ?: return
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(r) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    val leftMs = (r.endsAt - now).coerceAtLeast(0)
    val left = ((leftMs + 999) / 1000).toInt()
    Surface(color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(leftMs / (r.totalSec * 1000f), size = 52.dp, stroke = 5.dp, color = MaterialTheme.colorScheme.primary) {
                    Icon(Icons.Filled.Timer, null, Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.headlineMedium)
                    Text("Rest · ${r.label}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                TextButton(onClick = { vm.extendRest(-15) }, enabled = left > 15) { Text("−15", color = MaterialTheme.colorScheme.inverseOnSurface) }
                TextButton(onClick = { vm.extendRest(15) }) { Text("+15", color = MaterialTheme.colorScheme.inverseOnSurface) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = vm::skipRest) { Text("Skip") }
            }
        }
    }
}
