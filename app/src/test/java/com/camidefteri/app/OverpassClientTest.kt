package com.camidefteri.app

import com.camidefteri.app.data.OverpassClient
import com.camidefteri.app.data.OverpassException
import com.camidefteri.app.data.OverpassFailure
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OverpassClientTest {
    private val main = MockWebServer()
    private val mirror = MockWebServer()

    /** The real page a broken mirror returned with HTTP 200 (the bug seen in the app). */
    private val errorPage = javaClass.getResource("/overpass_error_page.html")!!.readText()
    private val goodJson = """
        {"elements":[
          {"type":"area","id":1,"tags":{"name":"Fatih"}},
          {"type":"node","id":12,"lat":41.02,"lon":28.95,"tags":{"name":"Fatih Camii"}}
        ]}
    """.trimIndent()

    @Before fun start() { main.start(); mirror.start() }
    @After fun stop() { main.shutdown(); mirror.shutdown() }

    private fun client() = OverpassClient(
        endpoints = listOf(main.url("/api/interpreter").toString(), mirror.url("/api/interpreter").toString()),
        retryDelaysMs = listOf(0, 0),
    )

    @Test
    fun htmlErrorPageWithStatus200IsRejectedAndNextServerIsUsed() = runBlocking {
        main.enqueue(MockResponse().setResponseCode(200).setBody(errorPage))
        mirror.enqueue(MockResponse().setBody(goodJson))
        val result = client().fetchIstanbulMosques()
        assertEquals(listOf("Fatih Camii"), result.map { it.name })
    }

    @Test
    fun busyMainServerIsRetried() = runBlocking {
        main.enqueue(MockResponse().setResponseCode(429))
        main.enqueue(MockResponse().setResponseCode(504))
        main.enqueue(MockResponse().setBody(goodJson))
        assertEquals(1, client().fetchIstanbulMosques().size)
        assertEquals(3, main.requestCount)
        assertEquals(0, mirror.requestCount)
    }

    @Test
    fun partialResultWithRuntimeErrorRemarkIsRejected() = runBlocking {
        val partial = """{"remark":"runtime error: Query timed out in \"query\" at line 7 after 301 seconds.","elements":[]}"""
        main.enqueue(MockResponse().setBody(partial))
        main.enqueue(MockResponse().setBody(partial))
        main.enqueue(MockResponse().setBody(partial))
        mirror.enqueue(MockResponse().setBody(errorPage))
        try {
            client().fetchIstanbulMosques()
            fail("expected failure")
        } catch (e: OverpassException) {
            assertEquals(OverpassFailure.BUSY, e.kind)
            assertTrue(e.message!!.contains("timed out"))
            assertTrue("mirror's real error is reported", e.message!!.contains("runtime error: open64"))
        }
    }

    @Test
    fun allServersBrokenGivesServerError() = runBlocking {
        main.enqueue(MockResponse().setResponseCode(200).setBody(errorPage))
        mirror.enqueue(MockResponse().setResponseCode(500).setBody("oops"))
        try {
            client().fetchIstanbulMosques()
            fail("expected failure")
        } catch (e: OverpassException) {
            assertEquals(OverpassFailure.SERVER, e.kind)
            assertTrue(e.message!!.contains("HTTP 500"))
        }
    }
}
