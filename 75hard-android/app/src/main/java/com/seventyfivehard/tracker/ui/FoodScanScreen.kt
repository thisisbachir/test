package com.seventyfivehard.tracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.Activity
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyProfile
import com.seventyfivehard.tracker.data.FoodEntry
import com.seventyfivehard.tracker.data.FoodSource
import com.seventyfivehard.tracker.data.Goal
import com.seventyfivehard.tracker.data.Meal
import com.seventyfivehard.tracker.data.MealScan
import com.seventyfivehard.tracker.data.ScannedItem
import com.seventyfivehard.tracker.data.Sex
import com.seventyfivehard.tracker.domain.Nutrition
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

// ------------------------------------------------------------------ AI meal scan

@Composable
fun FoodScanScreen(vm: TrackerViewModel, data: AppData, date: LocalDate, startMeal: Meal, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val state by vm.scan.collectAsStateWithLifecycle()
    var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var hint by rememberSaveable { mutableStateOf("") }
    var meal by rememberSaveable { mutableStateOf(startMeal) }
    val hasKey = remember { vm.aiKey().isNotBlank() }
    val photo = photoPath?.let { File(it) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val p = pendingPath
        if (ok && p != null) photoPath = p else p?.let { File(it).delete() }
        pendingPath = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importMealPhoto(uri) { photoPath = it.path }
    }
    // Leaving the screen clears the result and the temporary photo.
    DisposableEffect(Unit) { onDispose { vm.finishScan() } }

    DetailScreen("Scan a meal", modifier, subtitle = "${meal.label} · ${data.nutrition.aiModel.substringAfter('/')}") {
        if (!hasKey) {
            Panel(color = MaterialTheme.colorScheme.primaryContainer) {
                Text("Add your OpenRouter key", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Scans run through openrouter.ai with your own key and the model you choose.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                TextButton(onClick = { nav.push(Routes.FOOD_SETTINGS) }) { Text("Open settings") }
            }
        }

        when (val s = state) {
            is TrackerViewModel.ScanState.Done -> ScanReview(vm, s.result, date, meal, onMeal = { meal = it }) {
                nav.pop()
            }
            else -> {
                // Photo
                Panel(padding = 0.dp) {
                    if (photo != null) {
                        PhotoImage(photo, 1024, Modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.large))
                    } else {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            IconBubble(Icons.Filled.Restaurant, MaterialTheme.colorScheme.primary, size = 64.dp)
                            Spacer(Modifier.height(10.dp))
                            Text("Photograph the whole plate from above, with a hand, chopsticks or the bowl in view for scale.",
                                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        val f = vm.newMealPhotoFile()
                        pendingPath = f.path
                        camera.launch(vm.photoUri(f))
                    }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text(if (photo == null) "Take photo" else "Retake")
                    }
                    OutlinedButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f).height(48.dp)) {
                        Icon(Icons.Filled.Image, null); Spacer(Modifier.width(6.dp)); Text("Choose photo")
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    label = { Text("What's in it? (optional)") },
                    placeholder = { Text("e.g. rice, kung pao chicken, lots of oil") },
                    supportingText = { Text("A few words make the estimate noticeably better. Without a photo, this alone is used.") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                MealChips(meal) { meal = it }
                Spacer(Modifier.height(12.dp))
                when (s) {
                    TrackerViewModel.ScanState.Running -> Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Estimating…", style = MaterialTheme.typography.titleMedium)
                                Text("Usually 5-20 seconds", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = vm::cancelScan) { Text("Cancel") }
                        }
                    }
                    is TrackerViewModel.ScanState.Failed -> {
                        InfoBanner(Icons.Filled.ErrorOutline, s.message, MaterialTheme.tones.danger)
                        Spacer(Modifier.height(12.dp))
                        BigButton("Try again", { vm.startScan(photo, hint) }, enabled = hasKey, icon = Icons.Filled.Refresh)
                    }
                    else -> BigButton("Estimate", { vm.startScan(photo, hint) }, enabled = hasKey && (photo != null || hint.isNotBlank()),
                        icon = Icons.Filled.AutoAwesome)
                }
                Text(
                    "Your photo and description go to OpenRouter and the model's provider for this estimate only. Nothing else leaves the phone.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/** Editable result: change grams (everything rescales), remove items, then log. */
@Composable
private fun ScanReview(
    vm: TrackerViewModel,
    result: com.seventyfivehard.tracker.data.ScanResult,
    date: LocalDate,
    meal: Meal,
    onMeal: (Meal) -> Unit,
    onLogged: () -> Unit,
) {
    // Per-gram values stay fixed; only the amounts change. Portion is where models are weakest.
    val items = remember(result) { mutableStateListOf(*result.items.toTypedArray()) }
    val grams = remember(result) { mutableStateListOf(*result.items.map { gText(it.grams) }.toTypedArray()) }
    fun scaled(i: Int): com.seventyfivehard.tracker.data.Macros {
        val item = items[i]
        val g = grams[i].toDoubleOrNull() ?: item.grams
        return item.total * (g / item.grams)
    }
    val total = items.indices.fold(com.seventyfivehard.tracker.data.Macros()) { acc, i -> acc + scaled(i) }

    if (items.isEmpty()) {
        InfoBanner(Icons.Filled.Info, result.note ?: "No food found in this photo.", MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        BigButton("Start over", vm::finishScan)
        return
    }

    Panel {
        Text("Estimate", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MacroLine(total)
        result.confidence?.let { c ->
            Spacer(Modifier.height(8.dp))
            val low = c < 0.5
            Badge(
                if (low) "Low confidence: check the amounts" else "Confidence ${(c * 100).roundToInt()}%",
                if (low) MaterialTheme.tones.warningText else MaterialTheme.tones.successText,
            )
        }
        result.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
    }
    Text("Photo estimates are often 20-40% off, mostly on portion size. Fix the grams if you know better.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))

    Panel(padding = 8.dp) {
        items.indices.forEach { i ->
            val m = scaled(i)
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(items[i].name, style = MaterialTheme.typography.bodyLarge)
                    Text("${kcalText(m.kcal)} kcal · P ${gText(m.protein)} · C ${gText(m.carbs)} · F ${gText(m.fat)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                NumField("g", grams[i], { grams[i] = it }, Modifier.width(92.dp))
                IconButton(onClick = { items.removeAt(i); grams.removeAt(i) }) { Icon(Icons.Filled.Close, "Remove ${items[i].name}") }
            }
            if (i < items.lastIndex) RowDivider(inset = 8.dp)
        }
    }
    MealChips(meal, onMeal)
    Spacer(Modifier.height(12.dp))
    BigButton("Log ${items.size} item${if (items.size == 1) "" else "s"} · ${kcalText(total.kcal)} kcal", {
        val now = System.currentTimeMillis()
        vm.logFood(items.indices.map { i ->
            val item: ScannedItem = items[i]
            val g = grams[i].toDoubleOrNull()?.takeIf { it > 0 } ?: item.grams
            FoodEntry(now + i, date.toString(), meal, item.name, g, item.total * (100.0 / item.grams), scaled(i), FoodSource.AI)
        })
        vm.finishScan()
        onLogged()
    }, icon = Icons.Filled.Check)
    TextButton(onClick = vm::finishScan, modifier = Modifier.padding(top = 4.dp)) { Text("Discard and start over") }
}

// ------------------------------------------------------------------ settings: targets and AI

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoodSettingsScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val n = data.nutrition
    val p = n.profile ?: BodyProfile()
    val weight = Nutrition.latestWeight(data, today)
    val targets = Nutrition.targets(data, today)
    fun setProfile(t: (BodyProfile) -> BodyProfile) = vm.updateNutrition { it.copy(profile = t(it.profile ?: BodyProfile())) }

    DetailScreen("Food settings", modifier, subtitle = "Targets and AI meal scans") {
        // ---- Result first: what the numbers are
        if (targets != null) {
            HoloPanel {
                Text("Daily target", style = MaterialTheme.typography.labelLarge)
                Text("${kcalText(targets.kcal.toDouble())} kcal", style = MaterialTheme.typography.headlineMedium)
                Text("Protein ${targets.protein} g · Carbs ${targets.carbs} g · Fat ${targets.fat} g", style = MaterialTheme.typography.bodyMedium)
                n.coachTargetsOn?.let { on ->
                    Text("Set by the coach on ${LocalDate.parse(on).format(shortDay)}", style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(top = 4.dp))
                }
                targets.tdee?.takeIf { n.manualKcal == null }?.let { t ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when (t.source) {
                            Nutrition.TdeeSource.YOUR_DATA -> "You burn about ${kcalText(t.kcal)} kcal a day, from ${t.loggedDays} days of food logs" +
                                (t.weightChangePerWeek?.let { w -> " and a weight change of ${"%+.2f".format(w)} kg a week" } ?: "") + "."
                            Nutrition.TdeeSource.FORMULA -> "You burn about ${kcalText(t.kcal)} kcal a day (${if (t.bmrFromScan) "from your body scan's measured BMR" else "formula"}). After ${Nutrition.ADAPTIVE_MIN_DAYS} days of food logs and two weeks of weigh-ins, this switches to your own data."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        GoalAndCoach(vm, data)

        SectionLabel("About you")
        if (weight == null) {
            InfoBanner(Icons.Filled.MonitorWeight, "Targets need your weight. Add a weigh-in first.", MaterialTheme.tones.infoText)
            TextButton(onClick = { nav.push(Routes.WEIGHT) }) { Text("Add a weigh-in") }
        } else {
            Text("Weight ${com.seventyfivehard.tracker.domain.Training.formatKg(weight)} kg (latest weigh-in)", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sex", modifier = Modifier.weight(1f))
                Sex.entries.forEach { s ->
                    FilterChip(selected = p.sex == s && n.profile != null, onClick = { setProfile { it.copy(sex = s) } },
                        label = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) }, modifier = Modifier.padding(start = 6.dp))
                }
            }
            var year by remember(p.birthYear) { mutableStateOf(p.birthYear.toString()) }
            var height by remember(p.heightCm) { mutableStateOf(gText(p.heightCm)) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                NumField("Birth year", year, { v -> year = v.filter { it.isDigit() }.take(4); year.toIntOrNull()?.takeIf { it in 1920..2015 }?.let { y -> setProfile { it.copy(birthYear = y) } } },
                    Modifier.weight(1f))
                NumField("Height", height, { v -> height = v; v.toDoubleOrNull()?.takeIf { it in 120.0..230.0 }?.let { h -> setProfile { it.copy(heightCm = h) } } },
                    Modifier.weight(1f), suffix = "cm")
            }
        }
        SectionLabel("Activity")
        Panel(padding = 4.dp) {
            Activity.entries.forEach { a ->
                ChoiceRow(a.label, a.detail, selected = p.activity == a && n.profile != null) { setProfile { it.copy(activity = a) } }
            }
        }
        SectionLabel("Goal")
        Panel(padding = 4.dp) {
            Goal.entries.forEach { g ->
                ChoiceRow(g.label, when {
                    g.kcalDelta < 0 -> "${g.kcalDelta} kcal a day · protein 2.2 g/kg to keep muscle"
                    g.kcalDelta > 0 -> "+${g.kcalDelta} kcal a day · protein 1.8 g/kg"
                    else -> "Protein 1.8 g/kg"
                }, selected = p.goal == g && n.profile != null) { setProfile { it.copy(goal = g) } }
            }
        }

        SectionLabel("Your own numbers", action = if (n.manualKcal != null || n.manualProtein != null || n.manualCarbs != null || n.manualFat != null) "Use calculated" else null,
            onAction = { vm.clearManualTargets() })
        Panel {
            Text("Leave empty to use the calculated targets. Carbs and fat fill the rest if left empty.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            var kcal by remember(n.manualKcal) { mutableStateOf(n.manualKcal?.toString() ?: "") }
            var protein by remember(n.manualProtein) { mutableStateOf(n.manualProtein?.toString() ?: "") }
            var carbs by remember(n.manualCarbs) { mutableStateOf(n.manualCarbs?.toString() ?: "") }
            var fat by remember(n.manualFat) { mutableStateOf(n.manualFat?.toString() ?: "") }
            fun num(v: String) = v.toDoubleOrNull()?.roundToInt()?.takeIf { it > 0 }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                NumField("Calories", kcal, { v -> kcal = v; vm.updateNutrition { it.copy(manualKcal = num(v), coachTargetsOn = null) } }, Modifier.weight(1f), suffix = "kcal")
                NumField("Protein", protein, { v -> protein = v; vm.updateNutrition { it.copy(manualProtein = num(v), coachTargetsOn = null) } }, Modifier.weight(1f), suffix = "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                NumField("Carbs", carbs, { v -> carbs = v; vm.updateNutrition { it.copy(manualCarbs = num(v), coachTargetsOn = null) } }, Modifier.weight(1f), suffix = "g")
                NumField("Fat", fat, { v -> fat = v; vm.updateNutrition { it.copy(manualFat = num(v), coachTargetsOn = null) } }, Modifier.weight(1f), suffix = "g")
            }
        }

        // ---- AI
        SectionLabel("AI meal scans")
        Panel {
            var key by remember { mutableStateOf(vm.aiKey()) }
            var show by remember { mutableStateOf(false) }
            var model by remember(n.aiModel) { mutableStateOf(n.aiModel) }
            var testing by remember { mutableStateOf(false) }
            var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
            Text("Uses OpenRouter (openrouter.ai): one key, any model. Create a key there and add credit; a scan usually costs well under 1 cent.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = key,
                onValueChange = { key = it.trim(); vm.setAiKey(key); testResult = null },
                label = { Text("OpenRouter API key") },
                placeholder = { Text("sk-or-…") },
                singleLine = true,
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { show = !show }) {
                        Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide key" else "Show key")
                    }
                },
                supportingText = { Text("Stored only on this phone, never in backups.") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { v -> model = v.trim(); vm.updateNutrition { it.copy(aiModel = model) }; testResult = null },
                label = { Text("Model") },
                singleLine = true,
                supportingText = { Text("Any OpenRouter model that reads images. Check exact names on openrouter.ai/models.") },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MealScan.presets.forEach { preset ->
                    FilterChip(selected = model == preset.id, onClick = {
                        model = preset.id
                        vm.updateNutrition { it.copy(aiModel = preset.id) }
                        testResult = null
                    }, label = { Text(preset.label) })
                }
            }
            MealScan.presets.firstOrNull { it.id == model }?.let {
                Text(it.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = {
                testing = true
                testResult = null
                vm.testAi(key, model) { ok, msg -> testing = false; testResult = ok to msg }
            }, enabled = key.isNotBlank() && model.isNotBlank() && !testing) {
                if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.NetworkCheck, null)
                Spacer(Modifier.width(8.dp))
                Text(if (testing) "Testing…" else "Test key and model")
            }
            testResult?.let { (ok, msg) ->
                InfoBanner(if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline, msg, if (ok) MaterialTheme.tones.successText else MaterialTheme.tones.danger)
            }
            Text("From mainland China, openrouter.ai may need a VPN.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ChoiceRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Your goal in your words, and the AI coach turning it into daily targets you can apply. */
@Composable
private fun GoalAndCoach(vm: TrackerViewModel, data: AppData) {
    val nav = LocalNav.current
    val n = data.nutrition
    val busy by vm.coachBusy.collectAsStateWithLifecycle()
    val hasKey = remember(n) { vm.aiKey().isNotBlank() }
    var lo by remember(n.goalWeightLow) { mutableStateOf(n.goalWeightLow?.let { com.seventyfivehard.tracker.domain.Training.formatKg(it) } ?: "") }
    var hi by remember(n.goalWeightHigh) { mutableStateOf(n.goalWeightHigh?.let { com.seventyfivehard.tracker.domain.Training.formatKg(it) } ?: "") }
    var note by remember(n.goalNote) { mutableStateOf(n.goalNote) }
    // The coach's latest answer to the targets question, if it proposed numbers.
    val lastAnswer = data.coach.messages.lastOrNull()?.takeIf { it.role == "assistant" }
    val asked = data.coach.messages.getOrNull(data.coach.messages.size - 2)?.text == com.seventyfivehard.tracker.domain.CoachContext.TARGETS_REQUEST
    val proposal = if (asked) lastAnswer?.let { com.seventyfivehard.tracker.domain.CoachAi.targets(it.text) } else null

    SectionLabel("Your goal")
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumField("Goal weight from", lo, { v -> lo = v; vm.updateNutrition { it.copy(goalWeightLow = v.toDoubleOrNull()?.takeIf { w -> w in 30.0..250.0 }) } },
                Modifier.weight(1f), suffix = "kg")
            NumField("to", hi, { v -> hi = v; vm.updateNutrition { it.copy(goalWeightHigh = v.toDoubleOrNull()?.takeIf { w -> w in 30.0..250.0 }) } },
                Modifier.weight(1f), suffix = "kg")
        }
        OutlinedTextField(note, { v -> note = v.take(120); vm.updateNutrition { it.copy(goalNote = v.take(120).trim()) } },
            label = { Text("In your words") }, placeholder = { Text("e.g. lean and athletic, visible abs") },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 1)
        Spacer(Modifier.height(10.dp))
        if (!hasKey) {
            Text("Add your OpenRouter key below and the AI coach can turn this into daily targets.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            BigButton(if (busy) "The coach is working it out…" else "Ask the coach to set my targets",
                { vm.askCoach(com.seventyfivehard.tracker.domain.CoachContext.TARGETS_REQUEST) }, Modifier.fillMaxWidth(),
                icon = Icons.Filled.AutoAwesome, enabled = !busy && (n.goalWeightLow != null || n.goalNote.isNotBlank()))
            Text("Uses your goal, scans, training and recovery. You decide whether to apply the numbers.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
    if (asked && lastAnswer != null && !busy) {
        Spacer(Modifier.height(10.dp))
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.AutoAwesome, MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("The coach suggests", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Text(com.seventyfivehard.tracker.domain.CoachAi.display(lastAnswer.text), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp))
            if (proposal != null) {
                Text("${proposal.kcal} kcal · protein ${proposal.protein} g · carbs ${proposal.carbs} g · fat ${proposal.fat} g",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { nav.push(Routes.coach("food")) }) { Text("Ask a follow-up") }
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { vm.applyCoachTargets(proposal) }) { Text("Apply these targets") }
                }
            } else {
                Text("No numbers I could apply in that answer. Ask again, or set them yourself below.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
