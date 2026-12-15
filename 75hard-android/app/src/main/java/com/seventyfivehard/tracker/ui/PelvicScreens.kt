package com.seventyfivehard.tracker.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.Cue
import com.seventyfivehard.tracker.program.GuidedPhase
import com.seventyfivehard.tracker.program.Practices
import com.seventyfivehard.tracker.program.Program
import kotlinx.coroutines.delay
import java.time.LocalDate

// ------------------------------------------------------------------ shared guided timer

private fun cueColor(cue: Cue): Color = when (cue) {
    Cue.READY -> Color(0xFF6B6890)
    Cue.SQUEEZE -> Color(0xFFE0438E)
    Cue.DRAW -> Color(0xFF8B5CF6)
    Cue.RELAX -> Color(0xFF3B6FF0)
    Cue.LET_GO -> Color(0xFF10A37A)
    Cue.INHALE -> Color(0xFF0EA5C6)
    Cue.EXHALE -> Color(0xFF6366F1)
}

/** How big the circle is during a phase: it shrinks on a squeeze and grows on a let-go or in-breath. */
private fun cueScale(cue: Cue): Float = when (cue) {
    Cue.SQUEEZE, Cue.DRAW -> 0.72f
    Cue.LET_GO, Cue.INHALE -> 1.12f
    Cue.EXHALE -> 0.8f
    Cue.READY, Cue.RELAX -> 1f
}

/**
 * Runs a list of timed phases: the cue word, a countdown, what to do right now and what comes next.
 * Each phase change vibrates with its own pattern so it works with your eyes closed.
 */
