package com.camidefteri.app.social

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.R
import com.camidefteri.app.domain.AchievementCatalog
import com.camidefteri.app.domain.ProfileStats
import com.camidefteri.app.domain.PrayerTimesHelper
import com.camidefteri.app.domain.SharedGoal
import com.camidefteri.app.ui.MainActivity
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/**
 * Every few hours: looks at friends' numbers and shared goals and tells the user about new
 * badges, friends passing them and goals reached. Runs on the phone (the free Firebase plan
 * has no server code), so news arrives within a few hours rather than instantly.
 */
class FriendWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as CamiDefteriApp
        val social = app.social
        if (!social.available || !enabled(app)) return Result.success()
        social.restore()
        if (social.profile.value == null) return Result.success()
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return try {
            val now = Instant.now()
            // Friends and everyone in my groups, each once.
            val groupMembers = runCatching { app.groups.refresh() }.getOrDefault(emptyList()).flatMap { it.members }
            val entries = social.profiles(social.friendIds() + groupMembers, YearMonth.now(PrayerTimesHelper.ZONE).toString(), ProfileStats.isoWeek(now))
            val events = FriendEvents.diff(FriendEvents.decode(prefs.getString(KEY_SNAPSHOT, null)), entries)
            prefs.edit().putString(KEY_SNAPSHOT, FriendEvents.encode(FriendEvents.snapshot(entries))).apply()
            events.forEach { notify(app, it) }
            checkGoals(app)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private suspend fun checkGoals(app: CamiDefteriApp) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val done = prefs.getStringSet(KEY_GOALS_DONE, emptySet())!!.toMutableSet()
        val mosques = app.repository.mosques.first()
        for (goal in app.goals.refresh()) {
            if (goal.id in done) continue
            val total = goal.targetCount(mosques)
            val reached = SharedGoal.combined(app.goals.contributions(goal).values)
            if (total > 0 && reached >= total) {
                done += goal.id
                post(app, goal.id.hashCode(), app.getString(R.string.notif_goal_title), app.getString(R.string.notif_goal_body, goalTitle(app, goal)))
            }
        }
        prefs.edit().putStringSet(KEY_GOALS_DONE, done).apply()
    }

    private suspend fun notify(app: CamiDefteriApp, e: FriendEvent) {
        when (e) {
            is FriendEvent.NewBadge -> {
                val districts = app.repository.mosques.first().mapNotNull { it.district }.toSet()
                val def = AchievementCatalog.withGenerated(AchievementCatalog.load(app), districts).firstOrNull { it.id == e.badgeId }
                val title = def?.let { AchievementCatalog.title(app, it) } ?: return
                post(app, ("b" + e.uid).hashCode(), app.getString(R.string.notif_badge_title, e.name), "${def.icon} $title")
            }
            is FriendEvent.PassedYou ->
                post(app, ("p" + e.uid).hashCode(), app.getString(R.string.notif_passed_title, e.name), app.getString(R.string.notif_passed_body, e.name, e.mosques))
        }
    }

    companion object {
        private const val NAME = "friend-watch"
        const val CHANNEL = "friends"
        private const val PREFS = "cami_defteri_watch"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SNAPSHOT = "snapshot"
        private const val KEY_GOALS_DONE = "goals_done"

        fun enabled(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

        fun setEnabled(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
            if (on) schedule(context) else WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<FriendWatchWorker>(3, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** Sign-out / account deletion. */
        fun reset(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        fun goalTitle(context: Context, goal: SharedGoal): String = when (goal.type) {
            com.camidefteri.app.domain.SharedGoalType.DISTRICT -> context.getString(R.string.sg_type_district_title, goal.district ?: "")
            com.camidefteri.app.domain.SharedGoalType.FAMOUS50 -> context.getString(R.string.goal_famous50)
            com.camidefteri.app.domain.SharedGoalType.COUNT -> context.getString(R.string.sg_type_count_title, goal.target)
        }

        private fun post(context: Context, id: Int, title: String, body: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT),
            )
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(id, n)
        }
    }
}
