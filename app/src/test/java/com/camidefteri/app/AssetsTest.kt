package com.camidefteri.app

import com.camidefteri.app.data.BundledMosqueFile
import com.camidefteri.app.data.MosqueMerger
import com.camidefteri.app.data.SeedMosque
import com.camidefteri.app.domain.AchievementDef
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AssetsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun asset(name: String) = File("src/main/assets/$name").readText()

    @Test
    fun seedMosquesParse() {
        val seeds = json.decodeFromString<List<SeedMosque>>(asset("seed_mosques.json"))
        assertEquals("ids must be unique", seeds.size, seeds.map { it.id }.toSet().size)
        assertEquals("exactly 10 famous mosques", 10, seeds.count { it.famous })
        assertEquals("Famous 50 has exactly 50 mosques", 50, seeds.size)
        assertTrue(seeds.all { it.lat in 40.8..41.6 && it.lon in 27.9..29.95 })
        assertTrue(seeds.all { it.aliases.isNotEmpty() })
    }

    @Test
    fun achievementsParse() {
        val defs = json.decodeFromString<List<AchievementDef>>(asset("achievements.json"))
        assertEquals(defs.size, defs.map { it.id }.toSet().size)
        assertTrue(defs.all { it.tr != null && it.en != null })
    }

    @Test
    fun bundledMosquesAreValidAndMatchTheFamous50() {
        val bundle = json.decodeFromString(BundledMosqueFile.serializer(), asset("osm_mosques.json"))
        val ms = bundle.mosques
        assertTrue(ms.size > 2500)
        assertEquals("ids must be unique", ms.size, ms.map { it.id }.toSet().size)
        assertTrue(ms.all { it.id.startsWith("osm:") && !it.district.isNullOrBlank() })
        assertEquals(39, ms.map { it.district }.toSet().size)
        assertTrue(ms.all { it.lat in 40.7..41.7 && it.lon in 27.9..30.0 })

        val seeds = json.decodeFromString<List<SeedMosque>>(asset("seed_mosques.json"))
        val merged = MosqueMerger.merge(seeds, ms.map { it.toOsm() })
        val unmatched = merged.filter { it.curated && it.osmId == null }.map { it.id }
        println("curated without an OSM match: $unmatched")
        assertTrue("unmatched: $unmatched", unmatched.isEmpty())
    }
}
