package com.seventyfivehard.tracker.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder

class YoujiuException(message: String) : Exception(message)

/**
 * Body scan reports from Youjiu (the "fit-butler" scanner whose reports arrive by email).
 * The app reads the report link you share or paste, asks Youjiu's server for it in English,
 * and keeps only the measurements. The link's token is used for that one request and not stored.
 */
object Youjiu {
    data class Link(val host: String, val id: Long, val token: String, val type: String)

    private val json = Json { ignoreUnknownKeys = true }

    /** Finds a report link in any text (an email, a share), or null. */
    fun parseLink(text: String): Link? {
        // Stop at spaces, quotes and brackets: links often sit inside (markdown) or <a href="...">.
        val raw = Regex("https?://[A-Za-z0-9.-]*youjiuhealth\\.com/[^\\s\"'<>()\\[\\]]+").findAll(text)
            .map { it.value.trimEnd('.', ',', ';') }
            .firstOrNull { it.contains("id=") && it.contains("token=") } ?: return null
        val host = try { URI(raw.substringBefore('#').substringBefore('?')).host } catch (e: Exception) { null } ?: return null
        // The parameters sit after the # (a single-page app), sometimes also before it.
        val query = raw.substringAfter('?', "").replace('#', '&')
        val params = query.split('&').mapNotNull { p ->
            val k = p.substringBefore('=', "")
            if (k.isBlank()) null else k to URLDecoder.decode(p.substringAfter('='), "UTF-8")
        }.toMap()
        val id = params["id"]?.trim()?.toLongOrNull() ?: return null
        val token = params["token"]?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return Link(host, id, token, params["type"] ?: "u-plus")
    }

