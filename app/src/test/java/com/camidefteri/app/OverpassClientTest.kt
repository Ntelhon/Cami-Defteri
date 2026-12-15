package com.camidefteri.app

import com.camidefteri.app.data.DistrictInfo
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
          {"type":"node","id":12,"lat":41.02,"lon":28.95,"tags":{"name":"Fatih Camii"}}
        ]}
    """.trimIndent()
    private val fatih = DistrictInfo(1, "Fatih", 41.01, 28.95)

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
        val result = client().fetchDistrict(fatih)
        assertEquals(listOf("Fatih Camii"), result.map { it.name })
        assertEquals("Fatih", result.single().district)
    }

    @Test
    fun busyMainServerIsRetriedAfterAskingForASlot() = runBlocking {
        main.enqueue(MockResponse().setResponseCode(429))
        main.enqueue(MockResponse().setResponseCode(504))
        main.enqueue(MockResponse().setBody(goodJson))
        assertEquals(1, client().fetchDistrict(fatih).size)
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
        client().fetchDistrict(fatih)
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
    fun districtQueryIsSmallAndTargetsOneArea() {
        val q = OverpassClient.districtQuery(223474)
        assertTrue(q.contains("area(id:3600223474)"))
        assertTrue(q.contains("[timeout:90]"))
        assertTrue(q.contains("[maxsize:134217728]"))
    }

    @Test
    fun parsesDistrictList() {
        val list = OverpassClient.parseDistricts("""
            {"elements":[
              {"type":"relation","id":5,"center":{"lat":41.01,"lon":28.95},"tags":{"name":"Fatih"}},
              {"type":"relation","id":6,"tags":{"name":"Üsküdar"}},
              {"type":"relation","id":7,"tags":{}}
            ]}
        """.trimIndent())
        assertEquals(listOf("Fatih", "Üsküdar"), list.map { it.name })
        assertNull(list[1].lat)
    }

    @Test
    fun partialResultWithRuntimeErrorRemarkIsRejected() = runBlocking {
        val partial = """{"remark":"runtime error: Query timed out in \"query\" at line 7 after 91 seconds.","elements":[]}"""
        repeat(3) { main.enqueue(MockResponse().setBody(partial)) }
        mirror.enqueue(MockResponse().setBody(errorPage))
        try {
            client().fetchDistrict(fatih)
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
            client().fetchDistrict(fatih)
            fail("expected failure")
        } catch (e: OverpassException) {
            assertEquals(OverpassFailure.SERVER, e.kind)
            assertTrue(e.message!!.contains("HTTP 500"))
        }
    }
}
