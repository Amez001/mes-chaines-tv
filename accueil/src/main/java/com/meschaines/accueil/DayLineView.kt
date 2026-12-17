package com.meschaines.accueil

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.res.ResourcesCompat

/**
 * Une ligne d'horizon de l'aube à la nuit. Chaque prière est placée à son heure,
 * le soleil avance dessus, la partie passée de la journée est plus claire.
 */
class DayLineView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    private var day: PrayerDay? = null
    private var now = 0

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val snow = 0xFFF7F5F0.toInt()
    private val sun = 0xFFFFD27A.toInt()

    private fun font(id: Int) = ResourcesCompat.getFont(context, id)

    private val past = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = snow; alpha = 210; strokeWidth = 2f * d; strokeCap = Paint.Cap.ROUND }
    private val future = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = snow; alpha = 70; strokeWidth = 1.5f * d; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * d }
    private val arabic = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15 * sp; textAlign = Paint.Align.CENTER; typeface = font(R.font.readex_light) }
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15 * sp; textAlign = Paint.Align.CENTER; typeface = font(R.font.readex_regular) }
    private val time = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22 * sp; textAlign = Paint.Align.CENTER; typeface = font(R.font.readex_light) }
    private val count = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * sp; textAlign = Paint.Align.CENTER; typeface = font(R.font.readex_regular); color = sun }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    fun bind(day: PrayerDay?, nowMinutes: Int) {
        this.day = day
        this.now = nowMinutes
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val p = day?.prayers ?: return
        if (p.isEmpty()) return
        val start = p.first().minutes - 45
        val end = p.last().minutes + 45
        val left = 34 * d
        val right = width - 34 * d
        fun x(m: Int) = left + (right - left) * ((m - start).toFloat() / (end - start)).coerceIn(0f, 1f)

        val lineY = 28 * d
        val sunX = x(now)

        // Ligne : passé lumineux, avenir discret.
        c.drawLine(0f, lineY, width.toFloat(), lineY, future)
        if (now > start) c.drawLine(0f, lineY, sunX, lineY, past)

        val next = PrayerApi.next(day!!, now)
        val labelX = spread(p.map { x(it.minutes) }, 86 * d, left, right)

        p.forEachIndexed { i, pr ->
            val tx = x(pr.minutes)
            val lx = labelX[i]
            val isNext = next?.first == pr
            val done = pr.minutes <= now
            val alphaText = when { isNext -> 255; done -> 150; pr.isPrayer -> 225; else -> 150 }

            // Repère sur la ligne.
            if (isNext) {
                ring.color = sun; ring.alpha = 255
                c.drawCircle(tx, lineY, 6 * d, ring)
            } else if (done) {
                dot.color = snow; dot.alpha = 230
                c.drawCircle(tx, lineY, 3.5f * d, dot)
            } else {
                ring.color = snow; ring.alpha = 150
                c.drawCircle(tx, lineY, 3.5f * d, ring)
            }

            // Nom arabe au-dessus de la ligne.
            arabic.color = if (isNext) sun else snow
            arabic.alpha = if (isNext) 255 else 120
            c.drawText(ARABIC[pr.name] ?: "", lx, lineY - 12 * d, arabic)

            // Nom et heure en dessous.
            name.color = if (isNext) sun else snow; name.alpha = alphaText
            time.color = if (isNext) sun else snow; time.alpha = alphaText
            c.drawText(pr.name, lx, lineY + 28 * d, name)
            c.drawText(formatHm(pr.minutes), lx, lineY + 54 * d, time)
            if (isNext && next != null) c.drawText("dans ${formatDelay(next.second)}", lx, lineY + 73 * d, count)
        }

        // Le soleil (ou un point pâle la nuit).
        val isNight = now < p.first().minutes || now > p.last().minutes
        val r = 7 * d
        glow.shader = RadialGradient(sunX, lineY, r * 3.2f,
            intArrayOf(if (isNight) 0x40F7F5F0 else 0x80FFD27A.toInt(), 0x00FFD27A), null, Shader.TileMode.CLAMP)
        c.drawCircle(sunX, lineY, r * 3.2f, glow)
        dot.color = if (isNight) snow else sun; dot.alpha = 255
        c.drawCircle(sunX, lineY, if (isNight) r * 0.7f else r, dot)
    }

    /** Écarte les libellés trop proches tout en gardant les repères à leur vraie heure. */
    private fun spread(xs: List<Float>, gap: Float, min: Float, max: Float): FloatArray {
        val out = xs.toFloatArray()
        repeat(6) {
            for (i in 1 until out.size) {
                val over = gap - (out[i] - out[i - 1])
                if (over > 0) { out[i - 1] -= over / 2; out[i] += over / 2 }
            }
            for (i in out.indices) out[i] = out[i].coerceIn(min, max)
        }
        return out
    }

    companion object {
        val ARABIC = mapOf(
            "Fajr" to "الفجر", "Chourouk" to "الشروق", "Dhohr" to "الظهر",
            "Asr" to "العصر", "Maghrib" to "المغرب", "Icha" to "العشاء",
        )
    }
}
