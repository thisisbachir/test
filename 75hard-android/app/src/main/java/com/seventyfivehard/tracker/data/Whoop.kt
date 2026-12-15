package com.seventyfivehard.tracker.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.math.roundToInt

class WhoopException(message: String, val unauthorized: Boolean = false) : Exception(message)

data class WhoopTokens(val access: String, val refresh: String?, val expiresAt: Long)

/**
 * WHOOP Developer Platform, API v2 (developer.whoop.com). Your own WHOOP developer app
 * (Client ID and Secret) signs you in once; BaxMax then reads recovery, sleep, strain and
 * workouts. Calls block: run them off the main thread.
 */
object Whoop {
    const val AUTH_URL = "https://api.prod.whoop.com/oauth/oauth2/auth"
    const val TOKEN_URL = "https://api.prod.whoop.com/oauth/oauth2/token"
    const val API = "https://api.prod.whoop.com/developer"
    const val REDIRECT_URI = "baxmax://whoop/callback"
    const val DASHBOARD = "https://developer-dashboard.whoop.com"
    /** offline gives a refresh token, so you sign in once. */
    const val SCOPES = "offline read:recovery read:cycles read:sleep read:workout"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** WHOOP wants an 8-character state; it protects the sign-in from forged redirects. */
    fun newState(): String {
        val chars = ('a'..'z') + ('A'..'Z') + ('0'..'9')
        val rnd = java.security.SecureRandom()
        return (1..8).map { chars[rnd.nextInt(chars.size)] }.joinToString("")
    }

    fun authUrl(clientId: String, state: String): String =
        "$AUTH_URL?response_type=code&client_id=${enc(clientId)}&redirect_uri=${enc(REDIRECT_URI)}&scope=${enc(SCOPES)}&state=${enc(state)}"

    // ------------------------------------------------------------ HTTP

