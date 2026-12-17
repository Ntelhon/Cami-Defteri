package com.camidefteri.app.social

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.camidefteri.app.domain.ProfileStats
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

/** One row of the friends leaderboard. */
data class FriendEntry(
    val uid: String,
    val name: String,
    val mosques: Int,
    val famous50: Int,
    val districtsComplete: Int,
    val achievements: Int,
    /** Mosques this month; 0 if their last update was in an earlier month. */
    val monthMosques: Int,
    val isMe: Boolean,
    /** Mosques this week; 0 if their last update was in an earlier week. */
    val weekMosques: Int = 0,
    val lastBadgeId: String? = null,
    val lastBadgeAt: Long = 0,
)

data class MyProfile(val uid: String, val name: String, val code: String)

class SocialException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_CONFIGURED, CANCELLED, CODE_NOT_FOUND, OWN_CODE, GROUP_FULL, NETWORK, OTHER }
}

/**
 * Friends leaderboard on Firebase (Auth with Google, Firestore). Only a summary of the
 * user's numbers is uploaded: no check-in times, places or photos.
 *
 * Firestore layout (see firebase/firestore.rules):
 *   users/{uid}              name, code, mosques, famous50, districts, achievements, month, monthMosques, updatedAt
 *   users/{uid}/friends/{f}  addedAt          (written for both sides when a code is used)
 *   codes/{CODE}             uid              (friend codes, unique)
 */
class SocialRepository(private val context: Context) {
    /** False when the app was built without google-services.json. */
    val available: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()

    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()

    private val _profile = MutableStateFlow<MyProfile?>(null)
    val profile: StateFlow<MyProfile?> = _profile.asStateFlow()

    val signedIn: Boolean get() = available && auth.currentUser != null

    /** Loads the profile of an already signed-in user (app start). */
    suspend fun restore() {
        if (signedIn) runCatching { _profile.value = ensureProfile() }
    }

