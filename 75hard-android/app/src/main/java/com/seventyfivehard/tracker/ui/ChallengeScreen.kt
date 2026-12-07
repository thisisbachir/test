package com.seventyfivehard.tracker.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.seventyfivehard.tracker.data.AppData
import java.time.LocalDate

/** The original 75 Hard tracker, now one section of the app. */
@Composable
fun ChallengeScreen(vm: TrackerViewModel, data: AppData, today: LocalDate, modifier: Modifier = Modifier) {
    val attempt = data.challenge.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var viewedDate by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxSize()) {
        DetailHeader("75 Hard", if (attempt != null) "Attempt #${attempt.number}" else "Not running")
        if (attempt == null) {
            StartScreen(
                history = data.challenge.history,
                onStart = { offset, day, diet -> vm.startChallenge(offset, day, diet) },
                footer = { ChallengeSettings(vm, data) },
            )
            return@Column
        }
        val tabs = listOf("Today", "Progress", "Photos", "Options")
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, label -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) }) }
        }
        when (tab) {
            0 -> TodayScreen(
                vm = vm,
                attempt = attempt,
                settings = data.settings,
                today = today,
                date = viewedDate?.let(LocalDate::parse) ?: today,
                onDateChange = { d -> viewedDate = if (d == today) null else d.toString() },
            )
            1 -> ProgressScreen(attempt, data.challenge.history, today, onOpenDay = { d ->
                viewedDate = if (d == today) null else d.toString()
                tab = 0
            })
            2 -> PhotosScreen(vm, attempt)
            else -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) { ChallengeSettings(vm, data) }
        }
    }
}
