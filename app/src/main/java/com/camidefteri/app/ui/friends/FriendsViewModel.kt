package com.camidefteri.app.ui.friends

import android.app.Activity
import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.R
import com.camidefteri.app.domain.ProfileStats
import com.camidefteri.app.domain.SharedGoal
import com.camidefteri.app.domain.SharedGoalType
import com.camidefteri.app.social.FriendEntry
import com.camidefteri.app.social.FriendWatchWorker
import kotlinx.coroutines.flow.first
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
    WEEK(R.string.lb_sort_week),
    MONTH(R.string.lb_sort_month),
    FAMOUS(R.string.lb_sort_famous),
    DISTRICTS(R.string.lb_sort_districts);

    fun value(e: FriendEntry): Int = when (this) {
        TOTAL -> e.mosques
        WEEK -> e.weekMosques
        MONTH -> e.monthMosques
        FAMOUS -> e.famous50
        DISTRICTS -> e.districtsComplete
    }

    /** Ties are broken by the total, then by name. */
    fun sort(list: List<FriendEntry>): List<FriendEntry> =
        list.sortedWith(compareByDescending<FriendEntry> { value(it) }.thenByDescending { it.mosques }.thenBy { it.name.lowercase() })
}

/** How long a new shared goal runs. */
enum class GoalPeriod(@param:StringRes val label: Int) {
    DAYS_7(R.string.sg_period_7),
    MONTH_END(R.string.sg_period_month),
    DAYS_30(R.string.sg_period_30);

    fun end(start: java.time.ZonedDateTime): java.time.ZonedDateTime = when (this) {
        DAYS_7 -> start.toLocalDate().plusDays(7).atStartOfDay(start.zone)
        MONTH_END -> start.toLocalDate().withDayOfMonth(1).plusMonths(1).atStartOfDay(start.zone)
        DAYS_30 -> start.toLocalDate().plusDays(30).atStartOfDay(start.zone)
    }
}

data class GoalMember(val uid: String, val name: String, val count: Int, val isMe: Boolean)

/** A shared goal with everyone's progress, ready to show. */
data class GoalView(
    val goal: SharedGoal,
    val reached: Int,
    val target: Int,
    val members: List<GoalMember>,
    val mine: Boolean,
) {
    val done: Boolean get() = target > 0 && reached >= target
}

/** A message for a toast: a string resource and an optional argument. */
data class UiMessage(@param:StringRes val text: Int, val arg: String? = null)

class FriendsViewModel(app: Application) : AndroidViewModel(app) {
    private val social = (app as CamiDefteriApp).social
    private val cloud = (app as CamiDefteriApp).cloud
    private val goals = (app as CamiDefteriApp).goals
    private val repo = (app as CamiDefteriApp).repository

    private val _goalViews = MutableStateFlow<List<GoalView>>(emptyList())
    val goalViews: StateFlow<List<GoalView>> = _goalViews.asStateFlow()

    private val _notifications = MutableStateFlow(FriendWatchWorker.enabled(app))
    val notifications: StateFlow<Boolean> = _notifications.asStateFlow()

    fun setNotifications(on: Boolean) {
        FriendWatchWorker.setEnabled(getApplication(), on)
        _notifications.value = on
    }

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
            _entries.value = social.leaderboard(YearMonth.now(PrayerTimesHelper.ZONE).toString(), ProfileStats.isoWeek(java.time.Instant.now()))
            // Goals are extra: if they fail (e.g. old Firestore rules), the leaderboard still shows.
            runCatching { loadGoals() }
        }
    }

    private suspend fun loadGoals() {
        val me = social.profile.value ?: return
        val mosques = repo.mosques.first()
        // Send my part first, so my own row is current.
        goals.refresh()
        goals.publishMine(mosques, repo.checkIns.first())
        val names = _entries.value.associate { it.uid to it.name }
        _goalViews.value = goals.goals.value.map { g ->
            val contributions = goals.contributions(g)
            GoalView(
                goal = g,
                reached = SharedGoal.combined(contributions.values),
                target = g.targetCount(mosques),
                members = g.members.map { uid ->
                    GoalMember(uid, if (uid == me.uid) me.name else names[uid] ?: "?", contributions[uid]?.size ?: 0, uid == me.uid)
                }.sortedByDescending { it.count },
                mine = g.createdBy == me.uid,
            )
        }
    }

    fun createGoal(type: SharedGoalType, district: String?, target: Int, period: GoalPeriod, friends: List<String>) = run {
        val now = java.time.ZonedDateTime.now(PrayerTimesHelper.ZONE)
        // Starts at the beginning of today, so today's visits count.
        val start = now.toLocalDate().atStartOfDay(now.zone)
        goals.create(type, district, target, start.toInstant().toEpochMilli(), period.end(now).toInstant().toEpochMilli(), friends)
        _message.value = UiMessage(R.string.sg_created)
        loadGoals()
    }

    fun leaveGoal(goal: SharedGoal) = run {
        goals.leave(goal)
        loadGoals()
    }

    /** [stats]: uploaded right away, so the user's own row is filled in at once. */
    fun signIn(activity: Activity, stats: ProfileStats) = run {
        social.signIn(activity)
        social.publish(stats)
        _entries.value = social.leaderboard(YearMonth.now(PrayerTimesHelper.ZONE).toString(), ProfileStats.isoWeek(java.time.Instant.now()))
        runCatching { loadGoals() }
    }

    fun signOut() {
        social.signOut()
        cloud.forget()
        goals.forget()
        FriendWatchWorker.reset(getApplication())
        _notifications.value = false
        _goalViews.value = emptyList()
        _entries.value = emptyList()
    }

    fun rename(name: String) = run {
        social.rename(name)
        _entries.value = _entries.value.map { if (it.isMe) it.copy(name = name.trim().take(24)) else it }
    }

    fun addFriend(code: String) = run {
        val name = social.addFriend(code)
        _message.value = UiMessage(R.string.lb_added, name)
        _entries.value = social.leaderboard(YearMonth.now(PrayerTimesHelper.ZONE).toString(), ProfileStats.isoWeek(java.time.Instant.now()))
    }

    fun removeFriend(uid: String) = run {
        social.removeFriend(uid)
        _entries.value = _entries.value.filter { it.uid != uid }
    }

    fun deleteAccount(activity: Activity) = run {
        runCatching { goals.leaveAll() }
        social.deleteAccount(activity)
        cloud.forget()
        FriendWatchWorker.reset(getApplication())
        _notifications.value = false
        _goalViews.value = emptyList()
        _entries.value = emptyList()
    }
}
