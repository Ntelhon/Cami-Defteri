package com.camidefteri.app.social

import android.content.Context
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.domain.SharedGoal
import com.camidefteri.app.domain.SharedGoalType
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Shared goals in Firestore:
 *   goals/{id}                 type, district, target, start, end, createdBy, members[], createdAt
 *   goals/{id}/progress/{uid}  mosques[] (this member's mosques for the goal), updatedAt
 * Only members can read a goal and its progress (see firebase/firestore.rules).
 */
class SharedGoalsRepository(context: Context, private val social: SocialRepository) {
    private val prefs = context.getSharedPreferences("cami_defteri_goals", Context.MODE_PRIVATE)
    private val db get() = FirebaseFirestore.getInstance()
    private val me: String? get() = if (social.signedIn) FirebaseAuth.getInstance().currentUser?.uid else null

    private val _goals = MutableStateFlow<List<SharedGoal>>(emptyList())
    val goals: StateFlow<List<SharedGoal>> = _goals.asStateFlow()

    suspend fun refresh(): List<SharedGoal> {
        val uid = me ?: return emptyList<SharedGoal>().also { _goals.value = it }
        val list = db.collection(GOALS).whereArrayContains("members", uid).get().await()
            .documents.mapNotNull(::parse).sortedByDescending { it.start }
        _goals.value = list
        return list
    }

    /** Each member's mosques for [goal], by uid. */
    suspend fun contributions(goal: SharedGoal): Map<String, Set<String>> =
        db.collection(GOALS).document(goal.id).collection(PROGRESS).get().await().documents
            .associate { d -> d.id to ((d.get("mosques") as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()) }

    suspend fun create(type: SharedGoalType, district: String?, target: Int, start: Long, end: Long, friends: List<String>): SharedGoal {
        val uid = me ?: throw SocialException(SocialException.Reason.OTHER)
        val members = (listOf(uid) + friends).distinct().take(SharedGoal.MAX_MEMBERS)
        val ref = db.collection(GOALS).document()
        ref.set(
            mapOf(
                "type" to type.key, "district" to district, "target" to target,
                "start" to start, "end" to end, "createdBy" to uid, "members" to members,
                "createdAt" to System.currentTimeMillis(),
            ),
        ).await()
        return SharedGoal(ref.id, type, district, target, start, end, uid, members).also { refresh() }
    }

    /** Leaves the goal; the creator deletes it for everyone. */
    suspend fun leave(goal: SharedGoal) {
        val uid = me ?: return
        val ref = db.collection(GOALS).document(goal.id)
        if (goal.createdBy == uid) {
            ref.collection(PROGRESS).get().await().documents.forEach { it.reference.delete().await() }
            ref.delete().await()
        } else {
            ref.collection(PROGRESS).document(uid).delete().await()
            ref.update("members", FieldValue.arrayRemove(uid)).await()
        }
        prefs.edit().remove(KEY_SENT + goal.id).apply()
        refresh()
    }

    /** Sends this user's mosques for every running goal, if they changed. */
    suspend fun publishMine(mosques: List<MosqueEntity>, checkIns: List<CheckInEntity>) {
        val uid = me ?: return
        for (goal in _goals.value.filter { it.active() }) {
            val mine = goal.contribution(mosques, checkIns).sorted()
            val key = KEY_SENT + goal.id
            if (prefs.getInt(key, 0) == mine.hashCode() && prefs.contains(key)) continue
            runCatching {
                db.collection(GOALS).document(goal.id).collection(PROGRESS).document(uid)
                    .set(mapOf("mosques" to mine, "updatedAt" to System.currentTimeMillis())).await()
                prefs.edit().putInt(key, mine.hashCode()).apply()
            }
        }
    }

    /** Leaves every goal (account deletion). */
    suspend fun leaveAll() {
        refresh().forEach { runCatching { leave(it) } }
        prefs.edit().clear().apply()
    }

    fun forget() {
        prefs.edit().clear().apply()
        _goals.value = emptyList()
    }

    private fun parse(d: DocumentSnapshot): SharedGoal? {
        val type = SharedGoalType.parse(d.getString("type")) ?: return null
        return SharedGoal(
            id = d.id,
            type = type,
            district = d.getString("district"),
            target = (d.getLong("target") ?: 0L).toInt(),
            start = d.getLong("start") ?: return null,
            end = d.getLong("end") ?: return null,
            createdBy = d.getString("createdBy") ?: return null,
            members = (d.get("members") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
        )
    }

    companion object {
        const val GOALS = "goals"
        private const val PROGRESS = "progress"
        private const val KEY_SENT = "sent_"
    }
}
