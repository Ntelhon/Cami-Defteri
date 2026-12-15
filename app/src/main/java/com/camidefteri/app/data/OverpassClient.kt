package com.camidefteri.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/** Why a download failed, so the UI can show a helpful message. */
enum class OverpassFailure { NETWORK, BUSY, SERVER }

class OverpassException(val kind: OverpassFailure, message: String) : IOException(message)

/**
 * Downloads named mosques in Istanbul from the OpenStreetMap Overpass API: around a
 * point (fast first load) or one district (admin_level=6) at a time.
 *
 * Public Overpass servers are often busy or broken. They return HTTP 429/504 when busy,
 * and some answer HTTP 200 with an HTML error page or a truncated JSON with a "remark".
 * Each response is checked, busy servers are retried with backoff, and the next server
 * is tried after that.
 */
/** An Istanbul district (admin_level=6 relation) and its centre, for ordering by distance. */
data class DistrictInfo(val relId: Long, val name: String, val lat: Double?, val lon: Double?)

class OverpassClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(200, TimeUnit.SECONDS)
        .build(),
    private val endpoints: List<String> = DEFAULT_ENDPOINTS,
    private val retryDelaysMs: List<Long> = listOf(5_000, 15_000, 30_000),
    /** Longest wait for a free query slot announced by /api/status. */
    private val maxSlotWaitMs: Long = 60_000,
) {
    /** The districts of Istanbul (cheap: tags and centres only). */
    suspend fun fetchDistricts(): List<DistrictInfo> = withEndpoints(retryDelaysMs) { url ->
        parseDistricts(download(url, DISTRICTS_QUERY))
    }

    /** The mosques of one district. Small queries like this are rarely refused by busy servers. */
    suspend fun fetchDistrict(d: DistrictInfo): List<OsmMosque> = withEndpoints(retryDelaysMs) { url ->
        parse(download(url, districtQuery(d.relId))).map { it.copy(district = d.name) }
    }

    /**
     * Fast first load: only the mosques within [radiusMeters] of a point. These come
     * without a district; the district download fills it in later.
     */
    suspend fun fetchNearby(lat: Double, lon: Double, radiusMeters: Int = NEARBY_RADIUS_M): List<OsmMosque> =
        withEndpoints(retryDelaysMs.take(1)) { url -> parse(download(url, nearbyQuery(lat, lon, radiusMeters))) }

    /**
     * Tries each server in turn. The main server gets retries: before each attempt it is
     * asked (via /api/status) when the next query slot opens, and we wait for that.
     */
    private suspend fun <T> withEndpoints(retryDelays: List<Long>, block: (String) -> T): T = withContext(Dispatchers.IO) {
        val errors = mutableListOf<OverpassException>()
        for ((index, url) in endpoints.withIndex()) {
            val delays = if (index == 0) retryDelays else emptyList()
            var attempt = 0
            while (true) {
                if (index == 0) waitForSlot(url)
                try {
                    return@withContext block(url)
                } catch (e: OverpassException) {
                    if (e.kind == OverpassFailure.BUSY && attempt < delays.size) {
                        delay(delays[attempt++])
                        continue
                    }
                    errors += e.withHost(url)
                    break
                }
            }
        }
        throw summarize(errors)
    }

    /** Overpass limits concurrent queries per user; /api/status says when a slot frees up. */
    private suspend fun waitForSlot(interpreterUrl: String) {
        val statusUrl = interpreterUrl.replace("/interpreter", "/status")
        if (statusUrl == interpreterUrl) return
        val body = try {
            http.newCall(Request.Builder().url(statusUrl).header("User-Agent", USER_AGENT).build()).execute().use {
                if (it.isSuccessful) it.body?.string() else null
            }
        } catch (e: IOException) {
            null
        } ?: return
        val waitSeconds = slotWaitSeconds(body) ?: return
        if (waitSeconds > 0) delay(minOf(waitSeconds * 1000L + 500, maxSlotWaitMs))
    }

    private fun download(url: String, query: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(FormBody.Builder().add("data", query).build())
            .build()
        val body: String
        val code: Int
        try {
            http.newCall(request).execute().use { resp ->
                code = resp.code
                body = resp.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw OverpassException(OverpassFailure.NETWORK, e.message ?: e.javaClass.simpleName)
        }
        if (code == 429 || code == 503 || code == 504) {
            throw OverpassException(OverpassFailure.BUSY, "HTTP $code")
        }
        if (code !in 200..299) {
            throw OverpassException(OverpassFailure.SERVER, "HTTP $code ${htmlError(body) ?: ""}".trim())
        }
        return body
    }

    companion object {
        val DEFAULT_ENDPOINTS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
        )

        const val USER_AGENT = "CamiDefteri/0.4 (Android app)"

        private const val ISTANBUL =
            "area[\"name\"=\"İstanbul\"][\"admin_level\"=\"4\"][\"boundary\"=\"administrative\"]->.ist;"

        private const val MOSQUE_FILTER =
            "nwr[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"][\"name\"]"

        /** District relations touching Istanbul, with their centres. Neighbouring provinces' districts are dropped later (no mosques inside Istanbul). */
        val DISTRICTS_QUERY =
            "[out:json][timeout:60];$ISTANBUL" +
                "rel(area.ist)[\"boundary\"=\"administrative\"][\"admin_level\"=\"6\"];out tags center;"

        /** Small, cheap query: modest timeout and memory so busy servers still accept it. */
        fun districtQuery(relId: Long): String =
            "[out:json][timeout:90][maxsize:134217728];$ISTANBUL" +
                "area(id:${AREA_ID_OFFSET + relId})->.d;" +
                "$MOSQUE_FILTER(area.d)(area.ist);out center tags;"

        private const val AREA_ID_OFFSET = 3_600_000_000L

        /** Parses "Slot available after: ..., in 12 seconds." / "2 slots available now." */
        fun slotWaitSeconds(status: String): Int? {
            if (Regex("""\d+ slots? available now""").containsMatchIn(status)) return 0
            return Regex("""in (\d+) seconds""").findAll(status).map { it.groupValues[1].toInt() }.minOrNull()
        }

        fun parseDistricts(body: String): List<DistrictInfo> {
            val trimmed = body.trimStart()
            if (!trimmed.startsWith("{")) {
                throw OverpassException(OverpassFailure.SERVER, "invalid response: " + (htmlError(trimmed) ?: trimmed.take(80)))
            }
            val root = try { json.parseToJsonElement(trimmed).jsonObject } catch (e: Exception) {
                throw OverpassException(OverpassFailure.SERVER, "invalid JSON")
            }
            checkRemark(root)
            val elements = root["elements"]?.jsonArray ?: throw OverpassException(OverpassFailure.SERVER, "no elements")
            return elements.mapNotNull { el ->
                val o = el.jsonObject
                val id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val tags = o["tags"] as? JsonObject
                val name = tags?.get("name")?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val center = o["center"] as? JsonObject
                DistrictInfo(
                    id, name,
                    center?.get("lat")?.jsonPrimitive?.doubleOrNull,
                    center?.get("lon")?.jsonPrimitive?.doubleOrNull,
                )
            }
        }

        /** A timeout or out-of-memory during the query yields partial data plus a remark. */
        private fun checkRemark(root: JsonObject) {
            root["remark"]?.jsonPrimitive?.contentOrNull?.let { remark ->
                if (remark.contains("error", ignoreCase = true)) {
                    val busy = remark.contains("timed out", true) || remark.contains("out of memory", true)
                    throw OverpassException(if (busy) OverpassFailure.BUSY else OverpassFailure.SERVER, remark.take(200))
                }
            }
        }

        const val NEARBY_RADIUS_M = 3000

        fun nearbyQuery(lat: Double, lon: Double, radiusMeters: Int): String =
            "[out:json][timeout:60];" +
                "nwr[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"][\"name\"]" +
                "(around:$radiusMeters,${"%.6f".format(java.util.Locale.US, lat)},${"%.6f".format(java.util.Locale.US, lon)});" +
                "out center tags;"

        private val json = Json { ignoreUnknownKeys = true }

        private fun OverpassException.withHost(url: String) =
            OverpassException(kind, "${url.substringAfter("://").substringBefore('/')}: $message")

        /** The most useful error: busy beats network beats broken servers. */
        private fun summarize(errors: List<OverpassException>): OverpassException {
            val kind = when {
                errors.any { it.kind == OverpassFailure.BUSY } -> OverpassFailure.BUSY
                errors.all { it.kind == OverpassFailure.NETWORK } -> OverpassFailure.NETWORK
                else -> OverpassFailure.SERVER
            }
            return OverpassException(kind, errors.joinToString("\n") { it.message.orEmpty() })
        }

        /** Overpass reports errors as an HTML page: pull out the "Error: ..." line. */
        fun htmlError(body: String): String? =
            Regex("""<strong[^>]*>Error</strong>:\s*([^<]{1,200})""").find(body)?.groupValues?.get(1)?.trim()

        fun parse(body: String): List<OsmMosque> {
            val trimmed = body.trimStart()
            if (!trimmed.startsWith("{")) {
                throw OverpassException(
                    OverpassFailure.SERVER,
                    "invalid response: " + (htmlError(trimmed) ?: trimmed.take(80)),
                )
            }
            val root = try {
                json.parseToJsonElement(trimmed).jsonObject
            } catch (e: Exception) {
                throw OverpassException(OverpassFailure.SERVER, "invalid JSON")
            }
            checkRemark(root)
            val elements = root["elements"]?.jsonArray
                ?: throw OverpassException(OverpassFailure.SERVER, "no elements")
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
