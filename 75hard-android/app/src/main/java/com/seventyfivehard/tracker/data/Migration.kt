package com.seventyfivehard.tracker.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Upgrades stored JSON from any earlier schema to [SCHEMA_VERSION]. Pure, so it's unit-tested. */
object Migration {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun versionOf(text: String): Int {
        val root = json.parseToJsonElement(text).jsonObject
        return root["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
    }

    /** Returns the data at the current schema. Throws if the text isn't valid tracker data. */
    fun migrate(text: String): AppData {
        var root = json.parseToJsonElement(text).jsonObject
        var version = root["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
        if (version > SCHEMA_VERSION) error("This data is from a newer version of the app ($version)")
        if (version == 1) {
            root = v1ToV2(root)
            version = 2
        }
        return json.decodeFromJsonElement(AppData.serializer(), root)
    }

    /**
     * v1 → v2: the challenge fields move under "challenge"; settings keep their names.
     * New sections get their defaults.
     */
    private fun v1ToV2(v1: JsonObject): JsonObject = buildJsonObject {
        put("schemaVersion", JsonPrimitive(2))
        put("challenge", buildJsonObject {
            v1["current"]?.let { put("current", it) }
            v1["history"]?.let { put("history", it) }
        })
        v1["settings"]?.let { put("settings", it) }
    }

    /** Removes a top-level section, e.g. to keep retention out of a backup. */
    fun withoutKey(text: String, key: String): String {
        val root = json.parseToJsonElement(text).jsonObject
        return JsonObject(root - key).toString()
    }

    fun hasKey(text: String, key: String): Boolean =
        json.parseToJsonElement(text).jsonObject.containsKey(key)

}
