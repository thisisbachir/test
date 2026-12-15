package com.seventyfivehard.tracker.data

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLSocketFactory

class MailException(message: String, val badLogin: Boolean = false) : Exception(message)

/**
 * A tiny read-only IMAP client: log in, open the inbox read-only (EXAMINE, so nothing is marked
 * read), list recent messages and read them. Enough to find report links; nothing is ever changed.
 */
class ImapClient(
    private val host: String,
    private val port: Int = 993,
    private val connect: (String, Int) -> Socket = { h, p ->
        (SSLSocketFactory.getDefault().createSocket() as Socket).apply {
            connect(InetSocketAddress(h, p), 15_000)
            soTimeout = 30_000
        }
    },
) : AutoCloseable {
    private lateinit var socket: Socket
    private lateinit var input: InputStream
    private lateinit var output: OutputStream
    private var tag = 0

    fun open() {
        try {
            socket = connect(host, port)
            input = BufferedInputStream(socket.getInputStream())
            output = socket.getOutputStream()
        } catch (e: IOException) {
            throw MailException("Can't reach $host. Check your connection.")
        }
        val greeting = readLine()
        if (!greeting.startsWith("* OK")) throw MailException("The mail server said: ${greeting.take(80)}")
    }

    fun login(user: String, password: String) {
        val r = command("LOGIN ${quote(user)} ${quote(password)}")
        if (!r.ok) throw MailException("The mail server refused the login. Check the address and the authorization code.", badLogin = true)
    }

    /** Opens a mailbox read-only. Returns its UIDVALIDITY (changes if the server renumbers messages). */
    fun examine(mailbox: String = "INBOX"): Long {
        val r = command("EXAMINE ${quote(mailbox)}")
        if (!r.ok) throw MailException("Can't open the inbox.")
        return r.lines.firstNotNullOfOrNull { Regex("UIDVALIDITY (\\d+)").find(it)?.groupValues?.get(1)?.toLong() } ?: 0L
    }

    /** UIDs of messages that arrived on or after [since], oldest first. */
    fun searchSince(since: LocalDate): List<Long> {
        val date = since.format(DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.ENGLISH))
        val r = command("UID SEARCH SINCE $date")
        if (!r.ok) throw MailException("The mail server couldn't search the inbox.")
        return r.lines.filter { it.startsWith("* SEARCH") }
            .flatMap { it.removePrefix("* SEARCH").trim().split(' ') }
            .mapNotNull { it.toLongOrNull() }.sorted()
    }

    /** The From header of each message, read without opening the message. */
    fun fromHeaders(uids: List<Long>): Map<Long, String> = uids.chunked(100).flatMap { chunk ->
        val r = command("UID FETCH ${chunk.joinToString(",")} (UID BODY.PEEK[HEADER.FIELDS (FROM)])")
        if (!r.ok) return@flatMap emptyList()
        r.literalAt.zip(r.literals).mapNotNull { (at, bytes) ->
            // Servers put UID before or after the header literal.
            val uid = listOfNotNull(r.lines.getOrNull(at), r.lines.getOrNull(at + 1))
                .firstNotNullOfOrNull { Regex("UID (\\d+)").find(it)?.groupValues?.get(1)?.toLong() }
            uid?.let { it to bytes.toString(Charsets.UTF_8) }
        }
    }.toMap()

    /** The first [maxBytes] of a message, raw, without marking it read. */
    fun fetch(uid: Long, maxBytes: Int = 300_000): ByteArray? {
        val r = command("UID FETCH $uid BODY.PEEK[]<0.$maxBytes>")
        if (!r.ok) return null
        return r.literals.firstOrNull()
    }

    override fun close() {
        try {
            if (::output.isInitialized) command("LOGOUT")
        } catch (_: Exception) {
        }
        try {
            if (::socket.isInitialized) socket.close()
        } catch (_: Exception) {
        }
    }

    /** [literalAt]: index in [lines] of the line each literal followed. */
    private class Response(val ok: Boolean, val lines: List<String>, val literals: List<ByteArray>, val literalAt: List<Int>)

    private fun command(cmd: String): Response {
        val t = "a${++tag}"
        output.write("$t $cmd\r\n".toByteArray())
        output.flush()
        val lines = mutableListOf<String>()
        val literals = mutableListOf<ByteArray>()
        val literalAt = mutableListOf<Int>()
        while (true) {
            val line = readLine()
            val lit = Regex("\\{(\\d+)\\}$").find(line)?.groupValues?.get(1)?.toInt()
            if (lit != null) {
                literalAt += lines.size
                lines += line
                literals += readBytes(lit)
                continue
            }
            if (line.startsWith("$t ")) {
                return Response(line.substring(t.length + 1).startsWith("OK"), lines, literals, literalAt)
            }
            lines += line
        }
    }

    private fun readLine(): String {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) throw MailException("The mail server closed the connection.")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString(Charsets.UTF_8.name())
    }

    private fun readBytes(n: Int): ByteArray {
        val out = ByteArray(n)
        var read = 0
        while (read < n) {
            val k = input.read(out, read, n - read)
            if (k == -1) throw MailException("The mail server closed the connection.")
            read += k
        }
        return out
    }

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

