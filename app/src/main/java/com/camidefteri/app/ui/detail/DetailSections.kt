package com.camidefteri.app.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.camidefteri.app.R
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.PhotoEntity
import com.camidefteri.app.domain.DailyPrayerTimes
import com.camidefteri.app.domain.PrayerTimesHelper
import com.camidefteri.app.ui.common.currentLocale
import com.camidefteri.app.ui.common.prayerLabel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun PrayerTimesCard(t: DailyPrayerTimes) {
    val fmt = remember { DateTimeFormatter.ofPattern("HH:mm").withZone(PrayerTimesHelper.ZONE) }
    val friday = PrayerTimesHelper.isFriday(Instant.now())
    val rows = listOf(
        stringResource(R.string.prayer_fajr) to t.fajr,
        stringResource(R.string.prayer_sunrise) to t.sunrise,
        (if (friday) stringResource(R.string.prayer_friday) else stringResource(R.string.prayer_dhuhr)) to t.dhuhr,
        stringResource(R.string.prayer_asr) to t.asr,
        stringResource(R.string.prayer_maghrib) to t.maghrib,
        stringResource(R.string.prayer_isha) to t.isha,
    )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.detail_prayer_times), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                rows.forEach { (label, time) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        Text(fmt.format(time), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CheckInRow(c: CheckInEntity, onDelete: () -> Unit) {
    val locale = currentLocale()
    val fmt = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale).withZone(PrayerTimesHelper.ZONE)
    }
    val instant = Instant.ofEpochMilli(c.timestamp)
    val what = if (c.type == CheckInType.PRAYER) {
        "🤲 " + prayerLabel(c.prayer, PrayerTimesHelper.isFriday(instant))
    } else {
        "📍 " + stringResource(R.string.status_visited)
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(what, fontWeight = FontWeight.Medium)
                Text(
                    fmt.format(instant) + if (c.manual) " · " + stringResource(R.string.manual_label) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun NotesSection(saved: String, onSave: (String) -> Unit) {
    var text by rememberSaveable(saved) { mutableStateOf(saved) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(stringResource(R.string.notes_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.notes_hint)) },
                minLines = 2,
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (text.trim() == saved && saved.isNotEmpty()) {
                    Text("✓ " + stringResource(R.string.saved), style = MaterialTheme.typography.labelMedium)
                } else {
                    TextButton(onClick = { onSave(text) }, enabled = text.trim() != saved) { Text(stringResource(R.string.save)) }
                }
            }
        }
    }
}

@Composable
internal fun PhotosSection(
    photos: List<PhotoEntity>,
    fileOf: (PhotoEntity) -> File,
    onTake: () -> Unit,
    onPick: () -> Unit,
    onDelete: (PhotoEntity) -> Unit,
) {
    var viewing by remember { mutableStateOf<PhotoEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<PhotoEntity?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.photos_title), style = MaterialTheme.typography.titleMedium)
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos, key = { it.uid }) { p ->
                    AsyncImage(
                        model = fileOf(p),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(104.dp).clip(RoundedCornerShape(12.dp)).clickable { viewing = p },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTake, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PhotoCamera, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.photo_take))
            }
            OutlinedButton(onClick = onPick, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PhotoLibrary, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.photo_pick))
            }
        }
    }

    viewing?.let { p ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AsyncImage(
                    model = fileOf(p),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    IconButton(onClick = { confirmDelete = p }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete), tint = Color.White) }
                    IconButton(onClick = { viewing = null }) { Icon(Icons.Filled.Close, null, tint = Color.White) }
                }
            }
        }
    }
    confirmDelete?.let { p ->
        ConfirmDialog(
            title = stringResource(R.string.photo_delete_title),
            body = null,
            confirm = stringResource(R.string.delete),
            onConfirm = { confirmDelete = null; viewing = null; onDelete(p) },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
internal fun ManualCheckInDialog(offer: ManualOffer, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val reason = offer.distanceMeters?.let { stringResource(R.string.manual_body_far, it) }
        ?: stringResource(R.string.manual_body_nolocation)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manual_title)) },
        text = { Text(reason + "\n\n" + stringResource(R.string.manual_body_rule)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.manual_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun PastVisitIntroDialog(onChooseDate: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.past_visit_title)) },
        text = { Text(stringResource(R.string.past_visit_body)) },
        confirmButton = { TextButton(onClick = onChooseDate) { Text(stringResource(R.string.choose_date)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PastVisitDatePicker(onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val today = remember { LocalDate.now(PrayerTimesHelper.ZONE) }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() <= today
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let {
                        onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String?, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = body?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
