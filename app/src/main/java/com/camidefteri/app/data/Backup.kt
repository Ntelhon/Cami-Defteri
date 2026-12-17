package com.camidefteri.app.data

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.MosqueNoteEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.data.db.UnlockedAchievementEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Portable copy of the user's own data. Photos are not included. Since version 2 it also
 * carries the downloaded OSM mosques, so a restore works offline.
 */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = 2,
    val exportedAt: Long,
    val checkIns: List<BackupCheckIn>,
    val notes: List<BackupNote>,
    val achievements: List<BackupAchievement>,
    val mosques: List<BackupMosque> = emptyList(),
) {
    companion object {
        const val FORMAT = "cami-defteri-backup"
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
        /** Compact, for the cloud copy. */
        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        val cloudJson = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }
    }
}

@Serializable
data class BackupCheckIn(
    val uid: String,
    val mosqueId: String,
    val type: CheckInType,
    val prayer: PrayerName? = null,
    val timestamp: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    val verified: Boolean,
    val manual: Boolean = false,
    val ramadan: Boolean = false,
    val deletedAt: Long? = null,
) {
    fun toEntity() = CheckInEntity(
        mosqueId = mosqueId, type = type, prayer = prayer, timestamp = timestamp, lat = lat, lon = lon,
        accuracy = accuracy, verified = verified, ramadan = ramadan, uid = uid, manual = manual, deletedAt = deletedAt,
    )

    companion object {
        fun from(c: CheckInEntity) = BackupCheckIn(
            c.uid, c.mosqueId, c.type, c.prayer, c.timestamp, c.lat, c.lon, c.accuracy,
            c.verified, c.manual, c.ramadan, c.deletedAt,
        )
    }
}

@Serializable
data class BackupNote(val mosqueId: String, val text: String, val updatedAt: Long) {
    fun toEntity() = MosqueNoteEntity(mosqueId, text, updatedAt)
}

@Serializable
data class BackupAchievement(val id: String, val unlockedAt: Long) {
    fun toEntity() = UnlockedAchievementEntity(id, unlockedAt)
}

/** A mosque as downloaded from OpenStreetMap; [id] is the OSM id ("osm:w123"). */
@Serializable
data class BackupMosque(val id: String, val name: String, val lat: Double, val lon: Double, val district: String? = null) {
    fun toOsm() = OsmMosque(id, name, lat, lon, district)

    companion object {
        /** Curated rows are exported under the OSM id they absorbed, so a merge finds them again. */
        fun from(m: MosqueEntity): BackupMosque? {
            val osmId = m.osmId ?: m.id.takeIf { it.startsWith("osm:") } ?: return null
            return BackupMosque(osmId, m.name, m.lat, m.lon, m.district)
        }
    }
}
