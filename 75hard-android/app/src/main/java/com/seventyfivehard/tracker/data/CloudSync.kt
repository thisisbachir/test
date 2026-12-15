package com.seventyfivehard.tracker.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The two secrets made from your passphrase: one encrypts, the other proves it's you to the server. */
class SyncKeys(val encKey: ByteArray, val token: String)

/**
 * End-to-end encryption for cloud sync. Data is gzipped, then sealed with AES-256-GCM under a key
 * made from your passphrase (PBKDF2-SHA256). The server gets a separate token from the same
 * passphrase, so it can check it's you without being able to read anything.
 */
object SyncCrypto {
    private const val ITERATIONS = 310_000
    private val SALT = "baxmax-sync-v1".toByteArray()
    private val MAGIC = "BXS1".toByteArray()
    private val random = SecureRandom()

    /** Slow on purpose (about a second): run off the main thread, once per connect. */
    fun derive(passphrase: String): SyncKeys {
        val spec = PBEKeySpec(passphrase.trim().toCharArray(), SALT, ITERATIONS, 512)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.copyOfRange(32, 64))
        return SyncKeys(bytes.copyOfRange(0, 32), token)
    }

    fun encrypt(key: ByteArray, plain: ByteArray): ByteArray {
        val zipped = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(MAGIC)
        return MAGIC + iv + cipher.doFinal(zipped)
    }

    /** Throws [SyncException] if the passphrase is wrong or the file isn't ours. */
    fun decrypt(key: ByteArray, blob: ByteArray): ByteArray {
        if (blob.size < 32 || !blob.copyOfRange(0, 4).contentEquals(MAGIC)) throw SyncException("That isn't a BaxMax backup.")
        val zipped = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, blob.copyOfRange(4, 16)))
            cipher.updateAAD(MAGIC)
            cipher.doFinal(blob, 16, blob.size - 16)
        } catch (e: Exception) {
            throw SyncException("Can't open the cloud copy: wrong passphrase?")
        }
        return GZIPInputStream(ByteArrayInputStream(zipped)).use { it.readBytes() }
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

class SyncException(message: String, val status: Int = 0) : Exception(message)

@Serializable
data class SyncVersion(val rev: Int, val updated: Long, val size: Long)

@Serializable
data class SyncState(val rev: Int = 0, val updated: Long = 0, val size: Long = 0, val versions: List<SyncVersion> = emptyList())

/** Talks to api.php on your own site. */
class SyncApi(baseUrl: String, private val token: String, localTest: Boolean = false) {
    private val base = if (localTest) baseUrl.trimEnd('/') else normalizeUrl(baseUrl)
    private val json = Json { ignoreUnknownKeys = true }

    fun hello(): SyncState = state(call("hello", method = "POST"))
    fun meta(): SyncState = state(call("meta"))
    fun download(rev: Int? = null): ByteArray = call("get" + (rev?.let { "&rev=$it" } ?: ""))

    /** Uploads on top of [baseRev]. Throws [SyncException] with status 409 if the cloud moved on. */
    fun upload(baseRev: Int, blob: ByteArray): SyncState = state(call("put&base=$baseRev", method = "POST", body = blob))

    private fun state(bytes: ByteArray) = json.decodeFromString(SyncState.serializer(), bytes.decodeToString())

    private fun call(action: String, method: String = "GET", body: ByteArray? = null): ByteArray {
        val conn = URL("$base/api.php?a=$action").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.useCaches = false
            conn.setRequestProperty("X-BaxMax-Token", token)
            conn.setRequestProperty("User-Agent", "BaxMax")
            if (method == "POST") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/octet-stream")
                val data = body ?: ByteArray(0)
                conn.setFixedLengthStreamingMode(data.size)
                conn.outputStream.use { it.write(data) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn.inputStream.use { it.readBytes() }
            val err = conn.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
            val msg = Regex("\"error\"\\s*:\\s*\"([^\"]*)\"").find(err)?.groupValues?.get(1)
            throw SyncException(
                msg ?: when (code) {
                    404 -> "Nothing found at that address. Is api.php uploaded there?"
                    else -> "Server error $code."
                },
                code,
            )
        } catch (e: IOException) {
            throw SyncException("Can't reach ${URL(base).host}. Check the address and your connection.")
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** "baxmax.example.com/sync/" -> "https://baxmax.example.com/sync". Plain http is refused. */
        fun normalizeUrl(raw: String): String {
            var u = raw.trim().trimEnd('/')
            if (u.endsWith("/api.php")) u = u.removeSuffix("/api.php")
            if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
            return u.replaceFirst("http://", "https://")
        }
    }
}

/** What a sync should do, from what changed since the last one. */
enum class SyncAction { NOTHING, UPLOAD, DOWNLOAD, CONFLICT }

object CloudSync {
    /**
     * [lastHash] and [lastRev] are what this phone and the cloud agreed on at the last sync
     * (null and 0 before the first one).
     */
    fun decide(localHash: String, lastHash: String?, lastRev: Int, serverRev: Int): SyncAction {
        val localChanged = localHash != lastHash
        val serverChanged = serverRev != lastRev
        return when {
            serverRev == 0 -> SyncAction.UPLOAD
            !localChanged && !serverChanged -> SyncAction.NOTHING
            localChanged && !serverChanged -> SyncAction.UPLOAD
            !localChanged -> SyncAction.DOWNLOAD
            else -> SyncAction.CONFLICT
        }
    }

    /** The part of your data that goes to the cloud. Retention stays on the phone unless you include it. */
    fun outgoing(data: AppData, includeRetention: Boolean): AppData =
        if (includeRetention) data else data.copy(retention = RetentionData(periods = emptyList()))

    /** Cloud data to keep on this phone: your local retention log stays when it isn't synced. */
    fun incoming(remote: AppData, local: AppData, includeRetention: Boolean): AppData =
        if (includeRetention) remote else remote.copy(retention = local.retention)
}
