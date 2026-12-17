package com.meschaines.tv

data class Channel(
    val name: String,
    val url: String,
    val logo: String?,
    val group: String?,
    val quality: String?,
    val tags: List<String>,
    val userAgent: String?,
    val referrer: String?,
) {
    val subtitle: String
        get() = listOfNotNull(
            group?.takeIf { it.isNotBlank() && it != "Undefined" },
            quality,
            tags.takeIf { it.isNotEmpty() }?.joinToString(" · "),
        ).joinToString(" · ")
}

data class Category(
    val id: String,
    val label: String,
    val icon: String,
    val paths: List<String>,
    val section: String? = null,
    val filter: ((Channel) -> Boolean)? = null,
) {
    val isFavorites get() = id == FAVORITES_ID

    companion object {
        const val FAVORITES_ID = "fav"

        val ALL = listOf(
            Category(FAVORITES_ID, "Favoris", "★", emptyList()),
            Category("dz", "Algérie", "🇩🇿", listOf("countries/dz.m3u"), section = "Pays"),
            Category("ma", "Maroc", "🇲🇦", listOf("countries/ma.m3u")),
            Category("fr", "France", "🇫🇷", listOf("countries/fr.m3u")),
            Category("ca", "Canada", "🇨🇦", listOf("countries/ca.m3u")),
            Category("bein", "beIN Sports", "📡", listOf("categories/sports.m3u", "countries/fr.m3u", "countries/ma.m3u", "countries/dz.m3u"), section = "Sport") {
                it.name.contains("bein", ignoreCase = true)
            },
            Category("foot", "Foot", "⚽", listOf("categories/sports.m3u")) { ch ->
                !ch.name.contains("bein", true) && FOOT.containsMatchIn(ch.name)
            },
            Category("combat", "Combat / MMA", "🥊", listOf("categories/sports.m3u")) { ch ->
                COMBAT.containsMatchIn(ch.name)
            },
            Category("sport", "Tout le sport", "🏆", listOf("categories/sports.m3u")),
        )

        private val FOOT = Regex(
            "foot|soccer|f[uú]tbol|futebol|calcio|alkass|al kass|arryadia|real madrid|mutv|bar[cç]a|chelsea|" +
                "liverpool|lfc|l'?[eé]quipe|laliga|la liga|premier league|bundesliga|serie a|ligue|goal|" +
                "\\bfc\\b|\\bac milan|inter tv|canal do inter|juventus|benfica|porto canal|sporting|galatasaray|" +
                "fenerbah|be[sş]ikta[sş]|ajax|psg|olympique|brondby|club tv|ad sports|dubai sports|on time sports|" +
                "ssc|arena sport|tudn|tyc sports|win sports",
            RegexOption.IGNORE_CASE,
        )
        private val COMBAT = Regex(
            "mma|ufc|fight|combat|combate|boxing|\\bbox\\b|wrestl|wwe|\\bpfl\\b|bellator|kickbox|glory|cage|kombat|one championship",
            RegexOption.IGNORE_CASE,
        )
    }
}

object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")
    private val qualityRegex = Regex("""\s*\((\d{3,4}p)\)""")
    private val tagRegex = Regex("""\s*\[([^\]]+)]""")

    fun parse(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        var attrs: Map<String, String> = emptyMap()
        var title: String? = null
        var ua: String? = null
        var ref: String? = null
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    attrs = attrRegex.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    title = nameAfterComma(line)
                    ua = attrs["http-user-agent"]
                    ref = attrs["http-referrer"]
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':')
                    when {
                        opt.startsWith("http-user-agent=") -> ua = opt.substringAfter('=')
                        opt.startsWith("http-referrer=") -> ref = opt.substringAfter('=')
                    }
                }
                line.isEmpty() || line.startsWith("#") -> Unit
                title != null -> {
                    if (line.startsWith("http://", true) || line.startsWith("https://", true))
                        out += build(title!!, line, attrs, ua, ref)
                    title = null; attrs = emptyMap(); ua = null; ref = null
                }
            }
        }
        return out
    }

    private fun nameAfterComma(line: String): String {
        var inQuotes = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes) return line.substring(i + 1).trim()
        }
        return line
    }

    private fun build(rawName: String, url: String, attrs: Map<String, String>, ua: String?, ref: String?): Channel {
        var name = rawName
        val quality = qualityRegex.find(name)?.groupValues?.get(1)
        name = qualityRegex.replace(name, "")
        val tags = tagRegex.findAll(name).map { translateTag(it.groupValues[1]) }.toList()
        name = tagRegex.replace(name, "").trim()
        return Channel(
            name = name.ifBlank { rawName },
            url = url,
            logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
            group = attrs["group-title"]?.split(';')?.firstOrNull()?.let { GROUPS_FR[it.lowercase()] ?: it },
            quality = quality,
            tags = tags,
            userAgent = ua?.takeIf { it.isNotBlank() },
            referrer = ref?.takeIf { it.isNotBlank() },
        )
    }

    private val GROUPS_FR = mapOf(
        "kids" to "Jeunesse", "news" to "Info", "general" to "Généraliste", "religious" to "Religion",
        "sports" to "Sport", "entertainment" to "Divertissement", "movies" to "Films", "music" to "Musique",
        "documentary" to "Documentaire", "cooking" to "Cuisine", "series" to "Séries", "culture" to "Culture",
        "education" to "Éducation", "lifestyle" to "Art de vivre", "comedy" to "Humour", "business" to "Économie",
        "travel" to "Voyage", "family" to "Famille", "animation" to "Animation", "classic" to "Classiques",
        "auto" to "Auto", "outdoor" to "Plein air", "science" to "Science", "weather" to "Météo",
        "shop" to "Shopping", "legislative" to "Parlement", "relax" to "Détente", "undefined" to "",
    )

    private fun translateTag(t: String) = when (t.lowercase()) {
        "not 24/7" -> "pas 24h/24"
        "geo-blocked" -> "géo-bloquée"
        else -> t
    }
}