    /** Downloads the report in English. Call off the main thread. */
    fun fetch(link: Link): String {
        val api = if (link.type in setOf("u-plus", "xone-max", "biacn")) "u-api" else "api"
        val url = URL("https://${link.host}/$api/report/${link.id}?encoded=1&weight_unit=kg&length_unit=cm&timezone=&agent_id=1")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Authorization", link.token)
            conn.setRequestProperty("Accept-Language", "en")
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (code == 401 || code == 403) throw YoujiuException("That report link has expired. Open the newest email and share its link again.")
            if (code !in 200..299) throw YoujiuException("Youjiu's server answered $code. Try again later.")
            return body
        } catch (e: IOException) {
            throw YoujiuException("Can't reach Youjiu. Check your connection.")
        } finally {
            conn.disconnect()
        }
    }

    /**
     * The scan in a report, plus the earlier scans the report includes for its trend charts.
     * Oldest first.
     */
    fun parse(text: String): List<BodyScan> {
        val root = try { json.parseToJsonElement(text).jsonObject } catch (e: Exception) { throw YoujiuException("That doesn't look like a body scan report.") }
        val code = root["code"]?.jsonPrimitive?.intOrNull
        if (code != null && code != 0) {
            throw YoujiuException(root["message"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: "Youjiu couldn't find that report.")
        }
        val r = root["result"]?.obj ?: throw YoujiuException("That doesn't look like a body scan report.")
        val m = r["measurement"]?.obj ?: throw YoujiuException("That report has no measurement.")
        val id = m["id"].long ?: throw YoujiuException("That report has no measurement.")
        val time = m["start_time"].str ?: m["created_at"].str ?: throw YoujiuException("That report has no date.")
        val current = composition(id, time, r["Composition"]?.obj ?: JsonObject(emptyMap())).copy(
            score = r["measurement"]?.obj?.get("score_constitute")?.obj?.get("score").int,
            girth = girth(r["Girth"]?.obj?.get("girth_dis")?.obj ?: r["Girth"]?.obj?.get("girth")?.obj),
            posture = posture(r["Posture"]?.obj?.get("items")?.obj),
        )
        val trend = (r["MeasTrend"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val tid = o["id"].long ?: return@mapNotNull null
            if (tid == id) return@mapNotNull null
            val t = o["start_time"].str ?: return@mapNotNull null
            val detail = o["detail"]?.obj
            if (detail != null) composition(tid, t, detail).let { s ->
                // Trend details leave out some headline numbers; the summary has them.
                s.copy(
                    weight = s.weight ?: o["weight"].dbl,
                    bodyFatPct = s.bodyFatPct ?: o["pbf"].dbl,
                    skeletalMuscleKg = s.skeletalMuscleKg ?: o["smm"].dbl,
                    bodyAge = s.bodyAge ?: o["body_age"].dbl,
                )
            } else BodyScan(tid, t, weight = o["weight"].dbl, bodyFatPct = o["pbf"].dbl, fatKg = o["fat"].dbl,
                skeletalMuscleKg = o["smm"].dbl, waterKg = o["tbw"].dbl, bodyAge = o["body_age"].dbl)
        }
        return (trend + current).sortedBy { it.time }
    }

    /** New scans added, existing ones updated (a full report beats a trend entry). */
    fun merge(existing: List<BodyScan>, incoming: List<BodyScan>): List<BodyScan> {
        val byId = existing.associateBy { it.id }.toMutableMap()
        incoming.forEach { s ->
            val old = byId[s.id]
            byId[s.id] = if (old == null) s else s.copy(
                posture = s.posture.ifEmpty { old.posture },
                girth = s.girth.ifEmpty { old.girth },
                score = s.score ?: old.score,
            )
        }
        return byId.values.sortedBy { it.time }
    }

    private fun composition(id: Long, time: String, c: JsonObject): BodyScan {
        fun v(key: String) = c[key]?.obj?.get("value").dbl
        val ranges = mapOf(
            "weight" to "weight", "bodyFatPct" to "pbf", "fatKg" to "fat", "skeletalMuscleKg" to "smm", "muscleKg" to "muscle",
            "leanMassKg" to "ffm", "waterKg" to "tbw", "proteinKg" to "protein", "mineralKg" to "mineral", "bmr" to "bmr",
            "visceralFat" to "vfi", "bmi" to "bmi", "waistHipRatio" to "whfr",
        ).mapNotNull { (name, key) -> range(c[key]?.obj?.get("prv"))?.let { name to it } }.toMap()
        return BodyScan(
            id = id, time = time,
            weight = v("weight"), bodyFatPct = v("pbf"), fatKg = v("fat") ?: v("bfm"), skeletalMuscleKg = v("smm"),
            muscleKg = v("muscle"), leanMassKg = v("ffm"), waterKg = v("tbw"), proteinKg = v("protein"), mineralKg = v("mineral"),
            bmr = v("bmr")?.toInt(), visceralFat = v("vfi")?.toInt(), bmi = v("bmi"), bodyAge = v("body_age"), waistHipRatio = v("whfr"),
            ranges = ranges,
            segMuscle = segments(c["segmental_muscle"]?.obj),
            segFat = segments(c["segmental_fat"]?.obj),
        )
    }

    private fun segments(o: JsonObject?): Map<String, Double> =
        listOf("la", "ra", "tr", "ll", "rl").mapNotNull { k -> o?.get(k)?.obj?.get("value").dbl?.takeIf { it > 0 }?.let { k to it } }.toMap()

    private fun girth(o: JsonObject?): Map<String, Double> =
        listOf("chest", "waist", "hip", "shoulder", "la", "ra", "lt", "rt").mapNotNull { k -> o?.get(k).dbl?.takeIf { it > 0 }?.let { k to it } }.toMap()

    private fun posture(items: JsonObject?): List<PostureFinding> = items.orEmpty().mapNotNull { (key, e) ->
        val o = e.obj ?: return@mapNotNull null
        val d = o["describe"]?.obj
        PostureFinding(
            key = key,
            name = o["name"].str ?: d?.get("name").str ?: return@mapNotNull null,
            grade = o["grade"].int ?: 0,
            gradeName = o["grade_name"].str.orEmpty(),
            value = o["value"].dbl,
            unit = o["unit"].str.orEmpty(),
            reason = d?.get("reason").str.orEmpty(),
            discomfort = d?.get("discomfort").str.orEmpty(),
            advice = d?.get("suggest").str.orEmpty(), // the *_children texts are written for parents; not used
        )
    }.sortedByDescending { it.grade }

    private fun range(e: JsonElement?): ScanRange? {
        val a = (e as? JsonArray) ?: return null
        val lo = a.getOrNull(0).dbl ?: return null
        val hi = a.getOrNull(1).dbl ?: return null
        return if (hi > lo) ScanRange(lo, hi) else null
    }

    private val JsonElement?.obj: JsonObject? get() = this as? JsonObject
    private val JsonElement?.prim: JsonPrimitive? get() = this as? JsonPrimitive
    private val JsonElement?.dbl: Double? get() = prim?.doubleOrNull
    private val JsonElement?.int: Int? get() = prim?.intOrNull ?: prim?.doubleOrNull?.toInt()
    private val JsonElement?.long: Long? get() = prim?.longOrNull
    private val JsonElement?.str: String? get() = prim?.takeIf { it.isString }?.content
}
