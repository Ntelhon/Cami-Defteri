package com.camidefteri.app.domain

import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity

enum class MosqueStatus { NONE, VISITED, PRAYED }

data class MosqueWithStatus(val mosque: MosqueEntity, val status: MosqueStatus)

fun statusMap(checkIns: List<CheckInEntity>): Map<String, MosqueStatus> {
    val map = HashMap<String, MosqueStatus>()
    for (c in checkIns) {
        val s = if (c.type == CheckInType.PRAYER) MosqueStatus.PRAYED else MosqueStatus.VISITED
        val cur = map[c.mosqueId]
        if (cur == null || s.ordinal > cur.ordinal) map[c.mosqueId] = s
    }
    return map
}

fun withStatus(mosques: List<MosqueEntity>, checkIns: List<CheckInEntity>): List<MosqueWithStatus> {
    val sm = statusMap(checkIns)
    return mosques.map { MosqueWithStatus(it, sm[it.id] ?: MosqueStatus.NONE) }
}

data class Progress(val visited: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else visited.toFloat() / total
}
