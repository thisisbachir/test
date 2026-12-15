package com.seventyfivehard.tracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.time.LocalDate
import java.util.Base64
import kotlin.concurrent.thread

private const val LINK = "https://mini-fit-butler-client.youjiuhealth.com/index.html#/subPack/report/body-resume/body-resume?type=u-plus&id=4242&token=youjiu.4242.1.abc&lang=zh&weight_type=kg"

private fun qpEmail(): String = "From: =?utf-8?B?5pyJ5LmF?= <service@youjoyhealth.com>\r\nSubject: Your body report\r\nContent-Type: text/html; charset=utf-8\r\n" +
    "Content-Transfer-Encoding: quoted-printable\r\n\r\n<a href=3D\"https://mini-fit-butler-client.youjiuhealth.com/index.html#/sub=\r\n" +
    "Pack/report/body-resume/body-resume?type=3Du-plus&amp;id=3D4242&amp;token=3Dyoujiu.4242.1.abc\">View</a>\r\n"

private fun base64Email(id: Int): String {
    val body = Base64.getMimeEncoder().encodeToString("<p>报告 <a href=\"${LINK.replace("4242", "$id")}\">查看</a></p>".toByteArray())
    return "From: service@youjoyhealth.com\r\nContent-Transfer-Encoding: base64\r\n\r\n$body\r\n"
}

/** The report email's own layout: a markdown-style link, then a login link without a report. */
private fun markdownEmail(): String = "From: service@youjoyhealth.com\r\nContent-Type: text/plain; charset=utf-8\r\n\r\n" +
    "尊敬的客户，您好！\r\n\r\n您有一份新的体测报告。\r\n\r\n报告地址： [查看报告](https://mini-fit-butler-client.youjiuhealth.com/index.html#/subPack/report/body-resume/body-resume?type=u-plus&id=5150&token=youjiu.5150.1.def)\r\n\r\n" +
    "若要查看更多历史数据： [查看历史数据](https://healthmanage-g.youjiuhealth.com/user/login?lang=zh&agent=1)\r\n"

class ReportMailTest {
    @Test fun theReportEmailLayout() {
        val links = ReportMail.linksIn(markdownEmail().toByteArray(Charsets.UTF_8))
        assertEquals(listOf(5150L), links.map { it.id })
        assertEquals("youjiu.5150.1.def", links.single().token) // no ")" from the markdown
        assertEquals(5150L, Youjiu.parseLink("[查看报告](https://mini-fit-butler-client.youjiuhealth.com/index.html#/x?id=5150&token=t1)")!!.id)
        assertEquals("t1", Youjiu.parseLink("[查看报告](https://mini-fit-butler-client.youjiuhealth.com/index.html#/x?id=5150&token=t1)")!!.token)
    }

    @Test fun findsLinksInEveryEncoding() {
        assertEquals(listOf(4242L), ReportMail.linksIn(qpEmail().toByteArray()).map { it.id })
        assertEquals("youjiu.4242.1.abc", ReportMail.linksIn(qpEmail().toByteArray()).single().token)
        assertEquals(listOf(4343L), ReportMail.linksIn(base64Email(4343).toByteArray()).map { it.id })
        assertEquals(listOf(4242L), ReportMail.linksIn("Plain text $LINK and again $LINK".toByteArray()).map { it.id })
        assertTrue(ReportMail.linksIn("Hello, no links here https://example.com".toByteArray()).isEmpty())
    }

    @Test fun hosts() {
        assertEquals("imap.qq.com", ReportMail.imapHost("someone@qq.com"))
        assertEquals("imap.gmail.com", ReportMail.imapHost("a@gmail.com"))
        assertEquals("imap.example.org", ReportMail.imapHost("a@example.org"))
    }

