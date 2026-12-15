package com.camidefteri.app.ui.achievements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.R
import com.camidefteri.app.domain.AchievementProgress
import com.camidefteri.app.domain.PrayerTimesHelper
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.common.achievementDesc
import com.camidefteri.app.ui.common.achievementTitle
import com.camidefteri.app.ui.common.currentLocale
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun AchievementsScreen(vm: MainViewModel) {
    val all by vm.achievements.collectAsStateWithLifecycle()
    // Unlocked first (newest first), then locked ones by how close they are.
    val sorted = remember(all) {
        all.sortedWith(
            compareByDescending<Pair<AchievementProgress, Long?>> { it.second != null || it.first.unlocked }
                .thenByDescending { it.second ?: 0L }
                .thenByDescending { it.first.fraction }
        )
    }
    val unlocked = all.count { it.second != null || it.first.unlocked }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier.statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(stringResource(R.string.nav_achievements), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.achievements_summary, unlocked, all.size), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(sorted, key = { it.first.def.id }) { (progress, unlockedAt) ->
            AchievementCard(progress, unlockedAt)
        }
    }
}

@Composable
private fun AchievementCard(p: AchievementProgress, unlockedAt: Long?) {
    val isUnlocked = unlockedAt != null || p.unlocked
    val locale = currentLocale()
    val fmt = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(PrayerTimesHelper.ZONE)
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isUnlocked) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(p.def.icon, style = MaterialTheme.typography.displaySmall, modifier = Modifier.alpha(if (isUnlocked) 1f else 0.35f))
            Spacer(Modifier.height(6.dp))
            Text(achievementTitle(p.def), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(
                achievementDesc(p.def),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            if (isUnlocked) {
                Text(
                    unlockedAt?.let { stringResource(R.string.unlocked_on, fmt.format(Instant.ofEpochMilli(it))) } ?: "✔",
                    style = MaterialTheme.typography.labelSmall,
                )
            } else {
                LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.progress_fraction, p.current, p.target),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