    suspend fun signIn(activity: Activity) {
        if (!available) throw SocialException(SocialException.Reason.NOT_CONFIGURED)
        val clientIdRes = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (clientIdRes == 0) throw SocialException(SocialException.Reason.NOT_CONFIGURED)
        val option = GetSignInWithGoogleOption.Builder(context.getString(clientIdRes)).build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, GetCredentialRequest(listOf(option)))
        } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
            throw SocialException(SocialException.Reason.CANCELLED, e)
        } catch (e: androidx.credentials.exceptions.GetCredentialException) {
            throw SocialException(SocialException.Reason.OTHER, e)
        }
        val cred = result.credential
        if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw SocialException(SocialException.Reason.OTHER)
        }
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        wrap { auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await() }
        _profile.value = wrap { ensureProfile() }
    }

    fun signOut() {
        if (available) auth.signOut()
        _profile.value = null
        prefs.edit().remove(KEY_LAST_PUBLISHED).apply()
    }

    /** Creates the user document and a friend code on first sign-in. */
    private suspend fun ensureProfile(): MyProfile {
        val user = auth.currentUser ?: throw SocialException(SocialException.Reason.OTHER)
        val ref = db.collection(USERS).document(user.uid)
        val snap = ref.get().await()
        val existingCode = snap.getString("code")
        val name = snap.getString("name") ?: defaultName(user.displayName)
        val code = existingCode ?: reserveCode(user.uid)
        if (!snap.exists() || existingCode == null) {
            ref.set(mapOf("name" to name, "code" to code), SetOptions.merge()).await()
        }
        return MyProfile(user.uid, name, code)
    }

    /** First name only, so the full name never leaves the phone unless the user types it. */
    private fun defaultName(displayName: String?): String =
        displayName?.trim()?.split(' ')?.firstOrNull()?.takeIf { it.isNotBlank() }?.take(MAX_NAME) ?: "Gezgin"

    private suspend fun reserveCode(uid: String): String {
        repeat(10) {
            val code = randomCode()
            val ref = db.collection(CODES).document(code)
            val taken = db.runTransaction { tx ->
                if (tx.get(ref).exists()) true else { tx.set(ref, mapOf("uid" to uid)); false }
            }.await()
            if (!taken) return code
        }
        throw SocialException(SocialException.Reason.OTHER)
    }

    suspend fun rename(name: String) = wrap {
        val p = _profile.value ?: return@wrap
        val clean = name.trim().take(MAX_NAME).ifBlank { return@wrap }
        db.collection(USERS).document(p.uid).set(mapOf("name" to clean), SetOptions.merge()).await()
        _profile.value = p.copy(name = clean)
    }

    /** Adds a friend by code; both users then see each other. Returns the friend's name. */
    suspend fun addFriend(rawCode: String): String = wrap {
        val me = _profile.value ?: throw SocialException(SocialException.Reason.OTHER)
        val code = normalizeCode(rawCode)
        val uid = db.collection(CODES).document(code).get().await().getString("uid")
            ?: throw SocialException(SocialException.Reason.CODE_NOT_FOUND)
        if (uid == me.uid) throw SocialException(SocialException.Reason.OWN_CODE)
        val now = System.currentTimeMillis()
        db.batch()
            .set(db.collection(USERS).document(me.uid).collection(FRIENDS).document(uid), mapOf("addedAt" to now))
            .set(db.collection(USERS).document(uid).collection(FRIENDS).document(me.uid), mapOf("addedAt" to now))
            .commit().await()
        db.collection(USERS).document(uid).get().await().getString("name") ?: code
    }

    suspend fun removeFriend(uid: String) = wrap {
        val me = _profile.value ?: return@wrap
        db.batch()
            .delete(db.collection(USERS).document(me.uid).collection(FRIENDS).document(uid))
            .delete(db.collection(USERS).document(uid).collection(FRIENDS).document(me.uid))
            .commit().await()
    }

    /** The user and their friends, with their latest numbers. */
    /** The user and their friends, with their latest numbers. */
    suspend fun leaderboard(currentMonth: String, currentWeek: String): List<FriendEntry> =
        profiles(friendIds(), currentMonth, currentWeek)

    suspend fun friendIds(): List<String> = wrap {
        val me = _profile.value ?: return@wrap emptyList()
        db.collection(USERS).document(me.uid).collection(FRIENDS).get().await().documents.map { it.id }
    }

    /** Leaderboard rows for these people (and always the user). */
    suspend fun profiles(uids: Collection<String>, currentMonth: String, currentWeek: String): List<FriendEntry> = wrap {
        val me = _profile.value ?: return@wrap emptyList()
        val ids = (uids + me.uid).distinct()
        // One get per person: the rules forbid listing users, so nobody can scrape them.
        coroutineScope {
            ids.map { id -> async { db.collection(USERS).document(id).get().await() } }.awaitAll()
        }.filter { it.exists() }.map { d ->
                fun n(key: String) = (d.getLong(key) ?: 0L).toInt()
                FriendEntry(
                    uid = d.id,
                    name = d.getString("name") ?: "?",
                    mosques = n("mosques"),
                    famous50 = n("famous50"),
                    districtsComplete = n("districts"),
                    achievements = n("achievements"),
                    monthMosques = if (d.getString("month") == currentMonth) n("monthMosques") else 0,
                    isMe = d.id == me.uid,
                    weekMosques = if (d.getString("week") == currentWeek) n("weekMosques") else 0,
                    lastBadgeId = d.getString("lastBadge"),
                    lastBadgeAt = d.getLong("lastBadgeAt") ?: 0L,
                )
        }
    }

    /** Uploads the summary if it changed since the last upload. */
    suspend fun publish(stats: ProfileStats) {
        val me = _profile.value ?: return
        val data = mapOf(
            "mosques" to stats.mosques,
            "famous50" to stats.famous50,
            "districts" to stats.districtsComplete,
            "achievements" to stats.achievements,
            "month" to stats.month,
            "monthMosques" to stats.monthMosques,
            "week" to stats.week,
            "weekMosques" to stats.weekMosques,
            "lastBadge" to stats.lastBadgeId,
            "lastBadgeAt" to stats.lastBadgeAt,
        )
        val key = me.uid + data.toString()
        if (prefs.getString(KEY_LAST_PUBLISHED, null) == key) return
        runCatching {
            db.collection(USERS).document(me.uid)
                .set(data + ("updatedAt" to System.currentTimeMillis()), SetOptions.merge()).await()
            prefs.edit().putString(KEY_LAST_PUBLISHED, key).apply()
        }
    }

    /** Deletes everything the app stored online, then the account itself. */
    suspend fun deleteAccount(activity: Activity) = wrap {
        val me = _profile.value ?: return@wrap
        val friends = db.collection(USERS).document(me.uid).collection(FRIENDS).get().await().documents.map { it.id }
        val batch = db.batch()
        for (f in friends) {
            batch.delete(db.collection(USERS).document(me.uid).collection(FRIENDS).document(f))
            batch.delete(db.collection(USERS).document(f).collection(FRIENDS).document(me.uid))
        }
        batch.delete(db.collection(CODES).document(me.code))
        batch.delete(db.collection(CloudBackup.COLLECTION).document(me.uid))
        batch.delete(db.collection(USERS).document(me.uid))
        batch.commit().await()
        try {
            auth.currentUser?.delete()?.await()
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            // Firebase wants a fresh sign-in before deleting an account.
            signIn(activity)
            auth.currentUser?.delete()?.await()
        }
        signOut()
    }

    private val prefs = context.getSharedPreferences("cami_defteri_social", Context.MODE_PRIVATE)

    internal inline fun <T> wrap(block: () -> T): T = try {
        block()
    } catch (e: SocialException) {
        throw e
    } catch (e: com.google.firebase.FirebaseNetworkException) {
        throw SocialException(SocialException.Reason.NETWORK, e)
    } catch (e: com.google.firebase.firestore.FirebaseFirestoreException) {
        val reason = if (e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE)
            SocialException.Reason.NETWORK else SocialException.Reason.OTHER
        throw SocialException(reason, e)
    }

    companion object {
        private const val USERS = "users"
        private const val FRIENDS = "friends"
        private const val CODES = "codes"
        private const val KEY_LAST_PUBLISHED = "last_published"
        const val MAX_NAME = 24
        /** No 0/O, 1/I/L: easy to read out loud and type. */
        private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        const val CODE_LENGTH = 6
        private val random = SecureRandom()

        fun randomCode(): String = (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

        /** Accepts "k7m-2qp", " K7M2QP " etc. */
        fun normalizeCode(raw: String): String = raw.uppercase().filter { it in ALPHABET }
    }
}
