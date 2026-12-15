package com.camidefteri.app.ui.collection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.R
import com.camidefteri.app.data.Districts
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.domain.MosqueWithStatus
import com.camidefteri.app.domain.Progress
import com.camidefteri.app.ui.MainViewModel
import java.text.Collator
import java.util.Locale

private fun progressOf(list: List<MosqueWithStatus>) =
    Progress(list.count { it.status != MosqueStatus.NONE }, list.size)

@Composable
fun CollectionScreen(vm: MainViewModel, onOpenList: (kind: String, value: String) -> Unit) {
    val items by vm.mosques.collectAsStateWithLifecycle()
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }
    val districts = remember(items) {
        items.filter { it.mosque.district != null }
            .groupBy { it.mosque.district!! }
            .map { (d, list) -> d to progressOf(list) }
            .sortedWith(compareBy(collator) { it.first })
    }
    val total = remember(items) { progressOf(items) }

    LazyColumn(
        Modifier.statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.collection_total), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${total.visited}", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        Text(" / ${total.total}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 4.dp))
                        Spacer(Modifier.weight(1f))
                        Text("%.1f%%".format(total.fraction * 100), style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { total.fraction }, modifier = Modifier.fillMaxWidth().height(8.dp))
                }
            }
        }
        item { SectionTitle(stringResource(R.string.collection_special)) }
        item {
            ProgressRow("🏅", stringResource(R.string.goal_famous50), progressOf(items.filter { it.mosque.curated })) {
                onOpenList("tag", "curated")
            }
        }
        item {
            ProgressRow("⭐", stringResource(R.string.collection_famous), progressOf(items.filter { it.mosque.famous })) {
                onOpenList("tag", "famous")
            }
        }
        item {
            ProgressRow("📐", stringResource(R.string.collection_sinan), progressOf(items.filter { it.mosque.sinan })) {
                onOpenList("tag", "sinan")
            }
        }
        item {
            ProgressRow("👑", stringResource(R.string.collection_selatin), progressOf(items.filter { it.mosque.selatin })) {
                onOpenList("tag", "selatin")
            }
        }
        item { SectionTitle(stringResource(R.string.collection_districts)) }
        if (districts.isEmpty()) {
            item { Text(stringResource(R.string.collection_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(districts, key = { it.first }) { (district, progress) ->
            val side = if (Districts.sideOf(district) == "AS") stringResource(R.string.asia) else stringResource(R.string.europe)
            ProgressRow(
                icon = if (progress.total > 0 && progress.visited == progress.total) "✅" else "📍",
                title = district,
                progress = progress,
                subtitle = side,
            ) { onOpenList("district", district) }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun ProgressRow(icon: String, title: String, progress: Progress, subtitle: String? = null, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(
                        stringResource(R.string.progress_fraction, progress.visited, progress.total),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                subtitle?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
