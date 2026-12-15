package com.camidefteri.app.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.camidefteri.app.R
import com.camidefteri.app.domain.Goal
import com.camidefteri.app.domain.MosqueWithStatus
import com.camidefteri.app.domain.Progress
import com.camidefteri.app.ui.common.goalLabel
import java.text.Collator
import java.util.Locale

/** Lets the user pick what the map counter measures. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalPickerSheet(
    items: List<MosqueWithStatus>,
    current: Goal,
    onPick: (Goal) -> Unit,
    onDismiss: () -> Unit,
) {
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }
    val districts = remember(items) {
        items.mapNotNull { it.mosque.district }.distinct().sortedWith(collator).map { Goal.District(it) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    stringResource(R.string.goal_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            items(Goal.fixed, key = { it.key }) { g -> GoalRow(g, g.progress(items), g == current) { onPick(g) } }
            if (districts.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.goal_districts),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(districts, key = { it.key }) { g -> GoalRow(g, g.progress(items), g == current) { onPick(g) } }
            }
        }
    }
}

@Composable
private fun GoalRow(goal: Goal, progress: Progress, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(goalLabel(goal), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    stringResource(R.string.progress_fraction, progress.visited, progress.total),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.width(8.dp))
    }
}
