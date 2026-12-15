package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Training and health words, in plain language. */
object Terms {
    val all: Map<String, Pair<String, String>> = mapOf(
        "rir" to ("Reps in reserve (RIR)" to "How many more good reps you could have done when you stopped. 0 = nothing left, 2 = two more were possible. Most sets should end with 1-2 in the tank."),
        "1rm" to ("Estimated 1-rep max" to "The most you could lift once, estimated from a set you did (weight × (1 + reps ÷ 30)). A way to compare sets with different reps; you never need to test it."),
        "deload" to ("Deload week" to "A planned easy week: half the sets and about 60% of the weight. Fatigue drops, strength shows up, and you come back stronger."),
        "bmr" to ("BMR (resting energy)" to "The calories your body burns at rest in a day. Your food targets start from it and add your activity."),
        "hrv" to ("HRV" to "Heart rate variability: the small changes in time between heartbeats. Higher than your normal usually means well recovered."),
        "rhr" to ("RHR" to "Resting heart rate. Lower than your normal is a good sign; a jump can mean stress, illness or poor sleep."),
        "strain" to ("Strain" to "WHOOP's 0-21 score for how hard your heart worked over the day, workouts included."),
        "recovery" to ("Recovery" to "WHOOP's 0-100% morning score from HRV, resting heart rate and sleep. Green 67+, yellow 34-66, red below 34."),
        "pr" to ("PR (personal record)" to "Your best ever for an exercise: the heaviest set, or for bodyweight moves the most reps or seconds."),
        "superset" to ("Superset" to "Two exercises back to back with no rest between them, then rest. Saves time when they use different muscles."),
        "volume" to ("Weight lifted" to "Every set's weight × reps, added up. A rough measure of how much work you did."),
    )
}

/** A small (i) that explains a term in a dialog. */
@Composable
fun TermInfo(key: String, modifier: Modifier = Modifier) {
    val (title, text) = Terms.all[key] ?: return
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.size(32.dp)) {
        Icon(Icons.Outlined.Info, "What is $title?", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        )
    }
}

/** A text button that explains several terms at once, e.g. "What do HRV, RHR and strain mean?". */
@Composable
fun TermsButton(label: String, keys: List<String>) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Icon(Icons.Outlined.Info, null, Modifier.size(16.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        Text(label)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                androidx.compose.foundation.layout.Column {
                    keys.mapNotNull { Terms.all[it] }.forEach { (t, d) ->
                        Text(t, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        Text(d, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Got it") } },
        )
    }
}
