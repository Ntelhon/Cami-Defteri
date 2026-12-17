package com.camidefteri.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.camidefteri.app.data.BackupFile
import com.camidefteri.app.data.MosqueRepository
import com.camidefteri.app.data.db.AppDatabase
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.social.CloudBackup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cloud copy and the merge that keeps two phones in step (no Firebase needed). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CloudBackupTest {
    private lateinit var context: Application
    private lateinit var dbA: AppDatabase
    private lateinit var dbB: AppDatabase
    private lateinit var phoneA: MosqueRepository
    private lateinit var phoneB: MosqueRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        dbA = AppDatabase.create(context, name = null)
        dbB = AppDatabase.create(context, name = null)
        phoneA = MosqueRepository(context, dbA, bundled = { null }).also { it.ensureSeeded() }
        phoneB = MosqueRepository(context, dbB, bundled = { null }).also { it.ensureSeeded() }
    }

    @After
    fun tearDown() { dbA.close(); dbB.close() }

    private suspend fun MosqueRepository.visit(id: String) =
        addCheckIn(mosque(id).first()!!, CheckInType.VISIT, null, 41.0163, 28.9641, 6f, verified = true)

    /** Phone uploads, the other phone syncs: what CloudBackup.sync does, minus Firestore. */
    private suspend fun transfer(from: MosqueRepository, to: MosqueRepository): Int =
        to.importBackup(CloudBackup.gunzip(CloudBackup.gzip(from.cloudBackupJson())))

    @Test
    fun cloudCopyLeavesPositionsOnThePhoneAndIsSmall() = runBlocking {
        phoneA.visit("suleymaniye")
        phoneA.saveNote("suleymaniye", "Avluda çay")
        val json = phoneA.cloudBackupJson()
        val backup = BackupFile.cloudJson.decodeFromString(BackupFile.serializer(), json)
        val c = backup.checkIns.single()
        assertNull(c.lat); assertNull(c.lon); assertNull(c.accuracy)
        assertTrue(c.verified)
        assertTrue("only mosques the user touched", backup.mosques.size <= 1)
        assertTrue("compressed: ${CloudBackup.gzip(json).size} bytes", CloudBackup.gzip(json).size < 2_000)
    }

    @Test
    fun newPhoneGetsEverythingBack() = runBlocking {
        phoneA.visit("suleymaniye")
        phoneA.visit("sultanahmet")
        phoneA.saveNote("sultanahmet", "Mavi çiniler")
        assertEquals(2, transfer(phoneA, phoneB))
        assertEquals(2, phoneB.checkIns.first().size)
        assertEquals("Mavi çiniler", phoneB.noteFor("sultanahmet").first()?.text)
        val badge = phoneB.achievements.first().single { it.first.def.id == "first_mosque" }
        assertTrue("badges come back", badge.second != null)
    }

    @Test
    fun twoPhonesConvergeIncludingDeletions() = runBlocking {
        phoneA.visit("suleymaniye")
        phoneA.saveNote("suleymaniye", "eski not")
        transfer(phoneA, phoneB)

        // B adds a visit; A deletes its visit and empties the note.
        phoneB.visit("sultanahmet")
        Thread.sleep(5)
        val uid = phoneA.checkIns.first().single().uid
        phoneA.deleteCheckIn(uid)
        phoneA.saveNote("suleymaniye", "")

        // A syncs (gets B's visit), then B syncs (gets A's deletion and the emptied note).
        transfer(phoneB, phoneA)
        transfer(phoneA, phoneB)
        val a = phoneA.checkIns.first().map { it.mosqueId }.toSet()
        val b = phoneB.checkIns.first().map { it.mosqueId }.toSet()
        assertEquals(setOf("sultanahmet"), a)
        assertEquals(a, b)
        assertEquals("", phoneB.noteFor("suleymaniye").first()?.text)

        // Syncing again changes nothing: no duplicates, deletions stay deleted.
        assertEquals(0, transfer(phoneA, phoneB))
        assertEquals(0, transfer(phoneB, phoneA))
        assertEquals(1, phoneB.checkIns.first().size)
    }
}
