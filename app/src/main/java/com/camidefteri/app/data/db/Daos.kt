package com.camidefteri.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MosqueDao {
    @Query("SELECT * FROM mosques WHERE city = :city")
    fun observeAll(city: String = DEFAULT_CITY): Flow<List<MosqueEntity>>

    @Query("SELECT * FROM mosques WHERE id = :id")
    fun observe(id: String): Flow<MosqueEntity?>

    @Query("SELECT * FROM mosques WHERE city = :city")
    suspend fun getAll(city: String = DEFAULT_CITY): List<MosqueEntity>

    @Query("SELECT COUNT(*) FROM mosques")
    suspend fun count(): Int

    @Upsert
    suspend fun upsertAll(items: List<MosqueEntity>)

    @Query("DELETE FROM mosques WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
interface CheckInDao {
    @Query("SELECT * FROM checkins WHERE deletedAt IS NULL ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<CheckInEntity>>

    @Query("SELECT * FROM checkins WHERE mosqueId = :mosqueId AND deletedAt IS NULL ORDER BY timestamp DESC")
    fun observeForMosque(mosqueId: String): Flow<List<CheckInEntity>>

    @Query("SELECT * FROM checkins WHERE deletedAt IS NULL")
    suspend fun getAll(): List<CheckInEntity>

    /** Including deleted rows, for backups. */
    @Query("SELECT * FROM checkins")
    suspend fun getAllIncludingDeleted(): List<CheckInEntity>

    @Query("SELECT * FROM checkins")
    fun observeAllIncludingDeleted(): Flow<List<CheckInEntity>>

    @Query("SELECT DISTINCT mosqueId FROM checkins")
    suspend fun mosqueIdsWithCheckIns(): List<String>

    @Insert
    suspend fun insert(item: CheckInEntity): Long

    /** Backup import: rows whose uid already exists are skipped. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoringExisting(items: List<CheckInEntity>)

    @Query("UPDATE checkins SET deletedAt = :at WHERE uid = :uid")
    suspend fun softDelete(uid: String, at: Long)

    @Query("UPDATE checkins SET mosqueId = :to WHERE mosqueId = :from")
    suspend fun reassign(from: String, to: String)
}

@Dao
interface AchievementDao {
    @Query("SELECT * FROM unlocked_achievements")
    fun observeAll(): Flow<List<UnlockedAchievementEntity>>

    @Query("SELECT * FROM unlocked_achievements")
    suspend fun getAll(): List<UnlockedAchievementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<UnlockedAchievementEntity>)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM mosque_notes WHERE mosqueId = :mosqueId")
    fun observe(mosqueId: String): Flow<MosqueNoteEntity?>

    @Query("SELECT * FROM mosque_notes")
    suspend fun getAll(): List<MosqueNoteEntity>

    /** Every note, including emptied ones (kept so a cloud merge doesn't bring them back). */
    @Query("SELECT * FROM mosque_notes")
    fun observeAll(): Flow<List<MosqueNoteEntity>>

    @Upsert
    suspend fun upsert(note: MosqueNoteEntity)

    @Query("DELETE FROM mosque_notes WHERE mosqueId = :mosqueId")
    suspend fun delete(mosqueId: String)

    /** Moves a note unless the target already has one; the leftover is removed. */
    @Query("UPDATE OR IGNORE mosque_notes SET mosqueId = :to WHERE mosqueId = :from")
    suspend fun reassign(from: String, to: String)
}

@Dao
interface PhotoDao {
    @Query("SELECT * FROM photos WHERE mosqueId = :mosqueId AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeForMosque(mosqueId: String): Flow<List<PhotoEntity>>

    @Insert
    suspend fun insert(photo: PhotoEntity)

    @Query("UPDATE photos SET deletedAt = :at WHERE uid = :uid")
    suspend fun softDelete(uid: String, at: Long)

    @Query("UPDATE photos SET mosqueId = :to WHERE mosqueId = :from")
    suspend fun reassign(from: String, to: String)
}