    /** A fake IMAP server: 3 messages, two with reports. Records every command. */
    private fun fakeServer(password: String, commands: MutableList<String>): ServerSocket {
        val server = ServerSocket(0)
        val messages = mapOf(
            101L to qpEmail(),
            102L to "From: friend@example.com\r\nSubject: look\r\n\r\nPrivate note with a report link $LINK\r\n",
            103L to base64Email(4343),
        )
        thread(isDaemon = true) {
            server.accept().use { s ->
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                val w = s.getOutputStream()
                fun send(x: String) { w.write(x.toByteArray(Charsets.UTF_8)); w.flush() }
                send("* OK IMAP ready\r\n")
                while (true) {
                    val line = r.readLine() ?: break
                    commands += line
                    val (tag, cmd) = line.split(' ', limit = 2)
                    when {
                        cmd.startsWith("LOGIN") -> send(if (cmd.contains("\"$password\"")) "$tag OK LOGIN done\r\n" else "$tag NO login failed\r\n")
                        cmd.startsWith("EXAMINE") -> send("* 3 EXISTS\r\n* OK [UIDVALIDITY 7] ok\r\n$tag OK [READ-ONLY] EXAMINE done\r\n")
                        cmd.startsWith("UID SEARCH") -> send("* SEARCH 101 102 103\r\n$tag OK SEARCH done\r\n")
                        cmd.startsWith("UID FETCH") && cmd.contains("HEADER.FIELDS (FROM)") -> {
                            cmd.split(' ')[2].split(',').map { it.toLong() }.forEachIndexed { i, uid ->
                                val h = (messages.getValue(uid).lines().first { it.startsWith("From:") } + "\r\n\r\n").toByteArray(Charsets.UTF_8)
                                // Some servers send UID before the literal, some after.
                                if (i % 2 == 0) { send("* ${i + 1} FETCH (UID $uid BODY[HEADER.FIELDS (FROM)] {${h.size}}\r\n"); w.write(h); send(")\r\n") }
                                else { send("* ${i + 1} FETCH (BODY[HEADER.FIELDS (FROM)] {${h.size}}\r\n"); w.write(h); send(" UID $uid)\r\n") }
                            }
                            send("$tag OK FETCH done\r\n")
                        }
                        cmd.startsWith("UID FETCH") -> {
                            val uid = cmd.split(' ')[2].toLong()
                            val m = messages.getValue(uid).toByteArray(Charsets.UTF_8)
                            send("* 1 FETCH (UID $uid BODY[]<0> {${m.size}}\r\n")
                            w.write(m); send(")\r\n$tag OK FETCH done\r\n")
                        }
                        cmd.startsWith("LOGOUT") -> { send("* BYE\r\n$tag OK bye\r\n"); break }
                        else -> send("$tag BAD unknown\r\n")
                    }
                }
            }
        }
        return server
    }

    private fun client(port: Int) = ImapClient("127.0.0.1", port) { h, p -> Socket(h, p) }

    @Test fun readsTheInboxWithoutChangingIt() {
        val commands = mutableListOf<String>()
        val server = fakeServer("app-code", commands)
        val found = client(server.localPort).use { c ->
            ReportMail.check(c, "me@qq.com", "app-code", LocalDate.of(2026, 9, 1), uidValidity = 0, afterUid = 0)
        }
        assertEquals(listOf(4343L, 4242L), found.links.map { it.id }) // newest first
        assertEquals(7L, found.uidValidity)
        assertEquals(103L, found.lastUid)
        assertTrue(commands.any { it.contains("EXAMINE") })
        assertTrue(commands.any { it.contains("SINCE 1-Sep-2026") })
        // Only the report sender's emails are opened; the friend's email (102) never is, even with a link in it.
        assertTrue(commands.none { it.contains("UID FETCH 102 ") })
        assertEquals(2, commands.count { it.contains("BODY.PEEK[]") })
        // Read-only: never SELECT, never STORE flags, never BODY[] without PEEK.
        assertTrue(commands.none { it.contains("SELECT") || it.contains("STORE") || it.contains("BODY[]") })
        server.close()
    }

    @Test fun onlyNewMessagesNextTime() {
        val commands = mutableListOf<String>()
        val server = fakeServer("app-code", commands)
        val found = client(server.localPort).use { c ->
            ReportMail.check(c, "me@qq.com", "app-code", LocalDate.of(2026, 9, 1), uidValidity = 7, afterUid = 102)
        }
        assertEquals(listOf(4343L), found.links.map { it.id })
        assertEquals(1, commands.count { it.contains("BODY.PEEK[]") })
        server.close()
    }

    @Test fun wrongCodeIsClear() {
        val server = fakeServer("app-code", mutableListOf())
        try {
            client(server.localPort).use { c -> ReportMail.check(c, "me@qq.com", "wrong", LocalDate.of(2026, 9, 1), 0, 0) }
            fail()
        } catch (e: MailException) {
            assertTrue(e.badLogin)
        }
        server.close()
    }
}
