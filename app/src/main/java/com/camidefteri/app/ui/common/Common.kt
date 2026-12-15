package com.camidefteri.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.camidefteri.app.R
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.domain.AchievementDef
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.ui.theme.Gold
import com.camidefteri.app.ui.theme.NotVisitedGrey
import com.camidefteri.app.ui.theme.VisitedGreen
import java.util.Locale

@Composable
@ReadOnlyComposable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

@Composable
@ReadOnlyComposable
fun isTurkish(): Boolean = currentLocale().language == "tr"

fun statusColor(status: MosqueStatus): Color = when (status) {
    MosqueStatus.NONE -> NotVisitedGrey
    MosqueStatus.VISITED -> VisitedGreen
    MosqueStatus.PRAYED -> Gold
}

@Composable
fun statusLabel(status: MosqueStatus): String = stringResource(
    when (status) {
        MosqueStatus.NONE -> R.string.status_none
        MosqueStatus.VISITED -> R.string.status_visited
        MosqueStatus.PRAYED -> R.string.status_prayed
    }
)

@Composable
fun StatusDot(status: MosqueStatus, size: Dp = 28.dp) {
    Box(
        modifier = Modifier.size(size).background(statusColor(status), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when (status) {
            MosqueStatus.VISITED -> Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
            MosqueStatus.PRAYED -> Icon(Icons.Filled.Star, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
            MosqueStatus.NONE -> {}
        }
    }
}

@Composable
fun prayerLabel(prayer: PrayerName?, friday: Boolean): String = stringResource(
    when (prayer) {
        PrayerName.FAJR -> R.string.prayer_fajr
        PrayerName.DHUHR -> if (friday) R.string.prayer_friday else R.string.prayer_dhuhr
        PrayerName.ASR -> R.string.prayer_asr
        PrayerName.MAGHRIB -> R.string.prayer_maghrib
        PrayerName.ISHA -> R.string.prayer_isha
        PrayerName.NAFL, null -> R.string.prayer_nafl
    }
)

@Composable
fun mosqueName(m: MosqueEntity): String = m.name.ifBlank { stringResource(R.string.detail_unnamed) }

@Composable
fun mosqueDescription(m: MosqueEntity): String? = if (isTurkish()) m.descTr ?: m.descEn else m.descEn ?: m.descTr

@Composable
fun achievementTitle(def: AchievementDef): String =
    if (def.generated) stringResource(R.string.achievement_district_title, def.district ?: "")
    else (if (isTurkish()) def.tr ?: def.en else def.en ?: def.tr)?.title ?: def.id

@Composable
fun achievementDesc(def: AchievementDef): String =
    if (def.generated) stringResource(R.string.achievement_district_desc, def.district ?: "")
    else (if (isTurkish()) def.tr ?: def.en else def.en ?: def.tr)?.desc ?: ""

@Composable
fun syncFailureText(state: com.camidefteri.app.data.SyncState.Failed): String = stringResource(
    when (state.kind) {
        com.camidefteri.app.data.OverpassFailure.BUSY -> R.string.sync_failed_busy
        com.camidefteri.app.data.OverpassFailure.NETWORK -> R.string.sync_failed_network
        com.camidefteri.app.data.OverpassFailure.SERVER -> R.string.sync_failed_server
    }
)

@Composable
fun goalLabel(goal: com.camidefteri.app.domain.Goal): String = when (goal) {
    com.camidefteri.app.domain.Goal.Famous50 -> stringResource(R.string.goal_famous50)
    com.camidefteri.app.domain.Goal.Top10 -> stringResource(R.string.goal_top10)
    com.camidefteri.app.domain.Goal.Sinan -> stringResource(R.string.collection_sinan)
    com.camidefteri.app.domain.Goal.Selatin -> stringResource(R.string.collection_selatin)
    com.camidefteri.app.domain.Goal.All -> stringResource(R.string.goal_all)
    is com.camidefteri.app.domain.Goal.District -> goal.name
}
