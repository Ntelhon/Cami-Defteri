package com.camidefteri.app.ui.nearby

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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.R
import com.camidefteri.app.data.Districts
import com.camidefteri.app.data.Geo
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.domain.MosqueWithStatus
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.common.StatusDot
import com.camidefteri.app.ui.common.mosqueName
import com.camidefteri.app.ui.common.statusLabel
import java.text.Collator
import java.util.Locale

private const val MAX_RESULTS = 200

private data class Row(val item: MosqueWithStatus, val distance: Double?)

/** Search all mosques by name or district, nearest first when the location is known. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbyScreen(vm: MainViewModel, onBack: () -> Unit, onOpenMosque: (String) -> Unit) {
    val all by vm.mosques.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var onlyUnvisited by rememberSaveable { mutableStateOf(true) }
    var here by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val collator = remember { Collator.getInstance(Locale.forLanguageTag("tr")) }

    LaunchedEffect(Unit) {
        val loc = vm.location.lastKnownLocation() ?: vm.location.currentLocation()
        if (loc != null) here = loc.latitude to loc.longitude
    }

    val rows = remember(all, query, onlyUnvisited, here) {
        val q = Districts.normalize(query)
        val pos = here
        all.asSequence()
            .filter { !onlyUnvisited || it.status == MosqueStatus.NONE }
            .filter {
                q.isEmpty() || Districts.normalize(it.mosque.name).contains(q) ||
                    Districts.normalize(it.mosque.district.orEmpty()).contains(q)
            }
            .map { Row(it, pos?.let { (la, lo) -> Geo.distanceMeters(la, lo, it.mosque.lat, it.mosque.lon) }) }
            .toList()
            .let { list ->
                if (pos != null) list.sortedBy { it.distance }
                else list.sortedWith(compareBy(collator) { it.item.mosque.name })
            }
            .take(MAX_RESULTS)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nearby_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, null) }
                        },
                    )
                    FilterChip(
                        selected = onlyUnvisited,
                        onClick = { onlyUnvisited = !onlyUnvisited },
                        label = { Text(stringResource(R.string.only_unvisited)) },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (here == null) {
                        Text(
                            stringResource(R.string.location_unknown),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (rows.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.no_results),
                        Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(rows, key = { it.item.mosque.id }) { row ->
                val m = row.item.mosque
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenMosque(m.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(row.item.status)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text((if (m.famous) "⭐ " else "") + mosqueName(m), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            listOfNotNull(m.district, statusLabel(row.item.status)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    row.distance?.let { d ->
                        Text(
                            if (d < 1000) stringResource(R.string.distance_m, d.toInt())
                            else stringResource(R.string.distance_km, d / 1000),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(start = 56.dp))
            }
        }
    }
}
