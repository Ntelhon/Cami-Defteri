package com.camidefteri.app.social

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

data class GroupInfo(
    val id: String,
    val name: String,
    val code: String,
    val createdBy: String,
    val members: List<String>,
)

/**
 * Groups: everyone who joins with the group's code sees everyone else, without adding
 * each other one by one.
 *
 *   groups/{id}         name, code, createdBy, members[], createdAt
 *   groupCodes/{CODE}   groupId          (CODE = "G" + 6 letters, so it can't be a friend code)
 */
class GroupsRepository(private val social: SocialRepository) {
    private val db get() = FirebaseFirestore.getInstance()
    private val me: String? get() = if (social.signedIn) FirebaseAuth.getInstance().currentUser?.uid else null

    private val _groups = MutableStateFlow<List<GroupInfo>>(emptyList())
    val groups: StateFlow<List<GroupInfo>> = _groups.asStateFlow()

    suspend fun refresh(): List<GroupInfo> = social.wrap {
        val uid = me ?: return@wrap emptyList<GroupInfo>().also { _groups.value = it }
        db.collection(GROUPS).whereArrayContains("members", uid).get().await()
            .documents.mapNotNull(::parse).sortedBy { it.name.lowercase() }
            .also { _groups.value = it }
    }

    suspend fun create(name: String): GroupInfo = social.wrap {
        val uid = me ?: throw SocialException(SocialException.Reason.OTHER)
        val clean = name.trim().take(MAX_NAME).ifBlank { throw SocialException(SocialException.Reason.OTHER) }
        repeat(10) {
            val code = randomCode()
            val codeRef = db.collection(CODES).document(code)
            if (codeRef.get().await().exists()) return@repeat
            val ref = db.collection(GROUPS).document()
            db.batch()
                .set(ref, mapOf("name" to clean, "code" to code, "createdBy" to uid, "members" to listOf(uid), "createdAt" to System.currentTimeMillis()))
                .set(codeRef, mapOf("groupId" to ref.id))
                .commit().await()
            refresh()
            return@wrap GroupInfo(ref.id, clean, code, uid, listOf(uid))
        }
        throw SocialException(SocialException.Reason.OTHER)
    }

    /** Joins by code; returns the group. */
    suspend fun join(rawCode: String): GroupInfo = social.wrap {
        val uid = me ?: throw SocialException(SocialException.Reason.OTHER)
        val code = SocialRepository.normalizeCode(rawCode)
        val groupId = db.collection(CODES).document(code).get().await().getString("groupId")
            ?: throw SocialException(SocialException.Reason.CODE_NOT_FOUND)
        val ref = db.collection(GROUPS).document(groupId)
        val group = parse(ref.get().await()) ?: throw SocialException(SocialException.Reason.CODE_NOT_FOUND)
        if (uid !in group.members) {
            if (group.members.size >= MAX_MEMBERS) throw SocialException(SocialException.Reason.GROUP_FULL)
            ref.update("members", FieldValue.arrayUnion(uid)).await()
        }
        refresh()
        if (uid in group.members) group else group.copy(members = group.members + uid)
    }

    /** Leaves the group. The last member to leave deletes it. */
    suspend fun leave(group: GroupInfo) = social.wrap {
        val uid = me ?: return@wrap
        val ref = db.collection(GROUPS).document(group.id)
        val current = parse(ref.get().await()) ?: return@wrap
        if (current.members == listOf(uid)) delete(current)
        else ref.update("members", FieldValue.arrayRemove(uid)).await()
        refresh()
    }

    /** The creator removes the group and its code for everyone. */
    suspend fun delete(group: GroupInfo) = social.wrap {
        db.batch()
            .delete(db.collection(CODES).document(group.code))
            .delete(db.collection(GROUPS).document(group.id))
            .commit().await()
        refresh()
    }

    suspend fun leaveAll() {
        runCatching { refresh() }.getOrDefault(emptyList()).forEach { runCatching { leave(it) } }
        _groups.value = emptyList()
    }

    fun forget() { _groups.value = emptyList() }

    private fun parse(d: DocumentSnapshot): GroupInfo? {
        if (!d.exists()) return null
        return GroupInfo(
            id = d.id,
            name = d.getString("name") ?: return null,
            code = d.getString("code") ?: return null,
            createdBy = d.getString("createdBy") ?: return null,
            members = (d.get("members") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
        )
    }

    companion object {
        const val GROUPS = "groups"
        const val CODES = "groupCodes"
        const val MAX_MEMBERS = 50
        const val MAX_NAME = 30
        const val CODE_LENGTH = 7

        fun randomCode(): String = "G" + SocialRepository.randomCode()

        fun isGroupCode(code: String): Boolean = code.length == CODE_LENGTH && code.startsWith("G")
    }
}
