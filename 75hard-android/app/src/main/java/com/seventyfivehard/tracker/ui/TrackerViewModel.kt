package com.seventyfivehard.tracker.ui

import android.app.Application
import android.os.SystemClock
import com.seventyfivehard.tracker.data.Habit
import com.seventyfivehard.tracker.data.Book
import com.seventyfivehard.tracker.data.Books
import com.seventyfivehard.tracker.data.ReadingData
import com.seventyfivehard.tracker.data.AiKey
import com.seventyfivehard.tracker.data.Whoop
import com.seventyfivehard.tracker.data.WhoopAuth
import com.seventyfivehard.tracker.data.WhoopException
import com.seventyfivehard.tracker.data.CustomFood
import com.seventyfivehard.tracker.data.FoodDb
import com.seventyfivehard.tracker.data.FoodEntry
import com.seventyfivehard.tracker.data.MealPhotos
import com.seventyfivehard.tracker.data.MealScan
import com.seventyfivehard.tracker.data.NutritionData
import com.seventyfivehard.tracker.data.ScanException
import com.seventyfivehard.tracker.data.ScanResult
import com.seventyfivehard.tracker.data.toItem
import com.seventyfivehard.tracker.domain.FoodItem
import com.seventyfivehard.tracker.data.Milestone
import com.seventyfivehard.tracker.data.RetentionData
import com.seventyfivehard.tracker.data.RetentionDay
import com.seventyfivehard.tracker.data.SetLog
import com.seventyfivehard.tracker.data.TrainingData
import com.seventyfivehard.tracker.data.WeeklyReview
import com.seventyfivehard.tracker.data.WorkoutSession
import com.seventyfivehard.tracker.domain.Life
import com.seventyfivehard.tracker.domain.Retention
import com.seventyfivehard.tracker.domain.Training
import com.seventyfivehard.tracker.program.PlanDay
import com.seventyfivehard.tracker.program.PlanEdit
import com.seventyfivehard.tracker.program.Plans
import com.seventyfivehard.tracker.data.CustomExercise
import com.seventyfivehard.tracker.data.Routine
import com.seventyfivehard.tracker.data.TrainingPlan
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.Backup
import com.seventyfivehard.tracker.data.ChallengeData
import com.seventyfivehard.tracker.data.DayLog
import com.seventyfivehard.tracker.data.EndReason
import com.seventyfivehard.tracker.data.Photos
import com.seventyfivehard.tracker.data.Settings
import com.seventyfivehard.tracker.data.TrackerRepository
import com.seventyfivehard.tracker.domain.AttemptStatus
import com.seventyfivehard.tracker.domain.log
import com.seventyfivehard.tracker.domain.newAttempt
import com.seventyfivehard.tracker.domain.status
import com.seventyfivehard.tracker.domain.withLog
import com.seventyfivehard.tracker.reminders.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

class TrackerViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = TrackerRepository.get(app)
    val data: StateFlow<AppData> = repo.data

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _messages = MutableStateFlow<String?>(null)
    val messages: StateFlow<String?> = _messages.asStateFlow()

    private val _libraryReady = MutableStateFlow(com.seventyfivehard.tracker.program.Library.installed)
    /** True once the bundled exercise library is loaded (a fraction of a second after start). */
    val libraryReady: StateFlow<Boolean> = _libraryReady.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val lib = com.seventyfivehard.tracker.program.Library
            if (!lib.installed) {
                lib.install(com.seventyfivehard.tracker.data.ExerciseMedia.all(getApplication()).map { e ->
                    lib.datasetEntry(e.id, e.name, e.category, e.equipment, e.primaryMuscles, e.secondaryMuscles)
                })
            }
            _libraryReady.value = true
        }
    }

    /** Call on resume so the day rolls over if the app stayed open past midnight. */
    fun refreshToday() {
        _today.value = LocalDate.now()
    }

    fun showMessage(text: String) {
        _messages.value = text
    }

    fun consumeMessage() {
        _messages.value = null
    }

    /** Generic edit for screens; the transforms live in the domain objects. */
    fun update(transform: (AppData) -> AppData) = repo.update(transform)

    private fun updateChallenge(transform: (ChallengeData) -> ChallengeData) =
        repo.update { it.copy(challenge = transform(it.challenge)) }

    private fun nextAttemptNumber(c: ChallengeData) =
        (c.history.maxOfOrNull { it.number } ?: 0).coerceAtLeast(c.current?.number ?: 0) + 1

    fun startChallenge(startOffsetDays: Long, alreadyOnDay: Int, dietPlan: String) = updateChallenge { c ->
        val anchor = _today.value.plusDays(startOffsetDays)
        c.copy(current = newAttempt(nextAttemptNumber(c), anchor, alreadyOnDay, dietPlan.trim()))
    }

    fun updateDay(date: LocalDate, transform: (DayLog) -> DayLog) = updateChallenge { c ->
        val attempt = c.current ?: return@updateChallenge c
        c.copy(current = attempt.withLog(date, transform(attempt.log(date))))
    }

    fun setDietPlan(plan: String) = updateChallenge { c ->
        c.copy(current = c.current?.copy(dietPlan = plan))
    }

    /** Rules are rules: archive the failed attempt and start Day 1 today, keeping today's progress. */
    fun restartAfterMiss() = updateChallenge { d ->
        val attempt = d.current ?: return@updateChallenge d
        val today = _today.value
        val missed = attempt.status(today) as? AttemptStatus.Missed
        val failed = attempt.copy(endDate = (missed?.date ?: today).toString(), endReason = EndReason.FAILED)
        val fresh = newAttempt(nextAttemptNumber(d), today, dietPlan = attempt.dietPlan)
            .let { a -> attempt.days[today.toString()]?.let { a.withLog(today, it) } ?: a }
        d.copy(current = fresh, history = d.history + failed)
    }

    fun finishCompleted() = archive(EndReason.COMPLETED)

    fun abandon() = archive(EndReason.ABANDONED)

    private fun archive(reason: EndReason) = updateChallenge { d ->
        val attempt = d.current ?: return@updateChallenge d
        d.copy(current = null, history = d.history + attempt.copy(endDate = _today.value.toString(), endReason = reason))
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        repo.update { it.copy(settings = transform(it.settings)) }
        Reminders.schedule(getApplication(), repo.data.value.settings)
    }

    // ---- Training ----

    /** Opens the session for [date], creating it from the active plan if needed. Returns its id. */
    fun openSession(date: LocalDate, routineId: String): Long {
        val existing = data.value.training.sessions.lastOrNull { it.date == date.toString() && it.day == routineId }
        if (existing != null) return existing.id
        val id = System.currentTimeMillis()
        val week = Training.week(data.value.training, date)
        repo.update { d -> d.copy(training = d.training.copy(sessions = d.training.sessions + Training.newSession(id, date, routineId, week, d.training))) }
        return id
    }

    /** Adds an exercise to a workout in progress (not to the routine). */
    fun addToSession(sessionId: Long, exerciseId: String) = updateSession(sessionId) { s ->
        if (s.exercises.any { it.exerciseId == exerciseId }) s
        else s.copy(exercises = s.exercises + com.seventyfivehard.tracker.data.ExerciseLog(exerciseId,
            List(PlanEdit.defaultItem(exerciseId, data.value.training.customExercises).sets) { SetLog() }))
    }

    // ---- Plan and routines ----

    /** Edits the active plan. The first edit copies the built-in BaxMax plan, so it becomes yours. */
    fun updatePlan(transform: (TrainingPlan) -> TrainingPlan) = repo.update { d ->
        d.copy(training = d.training.copy(plan = transform(Plans.active(d.training))))
    }

    fun updateRoutine(id: String, transform: (Routine) -> Routine) = updatePlan { PlanEdit.routine(it, id, transform) }

    fun addRoutine(name: String): String {
        var newId = ""
        updatePlan { p -> PlanEdit.addRoutine(p, name).also { newId = it.second }.first }
        return newId
    }

    fun duplicateRoutine(id: String): String {
        var newId = id
        updatePlan { p -> PlanEdit.duplicate(p, id).also { newId = it.second }.first }
        return newId
    }

    fun deleteRoutine(id: String) = updatePlan { PlanEdit.delete(it, id) }

    /**
     * Switches to another plan (a starter copy, or the built-in BaxMax plan). Week 1 starts this
     * Monday and changes you made to coming days are cleared; finished workouts all stay.
     */
    fun usePlan(plan: TrainingPlan, today: LocalDate) = repo.update { d ->
        val monday = Life.weekStart(today)
        d.copy(training = d.training.copy(
            plan = if (plan === Plans.baxmax) null else plan,
            programStart = monday.toString(),
            dayPlan = d.training.dayPlan.filterKeys { it < today.toString() },
        ))
    }

    /** Saves your own exercise and returns its id. */
    fun addCustomExercise(c: CustomExercise): String {
        val t = data.value.training
        val id = PlanEdit.customId(c.name) { id -> t.customExercises.any { it.id == id } || com.seventyfivehard.tracker.program.Library.entry(id) != null }
        updateTraining { it.copy(customExercises = it.customExercises + c.copy(id = id)) }
        return id
    }

    fun updateSession(id: Long, transform: (WorkoutSession) -> WorkoutSession) = repo.update { d ->
        d.copy(training = d.training.copy(sessions = d.training.sessions.map { if (it.id == id) transform(it) else it }))
    }

    fun updateSet(sessionId: Long, exerciseId: String, index: Int, transform: (SetLog) -> SetLog) = updateSession(sessionId) { s ->
        val updated = s.copy(exercises = s.exercises.map { log ->
            if (log.exerciseId != exerciseId) log
            else log.copy(sets = log.sets.mapIndexed { i, set -> if (i == index) transform(set) else set })
        })
        // The workout clock starts with the first ticked set.
        if (updated.startedAt == null && Training.doneSetCount(updated) > 0) updated.copy(startedAt = System.currentTimeMillis()) else updated
    }

    fun finishSession(id: Long) {
        updateSession(id) { s ->
            // A workout logged for another day has no real clock time: keep no duration rather than a wrong one.
            if (s.date == LocalDate.now().toString()) s.copy(finished = true, finishedAt = System.currentTimeMillis())
            else s.copy(finished = true, startedAt = null, finishedAt = null)
        }
        skipRest()
    }

    fun updateTraining(transform: (TrainingData) -> TrainingData) = repo.update { it.copy(training = transform(it.training)) }

    fun lightenSession(id: Long) = updateSession(id) { Training.lighten(it) }

    // ---- WHOOP ----

    private val _whoopBusy = MutableStateFlow(false)
    val whoopBusy: StateFlow<Boolean> = _whoopBusy.asStateFlow()
    private var whoopJob: Job? = null

    fun whoopClientId(): String = WhoopAuth.clientId(getApplication())
    fun whoopSecret(): String = WhoopAuth.secret(getApplication())
    fun setWhoopClient(id: String, secret: String) = WhoopAuth.setClient(getApplication(), id, secret)

    /** The WHOOP sign-in page to open in the browser. */
    fun whoopSignInUrl(): String {
        val state = Whoop.newState()
        WhoopAuth.setState(getApplication(), state)
        return Whoop.authUrl(whoopClientId(), state)
    }

    /** WHOOP sends the browser back to baxmax://whoop/callback?code=...&state=... */
    fun handleWhoopRedirect(uri: Uri) {
        val app = getApplication<Application>()
        val expected = WhoopAuth.state(app)
        val error = uri.getQueryParameter("error")
        val code = uri.getQueryParameter("code")
        when {
            error != null -> { _messages.value = "WHOOP sign-in cancelled"; return }
            code == null || expected == null || uri.getQueryParameter("state") != expected -> {
                _messages.value = "WHOOP sign-in didn't match. Try Connect again."
                return
            }
        }
        WhoopAuth.setState(app, null)
        viewModelScope.launch {
            _whoopBusy.value = true
            try {
                val tokens = withContext(Dispatchers.IO) { Whoop.exchangeCode(whoopClientId(), whoopSecret(), code!!, System.currentTimeMillis()) }
                WhoopAuth.saveTokens(app, tokens)
                repo.update { it.copy(whoop = it.whoop.copy(connected = true)) }
                _messages.value = "WHOOP connected"
                _whoopBusy.value = false
                syncWhoop(force = true)
            } catch (e: WhoopException) {
                _messages.value = e.message
                _whoopBusy.value = false
            }
        }
    }

    // ---- Coach ----

    private val _coachBusy = MutableStateFlow(false)
    val coachBusy: StateFlow<Boolean> = _coachBusy.asStateFlow()

    fun dismissInsight(id: String) = repo.update { d ->
        d.copy(coach = d.coach.copy(dismissed = d.coach.dismissed + (id to LocalDate.now().toString())))
    }

    /** Adds one exercise to a routine (skipped if it's already there). */
    fun addToRoutine(routineId: String, item: com.seventyfivehard.tracker.data.RoutineItem) {
        updateRoutine(routineId) { r -> if (r.items.any { it.exerciseId == item.exerciseId }) r else r.copy(items = r.items + item) }
        _messages.value = "Added to ${com.seventyfivehard.tracker.program.Plans.routineName(data.value.training, routineId)}"
    }

    /** Uses the coach's proposed daily targets as your own numbers (you can change or clear them). */
    fun applyCoachTargets(t: com.seventyfivehard.tracker.domain.ProposedTargets) {
        updateNutrition { it.copy(manualKcal = t.kcal, manualProtein = t.protein, manualCarbs = t.carbs, manualFat = t.fat,
            coachTargetsOn = LocalDate.now().toString()) }
        _messages.value = "Targets set: ${t.kcal} kcal, ${t.protein} g protein"
    }

    /** Back to the calculated targets. */
    fun clearManualTargets() = updateNutrition { it.copy(manualKcal = null, manualProtein = null, manualCarbs = null, manualFat = null, coachTargetsOn = null) }

    fun clearCoachChat() = repo.update { d -> d.copy(coach = d.coach.copy(messages = emptyList())) }

    /**
     * Sends a question to the AI coach (OpenRouter, your key and model) with the summary shown on
     * the coach screen. The conversation is kept on this phone.
     */
    fun askCoach(question: String) {
        val q = question.trim()
        if (q.isEmpty() || _coachBusy.value) return
        val now = System.currentTimeMillis()
        repo.update { d -> d.copy(coach = d.coach.copy(messages = (d.coach.messages + com.seventyfivehard.tracker.data.CoachMessage("user", q, now)).takeLast(40))) }
        viewModelScope.launch {
            _coachBusy.value = true
            try {
                val d = data.value
                val system = com.seventyfivehard.tracker.domain.CoachContext.SYSTEM_PROMPT + "\n\nDATA:\n" +
                    com.seventyfivehard.tracker.domain.CoachContext.summary(d, _today.value)
                val history = d.coach.messages.takeLast(12).map { it.role to it.text }
                val reply = withContext(Dispatchers.IO) { MealScan.chat(aiKey(), d.nutrition.aiModel, system, history) }
                repo.update { x -> x.copy(coach = x.coach.copy(messages = (x.coach.messages +
                    com.seventyfivehard.tracker.data.CoachMessage("assistant", reply, System.currentTimeMillis())).takeLast(40))) }
            } catch (e: ScanException) {
                _messages.value = e.message
            } catch (e: Exception) {
                _messages.value = "The coach couldn't answer: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _coachBusy.value = false
            }
        }
    }

    // ---- Body scans (Youjiu reports) ----

    private val _scanBusy = MutableStateFlow(false)
    val scanBusy: StateFlow<Boolean> = _scanBusy.asStateFlow()

    /** A screen to open from outside the app (e.g. a report link shared from email). */
    private val _openRoute = MutableStateFlow<String?>(null)
    val openRoute: StateFlow<String?> = _openRoute.asStateFlow()
    fun routeOpened() { _openRoute.value = null }

    /** Imports the body scan report linked in [text] (a pasted or shared report link). */
    fun importBodyScan(text: String, fromShare: Boolean = false) {
        val link = com.seventyfivehard.tracker.data.Youjiu.parseLink(text)
        if (link == null) {
            _messages.value = "No body scan report link found. Copy the link from the report email."
            return
        }
        if (fromShare) _openRoute.value = Routes.BODY_SCANS
        if (_scanBusy.value) return
        viewModelScope.launch {
            _scanBusy.value = true
            try {
                val scans = withContext(Dispatchers.IO) {
                    com.seventyfivehard.tracker.data.Youjiu.parse(com.seventyfivehard.tracker.data.Youjiu.fetch(link))
                }
                var result: com.seventyfivehard.tracker.domain.BodyScans.ImportResult? = null
                repo.update { d -> com.seventyfivehard.tracker.domain.BodyScans.import(d, scans).also { result = it }.data }
                val r = result
                _messages.value = when {
                    r == null -> null
                    r.added == 0 -> "Scan updated"
                    r.added == 1 -> "Body scan added"
                    else -> "${r.added} body scans added"
                }
            } catch (e: com.seventyfivehard.tracker.data.YoujiuException) {
                _messages.value = e.message
            } catch (e: Exception) {
                _messages.value = "Couldn't import the scan: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _scanBusy.value = false
            }
        }
    }

    // Reports by email: the app checks your inbox (read-only) for new report links.

    data class MailStatus(val connected: Boolean = false, val email: String = "", val lastCheck: Long = 0,
        val found: Int = 0, val busy: Boolean = false, val error: String? = null)

    private val _mail = MutableStateFlow(MailStatus())
    val mail: StateFlow<MailStatus> = _mail.asStateFlow()

    private fun refreshMail(busy: Boolean = _mail.value.busy, error: String? = _mail.value.error) {
        val app = getApplication<Application>()
        val auth = com.seventyfivehard.tracker.data.MailAuth
        _mail.value = MailStatus(auth.connected(app), auth.email(app), auth.lastCheck(app), auth.found(app), busy, error)
    }

    /** Checks the login, remembers it on this phone only, then looks for reports. */
    fun connectReportMail(email: String, code: String) {
        com.seventyfivehard.tracker.data.MailAuth.save(getApplication(), email, code)
        checkReportMail(manual = true, firstTime = true)
    }

    fun disconnectReportMail() {
        com.seventyfivehard.tracker.data.MailAuth.disconnect(getApplication())
        refreshMail(busy = false, error = null)
    }

    /**
     * Looks for new report emails and imports them. Automatic checks run at most every 3 hours;
     * the first one looks back 6 months.
     */
    fun checkReportMail(manual: Boolean, firstTime: Boolean = false) {
        val app = getApplication<Application>()
        val auth = com.seventyfivehard.tracker.data.MailAuth
        val code = auth.code(app) ?: return
        if (_mail.value.busy) return
        if (!manual && System.currentTimeMillis() - auth.lastCheck(app) < 3 * 3_600_000L) return
        viewModelScope.launch {
            refreshMail(busy = true, error = null)
            try {
                val imported = withContext(Dispatchers.IO) {
                    val email = auth.email(app)
                    val since = if (auth.lastCheck(app) == 0L) java.time.LocalDate.now().minusMonths(6)
                        else java.time.LocalDate.now().minusDays(14)
                    val found = com.seventyfivehard.tracker.data.ImapClient(com.seventyfivehard.tracker.data.ReportMail.imapHost(email)).use { c ->
                        com.seventyfivehard.tracker.data.ReportMail.check(c, email, code, since, auth.uidValidity(app), auth.lastUid(app))
                    }
                    val known = data.value.bodyScans.map { it.id }.toSet()
                    // Newest report first: it also carries the earlier scans, so older emails are often already covered.
                    var added = 0
                    for (link in found.links.take(10)) {
                        if (link.id in known || data.value.bodyScans.any { it.id == link.id }) continue
                        val scans = try {
                            com.seventyfivehard.tracker.data.Youjiu.parse(com.seventyfivehard.tracker.data.Youjiu.fetch(link))
                        } catch (e: com.seventyfivehard.tracker.data.YoujiuException) { continue }
                        var r: com.seventyfivehard.tracker.domain.BodyScans.ImportResult? = null
                        repo.update { d -> com.seventyfivehard.tracker.domain.BodyScans.import(d, scans).also { r = it }.data }
                        added += r?.added ?: 0
                    }
                    auth.checked(app, found.uidValidity, found.lastUid, added)
                    added
                }
                refreshMail(busy = false, error = null)
                when {
                    imported > 0 -> _messages.value = if (imported == 1) "New body scan from your email" else "$imported body scans from your email"
                    manual -> _messages.value = if (firstTime) "Connected. No new reports yet." else "No new reports"
                }
            } catch (e: com.seventyfivehard.tracker.data.MailException) {
                if (e.badLogin && firstTime) auth.disconnect(app)
                refreshMail(busy = false, error = e.message)
                if (manual) _messages.value = e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Mail check failed: ${e.message ?: e.javaClass.simpleName}"
                refreshMail(busy = false, error = msg)
                if (manual) _messages.value = msg
            }
        }
    }

    init {
        refreshMail()
    }

    fun deleteBodyScan(id: Long) = repo.update { d -> d.copy(bodyScans = d.bodyScans.filter { it.id != id }) }

    // ---- Cloud sync (your own Hostinger site, end-to-end encrypted) ----

    data class CloudStatus(
        val connected: Boolean = false,
        val url: String = "",
        val lastSyncAt: Long = 0,
        val rev: Int = 0,
        val busy: Boolean = false,
        val error: String? = null,
        val versions: List<com.seventyfivehard.tracker.data.SyncVersion> = emptyList(),
        val includeRetention: Boolean = false,
    )

    private val _cloud = MutableStateFlow(CloudStatus())
    val cloud: StateFlow<CloudStatus> = _cloud.asStateFlow()

    /** Set when this phone and the cloud both changed since the last sync; the user picks one. */
    private val _cloudConflict = MutableStateFlow<com.seventyfivehard.tracker.data.SyncState?>(null)
    val cloudConflict: StateFlow<com.seventyfivehard.tracker.data.SyncState?> = _cloudConflict.asStateFlow()

    private val cloudLock = kotlinx.coroutines.sync.Mutex()

    // After the cloud fields above exist (init blocks run in file order with the properties).
    init {
        refreshCloudStatus()
    }

    private fun refreshCloudStatus(busy: Boolean = _cloud.value.busy, error: String? = _cloud.value.error,
        versions: List<com.seventyfivehard.tracker.data.SyncVersion> = _cloud.value.versions) {
        val app = getApplication<Application>()
        val keys = com.seventyfivehard.tracker.data.CloudAuth.keys(app)
        _cloud.value = CloudStatus(
            connected = keys != null,
            url = com.seventyfivehard.tracker.data.CloudAuth.url(app),
            lastSyncAt = com.seventyfivehard.tracker.data.CloudAuth.lastSyncAt(app),
            rev = com.seventyfivehard.tracker.data.CloudAuth.lastRev(app),
            busy = busy, error = error, versions = if (keys == null) emptyList() else versions,
            includeRetention = com.seventyfivehard.tracker.data.CloudAuth.includeRetention(app),
        )
    }

    private fun cloudBytes(d: AppData): ByteArray {
        val app = getApplication<Application>()
        val out = com.seventyfivehard.tracker.data.CloudSync.outgoing(d, com.seventyfivehard.tracker.data.CloudAuth.includeRetention(app))
        return repo.encode(out).toByteArray()
    }

    /** Checks the address and passphrase, remembers them, then syncs. */
    fun connectCloud(url: String, passphrase: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            refreshCloudStatus(busy = true, error = null)
            try {
                withContext(Dispatchers.IO) {
                    val keys = com.seventyfivehard.tracker.data.SyncCrypto.derive(passphrase)
                    val norm = com.seventyfivehard.tracker.data.SyncApi.normalizeUrl(url)
                    com.seventyfivehard.tracker.data.SyncApi(norm, keys.token).hello()
                    com.seventyfivehard.tracker.data.CloudAuth.connect(app, norm, keys)
                }
                refreshCloudStatus(busy = false, error = null)
                syncCloud(manual = true)
            } catch (e: com.seventyfivehard.tracker.data.SyncException) {
                refreshCloudStatus(busy = false, error = e.message)
            } catch (e: Exception) {
                refreshCloudStatus(busy = false, error = "Couldn't connect: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun disconnectCloud() {
        com.seventyfivehard.tracker.data.CloudAuth.disconnect(getApplication())
        _cloudConflict.value = null
        refreshCloudStatus(busy = false, error = null, versions = emptyList())
    }

    fun setCloudRetention(on: Boolean) {
        com.seventyfivehard.tracker.data.CloudAuth.setIncludeRetention(getApplication(), on)
        refreshCloudStatus()
        syncCloud(manual = false)
    }

    /**
     * Brings this phone and the cloud in line: uploads your changes, downloads changes made on
     * another phone, or asks when both changed. Silent unless [manual]. [then] runs afterwards.
     */
    fun syncCloud(manual: Boolean, keepPhone: Boolean? = null, then: (() -> Unit)? = null) {
        val app = getApplication<Application>()
        if (com.seventyfivehard.tracker.data.CloudAuth.keys(app) == null) { then?.invoke(); return }
        viewModelScope.launch {
            cloudLock.lock()
            refreshCloudStatus(busy = true)
            try {
                val note = withContext(Dispatchers.IO) { cloudRound(keepPhone) }
                refreshCloudStatus(busy = false, error = null)
                if (manual && note != null) _messages.value = note
            } catch (e: com.seventyfivehard.tracker.data.SyncException) {
                refreshCloudStatus(busy = false, error = e.message)
                if (manual) _messages.value = e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Sync failed: ${e.message ?: e.javaClass.simpleName}"
                refreshCloudStatus(busy = false, error = msg)
                if (manual) _messages.value = msg
            } finally {
                if (_cloud.value.busy) refreshCloudStatus(busy = false)
                cloudLock.unlock()
                then?.invoke()
            }
        }
    }

    /** One sync round, off the main thread. Returns a short note for the user. */
    private fun cloudRound(keepPhone: Boolean?): String? {
        val app = getApplication<Application>()
        val auth = com.seventyfivehard.tracker.data.CloudAuth
        val crypto = com.seventyfivehard.tracker.data.SyncCrypto
        val keys = auth.keys(app) ?: return null
        val api = com.seventyfivehard.tracker.data.SyncApi(auth.url(app), keys.token)
        val server = api.meta()
        val bytes = cloudBytes(data.value)
        val hash = crypto.sha256(bytes)
        val action = when (keepPhone) {
            true -> com.seventyfivehard.tracker.data.SyncAction.UPLOAD
            false -> com.seventyfivehard.tracker.data.SyncAction.DOWNLOAD
            null -> com.seventyfivehard.tracker.data.CloudSync.decide(hash, auth.lastHash(app), auth.lastRev(app), server.rev)
        }
        _cloudConflict.value = null
        return when (action) {
            com.seventyfivehard.tracker.data.SyncAction.NOTHING -> {
                auth.synced(app, server.rev, hash)
                refreshCloudStatus(versions = server.versions)
                "Already up to date"
            }
            com.seventyfivehard.tracker.data.SyncAction.UPLOAD -> {
                val s = api.upload(server.rev, crypto.encrypt(keys.encKey, bytes))
                auth.synced(app, s.rev, hash)
                refreshCloudStatus(versions = s.versions)
                "Backed up to your site"
            }
            com.seventyfivehard.tracker.data.SyncAction.DOWNLOAD -> {
                applyCloudVersion(api, keys, server.rev, server.rev)
                refreshCloudStatus(versions = server.versions)
                "Updated from your other phone"
            }
            com.seventyfivehard.tracker.data.SyncAction.CONFLICT -> {
                _cloudConflict.value = server
                refreshCloudStatus(versions = server.versions)
                null
            }
        }
    }

    /** Replaces local data with cloud version [rev], keeping a copy of what was here first. */
    private fun applyCloudVersion(api: com.seventyfivehard.tracker.data.SyncApi, keys: com.seventyfivehard.tracker.data.SyncKeys, rev: Int, serverRev: Int) {
        val app = getApplication<Application>()
        val text = com.seventyfivehard.tracker.data.SyncCrypto.decrypt(keys.encKey, api.download(rev)).decodeToString()
        val remote = repo.decode(text)
        // Never lose data: the phone's copy is saved before it's replaced (last 3 kept).
        val dir = File(app.filesDir, "before-cloud").apply { mkdirs() }
        File(dir, "tracker-${System.currentTimeMillis()}.json").writeText(repo.encode())
        dir.listFiles()?.sortedByDescending { it.name }?.drop(3)?.forEach { it.delete() }
        val merged = com.seventyfivehard.tracker.data.CloudSync.incoming(remote, data.value, com.seventyfivehard.tracker.data.CloudAuth.includeRetention(app))
        repo.replaceAll(merged)
        val hash = if (rev == serverRev) com.seventyfivehard.tracker.data.SyncCrypto.sha256(cloudBytes(merged)) else "restored-$rev"
        com.seventyfivehard.tracker.data.CloudAuth.synced(app, serverRev, hash)
    }

    /** Puts an older cloud version back on this phone, then uploads it as the newest. */
    fun restoreCloudVersion(rev: Int) {
        val app = getApplication<Application>()
        val keys = com.seventyfivehard.tracker.data.CloudAuth.keys(app) ?: return
        viewModelScope.launch {
            cloudLock.lock()
            refreshCloudStatus(busy = true)
            try {
                withContext(Dispatchers.IO) {
                    val api = com.seventyfivehard.tracker.data.SyncApi(com.seventyfivehard.tracker.data.CloudAuth.url(app), keys.token)
                    applyCloudVersion(api, keys, rev, api.meta().rev)
                }
                refreshCloudStatus(busy = false, error = null)
            } catch (e: Exception) {
                refreshCloudStatus(busy = false, error = e.message)
                _messages.value = e.message ?: "Restore failed"
            } finally {
                cloudLock.unlock()
            }
            syncCloud(manual = true)
        }
    }

    /** On opening the app: cloud first (so a newer copy lands before anything else), then WHOOP. */
    fun onAppResume() {
        refreshToday()
        syncCloud(manual = false) {
            syncWhoop(force = false)
            checkReportMail(manual = false)
        }
    }

    /** Pulls recent WHOOP data. Without [force], at most every 15 minutes (it runs each time the app opens). */
    fun syncWhoop(force: Boolean) {
        val app = getApplication<Application>()
        val w = data.value.whoop
        if (!w.connected || whoopJob?.isActive == true) return
        if (!force && w.lastSync != null && System.currentTimeMillis() - w.lastSync < 15 * 60_000L) return
        whoopJob = viewModelScope.launch {
            _whoopBusy.value = true
            try {
                val fetched = withContext(Dispatchers.IO) {
                    var t = WhoopAuth.tokens(app) ?: throw WhoopException("WHOOP needs you to sign in again.", unauthorized = true)
                    if (System.currentTimeMillis() >= t.expiresAt) {
                        val refresh = t.refresh ?: throw WhoopException("WHOOP needs you to sign in again.", unauthorized = true)
                        t = Whoop.refresh(whoopClientId(), whoopSecret(), refresh, System.currentTimeMillis())
                        WhoopAuth.saveTokens(app, t)
                    }
                    // First sync: a month back. After that, a week covers late-scored sleeps and edited workouts.
                    val days = if (w.lastSync == null) 30L else 7L
                    Whoop.fetch(t.access, java.time.OffsetDateTime.now().minusDays(days))
                }
                repo.update { d ->
                    val days = Whoop.merge(d.whoop.days, fetched)
                    // A football game logged on WHOOP marks the day, so the next leg day gets its lighter note.
                    val footballDays = days.filter { (_, day) -> day.workouts.any { Whoop.isFootball(it.sport) } }.keys
                    d.copy(
                        whoop = d.whoop.copy(days = days, lastSync = System.currentTimeMillis()),
                        training = d.training.copy(football = d.training.football + footballDays),
                    )
                }
                if (force) _messages.value = "WHOOP synced"
            } catch (e: WhoopException) {
                if (e.unauthorized) {
                    WhoopAuth.clearTokens(app)
                    repo.update { it.copy(whoop = it.whoop.copy(connected = false)) }
                }
                if (force || e.unauthorized) _messages.value = e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (force) _messages.value = "WHOOP sync failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                _whoopBusy.value = false
            }
        }
    }

    /** Signs out of WHOOP (and tells WHOOP to drop BaxMax's access). Synced days stay. */
    fun disconnectWhoop() {
        val app = getApplication<Application>()
        val access = WhoopAuth.tokens(app)?.access
        WhoopAuth.clearTokens(app)
        repo.update { it.copy(whoop = it.whoop.copy(connected = false)) }
        if (access != null) viewModelScope.launch(Dispatchers.IO) { runCatching { Whoop.revoke(access) } }
        _messages.value = "WHOOP disconnected"
    }

    fun updateWhoop(transform: (com.seventyfivehard.tracker.data.WhoopData) -> com.seventyfivehard.tracker.data.WhoopData) =
        repo.update { it.copy(whoop = transform(it.whoop)) }

    /** Swap in a backup (or back to the original) for one slot today, and optionally for every future session. */
    fun swapExercise(sessionId: Long, slot: String, newId: String, always: Boolean) = repo.update { d ->
        val t = d.training
        // The checkbox means "remember this choice": unticked, any remembered backup for the slot is forgotten.
        val swaps = if (!always || newId == slot) t.swaps - slot else t.swaps + (slot to newId)
        d.copy(training = t.copy(swaps = swaps, sessions = t.sessions.map { if (it.id == sessionId) Training.swap(it, slot, newId) else it }))
    }

    /** Moves a workout to another date (e.g. logged on the wrong day); its week number follows. */
    fun moveSession(id: Long, date: LocalDate) = repo.update { d ->
        val week = Training.week(d.training, date)
        d.copy(training = d.training.copy(sessions = d.training.sessions.map {
            if (it.id == id) it.copy(date = date.toString(), week = week, startedAt = if (date == LocalDate.now()) it.startedAt else null,
                finishedAt = if (date == LocalDate.now()) it.finishedAt else null) else it
        }))
    }

    /** Pick what [date] holds: a routine, posture or rest. Choosing the weekly split's own plan clears the change. */
    fun setDayPlan(date: LocalDate, choice: PlanDay) = repo.update { d ->
        val key = date.toString()
        val value = Training.planValue(d.training, choice, date)
        val plans = if (value == null) d.training.dayPlan - key else d.training.dayPlan + (key to value)
        d.copy(training = d.training.copy(dayPlan = plans))
    }

    fun reopenSession(id: Long) = updateSession(id) { it.copy(finished = false, finishedAt = null) }

    fun setPractice(date: LocalDate, practiceId: String, done: Boolean) = repo.update { d ->
        val key = date.toString()
        val today = d.training.practices[key].orEmpty()
        val next = if (done) today + practiceId else today - practiceId
        d.copy(training = d.training.copy(practices = if (next.isEmpty()) d.training.practices - key else d.training.practices + (key to next)))
    }

    fun changeSetCount(sessionId: Long, exerciseId: String, delta: Int) = updateSession(sessionId) { s ->
        s.copy(exercises = s.exercises.map { log ->
            if (log.exerciseId != exerciseId) log
            else if (delta > 0) log.copy(sets = log.sets + SetLog())
            else if (log.sets.size > 1) log.copy(sets = log.sets.dropLast(1))
            else log
        })
    }

    fun deleteSession(id: Long) = repo.update { d ->
        d.copy(training = d.training.copy(sessions = d.training.sessions.filterNot { it.id == id }))
    }

    fun setProgramStart(date: LocalDate) = repo.update { d -> d.copy(training = d.training.copy(programStart = date.toString())) }

    fun toggleFootball(date: LocalDate) = repo.update { d ->
        val key = date.toString()
        val f = d.training.football
        d.copy(training = d.training.copy(football = if (key in f) f - key else f + key))
    }

    fun setPosture(date: LocalDate, done: Boolean) = repo.update { d ->
        val key = date.toString()
        val p = d.training.posture
        d.copy(training = d.training.copy(posture = if (done) p + key else p - key))
    }

    fun addPelvicSet(date: LocalDate, delta: Int = 1) = repo.update { d ->
        val key = date.toString()
        val n = ((d.training.pelvic[key] ?: 0) + delta).coerceIn(0, 9)
        d.copy(training = d.training.copy(pelvic = d.training.pelvic + (key to n)))
    }

    // ---- Rest timer ----

    data class RestState(val endsAt: Long, val totalSec: Int, val label: String)

    private val _rest = MutableStateFlow<RestState?>(null)
    val rest: StateFlow<RestState?> = _rest.asStateFlow()
    private var restJob: Job? = null

    fun startRest(seconds: Int, label: String) {
        if (seconds <= 0) return
        restJob?.cancel()
        val state = RestState(SystemClock.elapsedRealtime() + seconds * 1000L, seconds, label)
        _rest.value = state
        Feedback.showRestCountdown(getApplication(), seconds, label)
        restJob = viewModelScope.launch {
            while (true) {
                val left = (_rest.value ?: return@launch).endsAt - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(minOf(left, 500L))
            }
            _rest.value = null
            Feedback.restOver(getApplication(), label)
        }
    }

    fun extendRest(seconds: Int) {
        val cur = _rest.value ?: return
        val endsAt = cur.endsAt + seconds * 1000L
        _rest.value = cur.copy(endsAt = endsAt, totalSec = (cur.totalSec + seconds).coerceAtLeast(1))
        Feedback.showRestCountdown(getApplication(), ((endsAt - SystemClock.elapsedRealtime()) / 1000).toInt(), cur.label)
    }

    fun skipRest() {
        restJob?.cancel()
        _rest.value = null
        Feedback.cancelRest(getApplication())
    }

    // ---- Retention ----

    fun updateRetention(transform: (RetentionData) -> RetentionData) = repo.update { it.copy(retention = transform(it.retention)) }

    fun resetRetention(date: LocalDate, note: String) = updateRetention { Retention.reset(it, date, note) }

    fun undoRetentionReset() = updateRetention { Retention.undoLastReset(it) }

    fun setRetentionDay(date: LocalDate, transform: (RetentionDay) -> RetentionDay) = updateRetention { r ->
        val key = date.toString()
        r.copy(daily = r.daily + (key to transform(r.daily[key] ?: RetentionDay())))
    }

    // ---- Weigh-ins, milestones, reviews, habits ----

    fun setWeight(date: LocalDate, kg: Double?) = repo.update { d ->
        val key = date.toString()
        d.copy(weighIns = if (kg == null) d.weighIns - key else d.weighIns + (key to kg))
    }

    fun saveMilestone(m: Milestone) = repo.update { d ->
        val exists = d.milestones.any { it.id == m.id }
        d.copy(milestones = if (exists) d.milestones.map { if (it.id == m.id) m else it } else d.milestones + m)
    }

    fun deleteMilestone(id: Long) = repo.update { d -> d.copy(milestones = d.milestones.filterNot { it.id == id }) }

    fun updateReview(monday: LocalDate, transform: (WeeklyReview) -> WeeklyReview) = repo.update { d ->
        val key = monday.toString()
        d.copy(reviews = d.reviews + (key to transform(d.reviews[key] ?: WeeklyReview())))
    }

    fun toggleHabit(id: String, date: LocalDate) = repo.update { Life.toggleHabit(it, id, date) }

    fun updateHabits(transform: (List<Habit>) -> List<Habit>) = repo.update { d ->
        d.copy(habits = d.habits.copy(list = transform(d.habits.list)))
    }

    // ---- Reading ----

    fun importBook(source: Uri, onDone: (Long) -> Unit = {}) = viewModelScope.launch {
        try {
            val book = withContext(Dispatchers.IO) { Books.import(getApplication(), source, _today.value) }
            repo.update { d -> d.copy(reading = d.reading.copy(books = d.reading.books + book)) }
            _messages.value = "Added “${book.title}”"
            onDone(book.id)
        } catch (e: Exception) {
            _messages.value = e.message ?: "Couldn't open that file"
        }
    }

    fun updateBook(id: Long, transform: (Book) -> Book) = repo.update { d ->
        d.copy(reading = d.reading.copy(books = d.reading.books.map { if (it.id == id) transform(it) else it }))
    }

    fun removeBook(id: Long) {
        val book = data.value.reading.books.firstOrNull { it.id == id } ?: return
        repo.update { d -> d.copy(reading = d.reading.copy(books = d.reading.books.filterNot { it.id == id })) }
        viewModelScope.launch(Dispatchers.IO) { Books.delete(getApplication(), book) }
    }

    /** Pages read in the app also count toward the 75 Hard reading task when a challenge is running. */
    fun addReadingPages(date: LocalDate, pages: Int, bookTitle: String) {
        if (pages <= 0) return
        repo.update { d ->
            val key = date.toString()
            val reading = d.reading.copy(pagesByDay = d.reading.pagesByDay + (key to (d.reading.pagesByDay[key] ?: 0) + pages))
            val attempt = d.challenge.current
            val challenge = if (attempt != null && attempt.status(date) is AttemptStatus.Active) {
                val log = attempt.log(date)
                d.challenge.copy(current = attempt.withLog(date, log.copy(
                    pagesRead = log.pagesRead + pages,
                    bookTitle = log.bookTitle.ifBlank { bookTitle },
                )))
            } else d.challenge
            d.copy(reading = reading, challenge = challenge)
        }
    }

    fun updateReading(transform: (ReadingData) -> ReadingData) = repo.update { it.copy(reading = transform(it.reading)) }

    // ---- Food ----

    fun updateNutrition(transform: (NutritionData) -> NutritionData) = repo.update { it.copy(nutrition = transform(it.nutrition)) }

    fun logFood(entries: List<FoodEntry>) {
        if (entries.isEmpty()) return
        updateNutrition { it.copy(entries = it.entries + entries) }
        _messages.value = if (entries.size == 1) "Logged ${entries.first().name}" else "Logged ${entries.size} items"
    }

    fun updateEntry(id: Long, transform: (FoodEntry) -> FoodEntry) = updateNutrition { n ->
        n.copy(entries = n.entries.map { if (it.id == id) transform(it) else it })
    }

    fun deleteEntry(id: Long) = updateNutrition { n -> n.copy(entries = n.entries.filterNot { it.id == id }) }

    fun saveCustomFood(food: CustomFood) = updateNutrition { n -> n.copy(myFoods = n.myFoods.filterNot { it.id == food.id } + food) }

    fun deleteCustomFood(id: String) = updateNutrition { n -> n.copy(myFoods = n.myFoods.filterNot { it.id == id }) }

    /** Bundled database plus your own foods; loads the database off the main thread on first use. */
    suspend fun foods(): List<FoodItem> = withContext(Dispatchers.IO) {
        data.value.nutrition.myFoods.map { it.toItem() } + FoodDb.all(getApplication())
    }

    fun aiKey(): String = AiKey.get(getApplication())

    fun setAiKey(key: String) = AiKey.set(getApplication(), key)

    sealed interface ScanState {
        data object Idle : ScanState
        data object Running : ScanState
        data class Done(val result: ScanResult, val photo: File?) : ScanState
        data class Failed(val message: String) : ScanState
    }

    private val _scan = MutableStateFlow<ScanState>(ScanState.Idle)
    val scan: StateFlow<ScanState> = _scan.asStateFlow()
    private var scanJob: Job? = null

    fun newMealPhotoFile(): File = MealPhotos.newFile(getApplication())

    fun importMealPhoto(source: Uri, onReady: (File) -> Unit) = viewModelScope.launch {
        val file = withContext(Dispatchers.IO) { MealPhotos.copyFrom(getApplication(), source) }
        if (file == null) _messages.value = "Couldn't open that photo" else onReady(file)
    }

    /** Sends the photo and/or description to the chosen model through OpenRouter. */
    fun startScan(photo: File?, hint: String) {
        scanJob?.cancel()
        _scan.value = ScanState.Running
        scanJob = viewModelScope.launch {
            _scan.value = try {
                val result = withContext(Dispatchers.IO) {
                    val jpeg = photo?.let { MealPhotos.jpegForScan(it) ?: throw ScanException("Couldn't read that photo.") }
                    MealScan.scan(aiKey(), data.value.nutrition.aiModel, hint, jpeg)
                }
                ScanState.Done(result, photo)
            } catch (e: ScanException) {
                ScanState.Failed(e.message ?: "The scan failed.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ScanState.Failed("The scan failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        _scan.value = ScanState.Idle
    }

    /** Clears the result and deletes the temporary photo. */
    fun finishScan() {
        scanJob?.cancel()
        _scan.value = ScanState.Idle
        viewModelScope.launch(Dispatchers.IO) { MealPhotos.clear(getApplication()) }
    }

    /** Checks the key and model with a tiny request; reports the outcome as a message. */
    fun testAi(key: String, model: String, onResult: (Boolean, String) -> Unit) = viewModelScope.launch {
        val outcome = withContext(Dispatchers.IO) {
            try {
                true to "Works. ${model.substringAfter('/')} replied: " + MealScan.test(key, model)
            } catch (e: ScanException) {
                false to (e.message ?: "Failed")
            } catch (e: Exception) {
                false to "Failed: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        onResult(outcome.first, outcome.second)
    }

    // ---- Photos ----

    fun newPhotoFile(date: LocalDate): File = Photos.newFile(getApplication(), date)

    fun photoUri(file: File): Uri = Photos.uriFor(getApplication(), file)

    fun attachPhoto(date: LocalDate, file: File) {
        var old: String? = null
        updateDay(date) { log -> old = log.photoFile; log.copy(photoFile = file.name) }
        if (old != file.name) Photos.delete(getApplication(), old)
    }

    fun discardPhotoFile(file: File) {
        file.delete()
    }

    fun importPhoto(date: LocalDate, source: Uri) = viewModelScope.launch {
        val file = withContext(Dispatchers.IO) { Photos.copyFrom(getApplication(), source, date) }
        if (file == null) _messages.value = "Couldn't import that photo" else attachPhoto(date, file)
    }

    fun removePhoto(date: LocalDate) {
        var old: String? = null
        updateDay(date) { log -> old = log.photoFile; log.copy(photoFile = null) }
        Photos.delete(getApplication(), old)
    }

    fun photoFile(name: String): File = Photos.file(getApplication(), name)

    // ---- Backup ----

    fun exportBackup(target: Uri) = viewModelScope.launch {
        _messages.value = try {
            withContext(Dispatchers.IO) { Backup.export(getApplication(), repo, target) }
            "Backup saved"
        } catch (e: Exception) {
            "Backup failed: ${e.message}"
        }
    }

    fun importBackup(source: Uri) = viewModelScope.launch {
        _messages.value = try {
            val restored = withContext(Dispatchers.IO) { Backup.import(getApplication(), repo, source) }
            Reminders.schedule(getApplication(), restored.settings)
            "Backup restored"
        } catch (e: Exception) {
            "Restore failed: ${e.message}"
        }
    }
}
