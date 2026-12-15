package com.camidefteri.app.ui.collection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.R
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.common.StatusDot
import com.camidefteri.app.ui.common.mosqueName
import com.camidefteri.app.ui.common.statusLabel
import java.text.Collator
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MosqueListScreen(
    vm: MainViewModel,
    kind: String,
    value: String,
    onBack: () -> Unit,
    onOpenMosque: (String) -> Unit,
) {
    val all by vm.mosques.collectAsStateWithLifecycle()
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }
    val list = remember(all, kind, value) {
        all.filter {
            when (kind) {
                "district" -> it.mosque.district == value
                "tag" -> when (value) {
                    "curated" -> it.mosque.curated
                    "famous" -> it.mosque.famous
                    "sinan" -> it.mosque.sinan
                    "selatin" -> it.mosque.selatin
                    else -> false
                }
                else -> false
            }
        }.sortedWith(
            compareBy<com.camidefteri.app.domain.MosqueWithStatus> { it.status == MosqueStatus.NONE }
                .thenComparing({ it.mosque.name }, collator)
        )
    }
    val title = when {
        kind == "tag" && value == "curated" -> stringResource(R.string.goal_famous50)
        kind == "tag" && value == "famous" -> stringResource(R.string.collection_famous)
        kind == "tag" && value == "sinan" -> stringResource(R.string.collection_sinan)
        kind == "tag" && value == "selatin" -> stringResource(R.string.collection_selatin)
        else -> value
    }
    val done = list.count { it.status != MosqueStatus.NONE }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title)
                        Text(
                            stringResource(R.string.progress_fraction, done, list.size),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
            items(list, key = { it.mosque.id }) { item ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenMosque(item.mosque.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(item.status)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text((if (item.mosque.famous) "⭐ " else "") + mosqueName(item.mosque), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            listOfNotNull(item.mosque.district.takeIf { kind != "district" }, statusLabel(item.status)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(start = 56.dp))
            }
        }
    }
}
