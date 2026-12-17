package com.meschaines.tv

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthTest {
    private fun ch(url: String) = Channel("t", url, null, null, null, emptyList(), null, null)

    @Test
    fun probes() {
        val routes = mapOf(
            "/ok.m3u8" to MockResponse().setBody("#EXTM3U\n#EXTINF:6,\nseg1.ts\n"),
            "/master.m3u8" to MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/index.m3u8\n"),
            "/low/index.m3u8" to MockResponse().setBody("#EXTM3U\n#EXTINF:6,\nseg.ts\n"),
            "/master-dead.m3u8" to MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nnope.m3u8\n"),
            "/html.m3u8" to MockResponse().setBody("<html>blocked</html>"),
            "/redir.m3u8" to MockResponse().setResponseCode(302).addHeader("Location", "/master.m3u8"),
        )
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = routes[request.path] ?: MockResponse().setResponseCode(404)
        }
        server.start()
        val r = listOf("ok", "master", "master-dead", "html", "gone", "redir")
            .associateWith { Health.probe(ch(server.url("/$it.m3u8").toString())) }
        server.shutdown()
        println("PROBE $r")
        assertEquals(mapOf("ok" to true, "master" to true, "master-dead" to false, "html" to false, "gone" to false, "redir" to true), r)
        assertEquals(false, Health.probe(ch("http://127.0.0.1:1/x.m3u8")))
    }
}
