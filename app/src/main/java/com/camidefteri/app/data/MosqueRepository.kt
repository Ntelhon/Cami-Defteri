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
    data class Running(val phase: SyncPhase) : SyncState
    /** Failed, but the background job will try again by itself: an info, not an error. */
    data class Retrying(val kind: OverpassFailure) : SyncState
    data class Done(val count: Int) : SyncState
    data class Failed(val kind: OverpassFailure, val detail: String) : SyncState
}

class MosqueRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val overpass: OverpassClient = OverpassClient(),
    /** The mosque data shipped in the app; replaceable in tests. */
    private val bundled: () -> BundledMosqueFile? = { BundledMosques.load(context) },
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
        // Any change (ids, aliases, positions) re-merges, so fixed aliases take effect on update.
        val version = seeds.hashCode()
        if (mosqueDao.count() == 0) {
            mosqueDao.upsertAll(seeds.map { it.toEntity() })
        } else if (prefs.getInt(KEY_SEED_VERSION, 0) != version) {
            val local = mosqueDao.getAll().filter { !it.curated }
                .map { OsmMosque(it.id, it.name, it.lat, it.lon, it.district) }
            applyMerge(MosqueMerger.merge(seeds, local), deleteStale = false)
        }
        prefs.edit().putInt(KEY_SEED_VERSION, version).apply()
        loadBundled(seeds)
    }

    /**
     * Fills the map from the data shipped in the app, once per bundled version, unless a
     * newer download already happened. Never deletes anything.
     */
    private suspend fun loadBundled(seeds: List<SeedMosque>) {
        val bundle = bundled() ?: return
        if (prefs.getLong(KEY_BUNDLE_VERSION, 0L) == bundle.generatedAt) return
        if (lastSyncMillis < bundle.generatedAt) {
            val withCheckIns = checkInDao.mosqueIdsWithCheckIns().toSet()
            val osm = bundle.mosques.map { it.toOsm() }
            applyMerge(MosqueMerger.merge(seeds, osm), deleteStale = false)
            // Mosques the bundle knows better: drop quick-load rows without a district.
            val ids = osm.map { it.osmId }.toSet()
            val orphans = mosqueDao.getAll()
                .filter { !it.curated && it.district == null && it.id !in ids && it.id !in withCheckIns }
                .map { it.id }
            orphans.chunked(500).forEach { mosqueDao.deleteByIds(it) }
            prefs.edit().putLong(KEY_LAST_SYNC, bundle.generatedAt).apply()
        }
        prefs.edit().putLong(KEY_BUNDLE_VERSION, bundle.generatedAt).apply()
    }

    fun needsInitialSync(): Boolean = lastSyncMillis == 0L

    val nearbyLoaded: Boolean get() = prefs.getBoolean(KEY_NEARBY_DONE, false)

    /** Quick first load: the mosques around [lat],[lon]. Never deletes anything. */
    suspend fun syncNearby(lat: Double, lon: Double) = syncMutex.withLock {
        _syncState.value = SyncState.Running(SyncPhase.NEARBY)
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
     * Downloads all of Istanbul in one query and replaces the OSM data with it (mosques
     * with check-ins are always kept).
     *
     * [willRetry]: on failure, show a calm "retrying" state instead of an error.
     */
    suspend fun syncFromOsm(willRetry: Boolean = false): Boolean = syncMutex.withLock {
        _syncState.value = SyncState.Running(SyncPhase.FULL)
        try {
            val osm = overpass.fetchIstanbulMosques()
            if (osm.size < 100) throw OverpassException(OverpassFailure.SERVER, "only ${osm.size} mosques returned")
            val merged = MosqueMerger.merge(SeedLoader.load(context), osm)
            applyMerge(merged, deleteStale = true)
            prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply()
            lastSyncError = null
            _syncState.value = SyncState.Done(mosqueDao.count())
            true
        } catch (e: Exception) {
            val kind = (e as? OverpassException)?.kind ?: OverpassFailure.SERVER
            val detail = e.message ?: e.javaClass.simpleName
            _syncState.value = if (willRetry) SyncState.Retrying(kind) else SyncState.Failed(kind, detail)
            lastSyncError = detail
            false
        }
    }

    /** Technical detail of the last failed download, for Settings. */
    var lastSyncError: String? = null
        private set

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
        // An emptied note is kept (blank, with its time) so a cloud merge doesn't revive it.
        noteDao.upsert(MosqueNoteEntity(mosqueId, text.trim(), System.currentTimeMillis()))
    }

    suspend fun addPhoto(mosqueId: String, source: Uri) {
        val name = photos.importImage(source)
        photoDao.insert(PhotoEntity(mosqueId = mosqueId, fileName = name, createdAt = System.currentTimeMillis()))
    }

    suspend fun deletePhoto(photo: PhotoEntity) {
        photoDao.softDelete(photo.uid, System.currentTimeMillis())
        photos.delete(photo.fileName)
    }

    suspend fun exportBackup(): String =
        BackupFile.json.encodeToString(BackupFile.serializer(), buildBackup(forCloud = false))

    /**
     * The cloud copy: no positions (the check-in's GPS fix stays on the phone) and only the
     * mosques the user's own data refers to (the rest ship with the app).
     */
    suspend fun cloudBackupJson(): String =
        BackupFile.cloudJson.encodeToString(BackupFile.serializer(), buildBackup(forCloud = true))

    private suspend fun buildBackup(forCloud: Boolean): BackupFile {
        val checkIns = checkInDao.getAllIncludingDeleted()
        val notes = noteDao.getAll()
        val mosques = mosqueDao.getAll()
        val used = checkIns.map { it.mosqueId }.toSet() + notes.map { it.mosqueId }
        return BackupFile(
            exportedAt = System.currentTimeMillis(),
            checkIns = checkIns.map(BackupCheckIn::from).map {
                if (forCloud) it.copy(lat = null, lon = null, accuracy = null) else it
            },
            notes = notes.map { BackupNote(it.mosqueId, it.text, it.updatedAt) },
            achievements = achievementDao.getAll().map { BackupAchievement(it.id, it.unlockedAt) },
            mosques = (if (forCloud) mosques.filter { it.id in used } else mosques).mapNotNull(BackupMosque::from),
        )
    }

    /** Fires whenever the user's own data changes (check-ins, deletions, notes, badges). */
    val userDataChanges: Flow<Unit> =
        combine(checkInDao.observeAllIncludingDeleted(), noteDao.observeAll(), achievementDao.observeAll()) { _, _, _ -> }

    /** Merges a backup into the database; returns how many check-ins were new. */
    suspend fun importBackup(text: String): Int {
        val backup = BackupFile.json.decodeFromString(BackupFile.serializer(), text)
        require(backup.format == BackupFile.FORMAT) { "not a Cami Defteri backup" }
        var added = 0
        // Mosques first, so restored check-ins point at rows that exist.
        if (backup.mosques.isNotEmpty()) {
            applyMerge(MosqueMerger.merge(SeedLoader.load(context), backup.mosques.map { it.toOsm() }), deleteStale = false)
        }
        db.withTransaction {
            val existing = checkInDao.getAllIncludingDeleted().associateBy { it.uid }
            val fresh = backup.checkIns.filter { it.uid !in existing }.map { it.toEntity() }
            checkInDao.insertAllIgnoringExisting(fresh)
            added = fresh.count { it.deletedAt == null }
            // A check-in deleted on another phone is deleted here too.
            backup.checkIns.forEach { b ->
                if (b.deletedAt != null && existing[b.uid]?.deletedAt == null && b.uid in existing) {
                    checkInDao.softDelete(b.uid, b.deletedAt)
                }
            }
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
        private const val KEY_BUNDLE_VERSION = "bundle_version"
        /** Historic peninsula, used when the user's location is unknown. */
        const val DEFAULT_LAT = 41.0130
        const val DEFAULT_LON = 28.9680
    }
}
