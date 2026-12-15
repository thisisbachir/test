package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.CustomFood
import com.seventyfivehard.tracker.data.FoodEntry
import com.seventyfivehard.tracker.data.FoodSource
import com.seventyfivehard.tracker.data.Macros
import com.seventyfivehard.tracker.data.Meal
import com.seventyfivehard.tracker.data.toItem
import com.seventyfivehard.tracker.domain.FoodItem
import com.seventyfivehard.tracker.domain.FoodSearch
import com.seventyfivehard.tracker.domain.Nutrition
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

fun kcalText(kcal: Double) = "%,d".format(kcal.roundToInt())
fun gText(g: Double) = if (g < 10 && g != g.roundToInt().toDouble()) "%.1f".format(g) else "${g.roundToInt()}"

val ProteinColor = Color(0xFF38A8F8)
val CarbsColor = Color(0xFFF5A524)
val FatColor = Color(0xFFF2557E)

// ------------------------------------------------------------------ the Food tab

@Composable
fun FoodScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    var dateText by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(dateText)
    var editing by remember { mutableStateOf<FoodEntry?>(null) }
    val targets = Nutrition.targets(data, date)
    val total = Nutrition.dayTotal(data, date)
    val byMeal = Nutrition.byMeal(data, date)
    val perMeal = Nutrition.proteinPerMeal(data, date)
    val defaultMeal = if (date == today) LocalTime.now().let { Nutrition.mealFor(it.hour, it.minute) } else Meal.LUNCH

    TabPage(
        "Food",
        modifier,
        subtitle = if (date == today) "Today" else date.format(dayMonth),
        action = {
            IconButton(onClick = { nav.push(Routes.FOOD_SETTINGS) }) {
                Icon(Icons.Filled.Tune, "Targets and AI settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    ) {
        // Day switcher
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { dateText = date.minusDays(1).toString() }) { Icon(Icons.Filled.ChevronLeft, "Previous day") }
            Text(
                if (date == today) "Today" else date.format(shortDay),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = { dateText = date.plusDays(1).toString() }, enabled = date < today) { Icon(Icons.Filled.ChevronRight, "Next day") }
        }

        DaySummaryCard(total, targets) { nav.push(Routes.FOOD_SETTINGS) }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Scan meal", { nav.push(Routes.foodScan(date, defaultMeal)) }, Modifier.weight(1f), icon = Icons.Filled.PhotoCamera)
            OutlinedButton(
                onClick = { nav.push(Routes.foodAdd(date, defaultMeal)) },
                modifier = Modifier.weight(1f).height(54.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Filled.Search, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Add food", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(10.dp))
        Panel(padding = 8.dp) {
            val n = data.nutrition
            ListRow(
                "Food coach",
                subtitle = when {
                    n.coachTargetsOn != null -> "Targets set by the coach · ask about meals and timing"
                    n.goalWeightLow != null || n.goalNote.isNotBlank() -> "Set targets for your goal · meals, timing"
                    else -> "Tell it your goal and it sets your calories and macros"
                },
                icon = Icons.Filled.AutoAwesome,
                onClick = { nav.push(if (n.goalWeightLow == null && n.goalNote.isBlank()) Routes.FOOD_SETTINGS else Routes.coach("food")) },
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        Meal.entries.forEach { meal ->
            val list = byMeal[meal].orEmpty()
            val mt = Nutrition.total(list)
            SectionLabel(
                meal.label + if (list.isNotEmpty()) " · ${kcalText(mt.kcal)} kcal" else "",
                action = "Add",
                onAction = { nav.push(Routes.foodAdd(date, meal)) },
            )
            if (list.isEmpty()) {
                Text("Nothing logged", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
            } else {
                Panel(padding = 8.dp) {
                    if (perMeal != null && meal != Meal.SNACK) ProteinMealLine(mt.protein, perMeal)
                    list.forEachIndexed { i, e ->
                        EntryRow(e) { editing = e }
                        if (i < list.lastIndex) RowDivider(inset = 8.dp)
                    }
                }
            }
        }

        if (perMeal != null) {
            Text(
                "Protein per meal: about $perMeal g (0.4 g per kg of body weight) at each main meal builds more muscle than the same protein eaten in one go.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    editing?.let { e -> EntrySheet(vm, e) { editing = null } }
}

@Composable
private fun DaySummaryCard(total: Macros, targets: Nutrition.Targets?, onSetUp: () -> Unit) {
    Panel {
        if (targets == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${kcalText(total.kcal)} kcal eaten", style = MaterialTheme.typography.titleLarge)
                    Text("Set your targets to see what's left for the day.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onSetUp) { Text("Set up") }
            }
        } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val left = targets.kcal - total.kcal
            ProgressRing((total.kcal / targets.kcal).toFloat(), size = 112.dp, stroke = 10.dp,
                color = if (left < 0) MaterialTheme.tones.danger else MaterialTheme.colorScheme.primary) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(kcalText(kotlin.math.abs(left)), style = MaterialTheme.typography.headlineSmall)
                    Text(if (left >= 0) "kcal left" else "kcal over", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MacroBar("Protein", total.protein, targets.protein, ProteinColor)
                MacroBar("Carbs", total.carbs, targets.carbs, CarbsColor)
                MacroBar("Fat", total.fat, targets.fat, FatColor)
            }
        }
        Text("${kcalText(total.kcal)} of ${kcalText(targets.kcal.toDouble())} kcal", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun MacroBar(label: String, value: Double, target: Int, color: Color) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text("${value.roundToInt()} / $target g", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Bar((value / target.coerceAtLeast(1)).toFloat(), color = color, height = 6.dp)
    }
}

@Composable
private fun ProteinMealLine(protein: Double, target: Int) {
    val ok = protein >= target
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Restaurant, null,
            tint = if (ok) MaterialTheme.tones.success else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            if (ok) "${protein.roundToInt()} g protein: enough for muscle building" else "${protein.roundToInt()} of $target g protein for this meal",
            style = MaterialTheme.typography.labelMedium,
            color = if (ok) MaterialTheme.tones.successText else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EntryRow(e: FoodEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    e.grams?.let { "${gText(it)} g" } ?: "Quick add",
                    "P ${e.total.protein.roundToInt()} · C ${e.total.carbs.roundToInt()} · F ${e.total.fat.roundToInt()}",
                    if (e.source == FoodSource.AI) "AI estimate" else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(kcalText(e.total.kcal), style = MaterialTheme.typography.titleMedium)
        Text(" kcal", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Number field that accepts decimals, used across the food screens. */
@Composable
fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, suffix: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.replace(',', '.').filter { it.isDigit() || it == '.' }.take(7)) },
        label = { Text(label) },
        suffix = if (suffix != null) { { Text(suffix) } } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
fun MealChips(selected: Meal, onSelect: (Meal) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Meal.entries.forEach { m ->
            FilterChip(selected = m == selected, onClick = { onSelect(m) }, label = { Text(m.label) })
        }
    }
}

/** Change the amount or meal of a logged entry, or delete it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntrySheet(vm: TrackerViewModel, e: FoodEntry, onDismiss: () -> Unit) {
    var grams by remember { mutableStateOf(e.grams?.let { gText(it) } ?: "") }
    var kcal by remember { mutableStateOf(e.total.kcal.roundToInt().toString()) }
    var protein by remember { mutableStateOf(e.total.protein.roundToInt().toString()) }
    var meal by remember { mutableStateOf(e.meal) }
    val scalable = e.per100 != null
    val preview = if (scalable) grams.toDoubleOrNull()?.let { Nutrition.scale(e.per100!!, it) } else null
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(e.name, style = MaterialTheme.typography.titleLarge)
            if (scalable) {
                NumField("Amount", grams, { grams = it }, Modifier.fillMaxWidth(), suffix = "g")
                preview?.let { MacroLine(it) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumField("Calories", kcal, { kcal = it }, Modifier.weight(1f), suffix = "kcal")
                    NumField("Protein", protein, { protein = it }, Modifier.weight(1f), suffix = "g")
                }
            }
            MealChips(meal) { meal = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { vm.deleteEntry(e.id); onDismiss() }, modifier = Modifier.height(54.dp)) {
                    Icon(Icons.Filled.DeleteOutline, null); Spacer(Modifier.width(6.dp)); Text("Delete")
                }
                BigButton("Save", {
                    vm.updateEntry(e.id) { old ->
                        if (scalable) {
                            val g = grams.toDoubleOrNull()?.takeIf { it > 0 } ?: old.grams ?: 0.0
                            old.copy(meal = meal, grams = g, total = Nutrition.scale(old.per100!!, g))
                        } else {
                            old.copy(meal = meal, total = old.total.copy(kcal = kcal.toDoubleOrNull() ?: old.total.kcal,
                                protein = protein.toDoubleOrNull() ?: old.total.protein))
                        }
                    }
                    onDismiss()
                }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun MacroLine(m: Macros) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${kcalText(m.kcal)} kcal", style = MaterialTheme.typography.titleMedium)
        MacroDot(ProteinColor, "P ${gText(m.protein)} g")
        MacroDot(CarbsColor, "C ${gText(m.carbs)} g")
        MacroDot(FatColor, "F ${gText(m.fat)} g")
    }
}

@Composable
private fun MacroDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Small card on Today: where the day's food stands, one tap to the Food tab. */
@Composable
fun FoodTodayCard(data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val t = Nutrition.targets(data, today)
    val total = Nutrition.dayTotal(data, today)
    Panel(onClick = { nav.goTab(Tab.FOOD) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.Restaurant, Palette.Reading, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (t == null) "${kcalText(total.kcal)} kcal today" else "${kcalText(total.kcal)} of ${kcalText(t.kcal.toDouble())} kcal",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    if (t == null) "${total.protein.roundToInt()} g protein · set targets in Food" else "${total.protein.roundToInt()} of ${t.protein} g protein",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (t != null) Bar((total.kcal / t.kcal).toFloat(), Modifier.padding(top = 6.dp), height = 5.dp)
            }
            Chevron()
        }
    }
}

// ------------------------------------------------------------------ add food

@Composable
fun FoodAddScreen(vm: TrackerViewModel, data: AppData, date: LocalDate, startMeal: Meal, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    var meal by rememberSaveable { mutableStateOf(startMeal) }
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf<FoodItem?>(null) }
    var quickAdd by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val foods by produceState<List<FoodItem>?>(null, data.nutrition.myFoods) { value = vm.foods() }
    val results = remember(foods, query) { foods?.let { FoodSearch.search(it, query) }.orEmpty() }
    val recent = remember(data.nutrition.entries, foods) {
        val all = foods ?: return@remember emptyList()
        data.nutrition.entries.asReversed().mapNotNull { it.foodId }.distinct().take(12).mapNotNull { id -> all.firstOrNull { it.id == id } }
    }

    DetailScreen("Add to ${meal.label.lowercase()}", modifier, subtitle = if (date == LocalDate.now()) "Today" else date.format(shortDay)) {
        MealChips(meal) { meal = it }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search foods, e.g. rice, 鸡蛋, kung pao") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { nav.pop(); nav.push(Routes.foodScan(date, meal)) }, label = { Text("Scan meal") },
                leadingIcon = { Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp)) })
            AssistChip(onClick = { quickAdd = true }, label = { Text("Quick add") }, leadingIcon = { Icon(Icons.Filled.Bolt, null, Modifier.size(18.dp)) })
            AssistChip(onClick = { creating = true }, label = { Text("New food") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) })
        }

        when {
            foods == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            query.isNotBlank() -> {
                SectionLabel(if (results.isEmpty()) "No match" else "Results")
                if (results.isEmpty()) {
                    Text("Try fewer words, the Chinese name, or create it as your own food.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FoodList(results) { picked = it }
                }
            }
            else -> {
                if (recent.isNotEmpty()) {
                    SectionLabel("Recent")
                    FoodList(recent) { picked = it }
                }
                val mine = data.nutrition.myFoods
                SectionLabel("My foods")
                if (mine.isEmpty()) {
                    Text("Foods you create show up here, e.g. your usual breakfast or a protein shake.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FoodList(mine.map { it.toItem() }) { picked = it }
                }
            }
        }
    }

    picked?.let { food ->
        AmountSheet(food, meal, onDismiss = { picked = null }) { grams, m ->
            vm.logFood(listOf(FoodEntry(System.currentTimeMillis(), date.toString(), m, food.name, grams, food.per100,
                Nutrition.scale(food.per100, grams), if (food.mine) FoodSource.CUSTOM else FoodSource.DATABASE, food.id)))
            picked = null
            nav.pop()
        }
    }
    if (quickAdd) QuickAddSheet(meal, onDismiss = { quickAdd = false }) { entry ->
        vm.logFood(listOf(entry.copy(date = date.toString())))
        quickAdd = false
        nav.pop()
    }
    if (creating) CreateFoodSheet(onDismiss = { creating = false }) { food ->
        vm.saveCustomFood(food)
        creating = false
        picked = food.toItem()
    }
}

@Composable
private fun FoodList(items: List<FoodItem>, onPick: (FoodItem) -> Unit) {
    Panel(padding = 4.dp) {
        items.forEachIndexed { i, f ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onPick(f) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${kcalText(f.per100.kcal)} kcal · P ${gText(f.per100.protein)} g per 100 g" + (f.servingName?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Filled.AddCircleOutline, "Add", tint = MaterialTheme.colorScheme.primary)
            }
            if (i < items.lastIndex) RowDivider(inset = 12.dp)
        }
    }
}

/** Pick the amount: a serving or grams, with live calories and macros. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AmountSheet(food: FoodItem, startMeal: Meal, onDismiss: () -> Unit, onLog: (Double, Meal) -> Unit) {
    val serving = food.servingGrams
    var grams by remember { mutableStateOf(gText(serving ?: 100.0)) }
    var meal by remember { mutableStateOf(startMeal) }
    val g = grams.toDoubleOrNull()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(food.name, style = MaterialTheme.typography.titleLarge)
            if (food.category.contains("estimate")) {
                Text("Typical recipe values; restaurant portions and oil vary a lot.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (serving != null) {
                    listOf(1.0, 2.0).forEach { n ->
                        val v = serving * n
                        FilterChip(selected = g == v, onClick = { grams = gText(v) },
                            label = { Text("${if (n == 1.0) "" else "2 × "}${food.servingName ?: "serving"} (${gText(v)} g)") })
                    }
                }
                listOf(50.0, 100.0, 150.0, 200.0, 300.0).forEach { v ->
                    FilterChip(selected = g == v, onClick = { grams = gText(v) }, label = { Text("${gText(v)} g") })
                }
            }
            NumField("Amount", grams, { grams = it }, Modifier.fillMaxWidth(), suffix = "g")
            g?.let { MacroLine(Nutrition.scale(food.per100, it)) }
            MealChips(meal) { meal = it }
            BigButton("Log ${g?.let { gText(it) + " g" } ?: ""}", { g?.takeIf { it > 0 }?.let { onLog(it, meal) } }, enabled = (g ?: 0.0) > 0,
                icon = Icons.Filled.Check)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickAddSheet(startMeal: Meal, onDismiss: () -> Unit, onLog: (FoodEntry) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var meal by remember { mutableStateOf(startMeal) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Quick add", style = MaterialTheme.typography.titleLarge)
            Text("When you know the numbers, e.g. from a label.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(name, { name = it }, label = { Text("Name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField("Calories", kcal, { kcal = it }, Modifier.weight(1f), suffix = "kcal")
                NumField("Protein", protein, { protein = it }, Modifier.weight(1f), suffix = "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField("Carbs", carbs, { carbs = it }, Modifier.weight(1f), suffix = "g")
                NumField("Fat", fat, { fat = it }, Modifier.weight(1f), suffix = "g")
            }
            MealChips(meal) { meal = it }
            val k = kcal.toDoubleOrNull()
            BigButton("Log", {
                if (k != null) onLog(FoodEntry(System.currentTimeMillis(), "", meal, name.ifBlank { "Quick add" }, total = Macros(k,
                    protein.toDoubleOrNull() ?: 0.0, carbs.toDoubleOrNull() ?: 0.0, fat.toDoubleOrNull() ?: 0.0), source = FoodSource.QUICK))
            }, enabled = k != null, icon = Icons.Filled.Check)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateFoodSheet(onDismiss: () -> Unit, onSave: (CustomFood) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var serving by remember { mutableStateOf("") }
    var servingName by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("New food", style = MaterialTheme.typography.titleLarge)
            Text("Values per 100 g, as on most labels.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField("Calories", kcal, { kcal = it }, Modifier.weight(1f), suffix = "kcal")
                NumField("Protein", protein, { protein = it }, Modifier.weight(1f), suffix = "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField("Carbs", carbs, { carbs = it }, Modifier.weight(1f), suffix = "g")
                NumField("Fat", fat, { fat = it }, Modifier.weight(1f), suffix = "g")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumField("Serving (optional)", serving, { serving = it }, Modifier.weight(1f), suffix = "g")
                OutlinedTextField(servingName, { servingName = it }, label = { Text("called") }, placeholder = { Text("1 scoop") },
                    singleLine = true, modifier = Modifier.weight(1f))
            }
            val k = kcal.toDoubleOrNull()
            BigButton("Save and log", {
                if (k != null && name.isNotBlank()) onSave(CustomFood("my${System.currentTimeMillis()}", name.trim(),
                    Macros(k, protein.toDoubleOrNull() ?: 0.0, carbs.toDoubleOrNull() ?: 0.0, fat.toDoubleOrNull() ?: 0.0),
                    serving.toDoubleOrNull(), servingName.ifBlank { null }))
            }, enabled = k != null && name.isNotBlank(), icon = Icons.Filled.Check)
        }
    }
}
