package com.camidefteri.app.data

import android.content.Context
import android.net.Uri
import com.camidefteri.app.data.db.AppDatabase
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueNoteEntity
import com.camidefteri.app.data.db.PhotoEntity
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.data.db.UnlockedAchievementEntity
import com.camidefteri.app.domain.AchievementCatalog
import com.camidefteri.app.domain.AchievementDef
import com.camidefteri.app.domain.AchievementEngine
import com.camidefteri.app.domain.AchievementProgress
import com.camidefteri.app.domain.PrayerTimesHelper
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/** NEARBY: the quick first load around the user. FULL: all of Istanbul, in the background. */
enum class SyncPhase { NEARBY, FULL }

sealed interface SyncState {
    data object Idle : SyncState
    /** [done]/[total]: districts downloaded so far in the FULL phase. */
    data class Running(val phase: SyncPhase, val done: Int = 0, val total: Int = 0) : SyncState
    /** Failed, but the background job will try again by itself: an info, not an error. */
    data class Retrying(val kind: OverpassFailure, val done: Int, val total: Int) : SyncState
    data class Done(val count: Int) : SyncState
    data class Failed(val kind: OverpassFailure, val detail: String) : SyncState
}

class MosqueRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val overpass: OverpassClient = OverpassClient(),
) {
    private val prefs = context.getSharedPreferences("cami_defteri", Context.MODE_PRIVATE)
    private val mosqueDao = db.mosqueDao()
    private val checkInDao = db.checkInDao()
    private val achievementDao = db.achievementDao()
    private val noteDao = db.noteDao()
    private val photoDao = db.photoDao()
    val photos = PhotoStore(context)
    private val syncMutex = Mutex()
    private val baseDefs: List<AchievementDef> by lazy { AchievementCatalog.load(context) }

    val mosques: Flow<List<MosqueEntity>> = mosqueDao.observeAll()
    val checkIns: Flow<List<CheckInEntity>> = checkInDao.observeAll()

    fun mosque(id: String): Flow<MosqueEntity?> = mosqueDao.observe(id)
    fun checkInsFor(id: String): Flow<List<CheckInEntity>> = checkInDao.observeForMosque(id)
    fun noteFor(id: String): Flow<MosqueNoteEntity?> = noteDao.observe(id)
    fun photosFor(id: String): Flow<List<PhotoEntity>> = photoDao.observeForMosque(id)

    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    val lastSyncMillis: Long get() = prefs.getLong(KEY_LAST_SYNC, 0L)

    /** Achievement progress, recomputed whenever mosques or check-ins change. */
    val achievements: Flow<List<Pair<AchievementProgress, Long?>>> =
        combine(mosques, checkIns, achievementDao.observeAll()) { ms, cs, unlocked ->
            val unlockedAt = unlocked.associate { it.id to it.unlockedAt }
            val defs = AchievementCatalog.withGenerated(baseDefs, ms.mapNotNull { it.district }.toSet())
            AchievementEngine(ms, cs).evaluate(defs).map { it to unlockedAt[it.def.id] }
        }

    /**
     * Inserts the curated famous mosques on first launch, so the app is useful offline.
     * When an app update changes the curated list, merges it into the existing data.
     */
    suspend fun ensureSeeded() {
        val seeds = SeedLoader.load(context)
        val version = seeds.joinToString(",") { it.id }.hashCode()
        if (mosqueDao.count() == 0) {
            mosqueDao.upsertAll(seeds.map { it.toEntity() })
        } else if (prefs.getInt(KEY_SEED_VERSION, 0) != version) {
            val local = mosqueDao.getAll().filter { !it.curated }
                .map { OsmMosque(it.id, it.name, it.lat, it.lon, it.district) }
            applyMerge(MosqueMerger.merge(seeds, local), deleteStale = false)
        }
        prefs.edit().putInt(KEY_SEED_VERSION, version).apply()
    }

    fun needsInitialSync(): Boolean = lastSyncMillis == 0L

    val nearbyLoaded: Boolean get() = prefs.getBoolean(KEY_NEARBY_DONE, false)

    /** Quick first load: the mosques around [lat],[lon]. Never deletes anything. */
    suspend fun syncNearby(lat: Double, lon: Double) = syncMutex.withLock {
        _syncState.value = SyncState.Running(SyncPhase.NEARBY)
        prefs.edit().putLong(KEY_ORIGIN_LAT, lat.toBits()).putLong(KEY_ORIGIN_LON, lon.toBits()).apply()
        try {
            val osm = overpass.fetchNearby(lat, lon)
            // Don't overwrite rows that already have a district from an earlier full download.
            val known = mosqueDao.getAll().associateBy { it.id }
            val fresh = osm.filter { known[it.osmId]?.district == null }
            applyMerge(MosqueMerger.merge(SeedLoader.load(context), fresh), deleteStale = false)
            prefs.edit().putBoolean(KEY_NEARBY_DONE, true).apply()
            _syncState.value = SyncState.Idle
        } catch (e: Exception) {
            // Not fatal: the full download follows anyway.
            _syncState.value = SyncState.Idle
        }
    }

    /**
     * Downloads all of Istanbul one district at a time, nearest district first. Each finished
     * district is saved right away (the map fills in as it goes) and remembered, so a retry
     * after a failure continues where it stopped instead of starting over.
     *
     * [willRetry]: on failure, show a calm "retrying" state instead of an error.
     * Returns true when every district is done.
     */
    suspend fun syncFromOsm(willRetry: Boolean = false): Boolean = syncMutex.withLock {
        val done = prefs.getStringSet(KEY_DONE_DISTRICTS, emptySet())!!.toMutableSet()
        var total = 0
        _syncState.value = SyncState.Running(SyncPhase.FULL)
        try {
            val seeds = SeedLoader.load(context)
            val (oLat, oLon) = origin()
            val districts = overpass.fetchDistricts()
                .sortedBy { d -> if (d.lat == null || d.lon == null) Double.MAX_VALUE else Geo.distanceMeters(oLat, oLon, d.lat, d.lon) }
            if (districts.size < 30) throw OverpassException(OverpassFailure.SERVER, "only ${districts.size} districts found")
            total = districts.size
            for (d in districts) {
                if (d.name in done) continue
                _syncState.value = SyncState.Running(SyncPhase.FULL, done.size, total)
                val osm = overpass.fetchDistrict(d)
                if (osm.isNotEmpty()) applyDistrict(seeds, d.name, osm)
                done += d.name
                prefs.edit().putStringSet(KEY_DONE_DISTRICTS, done.toSet()).apply()
            }
            // Leftovers from the quick nearby load that no district claimed (outside Istanbul).
            removeOrphans()
            prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).remove(KEY_DONE_DISTRICTS).apply()
            _syncState.value = SyncState.Done(mosqueDao.count())
            true
        } catch (e: Exception) {
            val kind = (e as? OverpassException)?.kind ?: OverpassFailure.SERVER
            val detail = e.message ?: e.javaClass.simpleName
            _syncState.value = if (willRetry) SyncState.Retrying(kind, done.size, total)
            else SyncState.Failed(kind, detail)
            lastSyncError = detail
            false
        }
    }

    /** Technical detail of the last failed download, for Settings. */
    var lastSyncError: String? = null
        private set

    /** Saves one district: merges with the curated list and drops mosques no longer on the map there. */
    private suspend fun applyDistrict(seeds: List<SeedMosque>, district: String, osm: List<OsmMosque>) {
        val merged = MosqueMerger.merge(seeds, osm)
        applyMerge(merged, deleteStale = false)
        val fresh = merged.map { it.id }.toSet()
        val keep = checkInDao.mosqueIdsWithCheckIns().toSet()
        val stale = mosqueDao.getAll().filter {
            !it.curated && it.district == district && it.id !in fresh && it.id !in keep
        }.map { it.id }
        stale.chunked(500).forEach { mosqueDao.deleteByIds(it) }
    }

    private suspend fun removeOrphans() {
        val keep = checkInDao.mosqueIdsWithCheckIns().toSet()
        val orphans = mosqueDao.getAll().filter { !it.curated && it.district == null && it.id !in keep }.map { it.id }
        orphans.chunked(500).forEach { mosqueDao.deleteByIds(it) }
    }

    /** Where the user was at the first load; districts are downloaded nearest first. */
    private fun origin(): Pair<Double, Double> =
        Double.fromBits(prefs.getLong(KEY_ORIGIN_LAT, DEFAULT_LAT.toBits())) to
            Double.fromBits(prefs.getLong(KEY_ORIGIN_LON, DEFAULT_LON.toBits()))

    /**
     * Writes merged mosques. A curated mosque that absorbs an OSM row takes over its
     * check-ins, photos and note. Curated mosques that found no match this time keep the
     * position they had from an earlier download instead of falling back to the seed's.
     */
    private suspend fun applyMerge(merged: List<MosqueEntity>, deleteStale: Boolean) {
        val existing = mosqueDao.getAll().associateBy { it.id }
        val rows = merged.map { m ->
            val e = existing[m.id]
            if (m.curated && m.osmId == null && e?.osmId != null) {
                m.copy(lat = e.lat, lon = e.lon, district = e.district, side = e.side, osmId = e.osmId)
            } else m
        }
        val absorbed = rows.filter { it.curated && it.osmId != null && it.osmId != it.id }
            .associate { it.osmId!! to it.id }
            .filterKeys { it in existing }
        db.withTransaction {
            mosqueDao.upsertAll(rows)
            for ((from, to) in absorbed) {
                checkInDao.reassign(from, to)
                photoDao.reassign(from, to)
                noteDao.reassign(from, to)
                noteDao.delete(from)
            }
            if (absorbed.isNotEmpty()) mosqueDao.deleteByIds(absorbed.keys.toList())
            if (deleteStale) {
                val newIds = rows.map { it.id }.toSet()
                val keep = checkInDao.mosqueIdsWithCheckIns().toSet()
                val stale = existing.keys.filter { it !in newIds && it !in keep && it !in absorbed }
                stale.chunked(500).forEach { mosqueDao.deleteByIds(it) }
            }
        }
    }

    /** The collection goal shown on the map counter ("curated", "famous", "district:Fatih", ...). */
    var goal: String
        get() = prefs.getString(KEY_GOAL, null) ?: DEFAULT_GOAL
        set(value) = prefs.edit().putString(KEY_GOAL, value).apply()

    fun dismissSyncMessage() {
        val st = _syncState.value
        if (st !is SyncState.Running) _syncState.value = SyncState.Idle
    }

    /** Records a check-in and returns achievements unlocked by it. */
    suspend fun addCheckIn(
        mosque: MosqueEntity,
        type: CheckInType,
        prayer: PrayerName?,
        lat: Double?,
        lon: Double?,
        accuracy: Float?,
        verified: Boolean,
        manual: Boolean = false,
        timestamp: Long = System.currentTimeMillis(),
    ): List<AchievementDef> {
        val ramadan = prayer == PrayerName.ISHA &&
            PrayerTimesHelper.isRamadanNight(Instant.ofEpochMilli(timestamp))
        checkInDao.insert(
            CheckInEntity(
                mosqueId = mosque.id, type = type, prayer = prayer, timestamp = timestamp,
                lat = lat, lon = lon, accuracy = accuracy, verified = verified, ramadan = ramadan,
                manual = manual,
            )
        )
        return recordNewUnlocks()
    }

    /** Stores newly reached achievements so they stay unlocked, and returns them. */
    suspend fun recordNewUnlocks(): List<AchievementDef> {
        val ms = mosqueDao.getAll()
        val defs = AchievementCatalog.withGenerated(baseDefs, ms.mapNotNull { it.district }.toSet())
        val already = achievementDao.getAll().map { it.id }.toSet()
        val newly = AchievementEngine(ms, checkInDao.getAll()).evaluate(defs)
            .filter { it.unlocked && it.def.id !in already }
            .map { it.def }
        if (newly.isNotEmpty()) {
            val now = System.currentTimeMillis()
            achievementDao.insertAll(newly.map { UnlockedAchievementEntity(it.id, now) })
        }
        return newly
    }

    /** Soft delete, so a future sync can propagate it. Unlocked achievements stay unlocked. */
    suspend fun deleteCheckIn(uid: String) = checkInDao.softDelete(uid, System.currentTimeMillis())

    suspend fun saveNote(mosqueId: String, text: String) {
        if (text.isBlank()) noteDao.delete(mosqueId)
        else noteDao.upsert(MosqueNoteEntity(mosqueId, text.trim(), System.currentTimeMillis()))
    }

    suspend fun addPhoto(mosqueId: String, source: Uri) {
        val name = photos.importImage(source)
        photoDao.insert(PhotoEntity(mosqueId = mosqueId, fileName = name, createdAt = System.currentTimeMillis()))
    }

    suspend fun deletePhoto(photo: PhotoEntity) {
        photoDao.softDelete(photo.uid, System.currentTimeMillis())
        photos.delete(photo.fileName)
    }

    suspend fun exportBackup(): String = BackupFile.json.encodeToString(
        BackupFile.serializer(),
        BackupFile(
            exportedAt = System.currentTimeMillis(),
            checkIns = checkInDao.getAllIncludingDeleted().map(BackupCheckIn::from),
            notes = noteDao.getAll().map { BackupNote(it.mosqueId, it.text, it.updatedAt) },
            achievements = achievementDao.getAll().map { BackupAchievement(it.id, it.unlockedAt) },
        ),
    )

    /** Merges a backup into the database; returns how many check-ins were new. */
    suspend fun importBackup(text: String): Int {
        val backup = BackupFile.json.decodeFromString(BackupFile.serializer(), text)
        require(backup.format == BackupFile.FORMAT) { "not a Cami Defteri backup" }
        var added = 0
        db.withTransaction {
            val existing = checkInDao.getAllIncludingDeleted().map { it.uid }.toSet()
            val fresh = backup.checkIns.filter { it.uid !in existing }.map { it.toEntity() }
            checkInDao.insertAllIgnoringExisting(fresh)
            added = fresh.count { it.deletedAt == null }
            val notes = noteDao.getAll().associateBy { it.mosqueId }
            backup.notes.filter { (notes[it.mosqueId]?.updatedAt ?: 0L) < it.updatedAt }
                .forEach { noteDao.upsert(it.toEntity()) }
            achievementDao.insertAll(backup.achievements.map { it.toEntity() })
        }
        recordNewUnlocks()
        return added
    }

    companion object {
        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_NEARBY_DONE = "nearby_done"
        private const val KEY_SEED_VERSION = "seed_version"
        private const val KEY_GOAL = "goal"
        const val DEFAULT_GOAL = "curated"
        private const val KEY_DONE_DISTRICTS = "sync_done_districts"
        private const val KEY_ORIGIN_LAT = "origin_lat"
        private const val KEY_ORIGIN_LON = "origin_lon"
        /** Historic peninsula, used when the user's location is unknown. */
        const val DEFAULT_LAT = 41.0130
        const val DEFAULT_LON = 28.9680
    }
}
