package com.meschaines.accueil

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

val TORONTO: TimeZone = TimeZone.getTimeZone("America/Toronto")
/** Montréal (météo et prières). Même fuseau que Toronto. */
const val CITY = "Montréal"
private const val LAT = "45.5019"
private const val LON = "-73.5674"

// ---------- Réseau ----------

fun httpGet(url: String, timeoutMs: Int = 10_000): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = timeoutMs
    c.readTimeout = timeoutMs
    c.setRequestProperty("User-Agent", "MonAccueil/1.0 (Android TV)")
    c.setRequestProperty("Accept", "application/json")
    try {
        if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

// ---------- Météo (Open-Meteo, sans clé) ----------

data class DayForecast(val day: String, val code: Int, val max: Int, val min: Int)
data class Weather(val temp: Int, val feels: Int, val code: Int, val wind: Int, val isDay: Boolean, val days: List<DayForecast>)

object WeatherApi {
    const val URL = "https://api.open-meteo.com/v1/forecast?latitude=$LAT&longitude=$LON" +
        "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
        "&timezone=America%2FToronto&forecast_days=4"

    fun parse(json: String): Weather {
        val o = JSONObject(json)
        val cur = o.getJSONObject("current")
        val d = o.getJSONObject("daily")
        val times = d.getJSONArray("time")
        val days = (1 until minOf(4, times.length())).map { i ->
            DayForecast(
                day = shortDay(times.getString(i)),
                code = d.getJSONArray("weather_code").getInt(i),
                max = Math.round(d.getJSONArray("temperature_2m_max").getDouble(i)).toInt(),
                min = Math.round(d.getJSONArray("temperature_2m_min").getDouble(i)).toInt(),
            )
        }
        return Weather(
            temp = Math.round(cur.getDouble("temperature_2m")).toInt(),
            feels = Math.round(cur.getDouble("apparent_temperature")).toInt(),
            code = cur.getInt("weather_code"),
            wind = Math.round(cur.getDouble("wind_speed_10m")).toInt(),
            isDay = cur.optInt("is_day", 1) == 1,
            days = days,
        )
    }

    private fun shortDay(iso: String): String {
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TORONTO }
        val date = f.parse(iso) ?: return iso
        return SimpleDateFormat("EEE", Locale.FRENCH).apply { timeZone = TORONTO }
            .format(date).trimEnd('.').replaceFirstChar { it.uppercase() }
    }

    /** Code météo WMO → (emoji, libellé). */
    fun describe(code: Int, isDay: Boolean = true): Pair<String, String> = when (code) {
        0 -> (if (isDay) "☀️" else "🌙") to "Ciel dégagé"
        1 -> (if (isDay) "🌤️" else "🌙") to "Plutôt dégagé"
        2 -> "⛅" to "Partiellement nuageux"
        3 -> "☁️" to "Couvert"
        45, 48 -> "🌫️" to "Brouillard"
        51, 53, 55, 56, 57 -> "🌦️" to "Bruine"
        61, 63, 65 -> "🌧️" to "Pluie"
        66, 67 -> "🌧️" to "Pluie verglaçante"
        71, 73, 75, 77 -> "🌨️" to "Neige"
        80, 81, 82 -> "🌦️" to "Averses"
        85, 86 -> "🌨️" to "Averses de neige"
        95, 96, 99 -> "⛈️" to "Orage"
        else -> "🌡️" to ""
    }
}

// ---------- Prière (Aladhan, méthode ISNA) ----------

data class Prayer(val name: String, val minutes: Int, val isPrayer: Boolean = true)
data class PrayerDay(val dateKey: String, val prayers: List<Prayer>, val hijri: String)

object PrayerApi {
    private val NAMES = listOf(
        "Fajr" to "Fajr", "Sunrise" to "Chourouk", "Dhuhr" to "Dhohr",
        "Asr" to "Asr", "Maghrib" to "Maghrib", "Isha" to "Icha",
    )
    private val HIJRI_MONTHS = listOf(
        "Mouharram", "Safar", "Rabi al-awal", "Rabi ath-thani", "Joumada al-oula", "Joumada ath-thania",
        "Rajab", "Chaabane", "Ramadan", "Chawwal", "Dhou al-qi'da", "Dhou al-hijja",
    )

