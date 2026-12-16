package com.camidefteri.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.FileNotFoundException

/**
 * All of Istanbul's OSM mosques, shipped inside the app (assets/osm_mosques.json), so the
 * first launch needs no download. The servers are then only used for later updates.
 */
@Serializable
data class BundledMosqueFile(
    /** When the data was taken from OpenStreetMap (epoch millis). */
    val generatedAt: Long,
    val mosques: List<BackupMosque>,
)

object BundledMosques {
    const val ASSET = "osm_mosques.json"
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when this build ships no bundled data. */
    fun load(context: Context): BundledMosqueFile? = try {
        context.assets.open(ASSET).bufferedReader().use {
            json.decodeFromString(BundledMosqueFile.serializer(), it.readText())
        }
    } catch (e: FileNotFoundException) {
        null
    }
}
