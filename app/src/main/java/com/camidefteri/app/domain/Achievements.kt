package com.camidefteri.app.domain

import android.content.Context
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.PrayerName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil

@Serializable
data class LocalizedText(val title: String, val desc: String)

/** Rule types an achievement can use; definitions live in assets/achievements.json. */
enum class RuleType {
    TOTAL, TAG, DISTRICT, DISTRICTS_VISITED, DISTRICTS_COMPLETE, BOTH_SIDES_DAY,
    PRAYER, FRIDAY, FIVE_DAY, RAMADAN, WEEK_STREAK,
}

@Serializable
data class AchievementDef(
    val id: String,
    val icon: String = "🏅",
    val rule: RuleType,
    val n: Int = 0,
    val tag: String? = null,
    val district: String? = null,
    val pct: Int = 100,
    val prayer: String? = null,
    val tr: LocalizedText? = null,
    val en: LocalizedText? = null,
    /** Auto-generated "complete district X" badges have no texts; the UI formats them. */
    val generated: Boolean = false,
)

data class AchievementProgress(
    val def: AchievementDef,
    val current: Int,
    val target: Int,
) {
    val unlocked: Boolean get() = target > 0 && current >= target
    val fraction: Float get() = if (target == 0) 0f else (current.toFloat() / target).coerceAtMost(1f)
}

object AchievementCatalog {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<AchievementDef> =
        context.assets.open("achievements.json").bufferedReader().use {
            json.decodeFromString<List<AchievementDef>>(it.readText())
        }

    /** The badge's title in the app's language, outside Compose (notifications). */
    fun title(context: Context, def: AchievementDef): String {
        if (def.generated) return context.getString(com.camidefteri.app.R.string.achievement_district_title, def.district ?: "")
        val tr = context.resources.configuration.locales[0].language == "tr"
        return (if (tr) def.tr ?: def.en else def.en ?: def.tr)?.title ?: def.id
    }

    /** Adds a "district complete" badge for every district that has no explicit 100% badge. */
    fun withGenerated(defs: List<AchievementDef>, districts: Collection<String>): List<AchievementDef> {
        val explicit = defs.filter { it.rule == RuleType.DISTRICT && it.pct == 100 }
            .mapNotNull { it.district }.toSet()
        val generated = districts.filter { it !in explicit }.sorted().map {
            AchievementDef(
                id = "district_" + it.lowercase(),
                icon = "📍",
                rule = RuleType.DISTRICT,
                district = it,
                pct = 100,
                generated = true,
            )
        }
        return defs + generated
    }
}

/**
 * Evaluates achievement progress. Only verified check-ins count; manually added past
 * visits only fill the collection.
 */