    fun dateKey(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { timeZone = TORONTO }.format(now)

    fun url(dateKey: String) =
        "https://api.aladhan.com/v1/timings/$dateKey?latitude=$LAT&longitude=$LON&method=2"

    fun parse(json: String, dateKey: String): PrayerDay {
        val data = JSONObject(json).getJSONObject("data")
        val t = data.getJSONObject("timings")
        val prayers = NAMES.map { (key, fr) ->
            Prayer(fr, toMinutes(t.getString(key)), isPrayer = key != "Sunrise")
        }
        val h = data.optJSONObject("date")?.optJSONObject("hijri")
        val hijri = if (h == null) "" else {
            val m = h.optJSONObject("month")?.optInt("number", 0) ?: 0
            val month = HIJRI_MONTHS.getOrNull(m - 1) ?: h.optJSONObject("month")?.optString("en").orEmpty()
            "${h.optString("day").trimStart('0')} $month ${h.optString("year")}"
        }
        return PrayerDay(dateKey, prayers, hijri)
    }

    /** "06:19" ou "06:19 (EST)" → minutes depuis minuit. */
    fun toMinutes(s: String): Int {
        val hm = s.trim().substringBefore(' ').split(':')
        return hm[0].toInt() * 60 + hm[1].toInt()
    }

    /** Prochaine prière (Chourouk exclu) et minutes restantes. Après Icha : Fajr du lendemain. */
    fun next(day: PrayerDay, nowMinutes: Int): Pair<Prayer, Int>? {
        val list = day.prayers.filter { it.isPrayer }
        if (list.isEmpty()) return null
        val upcoming = list.firstOrNull { it.minutes > nowMinutes }
        return if (upcoming != null) upcoming to (upcoming.minutes - nowMinutes)
        else list.first() to (list.first().minutes + 24 * 60 - nowMinutes)
    }
}

fun minutesNowToronto(now: Long = System.currentTimeMillis()): Int {
    val c = Calendar.getInstance(TORONTO).apply { timeInMillis = now }
    return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
}

fun formatDelay(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${"%02d".format(min % 60)}"
}

fun formatHm(min: Int) = "%02d:%02d".format((min / 60) % 24, min % 60)

// ---------- Sport (ESPN, données publiques) ----------

enum class MatchState { PRE, LIVE, POST }

data class SportCard(
    val id: String,
    val competition: String,
    val line1: String,
    val line2: String,
    val score1: String = "",
    val score2: String = "",
    val time: Long,
    val state: MatchState,
    val detail: String = "",
)

/** Une équipe suivie : identifiant ESPN + compétition où chercher son calendrier. */
data class Team(val name: String, val espnId: String, val league: String)

object SportApi {
    /** Tes équipes. Calendrier complet (toutes compétitions) via la ligue principale. */
    val TEAMS = listOf(
        Team("FC Barcelone", "83", "all"),
    )

    private const val BASE = "https://site.api.espn.com/apis/site/v2/sports"

    fun scheduleUrls(t: Team) = listOf(
        "$BASE/soccer/${t.league}/teams/${t.espnId}/schedule",
        "$BASE/soccer/${t.league}/teams/${t.espnId}/schedule?fixture=true",
    )

    const val UFC_URL = "$BASE/mma/ufc/scoreboard"

