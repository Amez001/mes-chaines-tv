package com.meschaines.accueil

import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardTest {

    @Test fun scheduleParse() {
        val json = """{"events":[
          {"id":"1","date":"2026-07-03T03:00Z","league":{"name":"FIFA World Cup"},
           "competitions":[{"status":{"type":{"state":"post","shortDetail":"FT"}},"competitors":[
             {"homeAway":"home","team":{"displayName":"Switzerland","shortDisplayName":"Switzerland"},"score":{"value":2.0,"displayValue":"2"}},
             {"homeAway":"away","team":{"displayName":"Algeria","shortDisplayName":"Algeria"},"score":{"value":0.0,"displayValue":"0"}}]}]},
          {"id":"2","date":"2027-03-25T19:00Z","league":{"name":"International Friendly"},
           "competitions":[{"status":{"type":{"state":"pre"}},"competitors":[
             {"homeAway":"home","team":{"shortDisplayName":"Algeria"}},{"homeAway":"away","team":{"shortDisplayName":"Senegal"}}]}]}
        ]}"""
        val cards = SportApi.parseSchedule(json)
        assertEquals(2, cards.size)
        assertEquals("Suisse", cards[0].line1); assertEquals("Algérie", cards[0].line2)
        assertEquals("2", cards[0].score1); assertEquals(MatchState.POST, cards[0].state)
        assertEquals("Coupe du monde", cards[0].competition)
        assertEquals("Match amical", cards[1].competition)
        val picked = SportApi.pickForTeam(cards, now = SportApi.parseDate("2026-12-17T14:00Z"))
        assertEquals(listOf("1", "2"), picked.map { it.id })
    }

    @Test fun ufcParse() {
        val json = """{"events":[{"id":"9","date":"2027-01-16T22:00Z","name":"UFC Fight Night: Rodriguez vs. Garcia",
            "status":{"type":{"state":"pre"}},"competitions":[]}]}"""
        val c = SportApi.parseUfc(json).single()
        assertEquals("UFC Fight Night", c.line1); assertEquals("Rodriguez vs. Garcia", c.line2)
    }

    @Test fun nextLine() {
        val now = SportApi.parseDate("2026-12-17T19:35Z")
        val barca = SportCard("a", "LaLiga", "Barça", "Valencia", time = SportApi.parseDate("2026-12-20T20:00Z"), state = MatchState.PRE)
        assertEquals("Barça – Valencia, dimanche à 15:00", SportApi.nextLine(listOf(barca), now))
        val ufc = SportCard("ufc-1", "UFC", "UFC 330", "Jones vs. Aspinall", time = SportApi.parseDate("2026-12-19T03:00Z"), state = MatchState.PRE)
        assertEquals("UFC, Jones – Aspinall demain à 22:00", SportApi.nextLine(listOf(barca, ufc), now))
    }

    @Test fun photoParse() {
        val json = """{"images":[{"startdate":"20261216","url":"/th?id=OHR.Pokljuka_FR-CA8040336460_1920x1080.jpg&rf=x","urlbase":"/th?id=OHR.Pokljuka_FR-CA8040336460",
            "copyright":"Forêt d'épicéas et montagnes au lever du soleil, Pokljuka, Slovénie (© 24K-Production/Alamy)"}]}"""
        val i = PhotoApi.parse(json)!!
        assertEquals("https://www.bing.com/th?id=OHR.Pokljuka_FR-CA8040336460_1920x1080.jpg", i.url)
        assertEquals("Forêt d'épicéas et montagnes au lever du soleil, Pokljuka, Slovénie", i.caption)
    }

    @Test fun weatherParse() {
        val json = """{"current":{"temperature_2m":-3.4,"apparent_temperature":-9.1,"weather_code":71,"wind_speed_10m":18.2,"is_day":1},
            "daily":{"time":["2026-12-17","2026-12-18","2026-12-19","2026-12-20"],"weather_code":[71,3,0,61],
            "temperature_2m_max":[-1,-2.6,1.2,4],"temperature_2m_min":[-6,-8,-5,0]}}"""
        val w = WeatherApi.parse(json)
        assertEquals(-3, w.temp); assertEquals(-9, w.feels); assertEquals(3, w.days.size)
        assertEquals("Ven", w.days[0].day)
    }

    @Test fun defaultApps() {
        val apps = listOf(
            "com.amazon.avod.thirdpartyclient" to "Prime Video", "com.spotify.tv.android" to "Spotify",
            "com.netflix.ninja" to "Netflix", "com.meschaines.tv" to "Mes Chaînes TV", "com.meschaines.tableau" to "Mon Tableau",
            "com.amazon.firetv.youtube" to "YouTube", "com.facebook.katana" to "Facebook",
        )
        assertEquals(
            listOf("com.meschaines.tv", "com.meschaines.tableau", "com.netflix.ninja", "com.amazon.firetv.youtube", "com.amazon.avod.thirdpartyclient"),
            AppStore.defaultSelection(apps)
        )
    }
}
