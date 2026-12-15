package com.seventyfivehard.tracker.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.domain.Coach
import com.seventyfivehard.tracker.domain.CoachAi
import com.seventyfivehard.tracker.domain.CoachContext
import com.seventyfivehard.tracker.domain.Insight
import com.seventyfivehard.tracker.domain.InsightKind
import com.seventyfivehard.tracker.program.PlanEdit
import com.seventyfivehard.tracker.program.Plans
import java.time.LocalDate

private fun kindIcon(k: InsightKind): ImageVector = when (k) {
    InsightKind.BODY -> Icons.Filled.Accessibility
    InsightKind.POSTURE -> Icons.Filled.SelfImprovement
    InsightKind.BALANCE -> Icons.Filled.Balance
    InsightKind.TRAINING -> Icons.Filled.FitnessCenter
    InsightKind.RECOVERY -> Icons.Filled.Bedtime
    InsightKind.FOOD -> Icons.Filled.Restaurant
}

/** The top tip, for the Train tab. Hidden when there's nothing to say. */
@Composable
fun CoachCard(data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val tips = remember(data, today) { Coach.insights(data, today) }
    val top = tips.firstOrNull { !it.good } ?: tips.firstOrNull() ?: return
    SectionLabel("Coach", action = "All tips", onAction = { nav.push(Routes.coach("training")) })
    Panel(onClick = { nav.push(Routes.coach("training")) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(kindIcon(top.kind), if (top.good) MaterialTheme.tones.success else MaterialTheme.tones.warning)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(top.title, style = MaterialTheme.typography.titleMedium)
                Text(top.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Chevron()
        }
        if (tips.size > 1) {
            Text("${tips.size - 1} more tip${if (tips.size > 2) "s" else ""} and the AI coach", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, start = 52.dp))
        }
    }
}

