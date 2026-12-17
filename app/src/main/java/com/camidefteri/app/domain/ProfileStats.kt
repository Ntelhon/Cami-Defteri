package com.camidefteri.app.domain

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.MosqueEntity
import java.time.Instant
import java.time.YearMonth

/**
 * The numbers shown on the share card and sent to the friends leaderboard.
 *
 * Leaderboard numbers ([mosques], [famous50], [districtsComplete], [monthMosques]) count
 * only verified check-ins (made at the mosque), like achievements, so nobody can climb
 * the list by adding past visits from home. [collection] also counts manual visits:
 * it is the size of the user's own notebook.
 */
data class ProfileStats(
    val mosques: Int,
    val famous50: Int,
    val districtsComplete: Int,
    val districtsVisited: Int,
    val achievements: Int,
    val month: String,
    val monthMosques: Int,
    val collection: Int,
    /** ISO week ("2026-W51"), Monday to Sunday in Istanbul time. */
    val week: String = "",
    val weekMosques: Int = 0,
    /** The most recently unlocked badge, so friends can be told about it. */
    val lastBadgeId: String? = null,
    val lastBadgeAt: Long = 0,
) {
    companion object {
        const val FAMOUS_TOTAL = 50

        fun compute(
            mosques: List<MosqueEntity>,
            checkIns: List<CheckInEntity>,
            unlockedAchievements: Int,
            now: Instant = Instant.now(),
            lastBadge: Pair<String, Long>? = null,
        ): ProfileStats {
            val byId = mosques.associateBy { it.id }
            val live = checkIns.filter { it.deletedAt == null && it.mosqueId in byId }
            val verified = live.filter { it.verified }
            val visited = verified.map { it.mosqueId }.toSet()
            val month = YearMonth.from(now.atZone(PrayerTimesHelper.ZONE))
            val monthVisited = verified.filter {
                YearMonth.from(Instant.ofEpochMilli(it.timestamp).atZone(PrayerTimesHelper.ZONE)) == month
            }.map { it.mosqueId }.toSet()
            val week = isoWeek(now)
            val weekVisited = verified.filter { isoWeek(Instant.ofEpochMilli(it.timestamp)) == week }
                .map { it.mosqueId }.toSet()
            val totals = mosques.groupingBy { it.district }.eachCount()
            val perDistrict = visited.mapNotNull { byId[it] }.groupingBy { it.district }.eachCount()
            return ProfileStats(
                mosques = visited.size,
                famous50 = visited.count { byId[it]?.curated == true },
                districtsComplete = perDistrict.count { (d, n) -> d != null && n >= (totals[d] ?: Int.MAX_VALUE) },
                districtsVisited = perDistrict.keys.count { it != null },
                achievements = unlockedAchievements,
                month = month.toString(),
                monthMosques = monthVisited.size,
                collection = live.map { it.mosqueId }.toSet().size,
                week = week,
                weekMosques = weekVisited.size,
                lastBadgeId = lastBadge?.first,
                lastBadgeAt = lastBadge?.second ?: 0,
            )
        }

        /** "2026-W51": ISO week-based year and week number, in Istanbul time. */
        fun isoWeek(at: Instant): String {
            val d = at.atZone(PrayerTimesHelper.ZONE).toLocalDate()
            val week = d.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
            val year = d.get(java.time.temporal.IsoFields.WEEK_BASED_YEAR)
            return "%d-W%02d".format(java.util.Locale.ROOT, year, week)
        }
    }
}
