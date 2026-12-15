package com.seventyfivehard.tracker.data

import com.seventyfivehard.tracker.domain.Nutrition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Base64

/** One food the model saw, with its estimated amount and nutrition for that amount. */
data class ScannedItem(val name: String, val grams: Double, val total: Macros)

data class ScanResult(val items: List<ScannedItem>, val confidence: Double?, val note: String?)

class ScanException(message: String) : Exception(message)

/**
 * Meal estimates through OpenRouter (openrouter.ai), which forwards to the model you pick
 * (Gemini, Claude, Qwen, GPT and others) with one key. Only runs when you start a scan.
 * Calls block: run them off the main thread.
 */
object MealScan {
    const val ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"

    data class Preset(val id: String, val label: String, val note: String)

    /** Starting points; exact names change over time, so the model field stays editable. */
    val presets = listOf(
        Preset("qwen/qwen3-vl-235b-a22b-instruct", "Qwen3 VL", "Recommended: accurate, knows Chinese dishes, about \$0.001 a scan"),
        Preset("google/gemini-2.5-flash", "Gemini Flash", "Fast and cheap, good with food photos"),
        Preset("anthropic/claude-sonnet-4.5", "Claude Sonnet", "Careful estimates, costs more"),
        Preset("openai/gpt-4o-mini", "GPT-4o mini", "Cheap all-rounder"),
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val SYSTEM_PROMPT = """
        You estimate the nutrition of a meal from a photo and/or a description.
        List every component separately: each food, plus cooking oil, sauces, dressings and drinks you can see or that the dish normally contains.
        For each component estimate the grams actually on the plate, then calories, protein, carbohydrate and fat for that amount.
        Portions in photos are usually larger than they look; use the plate, bowl, chopsticks or hand for scale.
        Chinese and other Asian dishes are common: name them in English and add the Chinese name in brackets when you know it.
        If the image shows no food, return an empty list and say why in "note".
        Reply with JSON only, no other text, in exactly this shape:
        {"items":[{"name":"string","grams":0,"kcal":0,"protein_g":0,"carbs_g":0,"fat_g":0}],"confidence":0.0,"note":"string"}
        "confidence" is 0 to 1: how sure you are of the total calories.
    """.trimIndent()

    /** The request body sent to OpenRouter (OpenAI chat-completions format). */
    fun requestBody(model: String, hint: String, jpeg: ByteArray?): String = buildJsonObject {
        put("model", model)
        put("max_tokens", 2000)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "system")
                put("content", SYSTEM_PROMPT)
            }
            addJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    addJsonObject {
                        put("type", "text")
                        put("text", if (hint.isBlank()) "Estimate this meal." else "Estimate this meal. What I ate: $hint")
                    }
                    if (jpeg != null) {
                        addJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") { put("url", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg)) }
                        }
                    }
                }
            }
        }
    }.toString()

    private fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.let { p ->
        p.doubleOrNull ?: p.contentOrNull?.filter { it.isDigit() || it == '.' }?.toDoubleOrNull()
    }

    /** Pulls the meal JSON out of the model's reply (tolerating code fences or extra words) and sanity-checks every item. */
    fun parseReply(content: String): ScanResult {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) throw ScanException("The model didn't return an estimate. Try again or pick another model.")
        val obj = try {
            json.parseToJsonElement(content.substring(start, end + 1)).jsonObject
        } catch (e: Exception) {
            throw ScanException("The model's answer couldn't be read. Try again or pick another model.")
        }
        val items = (obj["items"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = o["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { return@mapNotNull null }
            val grams = o["grams"].num()?.takeIf { it > 0 } ?: return@mapNotNull null
            val raw = Macros(o["kcal"].num() ?: 0.0, o["protein_g"].num() ?: 0.0, o["carbs_g"].num() ?: 0.0, o["fat_g"].num() ?: 0.0)
            ScannedItem(name, grams, Nutrition.guard(raw, grams))
        }
        val confidence = obj["confidence"].num()?.coerceIn(0.0, 1.0)
        val note = (obj["note"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        return ScanResult(items, confidence, note)
    }

    /** Sends a request and returns the assistant's text, turning HTTP and network failures into plain messages. */
    private fun post(apiKey: String, body: String): String {
        if (apiKey.isBlank()) throw ScanException("Add your OpenRouter key first (Food → Settings).")
        val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 120_000
            doOutput = true
            setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-Title", "BaxMax")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw ScanException(httpError(code, text))
            val reply = json.parseToJsonElement(text).jsonObject
            reply["error"]?.let { throw ScanException(httpError(code, text)) }
            val message = reply["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
            return message?.get("content")?.let { c ->
                when (c) {
                    is JsonPrimitive -> c.contentOrNull
                    // Some providers return a list of content parts.
                    is JsonArray -> c.joinToString("") { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty() }
                    else -> null
                }
            } ?: throw ScanException("The model returned an empty answer. Try again or pick another model.")
        } catch (e: UnknownHostException) {
            throw ScanException("Couldn't reach openrouter.ai. Check your connection; from mainland China you may need a VPN.")
        } catch (e: SocketTimeoutException) {
            throw ScanException("OpenRouter took too long to answer. Try again, or pick a faster model.")
        } catch (e: IOException) {
            throw ScanException("Network error: ${e.message ?: "connection failed"}. From mainland China you may need a VPN.")
        } finally {
            conn.disconnect()
        }
    }

    fun httpError(code: Int, body: String): String {
        val detail = try {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        } catch (e: Exception) {
            null
        }
        val why = when (code) {
            401 -> "OpenRouter didn't accept the key. Check it in Food → Settings."
            402 -> "Your OpenRouter account is out of credit."
            404 -> "OpenRouter doesn't know that model name. Check it on openrouter.ai/models."
            408, 504 -> "The model took too long to answer. Try again."
            429 -> "Too many requests right now. Wait a moment and try again."
            in 500..599 -> "OpenRouter or the model's provider had a problem. Try again or pick another model."
            else -> "OpenRouter refused the request (error $code)."
        }
        return if (detail.isNullOrBlank()) why else "$why\n\nOpenRouter said: $detail"
    }

    /** Estimates a meal from a JPEG and/or a description. */
    fun scan(apiKey: String, model: String, hint: String, jpeg: ByteArray?): ScanResult {
        if (jpeg == null && hint.isBlank()) throw ScanException("Take a photo or describe what you ate.")
        return parseReply(post(apiKey, requestBody(model, hint, jpeg)))
    }

    /** A text conversation (the AI coach). [messages]: role to text, oldest first. */
    fun chat(apiKey: String, model: String, system: String, messages: List<Pair<String, String>>, maxTokens: Int = 900): String {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            put("temperature", 0.4)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                messages.forEach { (role, text) -> addJsonObject { put("role", role); put("content", text) } }
            }
        }.toString()
        return post(apiKey, body).trim()
    }

    /** A tiny request that checks the key and the model name. Returns the model's reply. */
    fun test(apiKey: String, model: String): String {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", 50)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", "Reply with the single word OK.")
                }
            }
        }.toString()
        return post(apiKey, body).trim().take(80)
    }
}