    private val FR = mapOf(
        "Barcelona" to "Barça", "Atletico Madrid" to "Atlético", "Atlético Madrid" to "Atlético", "Bayern Munich" to "Bayern",
        "Algeria" to "Algérie", "Morocco" to "Maroc", "Tunisia" to "Tunisie", "Egypt" to "Égypte",
        "Senegal" to "Sénégal", "Cameroon" to "Cameroun", "Ivory Coast" to "Côte d'Ivoire",
        "Nigeria" to "Nigeria", "Ghana" to "Ghana", "Mali" to "Mali", "South Africa" to "Afrique du Sud",
        "Switzerland" to "Suisse", "Austria" to "Autriche", "Jordan" to "Jordanie", "Argentina" to "Argentine",
        "Spain" to "Espagne", "Germany" to "Allemagne", "England" to "Angleterre", "Italy" to "Italie",
        "Netherlands" to "Pays-Bas", "Belgium" to "Belgique", "Brazil" to "Brésil", "Mexico" to "Mexique",
        "United States" to "États-Unis", "USA" to "États-Unis", "Saudi Arabia" to "Arabie saoudite",
        "Qatar" to "Qatar", "Japan" to "Japon", "South Korea" to "Corée du Sud", "Croatia" to "Croatie",
        "Portugal" to "Portugal", "Colombia" to "Colombie", "Uruguay" to "Uruguay", "Norway" to "Norvège",
        "Sweden" to "Suède", "Denmark" to "Danemark", "Poland" to "Pologne", "Turkey" to "Turquie",
        "Iran" to "Iran", "Iraq" to "Irak", "Australia" to "Australie", "Scotland" to "Écosse",
        "Wales" to "Pays de Galles", "Ecuador" to "Équateur", "Paraguay" to "Paraguay", "Peru" to "Pérou",
        "Chile" to "Chili", "Libya" to "Libye", "Sudan" to "Soudan", "Mauritania" to "Mauritanie",
        "Comoros" to "Comores", "Gabon" to "Gabon", "Guinea" to "Guinée", "Burkina Faso" to "Burkina Faso",
        "DR Congo" to "RD Congo", "Cape Verde" to "Cap-Vert", "Uganda" to "Ouganda", "Zambia" to "Zambie",
        "Mozambique" to "Mozambique", "Botswana" to "Botswana", "Equatorial Guinea" to "Guinée équatoriale",
    )

    private val LEAGUES = mapOf(
        "FIFA World Cup" to "Coupe du monde", "FIFA World Cup Qualifying - CAF" to "Qualif. Mondial",
        "International Friendly" to "Match amical", "Spanish LALIGA" to "LaLiga", "Spanish LaLiga" to "LaLiga",
        "UEFA Champions League" to "Ligue des champions", "Spanish Copa del Rey" to "Coupe du Roi", "Spanish Supercopa" to "Supercoupe", "Africa Cup of Nations" to "CAN",
        "Africa Cup of Nations Qualifying" to "Qualif. CAN", "FIFA Arab Cup" to "Coupe arabe",
    )

    fun fr(name: String) = FR[name] ?: name

    /** Calendrier d'équipe → cartes (gère score en texte ou en objet, statut à 2 endroits). */
    fun parseSchedule(json: String): List<SportCard> {
        val events = JSONObject(json).optJSONArray("events") ?: return emptyList()
        val out = ArrayList<SportCard>()
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            val comp = e.optJSONArray("competitions")?.optJSONObject(0) ?: continue
            val status = comp.optJSONObject("status") ?: e.optJSONObject("status")
            val type = status?.optJSONObject("type")
            val competitors = comp.optJSONArray("competitors") ?: continue
            var home: JSONObject? = null
            var away: JSONObject? = null
            for (k in 0 until competitors.length()) {
                val c = competitors.getJSONObject(k)
                if (c.optString("homeAway") == "away") away = c else if (home == null) home = c else away = c
            }
            if (home == null || away == null) continue
            val league = e.optJSONObject("league")?.optString("name")?.takeIf { it.isNotBlank() }
                ?: e.optJSONObject("seasonType")?.optString("name").orEmpty()
            out += SportCard(
                id = e.optString("id"),
                competition = LEAGUES[league] ?: league,
                line1 = fr(teamName(home)),
                line2 = fr(teamName(away)),
                score1 = score(home),
                score2 = score(away),
                time = parseDate(e.optString("date")),
                state = state(type),
                detail = type?.optString("shortDetail").orEmpty(),
            )
        }
        return out
    }

    private fun teamName(c: JSONObject): String {
        val t = c.optJSONObject("team") ?: return ""
        return t.optString("shortDisplayName").ifBlank { t.optString("displayName") }
    }

    private fun score(c: JSONObject): String {
        val s = c.opt("score") ?: return ""
        return when (s) {
            is JSONObject -> s.optString("displayValue")
            is String -> s
            else -> s.toString()
        }
    }

    private fun state(type: JSONObject?): MatchState = when (type?.optString("state")) {
        "in" -> MatchState.LIVE
        "post" -> MatchState.POST
        else -> MatchState.PRE
    }

    /** Pour une équipe : le match en cours, les 2 derniers résultats et les 2 prochains. */
    fun pickForTeam(cards: List<SportCard>, now: Long = System.currentTimeMillis()): List<SportCard> {
        val unique = cards.distinctBy { it.id }
        val live = unique.filter { it.state == MatchState.LIVE }
        val last = unique.filter { it.state == MatchState.POST }.sortedByDescending { it.time }.take(2)
        val next = unique.filter { it.state == MatchState.PRE && it.time > now - 3 * 3600_000L }
            .sortedBy { it.time }.take(2)
        return live + last + next
    }