    private fun request(method: String, url: String, bearer: String? = null, form: Map<String, String>? = null): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            bearer?.let { setRequestProperty("Authorization", "Bearer $it") }
            setRequestProperty("Accept", "application/json")
            if (form != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
        }
        try {
            form?.let { f -> conn.outputStream.use { it.write(f.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }.toByteArray()) } }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                code in 200..299 -> return body
                code == 400 && url == TOKEN_URL -> throw WhoopException("WHOOP refused the sign-in. Check the Client ID, Secret and that the redirect URI is $REDIRECT_URI.", unauthorized = true)
                code == 401 -> throw WhoopException("WHOOP needs you to sign in again.", unauthorized = true)
                code == 429 -> throw WhoopException("WHOOP is limiting requests right now. Try again in a minute.")
                else -> throw WhoopException("WHOOP answered with error $code.")
            }
        } catch (e: UnknownHostException) {
            throw WhoopException("Couldn't reach WHOOP. Check your connection.")
        } catch (e: SocketTimeoutException) {
            throw WhoopException("WHOOP took too long to answer. Try again.")
        } catch (e: IOException) {
            throw WhoopException("Network error: ${e.message ?: "connection failed"}")
        } finally {
            conn.disconnect()
        }
    }

    fun parseTokens(body: String, now: Long): WhoopTokens {
        val o = json.parseToJsonElement(body).jsonObject
        val access = o["access_token"].str() ?: throw WhoopException("WHOOP sent no access token.")
        val expires = o["expires_in"].num()?.toLong() ?: 3600
        // Refresh a minute early so a request never goes out with a token about to expire.
        return WhoopTokens(access, o["refresh_token"].str(), now + (expires - 60) * 1000)
    }

    fun exchangeCode(clientId: String, secret: String, code: String, now: Long): WhoopTokens = parseTokens(
        request("POST", TOKEN_URL, form = mapOf(
            "grant_type" to "authorization_code", "code" to code, "client_id" to clientId,
            "client_secret" to secret, "redirect_uri" to REDIRECT_URI,
        )),
        now,
    )

    /** WHOOP rotates refresh tokens: the old one stops working, so always keep the new one. */
    fun refresh(clientId: String, secret: String, refreshToken: String, now: Long): WhoopTokens = parseTokens(
        request("POST", TOKEN_URL, form = mapOf(
            "grant_type" to "refresh_token", "refresh_token" to refreshToken, "client_id" to clientId,
            "client_secret" to secret, "scope" to "offline",
        )),
        now,
    )

    fun revoke(access: String) {
        request("DELETE", "$API/v2/user/access", bearer = access)
    }

    /** Every record of a collection since [since], following next_token (at most [maxPages] pages of 25). */
    private fun collection(access: String, path: String, since: OffsetDateTime, maxPages: Int = 6): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var next: String? = null
        repeat(maxPages) {
            val url = "$API$path?limit=25&start=${enc(since.toString())}" + (next?.let { "&nextToken=${enc(it)}" } ?: "")
            val page = json.parseToJsonElement(request("GET", url, bearer = access)).jsonObject
            (page["records"] as? JsonArray)?.forEach { (it as? JsonObject)?.let(out::add) }
            next = page["next_token"].str()
            if (next == null) return out
        }
        return out
    }

    data class Fetched(val sleeps: List<JsonObject>, val recoveries: List<JsonObject>, val cycles: List<JsonObject>, val workouts: List<JsonObject>)

    fun fetch(access: String, since: OffsetDateTime) = Fetched(
        sleeps = collection(access, "/v2/activity/sleep", since),
        recoveries = collection(access, "/v2/recovery", since),
        cycles = collection(access, "/v2/cycle", since),
        workouts = collection(access, "/v2/activity/workout", since),
    )

    // ------------------------------------------------------------ parsing

    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject

    /** Local date of a WHOOP timestamp, using the record's own timezone offset. */
    fun localDate(iso: String, offset: String?): LocalDate {
        val t = OffsetDateTime.parse(iso)
        val zone = offset?.let { runCatching { ZoneOffset.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        return t.atZoneSameInstant(zone).toLocalDate()
    }

    private fun localTime(iso: String, offset: String?): String {
        val zone = offset?.let { runCatching { ZoneOffset.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        return OffsetDateTime.parse(iso).atZoneSameInstant(zone).toLocalDateTime().toString()
    }

    private fun scored(o: JsonObject) = o["score_state"].str() == "SCORED"

    /** Turns WHOOP records into days and merges them over [existing] (newer values win). */
    fun merge(existing: Map<String, WhoopDay>, f: Fetched): Map<String, WhoopDay> {
        val days = existing.toMutableMap()
        fun update(date: LocalDate, t: (WhoopDay) -> WhoopDay) {
            val k = date.toString()
            days[k] = t(days[k] ?: WhoopDay())
        }
        // Sleep, by the day you woke up. Recovery belongs to the same sleep.
        val wakeDay = mutableMapOf<String, LocalDate>()
        f.sleeps.forEach { s ->
            val end = s["end"].str() ?: return@forEach
            val day = localDate(end, s["timezone_offset"].str())
            s["id"].str()?.let { wakeDay[it] = day }
            if (s["nap"].let { (it as? JsonPrimitive)?.booleanOrNull } == true || !scored(s)) return@forEach
            val score = s["score"].obj() ?: return@forEach
            val stages = score["stage_summary"].obj()
            val inBed = stages?.get("total_in_bed_time_milli").num()
            val awake = stages?.get("total_awake_time_milli").num() ?: 0.0
            update(day) { d ->
                d.copy(
                    sleepHours = inBed?.let { ((it - awake) / 3_600_000.0 * 10).roundToInt() / 10.0 } ?: d.sleepHours,
                    sleepPerformance = score["sleep_performance_percentage"].num()?.roundToInt() ?: d.sleepPerformance,
                )
            }
        }
        f.recoveries.forEach { r ->
            if (!scored(r)) return@forEach
            val score = r["score"].obj() ?: return@forEach
            val day = r["sleep_id"].str()?.let { wakeDay[it] }
                ?: r["created_at"].str()?.let { localDate(it, null) } ?: return@forEach
            update(day) { d ->
                d.copy(
                    recovery = score["recovery_score"].num()?.roundToInt() ?: d.recovery,
                    hrv = score["hrv_rmssd_milli"].num()?.let { (it * 10).roundToInt() / 10.0 } ?: d.hrv,
                    restingHr = score["resting_heart_rate"].num()?.roundToInt() ?: d.restingHr,
                )
            }
        }
        // Strain and energy, by the day the cycle started.
        f.cycles.forEach { c ->
            if (!scored(c)) return@forEach
            val start = c["start"].str() ?: return@forEach
            val score = c["score"].obj() ?: return@forEach
            update(localDate(start, c["timezone_offset"].str())) { d ->
                d.copy(strain = score["strain"].num()?.let { (it * 10).roundToInt() / 10.0 } ?: d.strain,
                    kcal = score["kilojoule"].num()?.let { (it / 4.184).roundToInt() } ?: d.kcal)
            }
        }
        f.workouts.forEach { w ->
            val id = w["id"].str() ?: return@forEach
            val start = w["start"].str() ?: return@forEach
            val end = w["end"].str()
            val offset = w["timezone_offset"].str()
            val score = w["score"].obj()
            val minutes = end?.let { java.time.Duration.between(OffsetDateTime.parse(start), OffsetDateTime.parse(it)).toMinutes().toInt() } ?: 0
            val workout = WhoopWorkout(
                id = id,
                sport = w["sport_name"].str() ?: "activity",
                start = localTime(start, offset),
                minutes = minutes,
                strain = score?.get("strain").num()?.let { (it * 10).roundToInt() / 10.0 },
                kcal = score?.get("kilojoule").num()?.let { (it / 4.184).roundToInt() },
                avgHr = score?.get("average_heart_rate").num()?.roundToInt(),
            )
            update(localDate(start, offset)) { d -> d.copy(workouts = d.workouts.filterNot { it.id == id } + workout) }
        }
        return days
    }

    /** WHOOP calls it soccer; you call it football. */
    fun isFootball(sport: String) = sport.lowercase().let { it.contains("soccer") || it == "football" || it.contains("futsal") }

    enum class Zone(val label: String) { GREEN("Green"), YELLOW("Yellow"), RED("Red") }

    /** WHOOP's recovery zones: 67-100 green, 34-66 yellow, 0-33 red. */
    fun zone(recovery: Int): Zone = when {
        recovery >= 67 -> Zone.GREEN
        recovery >= 34 -> Zone.YELLOW
        else -> Zone.RED
    }
}
