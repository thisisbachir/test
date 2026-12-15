package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val whenFormat = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")

private fun ago(ms: Long): String {
    val min = (System.currentTimeMillis() - ms) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 24 * 60 -> "${min / 60} h ago"
        else -> Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(whenFormat)
    }
}

/** Encrypted backup and sync to your own website (Hostinger or any PHP host). */
@Composable
fun CloudScreen(vm: TrackerViewModel, modifier: Modifier = Modifier) {
    val status by vm.cloud.collectAsStateWithLifecycle()
    DetailScreen("Cloud backup", modifier, subtitle = if (status.connected) "Connected" else "Your own website, end-to-end encrypted") {
        if (status.connected) Connected(vm, status) else Setup(vm, status)
    }
}

@Composable
private fun Setup(vm: TrackerViewModel, status: TrackerViewModel.CloudStatus) {
    var url by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    Spacer(Modifier.height(8.dp))
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(Icons.Filled.Lock, MaterialTheme.tones.info)
            Spacer(Modifier.width(12.dp))
            Text("How it works", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Your data is encrypted on this phone with your passphrase before it's sent. Your website only ever stores " +
                "scrambled bytes, so nobody there can read it. Use the same address and passphrase on another phone to sync.\n\n" +
                "If you forget the passphrase, the backup can't be opened, by you or anyone.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SectionLabel("1 · Put the sync file on your site")
    Text(
        "Upload the baxmax-sync folder (api.php and its .htaccess) to your site's public_html, for example as " +
            "public_html/baxmax. Turn on SSL for the domain in hPanel. The full steps are in the README that comes with it.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    SectionLabel("2 · Connect")
    OutlinedTextField(url, { url = it.trim() }, label = { Text("Address") }, placeholder = { Text("yourdomain.com/baxmax") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    val hide = if (show) VisualTransformation.None else PasswordVisualTransformation()
    OutlinedTextField(pass, { pass = it }, label = { Text("Passphrase") }, singleLine = true, visualTransformation = hide,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("At least 12 characters. Four random words work well.") },
        trailingIcon = {
            IconButton(onClick = { show = !show }) {
                Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide" else "Show")
            }
        })
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(pass2, { pass2 = it }, label = { Text("Passphrase again") }, singleLine = true, visualTransformation = hide,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
        isError = pass2.isNotEmpty() && pass2 != pass)
    status.error?.let {
        Text(it, color = MaterialTheme.tones.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    }
    Spacer(Modifier.height(12.dp))
    BigButton(
        if (status.busy) "Connecting…" else "Connect and back up",
        { vm.connectCloud(url, pass) },
        Modifier.fillMaxWidth(),
        icon = Icons.Filled.CloudUpload,
        enabled = !status.busy && url.contains('.') && pass.trim().length >= 12 && pass == pass2,
    )
    Text(
        "The first phone to connect becomes the owner of that address. A phone that already has data and finds a cloud copy " +
            "asks which one to keep.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun Connected(vm: TrackerViewModel, status: TrackerViewModel.CloudStatus) {
    var restoring by remember { mutableStateOf<Int?>(null) }
    var disconnecting by remember { mutableStateOf(false) }
    Spacer(Modifier.height(8.dp))
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(if (status.error != null) Icons.Filled.CloudOff else Icons.Filled.CloudDone,
                if (status.error != null) MaterialTheme.tones.danger else MaterialTheme.tones.success)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(status.url.removePrefix("https://"), style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        status.busy -> "Syncing…"
                        status.lastSyncAt > 0 -> "Synced ${ago(status.lastSyncAt)} · version ${status.rev}"
                        else -> "Not synced yet"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        status.error?.let {
            Text(it, color = MaterialTheme.tones.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        BigButton("Sync now", { vm.syncCloud(manual = true) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Sync, enabled = !status.busy)
        Text("Syncs by itself when you open and leave the app.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }

    SectionLabel("What's synced")
    Panel(padding = 8.dp) {
        Text("Workouts, plans, food, habits, weigh-ins, milestones, reviews, WHOOP history and settings. Photos, books and " +
            "your OpenRouter and WHOOP keys stay on this phone.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
        SwitchRow("Include the retention log", "Off: it never leaves this phone, even encrypted.", status.includeRetention) {
            vm.setCloudRetention(it)
        }
    }

    if (status.versions.isNotEmpty()) {
        SectionLabel("Older versions")
        Panel(padding = 8.dp) {
            val list = status.versions.sortedByDescending { it.rev }
            list.forEachIndexed { i, v ->
                ListRow(
                    Instant.ofEpochSecond(v.updated).atZone(ZoneId.systemDefault()).format(whenFormat),
                    subtitle = "Version ${v.rev} · ${"%.0f".format(v.size / 1024.0)} KB" + if (v.rev == status.rev) " · current" else "",
                    icon = Icons.Filled.History,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = if (v.rev == status.rev || status.busy) null else ({ restoring = v.rev }),
                    trailing = { if (v.rev != status.rev) TextButton(onClick = { restoring = v.rev }, enabled = !status.busy) { Text("Restore") } },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                if (i < list.lastIndex) RowDivider(inset = 62.dp)
            }
        }
        Text("The last 20 versions are kept on your site.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }

    Spacer(Modifier.height(16.dp))
    TextButton(onClick = { disconnecting = true }) {
        Icon(Icons.Filled.LinkOff, null, Modifier.size(18.dp), tint = MaterialTheme.tones.danger)
        Spacer(Modifier.width(6.dp))
        Text("Disconnect this phone", color = MaterialTheme.tones.danger)
    }

    restoring?.let { rev ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text("Restore version $rev?") },
            text = { Text("Everything on this phone goes back to that version, then it's backed up as the newest. Today's copy stays in the list, so you can undo.") },
            confirmButton = { TextButton(onClick = { restoring = null; vm.restoreCloudVersion(rev) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { restoring = null }) { Text("Cancel") } },
        )
    }
    if (disconnecting) {
        AlertDialog(
            onDismissRequest = { disconnecting = false },
            title = { Text("Disconnect?") },
            text = { Text("This phone stops syncing. Your data stays here and the backups stay on your site.") },
            confirmButton = { TextButton(onClick = { disconnecting = false; vm.disconnectCloud() }) { Text("Disconnect", color = MaterialTheme.tones.danger) } },
            dismissButton = { TextButton(onClick = { disconnecting = false }) { Text("Cancel") } },
        )
    }
}