    /** Événements UFC : la carte principale (« X vs. Y ») du prochain gala. */
    fun parseUfc(json: String): List<SportCard> {
        val events = JSONObject(json).optJSONArray("events") ?: return emptyList()
        val out = ArrayList<SportCard>()
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            val name = e.optString("name")
            val type = e.optJSONObject("status")?.optJSONObject("type")
            val head = name.substringBefore(':').trim()
            val main = name.substringAfter(':', "").trim()
                .ifBlank { mainEvent(e.optJSONArray("competitions")) }
            out += SportCard(
                id = "ufc-" + e.optString("id"),
                competition = "UFC",
                line1 = head,
                line2 = main,
                time = parseDate(e.optString("date")),
                state = state(type),
                detail = type?.optString("shortDetail").orEmpty(),
            )
        }
        return out
    }

    private fun mainEvent(comps: JSONArray?): String {
        val c = comps?.optJSONObject((comps.length() - 1).coerceAtLeast(0)) ?: return ""
        val cs = c.optJSONArray("competitors") ?: return ""
        return (0 until cs.length()).joinToString(" vs ") {
            cs.getJSONObject(it).optJSONObject("athlete")?.optString("shortName").orEmpty()
        }
    }

    fun parseDate(s: String): Long {
        if (s.isBlank()) return 0
        val clean = s.removeSuffix("Z")
        for (p in listOf("yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm")) {
            runCatching {
                return SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                    .parse(clean)!!.time
            }
        }
        return 0
    }

    private fun fmt(p: String, t: Long) = SimpleDateFormat(p, Locale.FRENCH).apply { timeZone = TORONTO }.format(t)

    /** « Aujourd'hui 15:00 », « Demain 20:45 », « Samedi 15:00 », « 16 janv. 17:00 ». */
    fun whenLabel(t: Long, now: Long = System.currentTimeMillis()): String {
        val hm = fmt("HH:mm", t)
        return when ((dayIndex(t) - dayIndex(now)).toInt()) {
            0 -> "Aujourd'hui $hm"
            1 -> "Demain $hm"
            in 2..6 -> fmt("EEEE", t).replaceFirstChar { it.uppercase() } + " $hm"
            else -> fmt("d MMM", t) + " $hm"
        }
    }

    fun isUfc(c: SportCard) = c.id.startsWith("ufc-")

    /** Trois infos au plus : match en cours ou prochain match, dernier résultat, prochain gala UFC. */
    fun forStrip(cards: List<SportCard>): List<SportCard> {
        val foot = cards.filter { !isUfc(it) }
        val current = foot.firstOrNull { it.state == MatchState.LIVE }
            ?: foot.filter { it.state == MatchState.PRE }.minByOrNull { it.time }
        val last = foot.filter { it.state == MatchState.POST }.maxByOrNull { it.time }
        val ufc = cards.filter { isUfc(it) && it.state != MatchState.POST }.minByOrNull { it.time }
        return listOfNotNull(current, last, ufc)
    }

    fun headline(c: SportCard): String = when {
        isUfc(c) -> c.line2.replace(" vs. ", " – ").replace(" vs ", " – ").ifBlank { c.line1 }
        c.state == MatchState.PRE -> "${c.line1} – ${c.line2}"
        else -> "${c.line1} ${c.score1} – ${c.score2} ${c.line2}"
    }

    fun subline(c: SportCard, now: Long = System.currentTimeMillis()): String = when {
        c.state == MatchState.LIVE -> "En direct" + (c.detail.takeIf { it.isNotBlank() }?.let { ", $it" } ?: "")
        isUfc(c) -> "${c.line1}, ${whenLabel(c.time, now)}"
        c.state == MatchState.POST -> listOf(c.competition, fmt("d MMM", c.time)).filter { it.isNotBlank() }.joinToString(", ")
        else -> listOf(whenLabel(c.time, now), c.competition).filter { it.isNotBlank() }.joinToString(", ")
    }

    private fun dayIndex(t: Long): Long {
        val off = TORONTO.getOffset(t)
        return Math.floorDiv(t + off, 86_400_000L)
    }
}
