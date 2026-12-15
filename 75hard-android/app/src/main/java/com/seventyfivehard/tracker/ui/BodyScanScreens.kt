package com.seventyfivehard.tracker.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyScan
import com.seventyfivehard.tracker.data.PostureFinding
import com.seventyfivehard.tracker.domain.BodyScans
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val scanDay = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

private fun scanDate(s: BodyScan): String = try {
    OffsetDateTime.parse(s.time).format(scanDay)
} catch (e: Exception) {
    s.date
}

private fun num(v: Double, decimals: Int = 1): String =
    if (decimals == 0 || v == Math.rint(v) && abs(v) >= 100) "%.0f".format(v) else "%.${decimals}f".format(v)

/** How a metric reads: lower is better, higher is better, or neither. */
private enum class Better { LOWER, HIGHER, NEITHER }

private class Metric(
    val key: String,
    val label: String,
    val unit: String,
    val decimals: Int,
    val better: Better,
    val explain: String,
    val get: (BodyScan) -> Double?,
)

private val metrics = listOf(
    Metric("weight", "Weight", "kg", 1, Better.NEITHER, "Your weight on the scanner.") { it.weight },
    Metric("bodyFatPct", "Body fat", "%", 1, Better.LOWER, "Share of your weight that is fat.") { it.bodyFatPct },
    Metric("fatKg", "Fat mass", "kg", 1, Better.LOWER, "Fat in kilograms.") { it.fatKg },
    Metric("skeletalMuscleKg", "Skeletal muscle", "kg", 1, Better.HIGHER, "The muscle you train: arms, legs, trunk.") { it.skeletalMuscleKg },
    Metric("muscleKg", "Total muscle", "kg", 1, Better.HIGHER, "All muscle, including the heart and gut.") { it.muscleKg },
    Metric("leanMassKg", "Lean mass", "kg", 1, Better.HIGHER, "Everything except fat.") { it.leanMassKg },
    Metric("visceralFat", "Visceral fat", "level", 0, Better.LOWER, "Fat around the organs. Below 10 is healthy.") { it.visceralFat?.toDouble() },
    Metric("bmr", "Resting energy (BMR)", "kcal", 0, Better.NEITHER, "Calories you burn at rest. Used for your food targets for 90 days.") { it.bmr?.toDouble() },
    Metric("waterKg", "Body water", "kg", 1, Better.NEITHER, "Total water in your body.") { it.waterKg },
    Metric("proteinKg", "Protein", "kg", 1, Better.HIGHER, "Protein stored in your body, mostly muscle.") { it.proteinKg },
    Metric("mineralKg", "Minerals", "kg", 2, Better.NEITHER, "Mostly bone minerals.") { it.mineralKg },
    Metric("bmi", "BMI", "", 1, Better.NEITHER, "Weight for height. It can't tell muscle from fat.") { it.bmi },
    Metric("waistHipRatio", "Waist to hip", "", 2, Better.LOWER, "Higher means more fat around the belly.") { it.waistHipRatio },
    Metric("bodyAge", "Body age", "years", 1, Better.LOWER, "Your body composition compared with typical ages.") { it.bodyAge },
)

private val segmentNames = listOf("la" to "Left arm", "ra" to "Right arm", "tr" to "Trunk", "ll" to "Left leg", "rl" to "Right leg")
private val girthNames = listOf(
    "chest" to "Chest", "waist" to "Waist", "hip" to "Hips", "shoulder" to "Shoulders",
    "la" to "Left upper arm", "ra" to "Right upper arm", "lt" to "Left thigh", "rt" to "Right thigh",
)

@Composable
private fun deltaColor(delta: Double, better: Better): Color = when {
    better == Better.NEITHER || abs(delta) < 1e-9 -> MaterialTheme.colorScheme.onSurfaceVariant
    (delta < 0) == (better == Better.LOWER) -> MaterialTheme.tones.successText
    else -> MaterialTheme.tones.danger
}

private fun Metric.show(v: Double): String = num(v, decimals) + when (unit) {
    "%" -> "%"
    "", "level" -> ""
    else -> " $unit"
}

private fun deltaText(delta: Double, decimals: Int): String =
    (if (delta > 0) "+" else if (delta < 0) "−" else "±") + num(abs(delta), decimals)

