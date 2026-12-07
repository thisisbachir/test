package com.seventyfivehard.tracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** An entry of the bundled free-exercise-db subset (assets/exercises/exercises.json). */
@Serializable
data class DatasetExercise(
    val id: String,
    val name: String,
    val instructions: List<String> = emptyList(),
    val primaryMuscles: List<String> = emptyList(),
    val secondaryMuscles: List<String> = emptyList(),
    val equipment: String? = null,
)

/** Reads exercise info and frames from the APK's assets. Nothing is downloaded. */
object ExerciseMedia {
    @Volatile private var catalog: Map<String, DatasetExercise>? = null
    private val json = Json { ignoreUnknownKeys = true }

    fun info(context: Context, id: String): DatasetExercise? {
        val loaded = catalog ?: synchronized(this) {
            catalog ?: try {
                val text = context.assets.open("exercises/exercises.json").use { it.readBytes().decodeToString() }
                json.decodeFromString(ListSerializer(DatasetExercise.serializer()), text).associateBy { it.id }
            } catch (e: Exception) {
                emptyMap()
            }.also { catalog = it }
        }
        return loaded[id]
    }

    /** Frame 0 (start) or 1 (end). Call off the main thread. */
    fun frame(context: Context, id: String, index: Int): Bitmap? = try {
        context.assets.open("exercises/$id/$index.jpg").use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }
}
