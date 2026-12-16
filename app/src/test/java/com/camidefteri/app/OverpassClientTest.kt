package com.camidefteri.app

import com.camidefteri.app.data.OverpassClient
import com.camidefteri.app.data.OverpassException
import com.camidefteri.app.data.OverpassFailure
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OverpassClientTest {
    private val main = FakeOverpass()
    private val mirror = FakeOverpass()

    /** The real page a broken mirror returned with HTTP 200 (the bug seen in v0.2.0). */
    private val errorPage = javaClass.getResource("/overpass_error_page.html")!!.readText()
    private val goodJson = """
        {"elements":[
          {"type":"area","id":3600000001,"tags":{"name":"Fatih"}},
          {"type":"node","id":12,"lat":41.02,"lon":28.95,"tags":{"name":"Fatih Camii"}}
        ]}
    """.trimIndent()

    @After fun stop() { main.shutdown(); mirror.shutdown() }

    private fun client(maxSlotWaitMs: Long = 60_000) = OverpassClient(
        endpoints = listOf(main.url, mirror.url),
        retryDelaysMs = listOf(0, 0),
        maxSlotWaitMs = maxSlotWaitMs,
    )

    @Test
    fun htmlErrorPageWithStatus200IsRejectedAndNextServerIsUsed() = runBlocking {
        repeat(3) { main.enqueue(MockResponse().setResponseCode(200).setBody(errorPage)) }
        mirror.enqueue(MockResponse().setBody(goodJson))
        val result = client().fetchIstanbulMosques()
        assertEquals(listOf("Fatih Camii"), result.map { it.name })
        assertEquals("Fatih", result.single().district)
    }

    @Test
    fun busyMainServerIsRetriedAfterAskingForASlot() = runBlocking {
        main.enqueue(MockResponse().setResponseCode(429))
        main.enqueue(MockResponse().setResponseCode(504))
        main.enqueue(MockResponse().setBody(goodJson))
        assertEquals(1, client().fetchIstanbulMosques().size)
        assertEquals(3, main.queries.size)
        assertEquals("slot checked before each attempt", 3, main.statusRequests)
        assertEquals(0, mirror.queries.size)
        assertEquals("mirrors don't get status checks", 0, mirror.statusRequests)
    }

    @Test
    fun waitsUntilTheAnnouncedSlotIsFree() = runBlocking {
        main.status = "Rate limit: 2\nSlot available after: 2026-12-15T21:15:03Z, in 1 seconds.\n"
        main.enqueue(MockResponse().setBody(goodJson))
        val start = System.nanoTime()
        client().fetchIstanbulMosques()
        val waitedMs = (System.nanoTime() - start) / 1_000_000
        assertTrue("waited ${waitedMs}ms", waitedMs >= 1_000)
    }

    @Test
    fun slotStatusParsing() {
        assertEquals(0, OverpassClient.slotWaitSeconds("Rate limit: 2\n2 slots available now.\n"))
        assertEquals(0, OverpassClient.slotWaitSeconds("Rate limit: 2\n1 slot available now.\nSlot available after: x, in 40 seconds."))
        assertEquals(7, OverpassClient.slotWaitSeconds("Slot available after: a, in 7 seconds.\nSlot available after: b, in 30 seconds.\n"))
        assertNull(OverpassClient.slotWaitSeconds("something else"))
    }

    @Test
    fun fullQueryWalksEveryDistrict() {
        val q = OverpassClient.FULL_QUERY
        assertTrue(q.contains("foreach.districts"))
        assertTrue(q.contains("[timeout:300]"))
    }

    @Test
    fun partialResultWithRuntimeErrorRemarkIsRejected() = runBlocking {
        val partial = """{"remark":"runtime error: Query timed out in \"query\" at line 7 after 91 seconds.","elements":[]}"""
        repeat(3) { main.enqueue(MockResponse().setBody(partial)) }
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
