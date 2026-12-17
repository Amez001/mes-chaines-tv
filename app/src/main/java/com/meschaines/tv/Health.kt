package com.meschaines.tv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * Vérifie si un flux répond, et garde le résultat en cache
 * (6 h pour une chaîne morte, 12 h pour une chaîne qui marche).
 */
object Health {
    private const val PREFS = "health"
    private const val DEAD_TTL = 6 * 3600_000L
    private const val OK_TTL = 12 * 3600_000L

    /** true = marche, false = morte, null = inconnu ou expiré. */
    fun cached(context: Context, url: String): Boolean? {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(url, null) ?: return null
        val ok = v.startsWith("ok")
        val ts = v.substringAfter('|').toLongOrNull() ?: return null
        val age = System.currentTimeMillis() - ts
        return if (age < (if (ok) OK_TTL else DEAD_TTL)) ok else null
    }

    fun mark(context: Context, url: String, ok: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(url, (if (ok) "ok|" else "dead|") + System.currentTimeMillis()).apply()
    }

    /** Teste toutes les chaînes inconnues, 10 à la fois. */
    suspend fun checkAll(context: Context, list: List<Channel>, onProgress: (done: Int, total: Int) -> Unit) {
        val todo = list.filter { cached(context, it.url) == null }.distinctBy { it.url }
        if (todo.isEmpty()) return
        val sem = Semaphore(10)
        val done = AtomicInteger(0)
        withContext(Dispatchers.Main) { onProgress(0, todo.size) }
        coroutineScope {
            todo.map { ch ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        mark(context, ch.url, probe(ch))
                        val n = done.incrementAndGet()
                        withContext(Dispatchers.Main) { onProgress(n, todo.size) }
                    }
                }
            }.awaitAll()
        }
    }

    fun probe(ch: Channel): Boolean = try {
        probeUrl(ch.url, ch, 0)
    } catch (e: Exception) {
        false
    }

    private fun probeUrl(url: String, ch: Channel, depth: Int): Boolean {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 7_000
        conn.readTimeout = 7_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", ch.userAgent ?: Repository.USER_AGENT)
        ch.referrer?.let { conn.setRequestProperty("Referer", it) }
        try {
            var code = conn.responseCode
            // Redirection http <-> https, que HttpURLConnection ne suit pas tout seul.
            if (code in 300..399 && depth < 4) {
                val loc = conn.getHeaderField("Location") ?: return false
                return probeUrl(URL(URL(url), loc).toString(), ch, depth + 1)
            }
            if (code !in 200..299) return false
            val isPlaylist = url.contains(".m3u8", true) ||
                (conn.contentType ?: "").contains("mpegurl", true)
            if (!isPlaylist) return true
            val head = conn.inputStream.bufferedReader().use { r ->
                val buf = CharArray(4096); val n = r.read(buf); if (n > 0) String(buf, 0, n) else ""
            }
            if (!head.trimStart().startsWith("#EXTM3U")) return false
            // Playlist maître : on vérifie aussi la première variante.
            val variant = head.lineSequence().map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            return if (variant != null && head.contains("#EXT-X-STREAM-INF") && depth < 4) {
                probeUrl(URL(URL(url), variant).toString(), ch, depth + 1)
            } else true
        } finally {
            conn.disconnect()
        }
    }
}
