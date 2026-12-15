package com.camidefteri.app

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.camidefteri.app.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Opens a database created by app v0.1 (schema v1) with the current code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MigrationTest {
    private val v1Schema = listOf(
        "CREATE TABLE IF NOT EXISTS `mosques` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `district` TEXT, `side` TEXT, `osmId` TEXT, `famous` INTEGER NOT NULL, `sinan` INTEGER NOT NULL, `selatin` INTEGER NOT NULL, `yearBuilt` INTEGER, `architect` TEXT, `descTr` TEXT, `descEn` TEXT, `curated` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS `checkins` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mosqueId` TEXT NOT NULL, `type` TEXT NOT NULL, `prayer` TEXT, `timestamp` INTEGER NOT NULL, `lat` REAL, `lon` REAL, `accuracy` REAL, `verified` INTEGER NOT NULL, `ramadan` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `unlocked_achievements` (`id` TEXT NOT NULL, `unlockedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
        "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'db08bf9f5ff0893f8f52b91cb9314cbb')",
        "CREATE INDEX IF NOT EXISTS `index_mosques_district` ON `mosques` (`district`)",
        "CREATE INDEX IF NOT EXISTS `index_checkins_mosqueId` ON `checkins` (`mosqueId`)",
    )

    @Test
    fun migratesV1ToV2KeepingCheckIns() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { db ->
            v1Schema.forEach(db::execSQL)
            db.execSQL("INSERT INTO mosques VALUES ('suleymaniye','Süleymaniye Camii',41.0162,28.964,'Fatih','EU',NULL,1,1,1,1557,'Mimar Sinan',NULL,NULL,1)")
            db.execSQL("INSERT INTO checkins (mosqueId,type,prayer,timestamp,verified,ramadan) VALUES ('suleymaniye','VISIT',NULL,1000,1,0)")
            db.execSQL("INSERT INTO checkins (mosqueId,type,prayer,timestamp,verified,ramadan) VALUES ('suleymaniye','PRAYER','DHUHR',2000,1,0)")
            db.execSQL("INSERT INTO checkins (mosqueId,type,prayer,timestamp,verified,ramadan) VALUES ('suleymaniye','VISIT',NULL,500,0,0)")
            db.execSQL("INSERT INTO unlocked_achievements VALUES ('first_mosque', 1000)")
            db.version = 1
        }

        val room = AppDatabase.create(context, name)
        val mosques = room.mosqueDao().getAll()
        assertEquals(1, mosques.size)
        assertEquals("istanbul", mosques[0].city)

        val checkIns = room.checkInDao().getAll()
        assertEquals(3, checkIns.size)
        assertTrue(checkIns.all { it.uid.length == 36 })
        assertEquals(3, checkIns.map { it.uid }.toSet().size)
        assertTrue(checkIns.single { !it.verified }.manual)
        assertFalse(checkIns.filter { it.verified }.any { it.manual })
        assertEquals(1, room.achievementDao().getAll().size)

        // New tables work.
        room.noteDao().upsert(com.camidefteri.app.data.db.MosqueNoteEntity("suleymaniye", "Güzel", 1))
        assertEquals(1, room.noteDao().getAll().size)
        room.close()
    }
}
