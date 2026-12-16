package com.camidefteri.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.camidefteri.app.data.MosqueRepository
import com.camidefteri.app.data.db.AppDatabase
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.domain.statusMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RepositoryTest {
    private lateinit var context: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: MosqueRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = AppDatabase.create(context, name = null)
        repo = MosqueRepository(context, db, bundled = { null })
        repo.ensureSeeded()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun mosque(id: String) = repo.mosque(id).first()!!

    @Test
    fun manualCheckInFillsCollectionButNotAchievements() = runBlocking {
        repo.addCheckIn(mosque("suleymaniye"), CheckInType.VISIT, null, null, null, null, verified = false, manual = true)
        assertEquals(MosqueStatus.VISITED, statusMap(repo.checkIns.first())["suleymaniye"])
        val first = repo.achievements.first().single { it.first.def.id == "first_mosque" }
        assertEquals(0, first.first.current)

        val unlocked = repo.addCheckIn(mosque("sultanahmet"), CheckInType.VISIT, null, 41.0, 28.9, 5f, verified = true)
        assertTrue(unlocked.any { it.id == "first_mosque" })
    }

    @Test
    fun deletedCheckInsDisappearButUnlocksStay() = runBlocking {
        repo.addCheckIn(mosque("sultanahmet"), CheckInType.VISIT, null, 41.0, 28.9, 5f, verified = true)
        val c = repo.checkIns.first().single()
        repo.deleteCheckIn(c.uid)
        assertTrue(repo.checkIns.first().isEmpty())
        val first = repo.achievements.first().single { it.first.def.id == "first_mosque" }
        assertTrue("unlock date kept", first.second != null)
    }

    @Test
    fun backupRoundTrip() = runBlocking {
        repo.addCheckIn(mosque("sultanahmet"), CheckInType.VISIT, null, 41.0, 28.9, 5f, verified = true)
        repo.addCheckIn(mosque("fatih"), CheckInType.VISIT, null, null, null, null, verified = false, manual = true)
        repo.saveNote("fatih", "Avlusu çok güzel")
        val json = repo.exportBackup()

        val db2 = AppDatabase.create(context, name = null)
        val repo2 = MosqueRepository(context, db2, bundled = { null })
        repo2.ensureSeeded()
        assertEquals(2, repo2.importBackup(json))
        assertEquals(0, repo2.importBackup(json)) // importing again adds nothing
        assertEquals(2, repo2.checkIns.first().size)
        assertEquals("Avlusu çok güzel", repo2.noteFor("fatih").first()?.text)
        assertTrue(repo2.achievements.first().single { it.first.def.id == "first_mosque" }.second != null)
        db2.close()
    }
}
