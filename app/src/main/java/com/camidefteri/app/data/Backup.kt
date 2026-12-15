package com.camidefteri.app.data

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueNoteEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.data.db.UnlockedAchievementEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Portable copy of the user's own data. Photos are not included. */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val exportedAt: Long,
    val checkIns: List<BackupCheckIn>,
    val notes: List<BackupNote>,
    val achievements: List<BackupAchievement>,
) {
    companion object {
        const val FORMAT = "cami-defteri-backup"
        val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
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
