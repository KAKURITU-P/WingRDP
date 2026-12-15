package com.wingrdp.main

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Endpoint-scoped server certificate trust.
 *
 * Trust is keyed by the exact host and port that was reviewed, never by a
 * connection preset. A saved pin therefore cannot follow a preset when its
 * host or port is edited, and several presets may share one reviewed pin.
 *
 * The persisted form is validated strictly. Malformed entries are ignored
 * (fail closed): a damaged trust record must never turn into an approval.
 */
object CertificateTrust {

    const val DEFAULT_PORT = 3389

    private const val MAX_ENTRIES = 256
    private const val MAX_TEXT = 512

    data class Entry(
        val host: String,
        val port: Int,
        val fingerprint: String,
        val subject: String = "",
        val issuer: String = "",
        val savedAt: Long = 0L,
    )

    /**
     * [ignored] counts entries that were malformed or ambiguous and therefore
     * dropped. [unreadable] means the whole record could not be parsed.
     */
    data class Snapshot(
        val entries: List<Entry> = emptyList(),
        val ignored: Int = 0,
        val unreadable: Boolean = false,
    ) {
        fun entryFor(host: String, port: Int): Entry? {
            val key = normalizeHost(host)
            if (key.isEmpty() || port !in 1..65535) return null
            return entries.firstOrNull { it.host == key && it.port == port }
        }

        fun fingerprintFor(host: String, port: Int): String? = entryFor(host, port)?.fingerprint
    }

    /** Small preference surface so the trust model can be tested off-device. */
    interface Store {
        fun read(): String?
        fun write(value: String): Boolean
    }

    fun normalizeHost(host: String): String {
        var value = host.trim().lowercase(Locale.ROOT)
        while (value.endsWith('.')) value = value.dropLast(1)
        if (value.length >= 2 && value.startsWith('[') && value.endsWith(']'))
            value = value.substring(1, value.length - 1)
        if (value.isEmpty() || value.any { it.isWhitespace() || it.isISOControl() }) return ""
        return value
    }

    /** Accepts the common SHA-256 spellings, returns lowercase hex without separators. */
    fun normalizeFingerprint(value: String): String? {
        val normalized = value.trim().replace(":", "").replace(" ", "")
            .lowercase(Locale.ROOT)
        return normalized.takeIf {
            it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' }
        }
    }

    fun snapshot(store: Store): Snapshot = decode(store.read())

    fun fingerprintFor(store: Store, host: String, port: Int): String? =
        snapshot(store).fingerprintFor(host, port)

    @Synchronized
    fun record(
        store: Store,
        host: String,
        port: Int,
        fingerprint: String,
        subject: String = "",
        issuer: String = "",
        savedAt: Long = System.currentTimeMillis(),
    ): Boolean {
        val key = normalizeHost(host)
        val pin = normalizeFingerprint(fingerprint) ?: return false
        if (key.isEmpty() || port !in 1..65535) return false
        val kept = snapshot(store).entries.filterNot { it.host == key && it.port == port }
        if (kept.size >= MAX_ENTRIES) return false
        val next = (kept + Entry(key, port, pin, cleanText(subject), cleanText(issuer), savedAt))
            .sortedWith(compareBy({ it.host }, { it.port }))
        return store.write(encode(next))
    }

    @Synchronized
    fun remove(store: Store, host: String, port: Int): Boolean {
        val key = normalizeHost(host)
        if (key.isEmpty() || port !in 1..65535) return false
        val current = snapshot(store).entries
        val next = current.filterNot { it.host == key && it.port == port }
        if (next.size == current.size) return true
        return store.write(encode(next))
    }

    @Synchronized
    fun clear(store: Store): Boolean = store.write(encode(emptyList()))

    fun decode(raw: String?): Snapshot {
        if (raw == null) return Snapshot()
        val array = try {
            JSONArray(raw)
        } catch (_: Exception) {
            return Snapshot(unreadable = true)
        }
        val parsed = mutableListOf<Entry>()
        var ignored = 0
        for (index in 0 until array.length()) {
            if (index >= MAX_ENTRIES) {
                ignored += array.length() - index
                break
            }
            val item = array.optJSONObject(index)
            if (item == null) {
                ignored++
                continue
            }
            val host = normalizeHost(item.optString("host"))
            val port = item.optInt("port", -1)
            val fingerprint = normalizeFingerprint(item.optString("fingerprint"))
            if (host.isEmpty() || port !in 1..65535 || fingerprint == null) {
                ignored++
                continue
            }
            parsed += Entry(
                host = host,
                port = port,
                fingerprint = fingerprint,
                subject = cleanText(item.optString("subject")),
                issuer = cleanText(item.optString("issuer")),
                savedAt = item.optLong("savedAt", 0L).coerceAtLeast(0L),
            )
        }
        // Duplicate endpoints with different pins are ambiguous: trust neither.
        val entries = mutableListOf<Entry>()
        parsed.groupBy { it.host to it.port }.forEach { (_, group) ->
            if (group.map { it.fingerprint }.distinct().size == 1) {
                entries += group.first()
            } else {
                ignored += group.size
            }
        }
        return Snapshot(
            entries = entries.sortedWith(compareBy({ it.host }, { it.port })),
            ignored = ignored,
        )
    }

    fun encode(entries: List<Entry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val host = normalizeHost(entry.host)
            val fingerprint = normalizeFingerprint(entry.fingerprint) ?: return@forEach
            if (host.isEmpty() || entry.port !in 1..65535) return@forEach
            array.put(
                JSONObject().apply {
                    put("host", host)
                    put("port", entry.port)
                    put("fingerprint", fingerprint)
                    put("subject", cleanText(entry.subject))
                    put("issuer", cleanText(entry.issuer))
                    put("savedAt", entry.savedAt.coerceAtLeast(0L))
                },
            )
        }
        return array.toString()
    }

    private fun cleanText(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.length <= MAX_TEXT) trimmed else trimmed.take(MAX_TEXT)
    }
}
