package com.meschaines.tv

import org.junit.Test
import java.io.File

class CategoryTest {
    @Test
    fun printCategories() {
        val f = File("/tmp/dl/sports.m3u"); if (!f.exists()) return
        val list = M3uParser.parse(f.readText())
        for (id in listOf("foot", "combat", "bein")) {
            val c = Category.ALL.first { it.id == id }
            val r = list.filter(c.filter!!)
            println("CAT $id: ${r.size} -> " + r.joinToString(", ") { it.name })
        }
    }
}
