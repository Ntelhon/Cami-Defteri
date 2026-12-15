package com.camidefteri.app.domain

import com.camidefteri.app.data.db.MosqueEntity

/** What the map counter measures. Stored as a short key in preferences. */
sealed class Goal(val key: String) {
    /** The 50 curated, best-known mosques (default: small enough to feel reachable). */
    data object Famous50 : Goal("curated")
    /** The 10 "Pearls of Istanbul". */
    data object Top10 : Goal("famous")
    data object Sinan : Goal("sinan")
    data object Selatin : Goal("selatin")
    data object All : Goal("all")
    data class District(val name: String) : Goal("district:$name")

    fun matches(m: MosqueEntity): Boolean = when (this) {
        Famous50 -> m.curated
        Top10 -> m.famous
        Sinan -> m.sinan
        Selatin -> m.selatin
        All -> true
        is District -> m.district == name
    }

    fun progress(items: List<MosqueWithStatus>): Progress {
        val inGoal = items.filter { matches(it.mosque) }
        return Progress(inGoal.count { it.status != MosqueStatus.NONE }, inGoal.size)
    }

    companion object {
        // A getter, not a field: a field here would be built before the objects exist (null entries).
        val fixed: List<Goal> get() = listOf(Famous50, Top10, Sinan, Selatin, All)

        fun parse(key: String?): Goal = when {
            key == null -> Famous50
            key.startsWith("district:") -> District(key.removePrefix("district:"))
            else -> fixed.firstOrNull { it.key == key } ?: Famous50
        }
    }
}
