package com.seventyfivehard.tracker.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.WaterUnit
import com.seventyfivehard.tracker.data.ThemeMode
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: TrackerViewModel, data: AppData, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = data.settings
    var confirmImport by remember { mutableStateOf(false) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.updateSettings { it.copy(reminderEnabled = true) }
        else Toast.makeText(context, "Allow notifications to get reminders", Toast.LENGTH_LONG).show()
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup(uri)
    }

    DetailScreen("Settings", modifier) {
        SectionLabel("Appearance")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val modes = listOf(ThemeMode.SYSTEM to "Auto", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")
            modes.forEachIndexed { i, (mode, label) ->
                SegmentedButton(
                    selected = settings.theme == mode,
                    onClick = { vm.updateSettings { it.copy(theme = mode) } },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                ) { Text(label) }
            }
        }
        Text(
            "Auto follows your phone's dark mode setting.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )

        SectionLabel("Daily reminder")
        SettingRow(
            title = "Remind me if things are left",
            subtitle = "Habits, pelvic floor sets and 75 Hard tasks. Silent when the day is done.",
            checked = settings.reminderEnabled,
            onCheckedChange = { on ->
                val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (on && needsPermission) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else vm.updateSettings { it.copy(reminderEnabled = on) }
            },
        )
        if (settings.reminderEnabled) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        TimePickerDialog(context, { _, h, m ->
                            vm.updateSettings { it.copy(reminderHour = h, reminderMinute = m) }
                        }, settings.reminderHour, settings.reminderMinute, true).show()
                    }
                    .padding(vertical = 12.dp),
            ) {
                Text("Reminder time", Modifier.weight(1f))
                Text("%02d:%02d".format(settings.reminderHour, settings.reminderMinute), color = MaterialTheme.colorScheme.primary)
            }
        }

        SectionLabel("Privacy")
        SettingRow(
            title = "Lock with fingerprint / PIN",
            subtitle = "Also hides the app in the recent-apps screen",
            checked = settings.appLock,
            onCheckedChange = { on ->
                val can = BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                if (on && can != BiometricManager.BIOMETRIC_SUCCESS) {
                    Toast.makeText(context, "Set up a screen lock on your phone first", Toast.LENGTH_LONG).show()
                } else {
                    vm.updateSettings { it.copy(appLock = on) }
                }
            },
        )
        Text(
            "No account. Your data stays on this phone unless you turn something on: WHOOP, AI meal scans and the coach (your OpenRouter key), " +
                "report emails, and cloud backup to your own site (encrypted first). Android's own cloud backup never gets it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        SectionLabel("Backup")
        Text(
            "Saves your data, photos and books to a .zip file you control, e.g. to move to a new phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SettingRow(
            title = "Include ${data.retention.label.lowercase()} data",
            subtitle = "Off: it stays on this phone, and restoring a backup keeps this phone's copy",
            checked = settings.backupIncludesRetention,
            onCheckedChange = { on -> vm.updateSettings { it.copy(backupIncludesRetention = on) } },
        )
        Spacer(Modifier.height(8.dp))
        Row {
            Button(onClick = { exportLauncher.launch("baxmax-backup-${LocalDate.now()}.zip") }, Modifier.weight(1f)) { Text("Export") }
            Spacer(Modifier.padding(4.dp))
            OutlinedButton(onClick = { confirmImport = true }, Modifier.weight(1f)) { Text("Restore") }
        }

        SectionLabel("About")
        Text(
            "BaxMax keeps your habits, training, challenge and progress in one private place.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Exercise images: free-exercise-db (public domain)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("Restore a backup?") },
            text = { Text("This replaces everything currently in the app with the backup's contents. Backups from the 75 Hard version work too.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                }) { Text("Choose file") }
            },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Cancel") } },
        )
    }
}

/** 75 Hard-only options, shown inside the challenge screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChallengeSettings(vm: TrackerViewModel, data: AppData) {
    val settings = data.settings
    var confirmAbandon by remember { mutableStateOf(false) }
    Column {
        SectionLabel("Water")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            WaterUnit.entries.forEachIndexed { i, unit ->
                SegmentedButton(
                    selected = settings.waterUnit == unit,
                    onClick = { vm.updateSettings { it.copy(waterUnit = unit) } },
                    shape = SegmentedButtonDefaults.itemShape(i, WaterUnit.entries.size),
                ) { Text(if (unit == WaterUnit.ML) "Litres (ml)" else "Ounces (oz)") }
            }
        }

        data.challenge.current?.let { attempt ->
            SectionLabel("Your diet")
            SyncedTextField(
                key = "diet-${attempt.number}",
                initial = attempt.dietPlan,
                onChange = vm::setDietPlan,
                placeholder = "Describe the diet you committed to",
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
            SectionLabel("Challenge")
            OutlinedButton(
                onClick = { confirmAbandon = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Quit current attempt") }
        }

        SectionLabel("The rules")
        Text(
            "• Two 45-minute workouts, one of them outdoors\n" +
                "• Follow a diet, no cheat meals\n" +
                "• No alcohol\n" +
                "• Drink a gallon (3.8 L) of water\n" +
                "• Read 10 pages of a non-fiction book\n" +
                "• Take a progress photo\n\n" +
                "Fail any task on any day and you restart at Day 1.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
    }

    if (confirmAbandon) {
        AlertDialog(
            onDismissRequest = { confirmAbandon = false },
            title = { Text("Quit this attempt?") },
            text = { Text("It will be saved in your history and you can start again whenever you're ready.") },
            confirmButton = { TextButton(onClick = { vm.abandon(); confirmAbandon = false }) { Text("Quit") } },
            dismissButton = { TextButton(onClick = { confirmAbandon = false }) { Text("Keep going") } },
        )
    }
}

@Composable
fun SettingRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
