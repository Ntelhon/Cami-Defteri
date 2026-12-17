package com.camidefteri.app.domain

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.MosqueEntity

enum class SharedGoalType(val key: String) {
    /** Visit every mosque in one district. */
    DISTRICT("district"),
    /** Visit the Famous 50. */
    FAMOUS50("famous50"),
    /** Visit [SharedGoal.target] different mosques anywhere. */
    COUNT("count");

    companion object {
        fun parse(key: String?): SharedGoalType? = entries.firstOrNull { it.key == key }
    }
}

/**
 * A goal friends reach together ("let's finish Fatih this month"). A mosque counts once,
 * whoever visits it, and only check-ins made at the mosque between [start] and [end].
 */
data class SharedGoal(
    val id: String,
    val type: SharedGoalType,
    val district: String?,
    /** Only for COUNT; the other types take their size from the map. */
    val target: Int,
    val start: Long,
    val end: Long,
    val createdBy: String,
    val members: List<String>,
) {
    fun active(now: Long = System.currentTimeMillis()) = now in start until end

    fun inScope(m: MosqueEntity): Boolean = when (type) {
        SharedGoalType.DISTRICT -> m.district == district
        SharedGoalType.FAMOUS50 -> m.curated
        SharedGoalType.COUNT -> true
    }

    fun targetCount(mosques: List<MosqueEntity>): Int = when (type) {
        SharedGoalType.COUNT -> target
        else -> mosques.count(::inScope)
    }

    /** The mosques this user adds to the goal. */
    fun contribution(mosques: List<MosqueEntity>, checkIns: List<CheckInEntity>): Set<String> {
        val byId = mosques.associateBy { it.id }
        return checkIns.asSequence()
            .filter { it.verified && it.deletedAt == null && it.timestamp in start until end }
            .filter { byId[it.mosqueId]?.let(::inScope) == true }
            .map { it.mosqueId }
            .toSet()
    }

    companion object {
        const val MAX_MEMBERS = 10

        /** Everyone's mosques together; a mosque visited by two friends counts once. */
        fun combined(contributions: Collection<Set<String>>): Int = contributions.flatten().toSet().size
    }
}
