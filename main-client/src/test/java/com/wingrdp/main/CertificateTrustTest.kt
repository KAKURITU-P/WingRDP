package com.wingrdp.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificateTrustTest {

    private class FakeStore(
        var value: String? = null,
        var writable: Boolean = true,
    ) : CertificateTrust.Store {
        override fun read(): String? = value
        override fun write(value: String): Boolean {
            if (!writable) return false
            this.value = value
            return true
        }
    }

    private val pinA = "a".repeat(64)
    private val pinB = "b".repeat(64)

    @Test
    fun hostAndFingerprintAreNormalized() {
        assertEquals("server.example", CertificateTrust.normalizeHost(" Server.Example. "))
        assertEquals("::1", CertificateTrust.normalizeHost("[::1]"))
        assertEquals("::1", CertificateTrust.normalizeHost("[::1]."))
        assertEquals("", CertificateTrust.normalizeHost("bad host"))
        assertEquals(pinA, CertificateTrust.normalizeFingerprint("AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA:AA"))
        assertNull(CertificateTrust.normalizeFingerprint("abc"))
        assertNull(CertificateTrust.normalizeFingerprint("g".repeat(64)))
    }

    @Test
    fun trustIsScopedToHostAndPort() {
        val store = FakeStore()
        assertTrue(CertificateTrust.record(store, "server.example", 3389, pinA))
        assertEquals(pinA, CertificateTrust.fingerprintFor(store, "SERVER.example", 3389))
        assertNull(CertificateTrust.fingerprintFor(store, "server.example", 3390))
        assertNull(CertificateTrust.fingerprintFor(store, "other.example", 3389))
    }

    @Test
    fun editingTheEndpointDoesNotInheritTheOldPin() {
        val store = FakeStore()
        assertTrue(CertificateTrust.record(store, "server.example", 3389, pinA))
        assertNull(CertificateTrust.fingerprintFor(store, "server.example", 4000))
        assertNull(CertificateTrust.fingerprintFor(store, "renamed.example", 3389))
    }

    @Test
    fun changedCertificateReplacesThePinForTheSameEndpointOnly() {
        val store = FakeStore()
        assertTrue(CertificateTrust.record(store, "server.example", 3389, pinA))
        assertTrue(CertificateTrust.record(store, "other.example", 3389, pinB))
        assertTrue(CertificateTrust.record(store, "server.example", 3389, pinB))
        assertEquals(pinB, CertificateTrust.fingerprintFor(store, "server.example", 3389))
        assertEquals(pinB, CertificateTrust.fingerprintFor(store, "other.example", 3389))
        assertEquals(2, CertificateTrust.snapshot(store).entries.size)
    }

    @Test
    fun removeDeletesOnlyTheSelectedEndpoint() {
        val store = FakeStore()
        assertTrue(CertificateTrust.record(store, "a.example", 3389, pinA))
        assertTrue(CertificateTrust.record(store, "b.example", 3389, pinB))
        assertTrue(CertificateTrust.remove(store, "a.example", 3389))
        assertNull(CertificateTrust.fingerprintFor(store, "a.example", 3389))
        assertEquals(pinB, CertificateTrust.fingerprintFor(store, "b.example", 3389))
        assertTrue(CertificateTrust.clear(store))
        assertTrue(CertificateTrust.snapshot(store).entries.isEmpty())
    }

    @Test
    fun invalidInputIsNeverStored() {
        val store = FakeStore()
        assertFalse(CertificateTrust.record(store, "server.example", 3389, "not-a-fingerprint"))
        assertFalse(CertificateTrust.record(store, "", 3389, pinA))
        assertFalse(CertificateTrust.record(store, "server.example", 0, pinA))
        assertNull(store.value)
    }

    @Test
    fun writeFailureIsReported() {
        val store = FakeStore(writable = false)
        assertFalse(CertificateTrust.record(store, "server.example", 3389, pinA))
        assertNull(CertificateTrust.fingerprintFor(store, "server.example", 3389))
    }

    @Test
    fun malformedJsonFailsClosed() {
        val store = FakeStore("{not json")
        val snapshot = CertificateTrust.snapshot(store)
        assertTrue(snapshot.unreadable)
        assertTrue(snapshot.entries.isEmpty())
        assertNull(CertificateTrust.fingerprintFor(store, "server.example", 3389))
    }

    @Test
    fun malformedEntriesAreIgnoredWithoutTrustingThem() {
        val store = FakeStore(
            """[
                {"host":"good.example","port":3389,"fingerprint":"$pinA"},
                {"host":"bad.example","port":3389,"fingerprint":"xyz"},
                {"host":"","port":3389,"fingerprint":"$pinB"},
                {"host":"port.example","port":70000,"fingerprint":"$pinB"}
            ]""",
        )
        val snapshot = CertificateTrust.snapshot(store)
        assertEquals(1, snapshot.entries.size)
        assertEquals("good.example", snapshot.entries[0].host)
        assertEquals(3, snapshot.ignored)
        assertNull(CertificateTrust.fingerprintFor(store, "bad.example", 3389))
    }

    @Test
    fun conflictingDuplicatePinsAreNotTrusted() {
        val store = FakeStore(
            """[
                {"host":"dup.example","port":3389,"fingerprint":"$pinA"},
                {"host":"dup.example","port":3389,"fingerprint":"$pinB"}
            ]""",
        )
        assertNull(CertificateTrust.fingerprintFor(store, "dup.example", 3389))
        assertTrue(CertificateTrust.snapshot(store).entries.isEmpty())
    }

    @Test
    fun encodeDecodeRoundTripKeepsMetadata() {
        val encoded = CertificateTrust.encode(
            listOf(
                CertificateTrust.Entry(
                    host = "server.example",
                    port = 3389,
                    fingerprint = pinA,
                    subject = "CN=server",
                    issuer = "CN=ca",
                    savedAt = 1234L,
                ),
            ),
        )
        val snapshot = CertificateTrust.decode(encoded)
        assertEquals(1, snapshot.entries.size)
        val entry = snapshot.entries[0]
        assertEquals("server.example", entry.host)
        assertEquals(3389, entry.port)
        assertEquals(pinA, entry.fingerprint)
        assertEquals("CN=server", entry.subject)
        assertEquals("CN=ca", entry.issuer)
        assertEquals(1234L, entry.savedAt)
    }
}
