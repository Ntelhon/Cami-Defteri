package com.camidefteri.app

import com.camidefteri.app.data.OverpassClient
import org.junit.Assert.assertEquals
import org.junit.Test

class OverpassParserTest {
    private val sample = """
        {"elements":[
          {"type":"area","id":3600001,"tags":{"name":"Fatih","admin_level":"6"}},
          {"type":"way","id":10,"center":{"lat":41.0162,"lon":28.9640},"tags":{"name":"Süleymaniye Camii","amenity":"place_of_worship"}},
          {"type":"node","id":11,"lat":41.01625,"lon":28.96405,"tags":{"name":"Süleymaniye Camii"}},
          {"type":"node","id":12,"lat":41.0200,"lon":28.9500,"tags":{"name":"Fatih Camii"}},
          {"type":"area","id":3600002,"tags":{"name":"Üsküdar"}},
          {"type":"node","id":12,"lat":41.0200,"lon":28.9500,"tags":{"name":"Fatih Camii"}},
          {"type":"node","id":13,"lat":41.0270,"lon":29.0155,"tags":{"name":"Mihrimah Sultan Camii","name:tr":"Mihrimah Sultan Camii"}}
        ]}
    """.trimIndent()

    @Test
    fun parsesDistrictsAndDedupes() {
        val result = OverpassClient.parse(sample)
        // node 11 is the same building as way 10; node 12 repeated on a border is kept once.
        assertEquals(listOf("osm:w10", "osm:n12", "osm:n13"), result.map { it.osmId })
        assertEquals("Fatih", result.first { it.osmId == "osm:n12" }.district)
        assertEquals("Üsküdar", result.first { it.osmId == "osm:n13" }.district)
    }
}
