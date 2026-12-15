package com.camidefteri.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class OsmMosque(
    val osmId: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val district: String?,
)

/**
 * Downloads every named mosque in Istanbul province from the OpenStreetMap Overpass API,
 * grouped by district (admin_level=6).
 */
class OverpassClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .callTimeout(360, TimeUnit.SECONDS)
        .build(),
) {
    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )

    suspend fun fetchIstanbulMosques(): List<OsmMosque> = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        for (url in endpoints) {
            try {
                return@withContext parse(download(url))
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Overpass unavailable")
    }

    private fun download(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "CamiDefteri/0.1 (Android app)")
            .post(FormBody.Builder().add("data", QUERY).build())
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: throw IOException("Empty response")
        }
    }

    companion object {
        /**
         * For every district, the query first outputs the district area itself, then the
         * mosques inside it. The parser walks the elements in order and remembers the
         * current district.
         */
        val QUERY = """
            [out:json][timeout:300];
            area["name"="İstanbul"]["admin_level"="4"]["boundary"="administrative"]->.ist;
            rel(area.ist)["boundary"="administrative"]["admin_level"="6"];
            map_to_area->.districts;
            foreach.districts->.d(
              .d out tags;
              nwr["amenity"="place_of_worship"]["religion"="muslim"]["name"](area.d)(area.ist);
              out center tags;
            );
        """.trimIndent()

        private val json = Json { ignoreUnknownKeys = true }

        fun parse(body: String): List<OsmMosque> {
            val root = json.parseToJsonElement(body).jsonObject
            val elements = root["elements"]?.jsonArray ?: return emptyList()
            val result = LinkedHashMap<String, OsmMosque>()
            var district: String? = null
            for (el in elements) {
                val o = el.jsonObject
                val type = o["type"]?.jsonPrimitive?.contentOrNull ?: continue
                val tags = o["tags"] as? JsonObject
                if (type == "area") {
                    district = tags?.get("name")?.jsonPrimitive?.contentOrNull
                    continue
                }
                val id = o["id"]?.jsonPrimitive?.longOrNull ?: continue
                val key = "${type.first()}$id"
                if (key in result) continue // on a border: keep the first district
                val name = tags?.get("name:tr")?.jsonPrimitive?.contentOrNull
                    ?: tags?.get("name")?.jsonPrimitive?.contentOrNull
                    ?: continue
                val center = o["center"] as? JsonObject
                val lat = (center?.get("lat") ?: o["lat"])?.jsonPrimitive?.doubleOrNull ?: continue
                val lon = (center?.get("lon") ?: o["lon"])?.jsonPrimitive?.doubleOrNull ?: continue
                result[key] = OsmMosque("osm:$key", name.trim(), lat, lon, district)
            }
            return dedupe(result.values.toList())
        }

        /** The same mosque is often mapped twice (building outline + node). */
        fun dedupe(items: List<OsmMosque>): List<OsmMosque> {
            val kept = ArrayList<OsmMosque>()
            // Prefer ways/relations (building outlines) over nodes.
            val sorted = items.sortedBy { if (it.osmId.startsWith("osm:n")) 1 else 0 }
            val byName = HashMap<String, MutableList<OsmMosque>>()
            for (m in sorted) {
                val key = Districts.normalize(m.name)
                val sameName = byName.getOrPut(key) { mutableListOf() }
                val dup = sameName.any { Geo.distanceMeters(it.lat, it.lon, m.lat, m.lon) < 80 }
                if (!dup) {
                    sameName += m
                    kept += m
                }
            }
            return kept
        }
    }
}
