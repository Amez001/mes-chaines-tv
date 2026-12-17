package com.meschaines.accueil

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import java.text.SimpleDateFormat
import java.util.Locale

/** Remplit l'écran d'accueil. Séparé de l'activité pour les aperçus. */
object HomeViews {

    fun bindAll(root: View, now: Long, weather: Weather?, prayers: PrayerDay?, sport: List<SportCard>) {
        val minutes = minutesNowToronto(now)
        root.findViewById<View>(R.id.sky).background = Sky.at(prayers, minutes).drawable()
        bindDate(root, now, prayers?.hijri)
        bindWeather(root, weather)
        root.findViewById<DayLineView>(R.id.dayLine).bind(prayers, minutes)
        bindSport(root, sport, now)
    }

    private fun bindDate(root: View, now: Long, hijri: String?) {
        val d = SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).apply { timeZone = TORONTO }.format(now)
        root.findViewById<TextView>(R.id.date).text = d.replaceFirstChar { it.uppercase() }
        root.findViewById<TextView>(R.id.hijri).text = hijri.orEmpty()
    }

    private fun bindWeather(root: View, w: Weather?) {
        val box = root.findViewById<View>(R.id.weather)
        if (w == null) { box.visibility = View.INVISIBLE; return }
        box.visibility = View.VISIBLE
        root.findViewById<TextView>(R.id.wTemp).text = deg(w.temp)
        root.findViewById<TextView>(R.id.wLabel).text = "${WeatherApi.describe(w.code, w.isDay).second}, ressenti ${deg(w.feels)}"
        val tomorrow = w.days.firstOrNull()
        root.findViewById<TextView>(R.id.wMore).text = buildString {
            append(CITY)
            if (tomorrow != null) append(", demain ${deg(tomorrow.max)} et ${deg(tomorrow.min)}")
        }
    }

    fun deg(t: Int) = (if (t < 0) "−${-t}" else "$t") + "°"

    /** Bas de l'écran : prochain match du Barça, dernier résultat, prochain gala UFC. */
    private fun bindSport(root: View, cards: List<SportCard>, now: Long) {
        val strip = root.findViewById<LinearLayout>(R.id.sportStrip)
        strip.removeAllViews()
        val ctx = root.context
        val dens = ctx.resources.displayMetrics.density
        for (c in SportApi.forStrip(cards)) {
            val block = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val live = c.state == MatchState.LIVE
            block.addView(TextView(ctx).apply {
                text = SportApi.headline(c)
                textSize = 17f
                typeface = ResourcesCompat.getFont(ctx, R.font.readex_regular)
                setTextColor(ContextCompat.getColor(ctx, R.color.snow))
                maxLines = 1
            })
            block.addView(TextView(ctx).apply {
                text = SportApi.subline(c, now)
                textSize = 14f
                typeface = ResourcesCompat.getFont(ctx, R.font.readex_light)
                setTextColor(ContextCompat.getColor(ctx, if (live) R.color.sun else R.color.snow_dim))
                maxLines = 1
            })
            strip.addView(block, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (56 * dens).toInt() })
        }
    }
}
