package com.meschaines.tv

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ParserTest {
    @Test
    fun parsesRealPlaylists() {
        for (n in listOf("dz", "ma", "fr", "ca", "sports")) {
            val f = File("/tmp/dl/$n.m3u")
            if (!f.exists()) continue
            val list = M3uParser.parse(f.readText())
            val bein = list.filter { it.name.contains("bein", true) }
            println("$n: ${list.size} chaînes, beIN=${bein.size}, avec UA/referer=${list.count { it.userAgent != null || it.referrer != null }}")
            list.take(3).forEach { println("   ${it.name} | ${it.subtitle} | ${it.url}") }
            assertTrue(list.isNotEmpty())
            assertTrue(list.all { it.url.startsWith("http") && it.name.isNotBlank() })
        }
    }
}
