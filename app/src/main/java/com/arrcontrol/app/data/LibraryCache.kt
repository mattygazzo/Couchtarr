package com.arrcontrol.app.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Last known server responses, in memory (parsed) and on disk (raw JSON, app-private cache dir).
 * Screens show these instantly and refresh in the background, instead of starting empty
 * and re-downloading the whole library every time.
 */
object LibraryCache {
    private class Entry(val time: Long, val value: Any)

    private val mem = ConcurrentHashMap<String, Entry>()
    @Volatile private var dir: File? = null

    fun init(ctx: Context) {
        if (dir == null) dir = File(ctx.cacheDir, "library").apply { mkdirs() }
    }

    /** Parsed value if younger than [maxAgeMs] (null max age = any age). */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String, maxAgeMs: Long? = null): T? {
        val e = mem[key] ?: return null
        if (maxAgeMs != null && System.currentTimeMillis() - e.time > maxAgeMs) return null
        return e.value as? T
    }

    fun put(key: String, value: Any, time: Long = System.currentTimeMillis()) {
        mem[key] = Entry(time, value)
    }

    fun readRaw(key: String): String? =
        dir?.let { File(it, name(key)) }?.takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    fun writeRaw(key: String, text: String) {
        val d = dir ?: return
        runCatching {
            val f = File(d, name(key))
            val tmp = File(d, f.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    fun clear() {
        mem.clear()
        dir?.listFiles()?.forEach { it.delete() }
    }

    private fun name(key: String): String =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(32) + ".json"
}
