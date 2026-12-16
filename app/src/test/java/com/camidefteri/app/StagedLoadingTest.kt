package com.camidefteri.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.camidefteri.app.data.BackupMosque
import com.camidefteri.app.data.BundledMosqueFile
import com.camidefteri.app.data.MosqueRepository
import com.camidefteri.app.data.SyncState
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
        bundled = { null },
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

    /** A full-download answer: Fatih with [extra] mosques plus 100 filler mosques in "District 05". */
    private fun fullJson(vararg extra: Triple<Long, String, Pair<Double, Double>>): MockResponse {
        val els = mutableListOf("""{"type":"area","id":3600000001,"tags":{"name":"Fatih"}}""")
        extra.forEach { (id, name, p) ->
            els += """{"type":"node","id":$id,"lat":${p.first},"lon":${p.second},"tags":{"name":"$name"}}"""
        }
        els += """{"type":"area","id":3600000005,"tags":{"name":"District 05"}}"""
        for (i in 1000..1099) {
            els += """{"type":"node","id":$i,"lat":${41.1 + (i - 1000) / 500.0},"lon":28.5,"tags":{"name":"Filler $i"}}"""
        }
        return MockResponse().setBody("{\"elements\":[" + els.joinToString(",") + "]}")
    }

    @Test
    fun busyFullSyncShowsRetryingThenReplacesDataButKeepsVisitedMosques() = runBlocking {
        db.mosqueDao().upsertAll(listOf(
            MosqueEntity("osm:n90", "Gone", 41.0, 28.9, "Fatih", "EU", osmId = "osm:n90"),
            MosqueEntity("osm:n91", "Gone but visited", 41.0, 28.9, "Fatih", "EU", osmId = "osm:n91"),
        ))
        db.checkInDao().insert(CheckInEntity(mosqueId = "osm:n91", type = CheckInType.VISIT, timestamp = 1, verified = true))
        val repo = repo()
        repo.ensureSeeded()
        fake.enqueue(MockResponse().setResponseCode(429))
        assertTrue(!repo.syncFromOsm(willRetry = true))
        assertTrue(repo.syncState.value is SyncState.Retrying)

        fake.enqueue(fullJson(Triple(10, "Fatih Mahalle Camii", 41.01 to 28.94)))
        val ok = repo.syncFromOsm()
        assertTrue(repo.lastSyncError ?: "", ok)
        assertEquals("one query per attempt", 2, fake.queries.size)
        val all = repo.mosques.first().associateBy { it.id }
        assertEquals("Fatih", all["osm:n10"]?.district)
        assertTrue("osm:n91" in all)
        assertTrue("osm:n90" !in all)
        assertTrue(!repo.needsInitialSync())
    }

    @Test
    fun bundledDataFillsTheMapWithoutDownloading() = runBlocking {
        val bundle = BundledMosqueFile(
            generatedAt = 1_700_000_000_000,
            mosques = listOf(
                BackupMosque("osm:w1", "Süleymaniye Camii", 41.0163, 28.9641, "Fatih"),
                BackupMosque("osm:n5", "Mahalle Camii", 41.05, 29.02, "Üsküdar"),
            ),
        )
        val repo = MosqueRepository(context, db, OverpassClient(endpoints = listOf(fake.url), retryDelaysMs = emptyList())) { bundle }
        repo.ensureSeeded()
        val all = repo.mosques.first().associateBy { it.id }
        assertEquals(51, all.size)
        assertEquals("osm:w1", all["suleymaniye"]?.osmId)
        assertEquals("Üsküdar", all["osm:n5"]?.district)
        assertTrue("no download needed", !repo.needsInitialSync())
        assertEquals(0, fake.queries.size)
    }

    @Test
    fun backupCarriesMosquesSoARestoreWorksOffline() = runBlocking {
        val repo = repo()
        repo.ensureSeeded()
        fake.enqueue(fullJson(Triple(10, "Fatih Mahalle Camii", 41.01 to 28.94)))
        assertTrue(repo.syncFromOsm())
        repo.addCheckIn(repo.mosques.first().first { it.id == "osm:n10" }, CheckInType.VISIT, null, null, null, null, verified = true)
        val text = repo.exportBackup()

        val fresh = AppDatabase.create(context, name = null)
        context.getSharedPreferences("cami_defteri", Context.MODE_PRIVATE).edit().clear().commit()
        val repo2 = MosqueRepository(context, fresh, OverpassClient(endpoints = listOf(fake.url), retryDelaysMs = emptyList())) { null }
        repo2.ensureSeeded()
        assertEquals(1, repo2.importBackup(text))
        val restored = repo2.mosques.first().associateBy { it.id }
        assertEquals("Fatih", restored["osm:n10"]?.district)
        assertTrue(restored.size > 100)
        fresh.close()
    }

    @Test
    fun firstLaunchWithTheRealBundledDataNeedsNoDownload() = runBlocking {
        val repo = MosqueRepository(context, db, OverpassClient(endpoints = listOf(fake.url), retryDelaysMs = emptyList()))
        repo.ensureSeeded()
        val all = repo.mosques.first()
        assertTrue("got ${all.size}", all.size > 2700)
        assertTrue("every famous mosque found its OSM twin", all.filter { it.curated }.all { it.osmId != null })
        assertEquals(50, all.count { it.curated })
        assertTrue(all.all { it.district != null })
        assertTrue(!repo.needsInitialSync())
        assertEquals(0, fake.queries.size)
    }
}
