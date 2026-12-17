package com.meschaines.tv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class Repository(private val context: Context) {

    private val memory = HashMap<String, List<Channel>>()

    /** Charge une liste iptv-org (réseau, puis cache disque si hors ligne). */
    suspend fun load(category: Category, forceRefresh: Boolean = false): Result<List<Channel>> =
        withContext(Dispatchers.IO) {
            if (category.isFavorites) return@withContext Result.success(Favorites.list(context))
            try {
                val all = category.paths.flatMap { path -> loadPath(path, forceRefresh) }
                val filtered = category.filter?.let { f -> all.filter(f) } ?: all
                Result.success(filtered.distinctBy { it.url }.sortedBy { it.name.lowercase() })
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun loadPath(path: String, forceRefresh: Boolean): List<Channel> {
        if (!forceRefresh) memory[path]?.let { return it }
        val cache = File(context.filesDir, "cache_" + path.replace('/', '_'))
        val text = try {
            download(path).also { cache.writeText(it) }
        } catch (e: Exception) {
            if (cache.exists()) cache.readText() else throw e
        }
        return M3uParser.parse(text).also { memory[path] = it }
    }

    private fun download(path: String): String {
        var last: Exception? = null
        for (base in BASES) {
            try {
                val conn = URL(base + path).openConnection() as HttpURLConnection
                conn.connectTimeout = 12_000
                conn.readTimeout = 20_000
                conn.setRequestProperty("User-Agent", USER_AGENT)
                try {
                    if (conn.responseCode != 200) throw Exception("HTTP ${conn.responseCode}")
                    return conn.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: Exception("Téléchargement impossible")
    }

    companion object {
        val BASES = listOf(
            "https://iptv-org.github.io/iptv/",
            "https://raw.githubusercontent.com/iptv-org/iptv/gh-pages/",
        )
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 9; AFTMM) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36"
    }
}

object Favorites {
    private const val PREFS = "favorites"
    private const val KEY = "items"

    fun list(context: Context): List<Channel> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Channel(
                name = o.getString("name"),
                url = o.getString("url"),
                logo = o.optString("logo").ifBlank { null },
                group = o.optString("group").ifBlank { null },
                quality = o.optString("quality").ifBlank { null },
                tags = emptyList(),
                userAgent = o.optString("ua").ifBlank { null },
                referrer = o.optString("ref").ifBlank { null },
            )
        }
    }

    fun isFavorite(context: Context, url: String) = list(context).any { it.url == url }

    /** @return true si la chaîne est maintenant en favori. */
    fun toggle(context: Context, ch: Channel): Boolean {
        val current = list(context).toMutableList()
        val existed = current.removeAll { it.url == ch.url }
        if (!existed) current += ch
        val arr = JSONArray()
        current.forEach {
            arr.put(JSONObject().apply {
                put("name", it.name); put("url", it.url)
                put("logo", it.logo ?: ""); put("group", it.group ?: "")
                put("quality", it.quality ?: "")
                put("ua", it.userAgent ?: ""); put("ref", it.referrer ?: "")
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
        return !existed
    }
}

/** File de lecture partagée entre l'écran principal et le lecteur. */
object PlayerQueue {
    var channels: List<Channel> = emptyList()
    var index: Int = 0
}