class AchievementEngine(
    mosques: List<MosqueEntity>,
    checkIns: List<CheckInEntity>,
) {
    private val zone = PrayerTimesHelper.ZONE
    private val byId = mosques.associateBy { it.id }
    private val verified = checkIns.filter { it.verified && it.mosqueId in byId }
    private val visitedIds = verified.map { it.mosqueId }.toSet()
    private val districtTotals = mosques.groupingBy { it.district }.eachCount()
    private val districtVisited = visitedIds.mapNotNull { byId[it] }.groupingBy { it.district }.eachCount()
    private val prayers = verified.filter { it.type == CheckInType.PRAYER && it.prayer != null }

    fun evaluate(defs: List<AchievementDef>): List<AchievementProgress> = defs.map { evaluate(it) }

    fun evaluate(def: AchievementDef): AchievementProgress = when (def.rule) {
        RuleType.TOTAL -> p(def, visitedIds.size, def.n)

        RuleType.TAG -> {
            val tagged = byId.values.filter { hasTag(it, def.tag) }
            val visited = tagged.count { it.id in visitedIds }
            p(def, visited, if (def.n > 0) def.n else tagged.size)
        }

        RuleType.DISTRICT -> {
            val total = districtTotals[def.district] ?: 0
            val target = ceil(total * def.pct / 100.0).toInt()
            p(def, districtVisited[def.district] ?: 0, target)
        }

        RuleType.DISTRICTS_VISITED -> p(def, districtVisited.keys.count { it != null }, def.n)

        RuleType.DISTRICTS_COMPLETE -> {
            val complete = districtTotals.count { (d, total) ->
                d != null && total > 0 && (districtVisited[d] ?: 0) >= total
            }
            p(def, complete, def.n)
        }

        RuleType.BOTH_SIDES_DAY -> {
            val sidesPerDay = verified.groupBy { day(it.timestamp) }
                .values.maxOfOrNull { list -> list.mapNotNull { byId[it.mosqueId]?.side }.toSet().size } ?: 0
            p(def, sidesPerDay, 2)
        }

        RuleType.PRAYER -> {
            val matching = prayers.filter {
                def.prayer == null || def.prayer == "ANY" || it.prayer?.name == def.prayer
            }
            p(def, matching.map { it.mosqueId }.toSet().size, def.n)
        }

        RuleType.FRIDAY -> {
            val ids = prayers.filter {
                it.prayer == PrayerName.DHUHR && PrayerTimesHelper.isFriday(Instant.ofEpochMilli(it.timestamp))
            }.map { it.mosqueId }.toSet()
            p(def, ids.size, def.n)
        }

        RuleType.FIVE_DAY -> p(def, bestFivePrayerDay(), 5)

        RuleType.RAMADAN -> {
            val ids = prayers.filter { it.prayer == PrayerName.ISHA && it.ramadan }
                .map { it.mosqueId }.toSet()
            p(def, ids.size, def.n)
        }

        RuleType.WEEK_STREAK -> p(def, longestNewMosqueWeekStreak(), def.n)
    }

    private fun p(def: AchievementDef, current: Int, target: Int) =
        AchievementProgress(def, current.coerceAtMost(maxOf(target, 0)), target)

    private fun hasTag(m: MosqueEntity, tag: String?) = when (tag) {
        "curated" -> m.curated
        "famous" -> m.famous
        "sinan" -> m.sinan
        "selatin" -> m.selatin
        else -> false
    }

    /** Prayer day: Isha prayed after midnight belongs to the previous day. */
    private fun prayerDay(c: CheckInEntity): LocalDate {
        val d = day(c.timestamp)
        val hour = Instant.ofEpochMilli(c.timestamp).atZone(zone).hour
        return if (c.prayer == PrayerName.ISHA && hour < 12) d.minusDays(1) else d
    }

    private fun day(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()

    /**
     * For each day, the largest number of the five daily prayers that can be matched to
     * distinct mosques (small bipartite matching, solved by brute force).
     */
    private fun bestFivePrayerDay(): Int {
        val five = listOf(PrayerName.FAJR, PrayerName.DHUHR, PrayerName.ASR, PrayerName.MAGHRIB, PrayerName.ISHA)
        var best = 0
        for ((_, list) in prayers.groupBy { prayerDay(it) }) {
            val options = five.map { pr -> list.filter { it.prayer == pr }.map { it.mosqueId }.distinct() }
            best = maxOf(best, maxMatching(options, 0, HashSet()))
            if (best == 5) break
        }
        return best
    }

    private fun maxMatching(options: List<List<String>>, i: Int, used: MutableSet<String>): Int {
        if (i == options.size) return 0
        var best = maxMatching(options, i + 1, used) // skip this prayer
        for (m in options[i]) {
            if (m in used) continue
            used += m
            best = maxOf(best, 1 + maxMatching(options, i + 1, used))
            used -= m
            if (best == options.size - i) break
        }
        return best
    }

    /** Longest run of consecutive ISO weeks in which at least one new mosque was collected. */
    private fun longestNewMosqueWeekStreak(): Int {
        val firstVisit = verified.groupBy { it.mosqueId }.mapValues { (_, l) -> l.minOf { it.timestamp } }
        val weeks = firstVisit.values.map { weekStart(day(it)) }.toSortedSet()
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (w in weeks) {
            run = if (prev != null && ChronoUnit.WEEKS.between(prev, w) == 1L) run + 1 else 1
            best = maxOf(best, run)
            prev = w
        }
        return best
    }

    private fun weekStart(d: LocalDate): LocalDate =
        d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
