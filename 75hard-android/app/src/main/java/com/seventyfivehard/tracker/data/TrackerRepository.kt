package com.seventyfivehard.tracker.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Everything lives in one JSON file inside the app's private storage.
 * No network access, no cloud, no OS backups.
 */
class TrackerRepository private constructor(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "tracker.json"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()

    private val _data = MutableStateFlow(load(context))
    val data: StateFlow<AppData> = _data.asStateFlow()

    fun update(transform: (AppData) -> AppData) {
        _data.updateAndGet(transform)
        scope.launch { writeLock.withLock { write(_data.value) } }
    }

    fun replaceAll(newData: AppData) = update { newData }

    fun encode(data: AppData = _data.value, pretty: Boolean = false): String =
        (if (pretty) prettyJson else json).encodeToString(AppData.serializer(), data)

    /** Accepts data from any schema version, migrating as needed. */
    fun decode(text: String): AppData = Migration.migrate(text)

    private fun load(context: Context): AppData {
        val base = file.baseFile
        // First install: week 1 of the training plan starts this Monday.
        if (!base.exists()) return AppData(training = TrainingData(programStart =
            java.time.LocalDate.now().with(java.time.DayOfWeek.MONDAY).toString()))
        val text = try {
            file.readFully().decodeToString()
        } catch (e: Exception) {
            return keepUnreadable(context, base)
        }
        return try {
            val version = Migration.versionOf(text)
            if (version < SCHEMA_VERSION) {
                // Keep the untouched old file before anything rewrites it.
                File(context.filesDir, "tracker-v$version-backup-${System.currentTimeMillis()}.json").writeText(text)
                Migration.migrate(text).also { write(it) }
            } else {
                Migration.migrate(text)
            }
        } catch (e: Exception) {
            keepUnreadable(context, base)
        }
    }

    // Never silently overwrite data we couldn't read.
    private fun keepUnreadable(context: Context, base: File): AppData {
        base.copyTo(File(context.filesDir, "tracker-unreadable-${System.currentTimeMillis()}.json"), overwrite = true)
        return AppData()
    }

    private fun write(data: AppData) {
        val out = file.startWrite()
        try {
            out.write(encode(data).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val prettyJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        @Volatile private var instance: TrackerRepository? = null

        fun get(context: Context): TrackerRepository =
            instance ?: synchronized(this) {
                instance ?: TrackerRepository(context.applicationContext).also { instance = it }
            }
    }
}
