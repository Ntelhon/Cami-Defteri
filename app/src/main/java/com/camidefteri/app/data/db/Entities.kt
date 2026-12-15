package com.camidefteri.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

const val DEFAULT_CITY = "istanbul"

/**
 * A mosque. Ids are stable across data refreshes:
 *  - curated mosques use their seed id (e.g. "suleymaniye"),
 *  - everything else uses the OpenStreetMap id (e.g. "osm:n123", "osm:w456").
 */
@Entity(tableName = "mosques", indices = [Index("district"), Index("city")])
data class MosqueEntity(
    @PrimaryKey val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val district: String?,
    /** "EU" or "AS" (European / Asian side of the Bosphorus). */
    val side: String?,
    val osmId: String? = null,
    val famous: Boolean = false,
    val sinan: Boolean = false,
    val selatin: Boolean = false,
    val yearBuilt: Int? = null,
    val architect: String? = null,
    val descTr: String? = null,
    val descEn: String? = null,
    val curated: Boolean = false,
    /** Only Istanbul for now; the model is ready for more cities. */
    @ColumnInfo(defaultValue = DEFAULT_CITY) val city: String = DEFAULT_CITY,
)

enum class CheckInType { VISIT, PRAYER }

/** Prayer names; FRIDAY is stored as DHUHR on a Friday. NAFL = between sunrise and dhuhr. */
enum class PrayerName { FAJR, DHUHR, ASR, MAGHRIB, ISHA, NAFL }

/**
 * User data rows (check-ins, photos, notes) carry a random [uid] and soft-delete
 * timestamps so a future account sync can merge devices without conflicts.
 */
@Entity(tableName = "checkins", indices = [Index("mosqueId"), Index(value = ["uid"], unique = true)])
data class CheckInEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mosqueId: String,
    val type: CheckInType,
    val prayer: PrayerName? = null,
    val timestamp: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    /** true only when GPS confirmed the user was at the mosque. */
    val verified: Boolean,
    val ramadan: Boolean = false,
    @ColumnInfo(defaultValue = "") val uid: String = UUID.randomUUID().toString(),
    /** Entered by hand (no GPS proof, or a past visit). Fills the collection, not achievements. */
    @ColumnInfo(defaultValue = "0") val manual: Boolean = false,
    val deletedAt: Long? = null,
)

@Entity(tableName = "unlocked_achievements")
data class UnlockedAchievementEntity(
    @PrimaryKey val id: String,
    val unlockedAt: Long,
)

@Entity(tableName = "mosque_notes")
data class MosqueNoteEntity(
    @PrimaryKey val mosqueId: String,
    val text: String,
    val updatedAt: Long,
)

/** A photo stored in the app's private files dir under photos/[fileName]. */
@Entity(tableName = "photos", indices = [Index("mosqueId")])
data class PhotoEntity(
    @PrimaryKey val uid: String = UUID.randomUUID().toString(),
    val mosqueId: String,
    val fileName: String,
    val createdAt: Long,
    val deletedAt: Long? = null,
)
