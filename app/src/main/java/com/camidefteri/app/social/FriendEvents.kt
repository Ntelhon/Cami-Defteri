package com.camidefteri.app.social

/** What we remember about each person between two checks. */
data class FriendSnapshot(val mosques: Int, val lastBadgeAt: Long)

sealed interface FriendEvent {
    data class NewBadge(val uid: String, val name: String, val badgeId: String) : FriendEvent
    data class PassedYou(val uid: String, val name: String, val mosques: Int) : FriendEvent
}

/** Compares two leaderboard snapshots. Pure, so it can be tested without Firebase. */
object FriendEvents {
    fun diff(previous: Map<String, FriendSnapshot>, now: List<FriendEntry>): List<FriendEvent> {
        val me = now.firstOrNull { it.isMe } ?: return emptyList()
        val myBefore = previous[me.uid]
        val events = mutableListOf<FriendEvent>()
        for (f in now) {
            if (f.isMe) continue
            // Someone we have never seen before (just added): nothing to announce yet.
            val before = previous[f.uid] ?: continue
            if (f.lastBadgeId != null && f.lastBadgeAt > before.lastBadgeAt) {
                events += FriendEvent.NewBadge(f.uid, f.name, f.lastBadgeId)
            }
            if (myBefore != null && before.mosques <= myBefore.mosques && f.mosques > me.mosques) {
                events += FriendEvent.PassedYou(f.uid, f.name, f.mosques)
            }
        }
        return events
    }

    fun snapshot(now: List<FriendEntry>): Map<String, FriendSnapshot> =
        now.associate { it.uid to FriendSnapshot(it.mosques, it.lastBadgeAt) }

    fun encode(map: Map<String, FriendSnapshot>): String =
        map.entries.joinToString(";") { (uid, s) -> "$uid,${s.mosques},${s.lastBadgeAt}" }

    fun decode(text: String?): Map<String, FriendSnapshot> =
        text.orEmpty().split(';').mapNotNull { part ->
            val p = part.split(',')
            if (p.size != 3) null
            else p[0] to FriendSnapshot(p[1].toIntOrNull() ?: return@mapNotNull null, p[2].toLongOrNull() ?: 0L)
        }.toMap()
}
