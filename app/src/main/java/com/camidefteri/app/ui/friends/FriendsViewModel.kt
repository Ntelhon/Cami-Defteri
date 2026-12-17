package com.camidefteri.app.ui.friends

import android.app.Activity
import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.R
import com.camidefteri.app.domain.ProfileStats
import com.camidefteri.app.social.FriendEntry
import com.camidefteri.app.social.MyProfile
import com.camidefteri.app.social.SocialException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.YearMonth
import com.camidefteri.app.domain.PrayerTimesHelper

enum class LeaderboardSort(@param:StringRes val label: Int) {
    TOTAL(R.string.lb_sort_total),
    MONTH(R.string.lb_sort_month),
    FAMOUS(R.string.lb_sort_famous),
    DISTRICTS(R.string.lb_sort_districts);

    fun value(e: FriendEntry): Int = when (this) {
        TOTAL -> e.mosques
        MONTH -> e.monthMosques
        FAMOUS -> e.famous50
        DISTRICTS -> e.districtsComplete
    }

    /** Ties are broken by the total, then by name. */
    fun sort(list: List<FriendEntry>): List<FriendEntry> =
        list.sortedWith(compareByDescending<FriendEntry> { value(it) }.thenByDescending { it.mosques }.thenBy { it.name.lowercase() })
}

/** A message for a toast: a string resource and an optional argument. */
data class UiMessage(@param:StringRes val text: Int, val arg: String? = null)

class FriendsViewModel(app: Application) : AndroidViewModel(app) {
    private val social = (app as CamiDefteriApp).social
    private val cloud = (app as CamiDefteriApp).cloud

    val available: Boolean get() = social.available
    val profile: StateFlow<MyProfile?> = social.profile

    private val _entries = MutableStateFlow<List<FriendEntry>>(emptyList())
    val entries: StateFlow<List<FriendEntry>> = _entries.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _sort = MutableStateFlow(LeaderboardSort.TOTAL)
    val sort: StateFlow<LeaderboardSort> = _sort.asStateFlow()

    private val _message = MutableStateFlow<UiMessage?>(null)
    val message: StateFlow<UiMessage?> = _message.asStateFlow()

    fun setSort(s: LeaderboardSort) { _sort.value = s }
    fun messageShown() { _message.value = null }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            try {
                block()
            } catch (e: SocialException) {
                _message.value = when (e.reason) {
                    SocialException.Reason.CANCELLED -> null
                    SocialException.Reason.NETWORK -> UiMessage(R.string.lb_err_network)
                    SocialException.Reason.CODE_NOT_FOUND -> UiMessage(R.string.lb_err_code)
                    SocialException.Reason.OWN_CODE -> UiMessage(R.string.lb_err_own)
                    SocialException.Reason.NOT_CONFIGURED -> UiMessage(R.string.lb_not_configured)
                    SocialException.Reason.OTHER -> UiMessage(R.string.lb_err_other)
                }
            } catch (e: Exception) {
                _message.value = UiMessage(R.string.lb_err_other)
            } finally {
                _loading.value = false
            }
        }
    }

    fun refresh() = run {
        if (social.profile.value != null) {
            _entries.value = social.leaderboard(YearMonth.now(PrayerTimesHelper.ZONE).toString())
        }
    }

    /** [stats]: uploaded right away, so the user's own row is filled in at once. */
    fun signIn(activity: Activity, stats: ProfileStats) = run {
        social.signIn(activity)
        social.publish(stats)
        _entries.value = social.leaderboard(YearMonth.now(PrayerTimesHelper.ZONE).toString())
    }

    fun signOut() {
        social.signOut()
        cloud.forget()
        _entries.value = emptyList()
    }

    fun rename(name: String) = run {
        social.rename(name)
        _entries.value = _entries.value.map { if (it.isMe) it.copy(name = name.trim().take(24)) else it }
    }

    fun addFriend(code: String) = run {
        val name = social.addFriend(code)
        _message.value = UiMessage(R.string.lb_added, name)
        _entries.value = social.leaderboard(YearMonth.now(PrayerTimesHelper.ZONE).toString())
    }

    fun removeFriend(uid: String) = run {
        social.removeFriend(uid)
        _entries.value = _entries.value.filter { it.uid != uid }
    }

    fun deleteAccount(activity: Activity) = run {
        social.deleteAccount(activity)
        cloud.forget()
        _entries.value = emptyList()
    }
}
