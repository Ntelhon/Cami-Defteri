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
    private val groupsRepo = (app as CamiDefteriApp).groups

    val groups: StateFlow<List<com.camidefteri.app.social.GroupInfo>> = groupsRepo.groups

    /** null: friends; otherwise the id of the group shown in the leaderboard. */
    private val _scope = MutableStateFlow<String?>(null)
    val scope: StateFlow<String?> = _scope.asStateFlow()

    /** Names of everyone seen so far (friends and group members), for goal cards. */
    private val names = mutableMapOf<String, String>()

    fun selectScope(groupId: String?) {
        _scope.value = groupId
        refresh()
    }

    private fun month() = YearMonth.now(PrayerTimesHelper.ZONE).toString()
    private fun week() = ProfileStats.isoWeek(java.time.Instant.now())

    /** Loads the rows for the friends list or the selected group. */
    private suspend fun loadEntries() {
        runCatching { groupsRepo.refresh() }
        val group = _scope.value?.let { id -> groupsRepo.groups.value.firstOrNull { it.id == id } }
        if (_scope.value != null && group == null) _scope.value = null
        val list = if (group != null) social.profiles(group.members, month(), week())
        else social.leaderboard(month(), week())
        list.forEach { names[it.uid] = it.name }
        _entries.value = list
    }

    /** One box for both kinds of code: 6 letters is a friend, "G" + 6 is a group. */
    fun addCode(raw: String) = run {
        val code = com.camidefteri.app.social.SocialRepository.normalizeCode(raw)
        if (com.camidefteri.app.social.GroupsRepository.isGroupCode(code)) {
            val g = groupsRepo.join(code)
            _message.value = UiMessage(R.string.grp_joined, g.name)
            _scope.value = g.id
        } else {
            val name = social.addFriend(code)
            _message.value = UiMessage(R.string.lb_added, name)
            _scope.value = null
        }
        loadEntries()
        runCatching { loadGoals() }
    }

    fun createGroup(name: String) = run {
        val g = groupsRepo.create(name)
        _message.value = UiMessage(R.string.grp_created)
        _scope.value = g.id
        loadEntries()
    }

    fun leaveGroup(group: com.camidefteri.app.social.GroupInfo) = run {
        if (group.createdBy == social.profile.value?.uid) groupsRepo.delete(group) else groupsRepo.leave(group)
        _scope.value = null
        loadEntries()
    }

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
                    SocialException.Reason.GROUP_FULL -> UiMessage(R.string.grp_err_full)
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
            loadEntries()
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
        loadEntries()
        runCatching { loadGoals() }
    }

    fun signOut() {
        social.signOut()
        cloud.forget()
        goals.forget()
        groupsRepo.forget()
        _scope.value = null
        FriendWatchWorker.reset(getApplication())
        _notifications.value = false
        _goalViews.value = emptyList()
        _entries.value = emptyList()
    }

    fun rename(name: String) = run {
        social.rename(name)
        _entries.value = _entries.value.map { if (it.isMe) it.copy(name = name.trim().take(24)) else it }
    }

    fun addFriend(code: String) = addCode(code)

    fun removeFriend(uid: String) = run {
        social.removeFriend(uid)
        _entries.value = _entries.value.filter { it.uid != uid }
    }

    fun deleteAccount(activity: Activity) = run {
        runCatching { goals.leaveAll() }
        groupsRepo.leaveAll()
        social.deleteAccount(activity)
        cloud.forget()
        FriendWatchWorker.reset(getApplication())
        _notifications.value = false
        _goalViews.value = emptyList()
        _entries.value = emptyList()
    }
}
