package com.camidefteri.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.camidefteri.app.data.MosqueRepository
import com.camidefteri.app.data.OverpassClient
import com.camidefteri.app.data.db.AppDatabase
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.domain.Goal
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.domain.MosqueWithStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class StagedLoadingTest {
    private lateinit var context: Application
    private lateinit var db: AppDatabase
    private val server = MockWebServer()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("cami_defteri", Context.MODE_PRIVATE).edit().clear().commit()
        db = AppDatabase.create(context, name = null)
        server.start()
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private fun repo() = MosqueRepository(
        context, db,
        OverpassClient(endpoints = listOf(server.url("/api/interpreter").toString()), retryDelaysMs = emptyList()),
    )

    @Test
    fun nearbyLoadAddsMosquesWithoutDeletingAnything() = runBlocking {
        val repo = repo()
        repo.ensureSeeded()
        server.enqueue(MockResponse().setBody("""
            {"elements":[
              {"type":"way","id":1,"center":{"lat":41.0163,"lon":28.9641},"tags":{"name":"Süleymaniye Camii"}},
              {"type":"node","id":2,"lat":41.0150,"lon":28.9600,"tags":{"name":"Mahalle Camii"}}
            ]}
        """.trimIndent()))
        repo.syncNearby(41.016, 28.964)

        val request = server.takeRequest().body.readUtf8()
        assertTrue("uses an around() query", request.contains("around%3A3000"))
        val all = repo.mosques.first().associateBy { it.id }
        assertEquals(51, all.size) // 50 curated + 1 new; Süleymaniye merged into its curated row
        assertEquals("osm:w1", all["suleymaniye"]?.osmId)
        assertNull("district comes later with the full download", all["osm:n2"]?.district)
        assertTrue(repo.nearbyLoaded)
        assertTrue(repo.needsInitialSync())
    }

    @Test
    fun updatedCuratedListAbsorbsExistingOsmRowAndKeepsCheckIns() = runBlocking {
        // An existing user whose data predates "Taksim Camii" being curated.
        db.mosqueDao().upsertAll(listOf(
            MosqueEntity("osm:w77", "Taksim Camii", 41.0372, 28.9850, "Beyoğlu", "EU", osmId = "osm:w77"),
        ))
        db.checkInDao().insert(CheckInEntity(mosqueId = "osm:w77", type = CheckInType.VISIT, timestamp = 1, verified = true))

        val repo = repo()
        repo.ensureSeeded()

        val all = repo.mosques.first().associateBy { it.id }
        assertNull("OSM row absorbed", all["osm:w77"])
        assertEquals("osm:w77", all["taksim"]?.osmId)
        assertEquals(41.0372, all["taksim"]!!.lat, 1e-9)
        assertEquals("taksim", repo.checkIns.first().single().mosqueId)
    }

    @Test
    fun goalsDefaultToFamous50AndPersist() {
        val repo = repo()
        assertEquals(Goal.Famous50, Goal.parse(repo.goal))
        repo.goal = Goal.District("Fatih").key
        assertEquals(Goal.District("Fatih"), Goal.parse(repo().goal))
        assertEquals(Goal.Famous50, Goal.parse("nonsense"))
    }

    @Test
    fun goalProgressCountsOnlyMatchingMosques() {
        val items = listOf(
            MosqueWithStatus(MosqueEntity("a", "A", 0.0, 0.0, "Fatih", "EU", curated = true), MosqueStatus.VISITED),
            MosqueWithStatus(MosqueEntity("b", "B", 0.0, 0.0, "Fatih", "EU", curated = true), MosqueStatus.NONE),
            MosqueWithStatus(MosqueEntity("c", "C", 0.0, 0.0, "Üsküdar", "AS"), MosqueStatus.PRAYED),
        )
        assertEquals(1 to 2, Goal.Famous50.progress(items).let { it.visited to it.total })
        assertEquals(2 to 3, Goal.All.progress(items).let { it.visited to it.total })
        assertEquals(1 to 1, Goal.District("Üsküdar").progress(items).let { it.visited to it.total })
    }
}
