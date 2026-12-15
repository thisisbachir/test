package com.seventyfivehard.tracker.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CloudSyncTest {
    private val keys by lazy { SyncCrypto.derive("correct horse battery staple") }

    @Test fun sameKeysOnEveryPhone() {
        val again = SyncCrypto.derive("  correct horse battery staple ")
        assertArrayEquals(keys.encKey, again.encKey)
        assertEquals(keys.token, again.token)
        assertEquals(43, keys.token.length)
        assertNotEquals(keys.token, SyncCrypto.derive("correct horse battery stapler").token)
    }

    @Test fun encryptRoundTripAndWrongKey() {
        val plain = "{\"hello\":\"世界\"}".repeat(200).toByteArray()
        val blob = SyncCrypto.encrypt(keys.encKey, plain)
        assertTrue(blob.size < plain.size) // gzipped
        assertArrayEquals(plain, SyncCrypto.decrypt(keys.encKey, blob))
        // Fresh IV every time.
        assertNotEquals(blob.toList(), SyncCrypto.encrypt(keys.encKey, plain).toList())
        try {
            SyncCrypto.decrypt(ByteArray(32), blob)
            fail()
        } catch (e: SyncException) {
            assertTrue(e.message!!.contains("passphrase"))
        }
        val tampered = blob.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        try { SyncCrypto.decrypt(keys.encKey, tampered); fail() } catch (e: SyncException) { }
    }

    @Test fun decisions() {
        assertEquals(SyncAction.UPLOAD, CloudSync.decide("a", null, 0, 0))
        assertEquals(SyncAction.CONFLICT, CloudSync.decide("a", null, 0, 3))
        assertEquals(SyncAction.NOTHING, CloudSync.decide("a", "a", 3, 3))
        assertEquals(SyncAction.UPLOAD, CloudSync.decide("b", "a", 3, 3))
        assertEquals(SyncAction.DOWNLOAD, CloudSync.decide("a", "a", 3, 5))
        assertEquals(SyncAction.CONFLICT, CloudSync.decide("b", "a", 3, 5))
    }

    @Test fun retentionStaysOnThePhone() {
        val local = AppData(retention = RetentionData(label = "Private", daily = mapOf("2026-12-01" to RetentionDay(urge = 3))))
        val out = CloudSync.outgoing(local, includeRetention = false)
        assertTrue(out.retention.daily.isEmpty())
        assertTrue(out.retention.periods.isEmpty())
        assertEquals("Retention", out.retention.label)
        val back = CloudSync.incoming(out, local, includeRetention = false)
        assertEquals(local.retention, back.retention)
        assertEquals(local.retention, CloudSync.outgoing(local, includeRetention = true).retention)
    }

    @Test fun urls() {
        assertEquals("https://example.com/baxmax", SyncApi.normalizeUrl(" example.com/baxmax/ "))
        assertEquals("https://example.com/baxmax", SyncApi.normalizeUrl("http://example.com/baxmax/api.php"))
    }
}
