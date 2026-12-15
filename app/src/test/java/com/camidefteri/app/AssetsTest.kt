package com.camidefteri.app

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
}
