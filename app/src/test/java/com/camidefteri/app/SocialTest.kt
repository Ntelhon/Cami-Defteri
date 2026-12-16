package com.camidefteri.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.domain.ProfileStats
import com.camidefteri.app.social.FriendEntry
import com.camidefteri.app.social.SocialRepository
import com.camidefteri.app.ui.friends.LeaderboardSort
import com.camidefteri.app.ui.share.ShareCard
import com.camidefteri.app.ui.share.ShareCardLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZonedDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SocialTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private fun at(y: Int, m: Int, d: Int) = ZonedDateTime.of(y, m, d, 12, 0, 0, 0, zone).toInstant()

    private val mosques = listOf(
        MosqueEntity("suleymaniye", "Süleymaniye", 41.0, 28.9, "Fatih", "EU", curated = true),
        MosqueEntity("osm:n1", "A", 41.0, 28.9, "Fatih", "EU"),
        MosqueEntity("osm:n2", "B", 41.0, 29.0, "Adalar", "AS"),
        MosqueEntity("osm:n3", "C", 41.0, 29.0, "Üsküdar", "AS"),
    )

    private fun ci(id: String, ts: Long, verified: Boolean, deleted: Long? = null) = CheckInEntity(
        mosqueId = id, type = CheckInType.VISIT, timestamp = ts, verified = verified,
        manual = !verified, deletedAt = deleted,
    )

    @Test
    fun statsCountOnlyVerifiedVisitsForTheLeaderboard() {
        val dec = at(2026, 12, 10).toEpochMilli()
        val nov = at(2026, 11, 10).toEpochMilli()
        val checkIns = listOf(
            ci("suleymaniye", dec, verified = true),
            ci("suleymaniye", nov, verified = true), // same mosque twice
            ci("osm:n2", nov, verified = true),       // Adalar has one mosque: complete
            ci("osm:n1", dec, verified = false),      // manual: notebook only
            ci("osm:n3", dec, verified = true, deleted = dec + 1),
        )
        val s = ProfileStats.compute(mosques, checkIns, unlockedAchievements = 4, now = at(2026, 12, 15))
        assertEquals(2, s.mosques)
        assertEquals(1, s.famous50)
        assertEquals(1, s.districtsComplete)
        assertEquals(2, s.districtsVisited)
        assertEquals("2026-12", s.month)
        assertEquals(1, s.monthMosques)
        assertEquals("manual visits fill the notebook", 3, s.collection)
        assertEquals(4, s.achievements)
    }

    @Test
    fun friendCodesAreForgivingWhenTyped() {
        assertEquals("K7M2QP", SocialRepository.normalizeCode(" k7m-2qp "))
        repeat(50) {
            val c = SocialRepository.randomCode()
            assertEquals(6, c.length)
            assertEquals(c, SocialRepository.normalizeCode(c))
            assertFalse(c.any { it in "01OIL" })
        }
    }

    @Test
    fun leaderboardSortsByTheChosenNumberThenTotal() {
        fun e(name: String, total: Int, month: Int) = FriendEntry(name, name, total, 0, 0, 0, month, false)
        val list = listOf(e("ayse", 10, 1), e("mehmet", 30, 0), e("zeynep", 5, 3), e("ali", 10, 3))
        assertEquals(listOf("mehmet", "ali", "ayse", "zeynep"), LeaderboardSort.TOTAL.sort(list).map { it.name })
        assertEquals(listOf("ali", "zeynep", "ayse", "mehmet"), LeaderboardSort.MONTH.sort(list).map { it.name })
    }

    @Test
    fun shareCardRendersOffline() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val stats = ProfileStats(18, 31, 2, 9, 12, "2026-12", 5, 42)
        val bmp = ShareCard.render(stats, ShareCardLabels.from(context, stats), "Ahmet")
        assertEquals(ShareCard.WIDTH, bmp.width)
        assertEquals(ShareCard.HEIGHT, bmp.height)
    }

    @Test
    fun socialIsOffWithoutFirebaseConfig() {
        val repo = SocialRepository(ApplicationProvider.getApplicationContext())
        assertFalse(repo.available)
        assertFalse(repo.signedIn)
    }
}
