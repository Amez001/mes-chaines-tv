package com.meschaines.accueil

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Locale

/** Remplit l'en-tête (date, météo, prière). Séparé de l'activité pour les aperçus. */
object HomeViews {

    fun bindDate(root: View, now: Long, hijri: String?) {
        val d = SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).apply { timeZone = TORONTO }.format(now)
        root.findViewById<TextView>(R.id.date).text = d.replaceFirstChar { it.uppercase() }
        root.findViewById<TextView>(R.id.hijri).apply {
            text = hijri.orEmpty()
            visibility = if (hijri.isNullOrBlank()) View.GONE else View.VISIBLE
        }
    }

    fun bindWeather(root: View, w: Weather?) {
        val panel = root.findViewById<View>(R.id.weatherPanel)
        if (w == null) { panel.visibility = View.INVISIBLE; return }
        panel.visibility = View.VISIBLE
        val (emoji, label) = WeatherApi.describe(w.code, w.isDay)
        root.findViewById<TextView>(R.id.wIcon).text = emoji
        root.findViewById<TextView>(R.id.wTemp).text = "${w.temp}°"
        root.findViewById<TextView>(R.id.wLabel).text = "Toronto · $label"
        root.findViewById<TextView>(R.id.wMore).text = "Ressenti ${w.feels}° · Vent ${w.wind} km/h"
        val days = root.findViewById<LinearLayout>(R.id.wDays)
        days.removeAllViews()
        val ctx = root.context
        val dens = ctx.resources.displayMetrics.density
        for (d in w.days) {
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding((12 * dens).toInt(), 0, (12 * dens).toInt(), 0)
            }
            col.addView(text(ctx, d.day, 13f, R.color.text_dim))
            col.addView(text(ctx, WeatherApi.describe(d.code).first, 22f, R.color.text))
            col.addView(text(ctx, "${d.max}° / ${d.min}°", 13f, R.color.text_soft))
            days.addView(col)
        }
    }

    fun bindPrayers(root: View, day: PrayerDay?, nowMinutes: Int) {
        val box = root.findViewById<LinearLayout>(R.id.prayers)
        val nextView = root.findViewById<TextView>(R.id.nextPrayer)
        box.removeAllViews()
        if (day == null) { nextView.text = ""; return }
        val ctx = root.context
        val dens = ctx.resources.displayMetrics.density
        val next = PrayerApi.next(day, nowMinutes)
        for (p in day.prayers) {
            val isNext = next?.first == p
            val chip = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(if (isNext) R.drawable.chip_next_bg else R.drawable.chip_bg)
                setPadding((12 * dens).toInt(), (7 * dens).toInt(), (12 * dens).toInt(), (7 * dens).toInt())
                alpha = if (p.isPrayer) 1f else 0.7f
            }
            chip.addView(text(ctx, p.name, 14f, if (isNext) R.color.accent else R.color.text_dim))
            chip.addView(text(ctx, "  " + formatHm(p.minutes), 16f, R.color.text, bold = true))
            box.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * dens).toInt() })
        }
        nextView.text = next?.let { "${it.first.name} dans ${formatDelay(it.second)}" }.orEmpty()
    }

    private fun text(ctx: android.content.Context, s: String, sp: Float, color: Int, bold: Boolean = false) =
        TextView(ctx).apply {
            text = s
            textSize = sp
            setTextColor(ContextCompat.getColor(ctx, color))
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
}