@Composable
fun GuidedTimer(phases: List<GuidedPhase>, key: String, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    if (phases.isEmpty()) return
    var index by rememberSaveable(key) { mutableIntStateOf(0) }
    var leftMs by rememberSaveable(key) { mutableLongStateOf(phases.first().seconds * 1000L) }
    var running by rememberSaveable(key) { mutableStateOf(false) }
    var finished by rememberSaveable(key) { mutableStateOf(false) }
    val latestFinished by rememberUpdatedState(onFinished)
    fun reset() { index = 0; leftMs = phases.first().seconds * 1000L; finished = false; running = false }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = System.nanoTime()
        while (running && !finished) {
            delay(50)
            val now = System.nanoTime()
            leftMs -= (now - last) / 1_000_000
            last = now
            if (leftMs <= 0) {
                if (index + 1 >= phases.size) {
                    finished = true
                    running = false
                    Feedback.vibrate(context)
                    Feedback.beep()
                    latestFinished()
                } else {
                    index++
                    leftMs += phases[index].seconds * 1000L
                    Feedback.cue(context, phases[index].cue, phases[index].seconds)
                }
            }
        }
    }

    val phase = phases[index]
    val color = if (finished) MaterialTheme.tones.success else cueColor(phase.cue)
    val tint by animateColorAsState(color.copy(alpha = if (MaterialTheme.tones.dark) 0.22f else 0.12f), tween(400), label = "tint")
    val breathing = phase.cue == Cue.INHALE || phase.cue == Cue.EXHALE
    val scale by animateFloatAsState(
        if (finished || !running && index == 0) 1f else cueScale(phase.cue),
        if (breathing) tween(phase.seconds * 1000, easing = LinearEasing) else tween(if (phase.seconds <= 1) 220 else 650, easing = FastOutSlowInEasing),
        label = "circle",
    )
    val notStarted = index == 0 && !running && leftMs == phases.first().seconds * 1000L

    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(MaterialTheme.shapes.large)
            .background(tint)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (finished) {
            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.tones.success, modifier = Modifier.size(88.dp))
            Spacer(Modifier.height(8.dp))
            Text("Done", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = ::reset) {
                Icon(Icons.Filled.Replay, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Run it again")
            }
            return@Column
        }

        // Where we are
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(phase.section, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (phase.reps > 0) Text("${phase.rep} of ${phase.reps}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Bar((index.toFloat() / phases.size).coerceIn(0f, 1f), Modifier.padding(top = 8.dp), color = color, height = 6.dp)

        Spacer(Modifier.height(20.dp))
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(220.dp).scale(scale).clip(CircleShape).background(color))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (notStarted) "Ready" else phase.cue.word, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text("${((leftMs + 999) / 1000).coerceAtLeast(0)}", style = MaterialTheme.typography.displayLarge, color = Color.White,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(phase.hint, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.heightIn(min = 48.dp))
        phases.getOrNull(index + 1)?.let { next ->
            Text("Next: ${next.cue.word.lowercase()} · ${next.seconds} s", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                if (notStarted) Feedback.cue(context, phase.cue, phase.seconds)
                running = !running
            }, modifier = Modifier.height(56.dp).widthIn(min = 160.dp)) {
                Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text(if (running) "Pause" else if (notStarted) "Start" else "Resume", style = MaterialTheme.typography.titleMedium)
            }
            if (!running && !notStarted) {
                OutlinedButton(onClick = ::reset, modifier = Modifier.height(56.dp)) { Text("Restart") }
            }
        }
        if (notStarted) {
            Text("It vibrates at every change, so you can close your eyes.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/** Numbered steps plus an optional list of mistakes, collapsible. */
@Composable
fun HowToCard(title: String, steps: List<String>, avoid: List<String>, startExpanded: Boolean) {
    var open by rememberSaveable(title) { mutableStateOf(startExpanded) }
    Panel(padding = 0.dp) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBubble(Icons.Filled.Lightbulb, MaterialTheme.tones.warning, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (open) "Hide" else "Show")
        }
        if (open) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                steps.forEachIndexed { i, step ->
                    Row(Modifier.padding(vertical = 5.dp)) {
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) { Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                        Spacer(Modifier.width(12.dp))
                        Text(step, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
                if (avoid.isNotEmpty()) {
                    Text("Avoid", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.tones.danger,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    avoid.forEach { a ->
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Filled.Close, null, tint = MaterialTheme.tones.danger, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(a, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ pelvic floor

@Composable
fun PelvicTimerScreen(vm: TrackerViewModel, data: AppData, date: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val week = Training.week(data.training, date)
    val dose = Training.pelvicDose(week)
    val phases = remember(dose) { Practices.pelvicSet(dose) }
    val setsToday = Training.pelvicSets(data.training, date)
    val firstTime = data.training.pelvic.values.sum() == 0
    val minutes = (phases.sumOf { it.seconds } + 30) / 60
    KeepScreenOn()

    DetailScreen(
        "Pelvic floor",
        modifier,
        subtitle = "Week ${week.coerceIn(1, Program.WEEKS)} · ${dose.position.lowercase()} · about $minutes min",
    ) {
        // Today's count, always visible
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(Program.PELVIC_SETS_MAX) { i ->
                Box(
                    Modifier.padding(end = 6.dp).size(12.dp).clip(CircleShape)
                        .background(if (i < setsToday) MaterialTheme.tones.success else Color.Transparent)
                        .border(1.5.dp, if (i < setsToday) MaterialTheme.tones.success else MaterialTheme.colorScheme.outline, CircleShape),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                when {
                    setsToday >= Program.PELVIC_SETS_TARGET -> "$setsToday sets today · goal met"
                    else -> "$setsToday of ${Program.PELVIC_SETS_TARGET} sets today"
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (setsToday >= Program.PELVIC_SETS_TARGET) MaterialTheme.tones.successText else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        HowToCard("How to do it", Practices.pelvicHowTo, Practices.pelvicAvoid, startExpanded = firstTime)

        GuidedTimer(phases, key = "pelvic-$date-$setsToday", onFinished = { vm.addPelvicSet(date, 1) })

        SectionLabel("This week's set")
        Panel(padding = 8.dp) {
            DoseRow(Icons.Filled.Compress, "Slow holds", "${dose.slowHolds} × ${dose.holdSec} s squeeze, ${dose.holdRestSec} s rest")
            if (dose.longHolds > 0) DoseRow(Icons.Filled.HourglassBottom, "Long holds", "${dose.longHolds} × ${dose.longHoldSec} s")
            DoseRow(Icons.Filled.Bolt, "Quick flicks", "${dose.quickFlicks} × 1 s squeeze, 1 s release")
            DoseRow(Icons.Filled.OpenInFull, "Reverse kegels", "${dose.reverseKegels} × ${dose.reverseSec} s gentle let-go")
            Text(
                "Position: ${dose.position.lowercase()}. Aim for ${Program.PELVIC_SETS_TARGET}-${Program.PELVIC_SETS_MAX} sets a day, spread out.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp),
            )
        }
        Row {
            TextButton(onClick = { vm.addPelvicSet(date, 1) }) { Text("Log a set without the timer") }
            if (setsToday > 0) TextButton(onClick = { vm.addPelvicSet(date, -1) }) { Text("Undo one") }
        }

        val discreet = data.retention.discreet
        var showPractices by remember { mutableStateOf(!discreet) }
        SectionLabel(if (discreet) "More practices" else "From The Multi-Orgasmic Man",
            action = if (discreet) (if (showPractices) "Hide" else "Show") else null, onAction = { showPractices = !showPractices })
        val doneToday = data.training.practices[date.toString()].orEmpty()
        if (showPractices) Panel(padding = 8.dp) {
            Practices.book.forEachIndexed { i, p ->
                ListRow(
                    p.title,
                    subtitle = p.dose,
                    icon = practiceIcon(p.id),
                    tint = Color(0xFF8B5CF6),
                    onClick = { nav.push(Routes.practice(p.id, date)) },
                    trailing = { if (p.id in doneToday) CheckDot(true) else Chevron() },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (i < Practices.book.lastIndex) RowDivider(inset = 62.dp)
            }
        }
    }
}

@Composable
private fun DoseRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
    }
}

fun practiceIcon(id: String) = when (id) {
    "belly_breathing" -> Icons.Filled.Air
    "testicle_breathing" -> Icons.Filled.Spa
    "pc_pullups" -> Icons.Filled.FitnessCenter
    "cool_draw" -> Icons.Filled.North
    else -> Icons.Filled.Tune
}

// ------------------------------------------------------------------ one practice from the book

@Composable
fun PracticeScreen(vm: TrackerViewModel, data: AppData, practiceId: String, date: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val practice = Practices.byId(practiceId)
    if (practice == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val week = Training.week(data.training, date).coerceIn(1, Program.WEEKS)
    val phases = remember(practice, week) { practice.phases(week) }
    val done = practiceId in data.training.practices[date.toString()].orEmpty()
    KeepScreenOn()

    DetailScreen(practice.title, modifier, subtitle = practice.dose) {
        Text(practice.summary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        if (phases.isNotEmpty()) {
            HowToCard("How to do it", practice.steps, practice.avoid, startExpanded = !done)
            GuidedTimer(phases, key = "practice-$practiceId-$date", onFinished = { vm.setPractice(date, practiceId, true) })
        } else {
            HowToCard("How to do it", practice.steps, practice.avoid, startExpanded = true)
        }
        if (done) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CheckDot(true)
                Spacer(Modifier.width(12.dp))
                Text("Done today", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.setPractice(date, practiceId, false) }) { Text("Undo") }
            }
        } else {
            BigButton(if (phases.isEmpty()) "Mark done today" else "Done it without the timer", { vm.setPractice(date, practiceId, true) },
                icon = Icons.Filled.Check)
        }
        Spacer(Modifier.height(16.dp))
        InfoBanner(
            Icons.AutoMirrored.Filled.MenuBook,
            "Paraphrased from ${Practices.SOURCE}; check the wording against your copy. The PC squeezes and stop-start practice " +
                "match what pelvic floor physios use for ejaculatory control. The energy-drawing parts are Taoist tradition, not tested science. " +
                "Stop if anything hurts, and see a doctor about pain, blood or trouble peeing.",
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
