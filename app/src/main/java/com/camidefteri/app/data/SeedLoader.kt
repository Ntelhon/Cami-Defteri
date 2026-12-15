package com.camidefteri.app.data

import android.content.Context
import com.camidefteri.app.data.db.MosqueEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SeedMosque(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val lat: Double,
    val lon: Double,
    val district: String? = null,
    val famous: Boolean = false,
    val sinan: Boolean = false,
    val selatin: Boolean = false,
    val year: Int? = null,
    val architect: String? = null,
    val descTr: String? = null,
    val descEn: String? = null,
) {
    fun toEntity() = MosqueEntity(
        id = id, name = name, lat = lat, lon = lon, district = district,
        side = Districts.sideOf(district), famous = famous, sinan = sinan, selatin = selatin,
        yearBuilt = year, architect = architect, descTr = descTr, descEn = descEn, curated = true,
    )
}

object SeedLoader {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<SeedMosque> =
        context.assets.open("seed_mosques.json").bufferedReader().use {
            json.decodeFromString<List<SeedMosque>>(it.readText())
        }
}