/** Tips from your own data, then the AI coach chat. */
@Composable
fun CoachScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier, topic: String = "") {
    val nav = LocalNav.current
    val tips = remember(data, today) { Coach.insights(data, today) }
    val busy by vm.coachBusy.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<Insight?>(null) }
    var question by remember { mutableStateOf("") }
    var showContext by remember { mutableStateOf(false) }
    val hasKey = remember(data.nutrition) { vm.aiKey().isNotBlank() }
    val title = when (topic) {
        "food" -> "Food coach"
        "training" -> "Training coach"
        "body" -> "Body coach"
        "recovery" -> "Recovery coach"
        else -> "Coach"
    }
    // Tips about this area first.
    val ordered = when (topic) {
        "food" -> tips.sortedByDescending { it.kind == InsightKind.FOOD || it.kind == InsightKind.BODY }
        "training" -> tips.sortedByDescending { it.kind == InsightKind.TRAINING || it.kind == InsightKind.BALANCE }
        "body" -> tips.sortedByDescending { it.kind == InsightKind.BODY || it.kind == InsightKind.POSTURE || it.kind == InsightKind.BALANCE }
        "recovery" -> tips.sortedByDescending { it.kind == InsightKind.RECOVERY }
        else -> tips
    }
    DetailScreen(title, modifier, subtitle = "From your scans, workouts, recovery and food") {
        SectionLabel("From your data")
        if (tips.isEmpty()) {
            Panel {
                Text("Nothing to flag right now. Tips appear as you log workouts, import body scans, connect WHOOP and log food.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ordered.forEach { tip ->
            InsightCard(data, tip, onAdd = { adding = tip }, onDismiss = { vm.dismissInsight(tip.id) })
            Spacer(Modifier.height(10.dp))
        }
        Text("These tips are worked out on your phone from your own numbers; no AI and no internet.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SectionLabel("AI coach", action = if (data.coach.messages.isNotEmpty()) "Clear chat" else null, onAction = { vm.clearCoachChat() })
        if (!hasKey) {
            Panel(onClick = { nav.push(Routes.FOOD_SETTINGS) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(Icons.Filled.Key, MaterialTheme.tones.info)
                    Spacer(Modifier.width(12.dp))
                    Text("Add your OpenRouter key in Food settings to ask the AI coach. It uses the same key and model as meal scans.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Chevron()
                }
            }
            return@DetailScreen
        }
        if (data.coach.messages.isEmpty()) {
            BigButton(if (busy) "Thinking…" else "Analyse my last 4 weeks", { vm.askCoach(CoachContext.ANALYSIS_REQUEST) },
                Modifier.fillMaxWidth(), icon = Icons.Filled.AutoAwesome, enabled = !busy)
            Spacer(Modifier.height(8.dp))
        }
        data.coach.messages.forEach { m -> ChatBubble(vm, data, m) }
        if (busy) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("The coach is thinking…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            suggestions(topic).forEach { (label, q) ->
                SuggestionChip(onClick = { vm.askCoach(q) }, label = { Text(label) }, enabled = !busy)
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            question, { question = it }, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ask, e.g. how do I fix my pelvic tilt?") },
            trailingIcon = {
                IconButton(onClick = { vm.askCoach(question); question = "" }, enabled = !busy && question.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send")
                }
            },
        )
        TextButton(onClick = { showContext = !showContext }) {
            Icon(if (showContext) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (showContext) "Hide what the coach sees" else "What the coach sees")
        }
        if (showContext) {
            Panel {
                Text("Sent to OpenRouter with each question. Never sent: your name, email, retention log, habits, notes, photos, books or keys.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                Text(remember(data, today) { CoachContext.summary(data, today) }, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }
    }

    adding?.let { tip ->
        RoutinePickerSheet(data, "Add ${Coach.exerciseNames(tip.exercises, data).joinToString(", ") { it.second }} to…", onDismiss = { adding = null }) { routineId ->
            Coach.exerciseNames(tip.exercises, data).forEach { (id, _) ->
                vm.addToRoutine(routineId, PlanEdit.defaultItem(id, data.training.customExercises))
            }
            adding = null
        }
    }
}

@Composable
private fun InsightCard(data: AppData, tip: Insight, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val nav = LocalNav.current
    val color = if (tip.good) MaterialTheme.tones.success else if (tip.priority >= 75) MaterialTheme.tones.danger else MaterialTheme.tones.warning
    Panel(modifier = Modifier.animateContentSize()) {
        Row(verticalAlignment = Alignment.Top) {
            IconBubble(kindIcon(tip.kind), color)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tip.kind.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tip.title, style = MaterialTheme.typography.titleMedium)
                Text(tip.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        val exercises = Coach.exerciseNames(tip.exercises, data)
        if (exercises.isNotEmpty()) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.padding(top = 10.dp, start = 52.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                exercises.forEach { (id, name) ->
                    AssistChip(onClick = { nav.push(Routes.exercise(id)) }, label = { Text(name) },
                        leadingIcon = { Icon(Icons.Filled.PlayCircle, null, Modifier.size(16.dp)) })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text(if (tip.good) "Got it" else "Dismiss", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (exercises.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                FilledTonalButton(onClick = onAdd) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Add to a routine")
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(vm: TrackerViewModel, data: AppData, m: com.seventyfivehard.tracker.data.CoachMessage) {
    val mine = m.role == "user"
    val shown = if (mine) m.text else CoachAi.display(m.text)
    val proposals = if (mine) emptyList() else remember(m.text, data.training.plan) {
        CoachAi.proposals(m.text, Plans.active(data.training).routines.map { it.id }.toSet(), data.training.customExercises)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Box(
            Modifier
                .widthIn(max = 340.dp)
                .clip(MaterialTheme.shapes.large)
                .background(if (mine) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(12.dp),
        ) {
            Text(
                when {
                    mine && m.text == CoachContext.ANALYSIS_REQUEST -> "Analyse my last 4 weeks"
                    mine && m.text == CoachContext.TARGETS_REQUEST -> "Set my daily food targets for my goal"
                    else -> shown
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!mine) CoachAi.targets(m.text)?.let { t ->
            AssistChip(
                onClick = { vm.applyCoachTargets(t) },
                label = { Text("Use ${t.kcal} kcal · P ${t.protein} · C ${t.carbs} · F ${t.fat} as my targets") },
                leadingIcon = { Icon(Icons.Filled.Restaurant, null, Modifier.size(16.dp)) },
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        proposals.forEach { p ->
            val routine = Plans.routineName(data.training, p.routineId)
            val already = Plans.routine(data.training, p.routineId)?.items?.any { it.exerciseId == p.exerciseId } == true
            AssistChip(
                onClick = { vm.addToRoutine(p.routineId, p.item) },
                enabled = !already,
                label = {
                    Text(if (already) "${p.exerciseName} is in $routine" else
                        "Add ${p.exerciseName} ${p.item.sets}×${p.item.repsMin}${if (p.item.repsMax != p.item.repsMin) "-${p.item.repsMax}" else ""}${if (p.item.seconds) "s" else ""} to $routine")
                },
                leadingIcon = { Icon(if (already) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(16.dp)) },
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Suggested questions for each area: label to the question sent. */
private fun suggestions(topic: String): List<Pair<String, String>> = when (topic) {
    "food" -> listOf(
        "Set my targets for my goal" to CoachContext.TARGETS_REQUEST,
        "What to eat around training" to "What should I eat before and after my workouts, given my targets and training times?",
        "High-protein dishes in China" to "Suggest high-protein dishes I can order or cook easily in China that fit my targets.",
        "Protein without shakes" to "How can I reach my protein target without protein shakes? Give me a simple day of eating.",
    )
    "training" -> listOf(
        "Is my plan right for my goal?" to "Is my current plan right for my goal? What would you change, and why?",
        "Exercises to swap" to "Which exercises in my routines would you swap for better ones for me, and what with?",
        "Stuck on a lift" to "One of my lifts has stalled. How should I break through it with my current plan?",
    )
    "body" -> listOf(
        "What do my scans say?" to "Read my body scans for me: what's changing, what's good, what to watch.",
        "Fix my posture findings" to "How do I fix the posture findings from my latest scan? Add exercises to my routines if useful.",
        "Lean gain pace" to "How fast can I realistically gain muscle while staying lean, and how should my weight move week to week?",
    )
    "recovery" -> listOf(
        "Train hard today?" to "Based on my recovery and sleep, should I train hard, light or rest today?",
        "Better sleep and HRV" to "What are the most effective changes to improve my sleep and HRV, given my data?",
    )
    else -> listOf(
        "Analyse my last 4 weeks" to CoachContext.ANALYSIS_REQUEST,
        "Is my plan right for my goal?" to "Is my current plan right for my goal? What would you change, and why?",
        "Set my food targets" to CoachContext.TARGETS_REQUEST,
    )
}

/** Pick one of the plan's routines. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinePickerSheet(data: AppData, title: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
            Plans.active(data.training).routines.forEach { r ->
                ListRow(r.name, subtitle = listOf(r.focus, "${r.items.size} exercises").filter { it.isNotBlank() }.joinToString(" · "),
                    icon = Icons.Filled.FitnessCenter, onClick = { onPick(r.id) })
            }
            Text("Exercises already in the routine are skipped. Change sets and reps in the routine editor.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
