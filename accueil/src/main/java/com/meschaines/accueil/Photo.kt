package com.meschaines.accueil

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** La photo du jour de Bing (paysage 1920×1080), gardée sur la télé jusqu'au lendemain. */
data class DailyPhoto(val day: String, val caption: String, val file: File)

object PhotoApi {
    private const val BASE = "https://www.bing.com"
    const val INFO_URL = "$BASE/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=fr-CA"

    data class Info(val day: String, val url: String, val caption: String)

    fun parse(json: String): Info? {
        val img = JSONObject(json).optJSONArray("images")?.optJSONObject(0) ?: return null
        val base = img.optString("urlbase")
        val url = if (base.isNotBlank()) "$BASE${base}_1920x1080.jpg" else BASE + img.optString("url")
        return Info(img.optString("startdate"), url, caption(img.optString("copyright")))
    }

    /** « Forêt d'épicéas…, Pokljuka, Slovénie (© Photographe) » → sans le crédit entre parenthèses. */
    fun caption(copyright: String): String = copyright.substringBefore(" (©").trim()

    private fun file(ctx: Context) = File(ctx.filesDir, "photo.jpg")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("photo", Context.MODE_PRIVATE)

    fun cached(ctx: Context): DailyPhoto? {
        val f = file(ctx)
        if (!f.exists()) return null
        val p = prefs(ctx)
        return DailyPhoto(p.getString("day", "").orEmpty(), p.getString("caption", "").orEmpty(), f)
    }

    /** Télécharge la nouvelle photo si elle a changé. Renvoie null si rien de neuf. À appeler hors du fil principal. */
    fun refresh(ctx: Context): DailyPhoto? {
        val info = parse(httpGet(INFO_URL)) ?: return null
        if (info.day == prefs(ctx).getString("day", null) && file(ctx).exists()) return null
        val tmp = File(ctx.filesDir, "photo.tmp")
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        try {
            if (c.responseCode !in 200..299) return null
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        } finally { c.disconnect() }
        if (tmp.length() < 10_000) return null
        tmp.renameTo(file(ctx))
        prefs(ctx).edit().putString("day", info.day).putString("caption", info.caption).apply()
        return cached(ctx)
    }

    fun decode(p: DailyPhoto): Bitmap? = runCatching {
        BitmapFactory.decodeFile(p.file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 })
    }.getOrNull()
}
