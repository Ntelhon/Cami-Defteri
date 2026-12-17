package com.camidefteri.app

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.domain.ProfileStats
import com.camidefteri.app.domain.SharedGoal
import com.camidefteri.app.domain.SharedGoalType
import com.camidefteri.app.social.FriendEntry
import com.camidefteri.app.social.FriendEvent
import com.camidefteri.app.social.FriendEvents
import com.camidefteri.app.social.FriendSnapshot
import com.camidefteri.app.ui.friends.GoalPeriod
import com.camidefteri.app.ui.friends.LeaderboardSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class LeaderboardExtrasTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant()

    @Test
    fun isoWeeksRunMondayToSundayInIstanbul() {
        assertEquals("2026-W51", ProfileStats.isoWeek(at(2026, 12, 14)))   // Monday
        assertEquals("2026-W51", ProfileStats.isoWeek(at(2026, 12, 20, 23))) // Sunday night
        assertEquals("2026-W52", ProfileStats.isoWeek(at(2026, 12, 21, 0)))
        assertEquals("2026-W53", ProfileStats.isoWeek(at(2027, 1, 1)))      // ISO year 2026 has 53 weeks
    }

    @Test
    fun weeklyCountUsesOnlyThisWeeksVerifiedVisits() {
        val ms = listOf("a", "b", "c").map { MosqueEntity(it, it, 41.0, 29.0, "Fatih", "EU") }
        fun ci(id: String, t: java.time.Instant, v: Boolean = true) =
            CheckInEntity(mosqueId = id, type = CheckInType.VISIT, timestamp = t.toEpochMilli(), verified = v)
        val stats = ProfileStats.compute(
            ms, listOf(ci("a", at(2026, 12, 15)), ci("b", at(2026, 12, 13)), ci("c", at(2026, 12, 16), v = false)),
            unlockedAchievements = 2, now = at(2026, 12, 17), lastBadge = "first_mosque" to 99L,
        )
        assertEquals("2026-W51", stats.week)
        assertEquals(1, stats.weekMosques)
        assertEquals("first_mosque", stats.lastBadgeId)
        assertEquals(99L, stats.lastBadgeAt)
    }

    private fun entry(uid: String, mosques: Int, badgeAt: Long = 0, badge: String? = null, me: Boolean = false, week: Int = 0) =
        FriendEntry(uid, uid.replaceFirstChar { it.uppercase() }, mosques, 0, 0, 0, 0, me, week, badge, badgeAt)

    @Test
    fun friendEventsAnnounceNewBadgesAndOvertakes() {
        val before = mapOf("me" to FriendSnapshot(10, 0), "ayse" to FriendSnapshot(8, 100), "ali" to FriendSnapshot(12, 0))
        val now = listOf(
            entry("me", 10, me = true),
            entry("ayse", 11, badgeAt = 200, badge = "sinan_5"), // new badge and passed me
            entry("ali", 13),                                     // was already ahead: no news
            entry("yeni", 50),                                    // just added: no news yet
        )
        val events = FriendEvents.diff(before, now)
        assertEquals(2, events.size)
        assertTrue(events.contains(FriendEvent.NewBadge("ayse", "Ayse", "sinan_5")))
        assertTrue(events.contains(FriendEvent.PassedYou("ayse", "Ayse", 11)))
        // Nothing changed: no repeats.
        assertTrue(FriendEvents.diff(FriendEvents.snapshot(now), now).isEmpty())
        // Snapshot survives being stored as text.
        val snap = FriendEvents.snapshot(now)
        assertEquals(snap, FriendEvents.decode(FriendEvents.encode(snap)))
    }

    @Test
    fun sharedGoalCountsEachMosqueOnceWithinItsTime() {
        val ms = listOf(
            MosqueEntity("f1", "F1", 41.0, 28.9, "Fatih", "EU"),
            MosqueEntity("f2", "F2", 41.0, 28.9, "Fatih", "EU"),
            MosqueEntity("f3", "F3", 41.0, 28.9, "Fatih", "EU"),
            MosqueEntity("u1", "U1", 41.0, 29.0, "Üsküdar", "AS"),
        )
        val start = at(2026, 12, 1, 0).toEpochMilli()
        val end = at(2027, 1, 1, 0).toEpochMilli()
        val goal = SharedGoal("g", SharedGoalType.DISTRICT, "Fatih", 0, start, end, "me", listOf("me", "ayse"))
        fun ci(id: String, t: Long, v: Boolean = true, deleted: Long? = null) =
            CheckInEntity(mosqueId = id, type = CheckInType.VISIT, timestamp = t, verified = v, deletedAt = deleted)
        val mine = goal.contribution(ms, listOf(
            ci("f1", start + 1000),
            ci("f2", start - 1000),                 // before the goal
            ci("u1", start + 1000),                 // other district
            ci("f3", start + 1000, v = false),      // added by hand
            ci("f3", start + 2000, deleted = 1),    // deleted
        ))
        assertEquals(setOf("f1"), mine)
        assertEquals(3, goal.targetCount(ms))
        assertEquals("overlap counts once", 2, SharedGoal.combined(listOf(mine, setOf("f1", "f2"))))
        val count = goal.copy(type = SharedGoalType.COUNT, target = 25)
        assertEquals(25, count.targetCount(ms))
        assertEquals(setOf("f1", "u1"), count.contribution(ms, listOf(ci("f1", start + 1), ci("u1", start + 2))))
    }

    @Test
    fun goalPeriodsEndAtMidnight() {
        val now = ZonedDateTime.of(2026, 12, 17, 15, 30, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 12, 24, 0, 0, 0, 0, zone), GoalPeriod.DAYS_7.end(now))
        assertEquals(ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, zone), GoalPeriod.MONTH_END.end(now))
    }

    @Test
    fun weeklySortUsesThisWeeksNumbers() {
        val list = listOf(entry("a", 50, week = 1), entry("b", 10, week = 4), entry("c", 30, week = 4))
        assertEquals(listOf("c", "b", "a"), LeaderboardSort.WEEK.sort(list).map { it.uid })
    }
}
