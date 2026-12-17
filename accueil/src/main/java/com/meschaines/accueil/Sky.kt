package com.meschaines.accueil

import android.graphics.drawable.GradientDrawable

/**
 * Le fond suit le ciel de la journée, découpé par les prières :
 * nuit, aube (Fajr), jour (Chourouk), fin d'après-midi (Asr), crépuscule (Maghrib).
 */
enum class Sky(val colors: IntArray) {
    NIGHT(intArrayOf(0xFF060E1D.toInt(), 0xFF0C1B33.toInt(), 0xFF17294A.toInt())),
    DAWN(intArrayOf(0xFF131A39.toInt(), 0xFF433F6E.toInt(), 0xFFA97E94.toInt())),
    DAY(intArrayOf(0xFF0F2F56.toInt(), 0xFF244F7D.toInt(), 0xFF4C7DAA.toInt())),
    GOLDEN(intArrayOf(0xFF172B4F.toInt(), 0xFF56577A.toInt(), 0xFFC99A70.toInt())),
    DUSK(intArrayOf(0xFF0E1330.toInt(), 0xFF392852.toInt(), 0xFF8E4F66.toInt()));

    fun drawable() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors)

    companion object {
        fun at(day: PrayerDay?, minutes: Int): Sky {
            val p = day?.prayers ?: return fallback(minutes)
            fun t(i: Int) = p.getOrNull(i)?.minutes ?: 0
            return when {
                minutes < t(0) -> NIGHT
                minutes < t(1) + 30 -> DAWN
                minutes < t(3) -> DAY
                minutes < t(4) -> GOLDEN
                minutes < t(5) -> DUSK
                else -> NIGHT
            }
        }

        private fun fallback(m: Int) = when (m / 60) {
            in 6..7 -> DAWN
            in 8..13 -> DAY
            in 14..15 -> GOLDEN
            16, 17 -> DUSK
            else -> NIGHT
        }
    }
}

