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
) {
    companion object {
        const val FAMOUS_TOTAL = 50

        fun compute(
            mosques: List<MosqueEntity>,
            checkIns: List<CheckInEntity>,
            unlockedAchievements: Int,
            now: Instant = Instant.now(),
        ): ProfileStats {
            val byId = mosques.associateBy { it.id }
            val live = checkIns.filter { it.deletedAt == null && it.mosqueId in byId }
            val verified = live.filter { it.verified }
            val visited = verified.map { it.mosqueId }.toSet()
            val month = YearMonth.from(now.atZone(PrayerTimesHelper.ZONE))
            val monthVisited = verified.filter {
                YearMonth.from(Instant.ofEpochMilli(it.timestamp).atZone(PrayerTimesHelper.ZONE)) == month
            }.map { it.mosqueId }.toSet()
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
            )
        }
    }
}
