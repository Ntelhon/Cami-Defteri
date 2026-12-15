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

sealed interface SyncState {
    data object Idle : SyncState
    data object Running : SyncState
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

    /** On first launch, inserts the curated famous mosques so the app is useful offline. */
    suspend fun ensureSeeded() {
        if (mosqueDao.count() == 0) {
            mosqueDao.upsertAll(SeedLoader.load(context).map { it.toEntity() })
        }
    }

    fun needsInitialSync(): Boolean = lastSyncMillis == 0L

    suspend fun syncFromOsm() = syncMutex.withLock {
        _syncState.value = SyncState.Running
        try {
            val osm = overpass.fetchIstanbulMosques()
            if (osm.size < 100) throw OverpassException(OverpassFailure.SERVER, "only ${osm.size} mosques returned")
            val merged = MosqueMerger.merge(SeedLoader.load(context), osm)
            val newIds = merged.map { it.id }.toSet()
            val keep = checkInDao.mosqueIdsWithCheckIns().toSet()
            val stale = mosqueDao.getAll().map { it.id }.filter { it !in newIds && it !in keep }
            db.withTransaction {
                mosqueDao.upsertAll(merged)
                if (stale.isNotEmpty()) stale.chunked(500).forEach { mosqueDao.deleteByIds(it) }
            }
            prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply()
            _syncState.value = SyncState.Done(merged.size)
        } catch (e: OverpassException) {
            _syncState.value = SyncState.Failed(e.kind, e.message.orEmpty())
        } catch (e: Exception) {
            _syncState.value = SyncState.Failed(OverpassFailure.SERVER, e.message ?: e.javaClass.simpleName)
        }
    }

    fun dismissSyncMessage() {
        if (_syncState.value !is SyncState.Running) _syncState.value = SyncState.Idle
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
    }
}
