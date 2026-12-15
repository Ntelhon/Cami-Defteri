package com.camidefteri.app

import com.camidefteri.app.data.MosqueMerger
import com.camidefteri.app.data.OsmMosque
import com.camidefteri.app.data.SeedMosque
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MosqueMergerTest {
    private val seeds = listOf(
        SeedMosque("ayasofya", "Ayasofya", listOf("ayasofya"), 41.0086, 28.9802, "Fatih", famous = true),
        SeedMosque("mihrimah_edirnekapi", "Mihrimah (Edirnekapı)", listOf("mihrimah"), 41.0290, 28.9330, "Fatih"),
        SeedMosque("mihrimah_uskudar", "Mihrimah (Üsküdar)", listOf("mihrimah"), 41.0270, 29.0155, "Üsküdar"),
        SeedMosque("missing", "Not in OSM", listOf("zzz"), 41.0, 29.0, "Fatih"),
    )
    private val osm = listOf(
        OsmMosque("osm:w1", "Ayasofya-i Kebir Cami-i Şerifi", 41.00855, 28.98015, "Fatih"),
        OsmMosque("osm:w2", "Küçük Ayasofya Camii", 41.0027, 28.9727, "Fatih"),
        OsmMosque("osm:w3", "Mihrimah Sultan Camii", 41.0292, 28.9332, "Fatih"),
        OsmMosque("osm:w4", "Mihrimah Sultan Camii", 41.0269, 29.0153, "Üsküdar"),
        OsmMosque("osm:n5", "Mahalle Mescidi", 41.05, 28.95, "Eyüpsultan"),
    )

    @Test
    fun matchesSeedsByNameAndDistance() {
        val merged = MosqueMerger.merge(seeds, osm).associateBy { it.id }
        assertEquals("osm:w1", merged["ayasofya"]?.osmId)
        assertEquals("osm:w3", merged["mihrimah_edirnekapi"]?.osmId)
        assertEquals("osm:w4", merged["mihrimah_uskudar"]?.osmId)
        assertEquals("AS", merged["mihrimah_uskudar"]?.side)
        assertNull(merged["missing"]?.osmId)
        // Unmatched OSM mosques are kept with their OSM id; matched ones are not duplicated.
        assertTrue("osm:w2" in merged)
        assertTrue("osm:n5" in merged)
        assertTrue("osm:w1" !in merged)
        assertEquals(seeds.size + 2, merged.size)
    }
}
