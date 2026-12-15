package com.camidefteri.app.data

import com.camidefteri.app.data.db.MosqueEntity

/**
 * Combines the curated seed list with OpenStreetMap data.
 * A curated mosque takes the coordinates and district of its OSM match but keeps its own id,
 * so check-ins never break when the data is refreshed.
 */
object MosqueMerger {
    private const val MATCH_RADIUS_M = 500.0

    fun merge(seeds: List<SeedMosque>, osm: List<OsmMosque>): List<MosqueEntity> {
        val normalized = osm.map { Districts.normalize(it.name) }
        val used = BooleanArray(osm.size)
        val out = ArrayList<MosqueEntity>(osm.size + seeds.size)

        for (seed in seeds) {
            val aliases = seed.aliases.map(Districts::normalize).filter { it.isNotEmpty() }
            var best = -1
            var bestDist = Double.MAX_VALUE
            for (i in osm.indices) {
                if (used[i]) continue
                if (aliases.none { normalized[i].contains(it) }) continue
                val d = Geo.distanceMeters(seed.lat, seed.lon, osm[i].lat, osm[i].lon)
                if (d < MATCH_RADIUS_M && d < bestDist) {
                    best = i; bestDist = d
                }
            }
            val base = seed.toEntity()
            if (best >= 0) {
                used[best] = true
                val m = osm[best]
                val district = m.district ?: seed.district
                out += base.copy(
                    lat = m.lat, lon = m.lon, district = district,
                    side = Districts.sideOf(district), osmId = m.osmId,
                )
            } else {
                out += base
            }
        }
        for (i in osm.indices) {
            if (used[i]) continue
            val m = osm[i]
            out += MosqueEntity(
                id = m.osmId, name = m.name, lat = m.lat, lon = m.lon,
                district = m.district, side = Districts.sideOf(m.district), osmId = m.osmId,
            )
        }
        return out
    }
}