/** Every scan: add one from a report link, the latest numbers, trends and the full list. */
@Composable
fun BodyScansScreen(vm: TrackerViewModel, data: AppData, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val scans = data.bodyScans.sortedBy { it.time }
    DetailScreen("Body scans", modifier, subtitle = if (scans.isEmpty()) "From your Youjiu scanner reports" else "${scans.size} scans") {
        val latest = scans.lastOrNull()
        if (latest == null) {
            Spacer(Modifier.height(8.dp))
            AddScanPanels(vm)
            Text("Each report also brings in your earlier scans, so one link fills your history.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
            return@DetailScreen
        }

        Spacer(Modifier.height(10.dp))
        Panel(onClick = { nav.push(Routes.coach("body")) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(Icons.Filled.AutoAwesome, MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("What this means for your training", style = MaterialTheme.typography.titleMedium)
                    Text("Tips from your scans, with exercises you can add to a routine", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Chevron()
            }
        }

        SectionLabel("Latest", action = "Details", onAction = { nav.push(Routes.bodyScan(latest.id)) })
        LatestScanCard(data, latest) { nav.push(Routes.bodyScan(latest.id)) }

        if (scans.size >= 2) {
            SectionLabel("Trends")
            Panel {
                listOf(metrics[1], metrics[3], metrics[0], metrics[6]).forEachIndexed { i, m ->
                    val points = scans.mapNotNull { s -> m.get(s)?.let { s to it } }
                    if (points.size >= 2) {
                        if (i > 0) Spacer(Modifier.height(14.dp))
                        val first = points.first().second
                        val last = points.last().second
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(m.show(last), style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.width(8.dp))
                            Text(deltaText(last - first, m.decimals), style = MaterialTheme.typography.labelMedium, color = deltaColor(last - first, m.better))
                        }
                        Sparkline(points.map { it.second.toFloat() }, Modifier.padding(top = 4.dp), height = 52.dp,
                            color = if (m.better == Better.LOWER) MaterialTheme.tones.warning else MaterialTheme.colorScheme.primary)
                    }
                }
                Text("Change since ${scanDate(scans.first())}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        }

        SectionLabel("All scans")
        Panel(padding = 8.dp) {
            val list = scans.reversed()
            list.forEachIndexed { i, s ->
                ListRow(
                    scanDate(s),
                    subtitle = listOfNotNull(
                        s.weight?.let { "${num(it)} kg" },
                        s.bodyFatPct?.let { "${num(it)}% fat" },
                        s.skeletalMuscleKg?.let { "${num(it)} kg muscle" },
                    ).joinToString(" · "),
                    icon = Icons.Filled.Accessibility,
                    tint = MaterialTheme.tones.info,
                    onClick = { nav.push(Routes.bodyScan(s.id)) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (i < list.lastIndex) RowDivider(inset = 62.dp)
            }
        }

        SectionLabel("Add scans")
        AddScanPanels(vm)
    }
}


@Composable
private fun AddScanPanels(vm: TrackerViewModel) {
    val busy by vm.scanBusy.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var link by remember { mutableStateOf("") }
    Panel {
        Text("Add a scan", style = MaterialTheme.typography.titleMedium)
        Text(
            "In the report email, long-press the report link and share it to BaxMax. Or copy the link and tap Paste. " +
                "The report is read in English; only the measurements are kept, not your email or the link.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
        )
        OutlinedTextField(link, { link = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Report link") },
            trailingIcon = {
                TextButton(onClick = { clipboard.getText()?.text?.let { link = it } }) { Text("Paste") }
            })
        Spacer(Modifier.height(10.dp))
        BigButton(if (busy) "Reading the report…" else "Import scan", { vm.importBodyScan(link); link = "" }, Modifier.fillMaxWidth(),
            icon = Icons.Filled.Download, enabled = !busy && link.contains("youjiuhealth"))
    }

    Spacer(Modifier.height(10.dp))
    ReportMailPanel(vm)
}

/** The headline numbers of a scan, with the change since the scan before. */
@Composable
fun LatestScanCard(data: AppData, s: BodyScan, onClick: () -> Unit) {
    val prev = BodyScans.previous(data, s)
    Panel(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(scanDate(s), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            s.score?.let { Badge("Score $it/100") }
        }
        Spacer(Modifier.height(10.dp))
        val shown = listOf(metrics[1], metrics[3], metrics[0], metrics[6])
        shown.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                pair.forEach { m ->
                    val v = m.get(s)
                    val p = prev?.let(m.get)
                    Column(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
                    ) {
                        Text(m.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v?.let { m.show(it) } ?: "–",
                            style = MaterialTheme.typography.titleLarge)
                        if (v != null && p != null) {
                            Text("${deltaText(v - p, m.decimals)} since last", style = MaterialTheme.typography.labelSmall, color = deltaColor(v - p, m.better))
                        }
                    }
                }
            }
        }
    }
}

/** One scan in full: every measurement against its normal range, segments, circumferences and posture. */
@Composable
fun BodyScanScreen(vm: TrackerViewModel, data: AppData, scanId: Long, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val s = data.bodyScans.firstOrNull { it.id == scanId }
    if (s == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val prev = BodyScans.previous(data, s)
    var deleting by remember { mutableStateOf(false) }
    DetailScreen(
        scanDate(s),
        modifier,
        subtitle = listOfNotNull("Body scan", s.score?.let { "scanner score $it/100" }).joinToString(" · "),
        actions = {
            IconButton(onClick = { deleting = true }) { Icon(Icons.Filled.DeleteOutline, "Delete scan", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
    ) {
        SectionLabel("Body composition")
        Panel(padding = 8.dp) {
            val shown = metrics.filter { it.get(s) != null }
            shown.forEachIndexed { i, m ->
                MetricRow(m, s, prev)
                if (i < shown.lastIndex) RowDivider(inset = 8.dp)
            }
        }
        prev?.let {
            Text("Changes are against your scan of ${scanDate(it)}. Green is the good direction.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }

        if (s.segMuscle.isNotEmpty() || s.segFat.isNotEmpty()) {
            SectionLabel("Arms, legs and trunk")
            Panel {
                Row {
                    Text("", Modifier.weight(1.4f))
                    Text("Muscle", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Fat", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                segmentNames.forEach { (k, name) ->
                    Row(Modifier.padding(vertical = 5.dp)) {
                        Text(name, Modifier.weight(1.4f), style = MaterialTheme.typography.bodyMedium)
                        Text(s.segMuscle[k]?.let { "${num(it)} kg" } ?: "–", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(s.segFat[k]?.let { "${num(it, 2)} kg" } ?: "–", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                val la = s.segMuscle["la"]
                val ra = s.segMuscle["ra"]
                val ll = s.segMuscle["ll"]
                val rl = s.segMuscle["rl"]
                val gaps = listOfNotNull(
                    if (la != null && ra != null && abs(la - ra) / maxOf(la, ra) >= 0.05) "arms" else null,
                    if (ll != null && rl != null && abs(ll - rl) / maxOf(ll, rl) >= 0.05) "legs" else null,
                )
                Text(
                    if (gaps.isEmpty()) "Left and right are balanced (within 5%)." else "Your ${gaps.joinToString(" and ")} differ by 5% or more left to right: start single-side work with the weaker side.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }

        if (s.girth.isNotEmpty()) {
            SectionLabel("Measurements")
            Panel {
                girthNames.filter { s.girth[it.first] != null }.chunked(2).forEach { pair ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        pair.forEach { (k, name) ->
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${num(s.girth.getValue(k))} cm", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (s.posture.isNotEmpty()) {
            SectionLabel("Posture")
            val flagged = s.posture.filter { it.grade > 0 }
            if (flagged.any { it.key in BodyScans.routineCovers }) {
                Panel(color = MaterialTheme.tones.calm.copy(alpha = 0.12f), onClick = { nav.push(Routes.posture(java.time.LocalDate.now())) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SelfImprovement, null, tint = MaterialTheme.tones.calm)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Your posture routine works on " +
                                flagged.filter { it.key in BodyScans.routineCovers }.joinToString(", ") { it.name.lowercase() } +
                                ". Ten minutes on your off days.",
                            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                        )
                        Chevron()
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Panel(padding = 8.dp) {
                s.posture.forEachIndexed { i, f ->
                    PostureRow(f)
                    if (i < s.posture.lastIndex) RowDivider(inset = 8.dp)
                }
            }
        }
        Text("Measured by your Youjiu scanner. Ranges are the scanner's, for your age, sex and height.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
    }

    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete this scan?") },
            text = { Text("Only the scan goes; its weigh-in stays. Importing the report again brings it back.") },
            confirmButton = { TextButton(onClick = { deleting = false; vm.deleteBodyScan(s.id); nav.pop() }) { Text("Delete", color = MaterialTheme.tones.danger) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MetricRow(m: Metric, s: BodyScan, prev: BodyScan?) {
    val v = m.get(s) ?: return
    val range = s.ranges[m.key]
    val pos = BodyScans.position(v, range?.low, range?.high)
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { open = !open }.padding(horizontal = 8.dp, vertical = 10.dp).animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            prev?.let(m.get)?.let { p ->
                Text(deltaText(v - p, m.decimals), style = MaterialTheme.typography.labelMedium, color = deltaColor(v - p, m.better))
                Spacer(Modifier.width(10.dp))
            }
            Text(m.show(v), style = MaterialTheme.typography.titleMedium)
        }
        if (range != null) {
            Spacer(Modifier.height(6.dp))
            RangeBar(v, range.low, range.high, pos)
            Row {
                Text("Normal ${num(range.low, m.decimals)}–${num(range.high, m.decimals)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(when (pos) { -1 -> "Below"; 1 -> "Above"; else -> "Normal" }, style = MaterialTheme.typography.labelSmall,
                    color = when (pos) { 0 -> MaterialTheme.tones.successText; else -> MaterialTheme.tones.warningText })
            }
        }
        if (open) {
            Text(m.explain, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A bar with the normal range in the middle third and a dot where you are. */
@Composable
private fun RangeBar(value: Double, low: Double, high: Double, pos: Int?) {
    val span = high - low
    val min = low - span
    val max = high + span
    val f = ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
    val dot = if (pos == 0) MaterialTheme.tones.success else MaterialTheme.tones.warning
    BoxWithConstraints(Modifier.fillMaxWidth().height(12.dp)) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(4.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        Box(Modifier.align(Alignment.CenterStart).padding(start = maxWidth / 3).width(maxWidth / 3).height(4.dp).background(MaterialTheme.tones.success.copy(alpha = 0.45f)))
        Box(Modifier.align(Alignment.CenterStart).padding(start = (maxWidth - 12.dp) * f).size(12.dp).clip(MaterialTheme.shapes.extraLarge).background(dot))
    }
}

@Composable
private fun PostureRow(f: PostureFinding) {
    var open by remember { mutableStateOf(false) }
    val color = when (f.grade) {
        0 -> MaterialTheme.tones.successText
        1 -> MaterialTheme.tones.warningText
        else -> MaterialTheme.tones.danger
    }
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(enabled = f.grade > 0) { open = !open }
            .padding(horizontal = 8.dp, vertical = 10.dp).animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(f.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Badge(f.gradeName.ifBlank { listOf("Normal", "Mild", "Moderate", "Severe").getOrElse(f.grade) { "" } }, color)
        }
        if (open) {
            if (f.discomfort.isNotBlank()) {
                Text("What it can cause", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text(f.discomfort, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (f.reason.isNotBlank()) {
                Text("Common causes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text(f.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (f.advice.isNotBlank()) {
                Text("What helps", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text(f.advice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Automatic import: the app checks your inbox (read-only) for new report emails. */
@Composable
private fun ReportMailPanel(vm: TrackerViewModel) {
    val mail by vm.mail.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.MarkEmailRead, MaterialTheme.tones.info)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Get reports automatically", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        mail.busy -> "Checking your email…"
                        mail.connected && mail.lastCheck > 0 -> "${mail.email} · checked ${java.time.Instant.ofEpochMilli(mail.lastCheck).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))}"
                        mail.connected -> mail.email
                        else -> "New report emails are imported when you open the app"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        mail.error?.let { Text(it, color = MaterialTheme.tones.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
        if (mail.connected) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.checkReportMail(manual = true) }, enabled = !mail.busy) { Text("Check now") }
                TextButton(onClick = { stopping = true }) { Text("Stop", color = MaterialTheme.tones.danger) }
            }
            Text("Checks at most every 3 hours, when you open the app. Read-only: nothing in your inbox is marked, moved or deleted.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        } else {
            Text(
                "BaxMax looks only at who new emails are from and opens just the reports from service@youjoyhealth.com. " +
                    "Nothing else is read or kept. It needs an authorization code, " +
                    "not your password. In QQ Mail: Settings → Account → POP3/IMAP/SMTP service → turn on IMAP/SMTP → Generate authorization code.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp, bottom = 10.dp),
            )
            OutlinedTextField(email, { email = it.trim() }, label = { Text("Email address") }, placeholder = { Text("you@qq.com") }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(code, { code = it }, label = { Text("Authorization code") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                supportingText = { Text("Stays on this phone only. You can revoke it in QQ Mail any time.") },
                trailingIcon = {
                    IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide" else "Show") }
                })
            Spacer(Modifier.height(8.dp))
            BigButton(if (mail.busy) "Connecting…" else "Connect email", { vm.connectReportMail(email, code) }, Modifier.fillMaxWidth(),
                icon = Icons.Filled.Mail, enabled = !mail.busy && email.contains('@') && code.trim().length >= 6)
        }
    }
    if (stopping) {
        AlertDialog(
            onDismissRequest = { stopping = false },
            title = { Text("Stop checking your email?") },
            text = { Text("The code is removed from this phone. Your scans stay. Also revoke the code in QQ Mail if you won't use it again.") },
            confirmButton = { TextButton(onClick = { stopping = false; vm.disconnectReportMail() }) { Text("Stop", color = MaterialTheme.tones.danger) } },
            dismissButton = { TextButton(onClick = { stopping = false }) { Text("Cancel") } },
        )
    }
}
