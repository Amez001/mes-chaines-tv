package com.meschaines.accueil

import android.view.View
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Locale

/** Remplit l'écran d'accueil. Séparé de l'activité pour les aperçus. */
object HomeViews {

    fun bindAll(root: View, now: Long, weather: Weather?, sport: List<SportCard>, caption: String?) {
        val d = SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).apply { timeZone = TORONTO }.format(now)
        root.findViewById<TextView>(R.id.date).text = d.replaceFirstChar { it.uppercase() }

        val box = root.findViewById<View>(R.id.weather)
        if (weather == null) box.visibility = View.INVISIBLE else {
            box.visibility = View.VISIBLE
            root.findViewById<TextView>(R.id.wTemp).text = deg(weather.temp)
            root.findViewById<TextView>(R.id.wLabel).text =
                WeatherApi.describe(weather.code, weather.isDay).second.let { "$it à $CITY" }
        }

        val next = root.findViewById<TextView>(R.id.next)
        val line = SportApi.nextLine(sport, now)
        next.text = line.orEmpty()
        next.visibility = if (line == null) View.GONE else View.VISIBLE

        root.findViewById<TextView>(R.id.credit).text = caption.orEmpty()
    }

    fun deg(t: Int) = (if (t < 0) "−${-t}" else "$t") + "°"
}
