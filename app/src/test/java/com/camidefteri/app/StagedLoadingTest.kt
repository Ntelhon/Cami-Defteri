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
    private lateinit var fake: FakeOverpass

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("cami_defteri", Context.MODE_PRIVATE).edit().clear().commit()
        db = AppDatabase.create(context, name = null)
        fake = FakeOverpass()
    }

    @After
    fun tearDown() {
        db.close()
        fake.shutdown()
    }

    private fun repo() = MosqueRepository(
        context, db,
        OverpassClient(endpoints = listOf(fake.url), retryDelaysMs = emptyList()),
    )

    @Test
    fun nearbyLoadAddsMosquesWithoutDeletingAnything() = runBlocking {
        val repo = repo()
        repo.ensureSeeded()
        fake.enqueue(MockResponse().setBody("""
            {"elements":[
              {"type":"way","id":1,"center":{"lat":41.0163,"lon":28.9641},"tags":{"name":"Süleymaniye Camii"}},
              {"type":"node","id":2,"lat":41.0150,"lon":28.9600,"tags":{"name":"Mahalle Camii"}}
            ]}
        """.trimIndent()))
        repo.syncNearby(41.016, 28.964)

        assertTrue("uses an around() query", fake.queries.single().contains("around:3000"))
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

    private fun mosquesJson(vararg m: Triple<Long, String, Pair<Double, Double>>) = MockResponse().setBody(
        "{\"elements\":[" + m.joinToString(",") { (id, name, p) ->
            "{\"type\":\"node\",\"id\":$id,\"lat\":${p.first},\"lon\":${p.second},\"tags\":{\"name\":\"$name\"}}"
        } + "]}"
    )

    @Test
    fun fullSyncGoesDistrictByDistrictNearestFirstAndResumesAfterFailure() = runBlocking {
        val repo = repo()
        repo.ensureSeeded()
        var uskudarFails = true
        fake.route = { q ->
            when {
                q.contains("out tags center") -> districtsJsonBig()
                q.contains("area(id:3600000001)") -> mosquesJson(Triple(10, "Fatih Mahalle Camii", 41.01 to 28.94))
                q.contains("area(id:3600000002)") ->
                    if (uskudarFails) MockResponse().setResponseCode(429)
                    else mosquesJson(Triple(20, "Üsküdar Mahalle Camii", 41.02 to 29.04))
                else -> mosquesJson()
            }
        }
        // User is in Fatih: Fatih first, then Üsküdar.
        repo.syncNearby(41.01, 28.95) // stores the origin (nearby answer: no mosques)
        assertTrue(!repo.syncFromOsm(willRetry = true))
        assertTrue(repo.syncState.value is com.camidefteri.app.data.SyncState.Retrying)
        assertTrue("Fatih saved before the failure", repo.mosques.first().any { it.id == "osm:n10" && it.district == "Fatih" })
        val firstOrder = fake.queries.filter { it.contains("area(id:") }.map { Regex("area\\(id:36000000(\\d+)").find(it)!!.groupValues[1] }
        assertEquals("01", firstOrder.first())

        uskudarFails = false
        fake.queries.clear()
        assertTrue(repo.syncFromOsm())
        val secondRun = fake.queries.filter { it.contains("area(id:") }
        assertTrue("Fatih not downloaded again", secondRun.none { it.contains("area(id:3600000001)") })
        assertTrue(repo.mosques.first().any { it.id == "osm:n20" && it.district == "Üsküdar" })
        assertTrue(!repo.needsInitialSync())
    }

    @Test
    fun districtRefreshRemovesMosquesDeletedFromOsmButKeepsVisitedOnes() = runBlocking {
        db.mosqueDao().upsertAll(listOf(
            MosqueEntity("osm:n90", "Gone", 41.0, 28.9, "District 05", "EU", osmId = "osm:n90"),
            MosqueEntity("osm:n91", "Gone but visited", 41.0, 28.9, "District 05", "EU", osmId = "osm:n91"),
        ))
        db.checkInDao().insert(CheckInEntity(mosqueId = "osm:n91", type = CheckInType.VISIT, timestamp = 1, verified = true))
        val repo = repo()
        repo.ensureSeeded()
        fake.route = { q ->
            when {
                q.contains("out tags center") -> districtsJsonBig()
                q.contains("area(id:3600000005)") -> mosquesJson(Triple(92, "New", 41.0 to 28.9))
                else -> mosquesJson()
            }
        }
        assertTrue(repo.syncFromOsm())
        val ids = repo.mosques.first().map { it.id }.toSet()
        assertTrue("osm:n92" in ids)
        assertTrue("osm:n91" in ids)
        assertTrue("osm:n90" !in ids)
    }

    /** 32 districts: Fatih and Üsküdar plus "District NN" placeholders far away. */
    private fun districtsJsonBig(): MockResponse {
        val list = mutableListOf(
            """{"type":"relation","id":1,"center":{"lat":41.01,"lon":28.95},"tags":{"name":"Fatih"}}""",
            """{"type":"relation","id":2,"center":{"lat":41.02,"lon":29.03},"tags":{"name":"Üsküdar"}}""",
        )
        for (i in 3..32) {
            list += """{"type":"relation","id":$i,"center":{"lat":${41.5 + i / 100.0},"lon":28.5},"tags":{"name":"District ${"%02d".format(i)}"}}"""
        }
        return MockResponse().setBody("{\"elements\":[" + list.joinToString(",") + "]}")
    }
}
