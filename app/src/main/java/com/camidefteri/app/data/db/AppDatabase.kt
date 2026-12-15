package com.camidefteri.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MosqueEntity::class, CheckInEntity::class, UnlockedAchievementEntity::class,
        MosqueNoteEntity::class, PhotoEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mosqueDao(): MosqueDao
    abstract fun checkInDao(): CheckInDao
    abstract fun achievementDao(): AchievementDao
    abstract fun noteDao(): NoteDao
    abstract fun photoDao(): PhotoDao

    companion object {
        const val NAME = "cami_defteri.db"

        /** v1 → v2: city column, sync-ready check-ins (uid, manual, soft delete), notes, photos. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `mosques` ADD COLUMN `city` TEXT NOT NULL DEFAULT 'istanbul'")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_mosques_city` ON `mosques` (`city`)")
                db.execSQL("ALTER TABLE `checkins` ADD COLUMN `uid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `checkins` ADD COLUMN `manual` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `checkins` ADD COLUMN `deletedAt` INTEGER")
                // Give existing rows random UUID-shaped ids.
                db.execSQL(
                    "UPDATE `checkins` SET `uid` = lower(hex(randomblob(4)) || '-' || hex(randomblob(2)) || '-' || " +
                        "hex(randomblob(2)) || '-' || hex(randomblob(2)) || '-' || hex(randomblob(6))) WHERE `uid` = ''"
                )
                // Old past visits were the only unverified rows: mark them manual.
                db.execSQL("UPDATE `checkins` SET `manual` = 1 WHERE `verified` = 0")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_checkins_uid` ON `checkins` (`uid`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `mosque_notes` (`mosqueId` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`mosqueId`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `photos` (`uid` TEXT NOT NULL, `mosqueId` TEXT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`uid`))"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_mosqueId` ON `photos` (`mosqueId`)")
            }
        }

        fun create(context: Context, name: String? = NAME): AppDatabase {
            val builder = if (name == null) Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            else Room.databaseBuilder(context, AppDatabase::class.java, name)
            return builder.addMigrations(MIGRATION_1_2).build()
        }
    }
}
