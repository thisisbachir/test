package com.seventyfivehard.tracker.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** An entry of the bundled free-exercise-db library (assets/exercises/exercises.json). */
@Serializable
data class DatasetExercise(
    val id: String,
    val name: String,
    val category: String? = null,
    val equipment: String? = null,
    val level: String? = null,
    val primaryMuscles: List<String> = emptyList(),
    val secondaryMuscles: List<String> = emptyList(),
    val instructions: List<String> = emptyList(),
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

    /** The whole library. Call off the main thread. */
    fun all(context: Context): List<DatasetExercise> {
        info(context, "")
        return catalog?.values?.toList().orEmpty()
    }

    private val thumbs = android.util.LruCache<String, Bitmap>(160)

    /** A small start frame for lists, cached. Call off the main thread. */
    fun thumb(context: Context, id: String): Bitmap? = thumbs.get(id) ?: try {
        context.assets.open("exercises/$id/0.webp").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
        }?.also { thumbs.put(id, it) }
    } catch (e: Exception) {
        null
    }

    /** Frame 0 (start) or 1 (end). Call off the main thread. */
    fun frame(context: Context, id: String, index: Int): Bitmap? = try {
        context.assets.open("exercises/$id/$index.webp").use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }
}
