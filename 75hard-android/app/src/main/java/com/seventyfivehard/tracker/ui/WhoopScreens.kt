package com.seventyfivehard.tracker.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Whoop
import com.seventyfivehard.tracker.data.WhoopDay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

fun zoneColor(zone: Whoop.Zone): Color = when (zone) {
    Whoop.Zone.GREEN -> Color(0xFF16C784)
    Whoop.Zone.YELLOW -> Color(0xFFF5B83D)
    Whoop.Zone.RED -> Color(0xFFF4476B)
}

/** Today's WHOOP numbers: recovery ring, HRV, resting heart rate, sleep and yesterday's strain. */
@Composable
fun WhoopTodayCard(data: AppData, today: LocalDate) {
    val nav = LocalNav.current
    val w = data.whoop
    val day = w.days[today.toString()]
    val yesterday = w.days[today.minusDays(1).toString()]
    if (!w.connected && day == null) return
    Panel(onClick = { nav.push(Routes.WHOOP) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val rec = day?.recovery
            val color = rec?.let { zoneColor(Whoop.zone(it)) } ?: MaterialTheme.colorScheme.onSurfaceVariant
            ProgressRing((rec ?: 0) / 100f, size = 72.dp, stroke = 7.dp, color = color) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(rec?.let { "$it%" } ?: "–", style = MaterialTheme.typography.titleLarge, color = color)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(rec?.let { "Recovery · ${Whoop.zone(it).label}" } ?: "Recovery not scored yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(
                        day?.hrv?.let { "HRV ${it.toInt()} ms" },
                        day?.restingHr?.let { "RHR $it" },
                        day?.sleepHours?.let { "Sleep ${fmtHours(it)}" + (day.sleepPerformance?.let { p -> " ($p%)" } ?: "") },
                    ).joinToString(" · ").ifBlank { "Sync to see last night's numbers" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                (yesterday?.strain ?: day?.strain)?.let { s ->
                    Text("Strain ${"%.1f".format(s)}${if (yesterday?.strain != null) " yesterday" else " today"}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Chevron()
        }
    }
}

fun fmtHours(h: Double): String = "${h.toInt()} h ${((h - h.toInt()) * 60).toInt()} min"

/** On a red-recovery day, before any set is done: offer one set fewer per exercise. */
@Composable
fun RecoveryAdvice(vm: TrackerViewModel, data: AppData, date: LocalDate, sessionId: Long?) {
    val rec = data.whoop.days[date.toString()]?.recovery ?: return
    if (!data.whoop.lighterOnRed || Whoop.zone(rec) != Whoop.Zone.RED) return
    val session = sessionId?.let { id -> data.training.sessions.firstOrNull { it.id == id } }
    val red = zoneColor(Whoop.Zone.RED)
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(MaterialTheme.shapes.medium).background(red.copy(alpha = 0.12f)).padding(12.dp),
    ) {
        Text("Recovery $rec%: go lighter today", style = MaterialTheme.typography.titleSmall, color = red)
        Text(
            if (session?.lightened == true) "Done: one set fewer per exercise. Keep weights about 10% under last time and stop 2-3 reps short."
            else "One set fewer per exercise and about 10% less weight. Or swap for the posture routine and a walk.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (session != null && !session.lightened && !session.finished) {
            TextButton(onClick = { vm.lightenSession(session.id) }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(Icons.Filled.TrendingDown, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Make today's workout lighter")
            }
        }
    }
}

/** Connect, sync and see the last two weeks. */
@Composable
fun WhoopScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val w = data.whoop
    val busy by vm.whoopBusy.collectAsStateWithLifecycle()
    var clientId by remember { mutableStateOf(vm.whoopClientId()) }
    var secret by remember { mutableStateOf(vm.whoopSecret()) }
    var showSecret by remember { mutableStateOf(false) }
    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            vm.showMessage("No browser found to open $url")
        }
    }

    DetailScreen("WHOOP", modifier, subtitle = if (w.connected) "Connected" else "Bring in recovery, sleep and strain") {
        if (w.connected) {
            WhoopTodayCard(data, today)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { vm.syncWhoop(force = true) }, enabled = !busy) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text(if (busy) "Syncing…" else "Sync now")
                }
                Text(
                    w.lastSync?.let { "Last sync " + java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM HH:mm")) } ?: "Not synced yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TermsButton("What do recovery, HRV, RHR and strain mean?", listOf("recovery", "hrv", "rhr", "strain"))
            Panel(onClick = { nav.push(Routes.coach("recovery")) }) {
                ListRow("Ask the coach", subtitle = "Train hard, light or rest today? Better sleep and HRV", icon = Icons.Filled.AutoAwesome,
                    onClick = { nav.push(Routes.coach("recovery")) })
            }

            SectionLabel("How BaxMax uses it")
            Panel(padding = 8.dp) {
                SwitchRow("Lighter workouts on red recovery", "Below 34%: suggests one set fewer per exercise and less weight.", w.lighterOnRed) { on ->
                    vm.updateWhoop { it.copy(lighterOnRed = on) }
                }
                Text(
                    "Also: \"Sleep 7+ hours\" ticks itself from WHOOP sleep, and football (soccer) workouts on WHOOP mark the day as football.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }

            SectionLabel("Last 14 days")
            Panel(padding = 8.dp) {
                (0L..13L).map { today.minusDays(it) }.forEach { d ->
                    val day = w.days[d.toString()]
                    if (day != null) WhoopDayRow(d, day)
                }
                if ((0L..13L).none { w.days[today.minusDays(it).toString()] != null }) {
                    Text("Nothing yet. Tap Sync now.", modifier = Modifier.padding(8.dp))
                }
            }
            TextButton(onClick = vm::disconnectWhoop) { Text("Disconnect WHOOP") }
        } else {
            Text(
                "BaxMax reads your recovery, HRV, resting heart rate, sleep, strain and workouts through WHOOP's official API. " +
                    "It's a one-time setup of about 3 minutes.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            Step(1, "Create a WHOOP developer app") {
                Text("Sign in with your WHOOP account. Create a team if asked, then an app with any name.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { open(Whoop.DASHBOARD + "/apps/create") }, contentPadding = PaddingValues(0.dp)) {
                    Icon(Icons.Filled.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open the WHOOP developer dashboard")
                }
            }
            Step(2, "Fill in the app") {
                Text("Redirect URI (tap to copy):", style = MaterialTheme.typography.bodySmall)
                Text(
                    Whoop.REDIRECT_URI,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp).clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { clipboard.setText(AnnotatedString(Whoop.REDIRECT_URI)); vm.showMessage("Copied") }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
                Text("Scopes: tick read:recovery, read:cycles, read:sleep and read:workout (and offline, if it's listed).", style = MaterialTheme.typography.bodySmall)
            }
            Step(3, "Paste the app's Client ID and Secret") {
                OutlinedTextField(clientId, { clientId = it.trim(); vm.setWhoopClient(clientId, secret) }, label = { Text("Client ID") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    secret, { secret = it.trim(); vm.setWhoopClient(clientId, secret) },
                    label = { Text("Client Secret") },
                    singleLine = true,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(if (showSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showSecret) "Hide" else "Show")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Text("Kept only on this phone, never in backups. It's your own app, used only for your own data.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            Step(4, "Connect") {
                Text("WHOOP opens in your browser. Approve, and it comes straight back here.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                BigButton(if (busy) "Connecting…" else "Connect WHOOP", { open(vm.whoopSignInUrl()) },
                    enabled = clientId.isNotBlank() && secret.isNotBlank() && !busy, icon = Icons.Filled.Link)
            }
        }
    }
}

@Composable
private fun Step(n: Int, title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text("$n", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun WhoopDayRow(date: LocalDate, day: WhoopDay) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val rec = day.recovery
        Box(
            Modifier.size(40.dp).clip(CircleShape).background((rec?.let { zoneColor(Whoop.zone(it)) } ?: MaterialTheme.colorScheme.surfaceContainerHighest).copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(rec?.let { "$it" } ?: "–", style = MaterialTheme.typography.labelLarge, color = rec?.let { zoneColor(Whoop.zone(it)) } ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(date.format(shortDay), style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(
                    day.sleepHours?.let { "Sleep ${fmtHours(it)}" },
                    day.hrv?.let { "HRV ${it.toInt()}" },
                    day.strain?.let { "Strain ${"%.1f".format(it)}" },
                    day.workouts.takeIf { it.isNotEmpty() }?.joinToString { (if (com.seventyfivehard.tracker.data.Whoop.isFootball(it.sport)) "football" else it.sport).replaceFirstChar { c -> c.uppercase() } },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
