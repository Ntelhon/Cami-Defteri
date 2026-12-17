package com.camidefteri.app.social

import android.app.Activity
import android.content.Context
import com.camidefteri.app.data.MosqueRepository
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

sealed interface CloudState {
    data object Off : CloudState
    data class On(val lastBackupAt: Long?) : CloudState
    data object Working : CloudState
    data class Failed(val reason: SocialException.Reason, val lastBackupAt: Long?) : CloudState
}

/**
 * Optional cloud copy of the user's notebook (check-ins, notes, badges) in Firestore,
 * readable only by the user. Photos and check-in positions stay on the phone.
 *
 * Every sync first merges the cloud copy into the phone (union by check-in id, latest note
 * wins, deletions carried over), then uploads the result, so two phones converge.
 *
 * Firestore: backups/{uid} = { data: gzip(JSON backup), updatedAt, version }.
 */
class CloudBackup(
    context: Context,
    private val social: SocialRepository,
    private val repo: MosqueRepository,
) {
    private val prefs = context.getSharedPreferences("cami_defteri_cloud", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    val enabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, false)
    private val lastBackupAt: Long? get() = prefs.getLong(KEY_LAST, 0L).takeIf { it > 0 }

    private val _state = MutableStateFlow<CloudState>(if (enabled) CloudState.On(lastBackupAt) else CloudState.Off)
    val state: StateFlow<CloudState> = _state.asStateFlow()

    private fun ref() = FirebaseFirestore.getInstance().collection(COLLECTION)
        .document(FirebaseAuth.getInstance().currentUser?.uid ?: throw SocialException(SocialException.Reason.OTHER))

    /** Turns the backup on (signing in first if needed) and syncs at once. Returns restored check-ins. */
    suspend fun enable(activity: Activity): Int {
        if (!social.signedIn) social.signIn(activity)
        prefs.edit().putBoolean(KEY_ENABLED, true).apply()
        return sync()
    }

    /** Stops backing up. The copy in the cloud stays until the account is deleted. */
    fun disable() {
        prefs.edit().putBoolean(KEY_ENABLED, false).remove(KEY_HASH).apply()
        _state.value = CloudState.Off
    }

    /** Merges the cloud copy into the phone, then uploads. Returns check-ins added from the cloud. */
    suspend fun sync(): Int = run {
        var restored = 0
        val snap = ref().get().await()
        snap.getBlob("data")?.let { blob ->
            restored = repo.importBackup(gunzip(blob.toBytes()))
        }
        upload(force = true)
        restored
    } ?: 0

    /** Uploads if the data changed since the last upload. */
    suspend fun uploadIfChanged() {
        if (enabled && social.signedIn) run { upload(force = false) }
    }

    private suspend fun upload(force: Boolean) {
        val json = repo.cloudBackupJson()
        // exportedAt changes every time; hash the content without it.
        val hash = json.replace(Regex("\"exportedAt\":\\d+,?"), "").hashCode()
        if (!force && prefs.getInt(KEY_HASH, 0) == hash) return
        val bytes = gzip(json)
        if (bytes.size > MAX_BYTES) throw SocialException(SocialException.Reason.OTHER)
        ref().set(mapOf("data" to Blob.fromBytes(bytes), "updatedAt" to Timestamp.now(), "version" to 1)).await()
        val now = System.currentTimeMillis()
        prefs.edit().putInt(KEY_HASH, hash).putLong(KEY_LAST, now).apply()
    }

    private suspend fun <T> run(block: suspend () -> T): T? = mutex.withLock {
        if (!enabled || !social.available) return@withLock null
        _state.value = CloudState.Working
        try {
            block().also { _state.value = CloudState.On(lastBackupAt) }
        } catch (e: Exception) {
            val reason = (e as? SocialException)?.reason
                ?: if (e is com.google.firebase.firestore.FirebaseFirestoreException &&
                    e.code == com.google.firebase.firestore.FirebaseFirestoreException.Code.UNAVAILABLE
                ) SocialException.Reason.NETWORK else SocialException.Reason.OTHER
            _state.value = CloudState.Failed(reason, lastBackupAt)
            if (e is SocialException && e.reason == SocialException.Reason.CANCELLED) disable()
            null
        }
    }

    /** Called when the user signs out or deletes the account. */
    fun forget() {
        prefs.edit().clear().apply()
        _state.value = CloudState.Off
    }

    companion object {
        const val COLLECTION = "backups"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_LAST = "last_backup_at"
        private const val KEY_HASH = "last_hash"
        /** Firestore documents are limited to 1 MiB. */
        const val MAX_BYTES = 900_000

        fun gzip(text: String): ByteArray =
            ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()

        fun gunzip(bytes: ByteArray): String =
            GZIPInputStream(bytes.inputStream()).use { it.readBytes().decodeToString() }
    }
}