/** Finds body scan report links in your email. */
object ReportMail {
    /** Mail servers for common addresses; anything else uses imap.<domain>. */
    fun imapHost(email: String): String = when (val domain = email.substringAfter('@').lowercase().trim()) {
        "qq.com", "foxmail.com", "vip.qq.com" -> "imap.qq.com"
        "163.com" -> "imap.163.com"
        "126.com" -> "imap.126.com"
        "gmail.com", "googlemail.com" -> "imap.gmail.com"
        "outlook.com", "hotmail.com", "live.com" -> "outlook.office365.com"
        "icloud.com", "me.com" -> "imap.mail.me.com"
        else -> "imap.$domain"
    }

    /**
     * Report links in a raw email, decoded from quoted-printable or base64 and HTML escapes.
     * Each distinct report id once.
     */
    fun linksIn(raw: ByteArray): List<Youjiu.Link> {
        val text = raw.toString(Charsets.ISO_8859_1)
        val pieces = mutableListOf(text, decodeQuotedPrintable(text))
        // Base64 parts: decode any long base64 block and look inside too.
        Regex("(?m)^([A-Za-z0-9+/=]{60,}\\r?\\n)+").findAll(text).forEach { m ->
            try {
                pieces += String(Base64.getMimeDecoder().decode(m.value), Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
        return pieces.flatMap { p ->
            val clean = p.replace("&amp;", "&").replace("&#38;", "&").replace("&#x26;", "&")
            Regex("https?://[A-Za-z0-9.-]*youjiuhealth\\.com/[^\\s\"'<>()\\[\\]]+").findAll(clean).mapNotNull { Youjiu.parseLink(it.value) }.toList()
        }.distinctBy { it.id }
    }

    private fun decodeQuotedPrintable(s: String): String {
        val joined = s.replace(Regex("=\\r?\\n"), "")
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < joined.length) {
            val c = joined[i]
            if (c == '=' && i + 2 < joined.length && joined[i + 1].isHex() && joined[i + 2].isHex()) {
                out.write(joined.substring(i + 1, i + 3).toInt(16))
                i += 3
            } else {
                out.write(c.code and 0xFF)
                i++
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun Char.isHex() = this in '0'..'9' || this in 'A'..'F' || this in 'a'..'f'

    /** Who sends the reports. Only their emails are opened; for others only the From line is read. */
    val SENDERS = listOf("youjoyhealth.com", "youjiuhealth.com")

    data class Found(val links: List<Youjiu.Link>, val uidValidity: Long, val lastUid: Long)

    /**
     * Report links in mail that arrived since [since] and after [afterUid] (when [uidValidity]
     * still matches), newest first, reading at most [maxMessages] messages.
     */
    fun check(client: ImapClient, email: String, code: String, since: LocalDate, uidValidity: Long, afterUid: Long, maxMessages: Int = 40): Found {
        client.open()
        client.login(email, code)
        val validity = client.examine()
        val floor = if (validity == uidValidity) afterUid else 0L
        val uids = client.searchSince(since).filter { it > floor }
        val from = client.fromHeaders(uids.takeLast(500))
        val reports = uids.filter { uid -> from[uid]?.lowercase()?.let { f -> SENDERS.any { it in f } } == true }
        val links = reports.takeLast(maxMessages).reversed().flatMap { uid -> client.fetch(uid)?.let(::linksIn).orEmpty() }
        return Found(links.distinctBy { it.id }, validity, maxOf(floor, uids.maxOrNull() ?: floor))
    }
}
