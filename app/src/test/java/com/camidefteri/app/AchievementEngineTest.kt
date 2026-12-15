package com.camidefteri.app

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.domain.AchievementCatalog
import com.camidefteri.app.domain.AchievementDef
import com.camidefteri.app.domain.AchievementEngine
import com.camidefteri.app.domain.RuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AchievementEngineTest {
    private val zone = ZoneId.of("Europe/Istanbul")
    private fun ts(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    private val mosques = listOf(
        MosqueEntity("a", "A", 41.0, 28.9, "Fatih", "EU", famous = true, sinan = true),
        MosqueEntity("b", "B", 41.0, 28.9, "Fatih", "EU", famous = true),
        MosqueEntity("c", "C", 41.0, 29.0, "Üsküdar", "AS", sinan = true),
        MosqueEntity("d", "D", 41.0, 29.0, "Üsküdar", "AS"),
        MosqueEntity("e", "E", 41.0, 28.9, "Beyoğlu", "EU"),
    )

    private fun visit(id: String, at: String, verified: Boolean = true) =
        CheckInEntity(mosqueId = id, type = CheckInType.VISIT, timestamp = ts(at), verified = verified)

    private fun pray(id: String, p: PrayerName, at: String, ramadan: Boolean = false) =
        CheckInEntity(mosqueId = id, type = CheckInType.PRAYER, prayer = p, timestamp = ts(at), verified = true, ramadan = ramadan)

    private fun def(rule: RuleType, n: Int = 0, tag: String? = null, district: String? = null, pct: Int = 100, prayer: String? = null) =
        AchievementDef(id = "x", rule = rule, n = n, tag = tag, district = district, pct = pct, prayer = prayer)

    @Test
    fun unverifiedVisitsDoNotCount() {
        val e = AchievementEngine(mosques, listOf(visit("a", "2026-01-05T10:00"), visit("b", "2026-01-05T11:00", verified = false)))
        assertEquals(1, e.evaluate(def(RuleType.TOTAL, n = 10)).current)
    }

    @Test
    fun tagAndDistrictRules() {
        val e = AchievementEngine(mosques, listOf(visit("a", "2026-01-05T10:00"), visit("b", "2026-01-05T11:00")))
        assertTrue(e.evaluate(def(RuleType.TAG, tag = "famous")).unlocked)
        assertFalse(e.evaluate(def(RuleType.TAG, tag = "sinan")).unlocked)
        assertTrue(e.evaluate(def(RuleType.DISTRICT, district = "Fatih")).unlocked)
        assertEquals(1, e.evaluate(def(RuleType.DISTRICTS_COMPLETE, n = 3)).current)
        assertEquals(1, e.evaluate(def(RuleType.DISTRICTS_VISITED, n = 5)).current)
    }

    @Test
    fun bothSidesSameDay() {
        val sameDay = AchievementEngine(mosques, listOf(visit("a", "2026-01-05T10:00"), visit("c", "2026-01-05T18:00")))
        assertTrue(sameDay.evaluate(def(RuleType.BOTH_SIDES_DAY)).unlocked)
        val diffDay = AchievementEngine(mosques, listOf(visit("a", "2026-01-05T10:00"), visit("c", "2026-01-06T18:00")))
        assertFalse(diffDay.evaluate(def(RuleType.BOTH_SIDES_DAY)).unlocked)
    }

    @Test
    fun fivePrayersInFiveMosques_ishaAfterMidnightCountsForPreviousDay() {
        val checkIns = listOf(
            pray("a", PrayerName.FAJR, "2026-01-05T06:50"),
            pray("b", PrayerName.DHUHR, "2026-01-05T13:20"),
            pray("c", PrayerName.ASR, "2026-01-05T15:40"),
            pray("d", PrayerName.MAGHRIB, "2026-01-05T17:05"),
            pray("e", PrayerName.ISHA, "2026-01-06T00:30"),
        )
        assertTrue(AchievementEngine(mosques, checkIns).evaluate(def(RuleType.FIVE_DAY)).unlocked)
        // Same mosque twice -> only 4 distinct.
        val repeated = checkIns.dropLast(1) + pray("a", PrayerName.ISHA, "2026-01-05T19:00")
        assertEquals(4, AchievementEngine(mosques, repeated).evaluate(def(RuleType.FIVE_DAY)).current)
    }

    @Test
    fun fridayAndPrayerRules() {
        // 2026-01-09 is a Friday.
        val e = AchievementEngine(mosques, listOf(
            pray("a", PrayerName.DHUHR, "2026-01-09T13:15"),
            pray("b", PrayerName.DHUHR, "2026-01-08T13:15"),
            pray("c", PrayerName.FAJR, "2026-01-08T06:50"),
        ))
        assertEquals(1, e.evaluate(def(RuleType.FRIDAY, n = 20)).current)
        assertEquals(1, e.evaluate(def(RuleType.PRAYER, n = 10, prayer = "FAJR")).current)
        assertEquals(3, e.evaluate(def(RuleType.PRAYER, n = 25, prayer = "ANY")).current)
    }

    @Test
    fun weekStreak() {
        val e = AchievementEngine(mosques, listOf(
            visit("a", "2026-01-05T10:00"), // week 1
            visit("b", "2026-01-14T10:00"), // week 2
            visit("c", "2026-01-21T10:00"), // week 3
            visit("a", "2026-01-28T10:00"), // repeat visit: not a new mosque
            visit("d", "2026-02-04T10:00"), // week 5
        ))
        assertEquals(3, e.evaluate(def(RuleType.WEEK_STREAK, n = 4)).current)
    }

    @Test
    fun generatedDistrictBadges() {
        val base = listOf(AchievementDef(id = "fatih_all", rule = RuleType.DISTRICT, district = "Fatih", pct = 100))
        val all = AchievementCatalog.withGenerated(base, setOf("Fatih", "Üsküdar", "Beyoğlu"))
        assertEquals(3, all.size)
        assertTrue(all.none { it.generated && it.district == "Fatih" })
    }
}
