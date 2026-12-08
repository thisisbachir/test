package com.seventyfivehard.tracker.ui

import android.os.SystemClock
import androidx.compose.foundation.background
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

@Composable
fun SessionScreen(vm: TrackerViewModel, data: AppData, sessionId: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val session = data.training.sessions.firstOrNull { it.id == sessionId }
    if (session == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val day = SessionDay.valueOf(session.day)
    val program = Program.sessions.getValue(day)
    val date = LocalDate.parse(session.date)
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    val doneSets = Training.doneSetCount(session)
    val allSets = Training.totalSetCount(session)
    val current = Training.currentExercise(session)
    val scroll = rememberScrollState()
    val positions = remember { mutableStateMapOf<String, Int>() }
    KeepScreenOn()
    // Open on the exercise you're up to, not the top of the list.
    var scrolled by rememberSaveable(sessionId) { mutableStateOf(false) }
    val currentY = current?.let { positions[it] }
    LaunchedEffect(currentY) {
        val y = currentY ?: return@LaunchedEffect
        if (!scrolled && current != program.exercises.first().id) scroll.animateScrollTo((y - 24).coerceAtLeast(0))
        scrolled = true
    }
    fun finish() {
        vm.finishSession(session.id)
        nav.pop()
        nav.push(Routes.summary(session.id))
    }

    Column(modifier.fillMaxSize()) {
        DetailHeader(
            title = day.title,
            subtitle = "${date.format(shortDay)} · week ${session.week} of ${Program.WEEKS}${if (session.deload) " · deload" else ""}",
            actions = {
                if (session.exercises.none { l -> l.sets.any { it.done } }) {
                    IconButton(onClick = { confirmDiscard = true }) { Icon(Icons.Filled.DeleteOutline, "Discard session") }
                }
            },
        )
        WorkoutStats(session, doneSets, allSets)
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp)) {
            if (session.deload) InfoBanner(Icons.Filled.Info, "Deload week: about 60% of the weight and half the sets. The grey numbers are already scaled.", MaterialTheme.tones.warningText)
            if (date.minusDays(1).toString() in data.training.football && day.name.startsWith("LOWER")) {
                InfoBanner(Icons.Filled.SportsSoccer, "Football yesterday: remove one set from each leg exercise.", MaterialTheme.tones.infoText)
            }

            StepHeader(1, "Warm up")
            Panel(padding = 8.dp) {
                ListRow(
                    "Posture warm-up",
                    subtitle = "10 min, then 2 light ramp-up sets of the first lift",
                    icon = Icons.Filled.SelfImprovement,
                    tint = MaterialTheme.tones.calm,
                    onClick = { nav.push(Routes.posture(date)) },
                    trailing = { if (session.date in data.training.posture) CheckDot(true) else Chevron() },
                )
            }

            StepHeader(2, "Main lifts")
            program.exercises.forEachIndexed { index, ex ->
                val log = session.exercises.firstOrNull { it.exerciseId == ex.id } ?: return@forEachIndexed
                val next = program.exercises.getOrNull(index + 1)
                Box(Modifier.onGloballyPositioned { positions[ex.id] = it.positionInParent().y.toInt() }) {
                    ExerciseBlock(vm, data, session, ex, log, nextName = if (ex.supersetWithNext) next?.name else null,
                        number = index + 1, of = program.exercises.size, isCurrent = !session.finished && ex.id == current)
                }
            }

            StepHeader(3, "Abs finisher")
            AbsBlock(vm, session, program.abs)

            StepHeader(4, "Cool down")
            Panel(padding = 8.dp) {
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
                BigButton("Finish workout", { if (doneSets < allSets) confirmFinish = true else finish() }, icon = Icons.Filled.Flag,
                    enabled = doneSets > 0)
                if (doneSets == 0) {
                    Text("Tick at least one set to finish.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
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

@Composable
private fun ExerciseBlock(
    vm: TrackerViewModel,
    data: AppData,
    session: WorkoutSession,
    ex: Exercise,
    log: ExerciseLog,
    nextName: String?,
    number: Int,
    of: Int,
    isCurrent: Boolean,
) {
    val nav = LocalNav.current
    val placeholders = remember(data.training.sessions.size, session.id, log.sets.size) { Training.placeholders(data.training, ex, session) }
    val hint = remember(data.training.sessions.size, session.id) { if (session.deload) null else Training.hint(data.training, ex, session) }
    val allDone = log.sets.isNotEmpty() && log.sets.all { it.done }
    Panel(padding = 14.dp, highlight = if (isCurrent) MaterialTheme.colorScheme.primary else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { nav.push(Routes.exercise(ex.id)) }) {
                Text(
                    if (isCurrent) "Now · exercise $number of $of" else "Exercise $number of $of",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(ex.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    ex.targetLabel + when {
                        nextName != null -> " · superset with $nextName"
                        ex.restSec >= 60 -> " · rest ${ex.restSec / 60}:${"%02d".format(ex.restSec % 60)}"
                        ex.restSec > 0 -> " · rest ${ex.restSec} s"
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (allDone) CheckDot(true, Modifier.padding(end = 4.dp))
            IconButton(onClick = { nav.push(Routes.exercise(ex.id)) }) { Icon(Icons.Filled.Info, "How to do it", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (ex.cue.isNotBlank()) {
            Text("Cue: ${ex.cue}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.tones.warningText,
                modifier = Modifier.padding(top = 2.dp))
        }
        when (hint) {
            is Hint.AddWeight -> HintChip("Go up: +${Training.formatKg(hint.increment)} kg → ${Training.formatKg(hint.newKg)} kg", Icons.Filled.TrendingUp, MaterialTheme.tones.successText) {
                log.sets.forEachIndexed { i, s -> if (!s.done) vm.updateSet(session.id, ex.id, i) { it.copy(kg = hint.newKg) } }
            }
            is Hint.DropWeight -> HintChip("Stalled 3 times: drop to ${Training.formatKg(hint.newKg)} kg", Icons.Filled.TrendingDown, MaterialTheme.tones.warningText) {
                log.sets.forEachIndexed { i, s -> if (!s.done) vm.updateSet(session.id, ex.id, i) { it.copy(kg = hint.newKg) } }
            }
            Hint.MakeHarder -> HintChip("Top of the range: make it harder", Icons.Filled.TrendingUp, MaterialTheme.tones.successText) {}
            null -> Unit
        }
        Spacer(Modifier.height(10.dp))
        // Column headings
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.labelMedium
            val c = MaterialTheme.colorScheme.onSurfaceVariant
            Text("Set", Modifier.width(34.dp), style = style, color = c)
            Text("Previous", Modifier.weight(1.2f), style = style, color = c)
            if (ex.weighted) Text("kg", Modifier.weight(1f), style = style, color = c, textAlign = TextAlign.Center)
            Text(if (ex.unit == RepUnit.SECONDS) "Sec" else "Reps", Modifier.weight(1f), style = style, color = c, textAlign = TextAlign.Center)
            Spacer(Modifier.width(52.dp))
        }
        log.sets.forEachIndexed { i, set ->
            SetRow(vm, session, ex, i, set, placeholders.getOrNull(i), nextName)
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

@Composable
private fun HintChip(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(text) },
        leadingIcon = { Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun SetRow(vm: TrackerViewModel, session: WorkoutSession, ex: Exercise, index: Int, set: SetLog, placeholder: SetLog?, nextName: String?) {
    var kgText by remember(session.id, ex.id, index, set.done, set.kg) { mutableStateOf(set.kg?.let { Training.formatKg(it) } ?: "") }
    var repsText by remember(session.id, ex.id, index, set.done) { mutableStateOf(set.reps?.toString() ?: "") }
    val doneBg = MaterialTheme.tones.success.copy(alpha = if (MaterialTheme.tones.dark) 0.16f else 0.10f)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (set.done) doneBg else Color.Transparent)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${index + 1}", Modifier.width(34.dp), style = MaterialTheme.typography.titleSmall)
        Text(
            placeholder?.let { setText(it, ex) } ?: "—",
            Modifier.weight(1.2f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (ex.weighted) {
            NumberBox(
                value = kgText,
                placeholder = placeholder?.kg?.let { Training.formatKg(it) } ?: "kg",
                // Assisted pull-ups are logged as negative kg, so that keypad needs a minus sign.
                keyboard = if (ex.id == "pull_up") KeyboardType.Phone else KeyboardType.Decimal,
                modifier = Modifier.weight(1f),
            ) { v ->
                kgText = v.replace(',', '.').filter { it.isDigit() || it == '.' || it == '-' }.take(6)
                vm.updateSet(session.id, ex.id, index) { it.copy(kg = kgText.toDoubleOrNull()) }
            }
            Spacer(Modifier.width(6.dp))
        }
        NumberBox(
            value = repsText,
            placeholder = placeholder?.reps?.toString() ?: "${ex.repsMin}",
            keyboard = KeyboardType.Number,
            modifier = Modifier.weight(1f),
        ) { v ->
            repsText = v.filter { it.isDigit() }.take(3)
            vm.updateSet(session.id, ex.id, index) { it.copy(reps = repsText.toIntOrNull()) }
        }
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = {
                if (set.done) {
                    vm.updateSet(session.id, ex.id, index) { it.copy(done = false) }
                } else {
                    // Empty fields take last session's numbers: one tap logs a repeat set.
                    val kg = if (ex.weighted) kgText.toDoubleOrNull() ?: placeholder?.kg else null
                    val reps = repsText.toIntOrNull() ?: placeholder?.reps ?: ex.repsMin
                    vm.updateSet(session.id, ex.id, index) { it.copy(kg = kg, reps = reps, done = true) }
                    if (nextName == null) vm.startRest(ex.restSec, ex.name)
                }
            },
            modifier = Modifier.size(44.dp),
            shape = MaterialTheme.shapes.small,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (set.done) MaterialTheme.tones.success else MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = if (set.done) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) { Icon(Icons.Filled.Check, if (set.done) "Set done" else "Mark set done") }
    }
}

/** Compact numeric field: large text, grey placeholder with last time's number. */
@Composable
private fun NumberBox(value: String, placeholder: String, keyboard: KeyboardType, modifier: Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), textAlign = TextAlign.Center)
                }
                inner()
            }
        },
    )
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
                OutlinedButton(onClick = { vm.extendRest(15) }) { Text("+15 s", color = MaterialTheme.colorScheme.inverseOnSurface) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = vm::skipRest) { Text("Skip") }
            }
        }
    }
}
