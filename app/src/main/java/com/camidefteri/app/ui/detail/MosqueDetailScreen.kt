package com.camidefteri.app.ui.detail

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.R
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.domain.statusMap
import com.camidefteri.app.ui.common.StatusDot
import com.camidefteri.app.ui.common.achievementTitle
import com.camidefteri.app.ui.common.mosqueDescription
import com.camidefteri.app.ui.common.mosqueName
import com.camidefteri.app.ui.common.prayerLabel
import com.camidefteri.app.ui.common.statusLabel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MosqueDetailScreen(mosqueId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val vm: MosqueDetailViewModel = viewModel(
        key = "detail-$mosqueId",
        factory = viewModelFactory { initializer { MosqueDetailViewModel(app, mosqueId) } },
    )
    val mosque by vm.mosque.collectAsStateWithLifecycle()
    val checkIns by vm.checkIns.collectAsStateWithLifecycle()
    val times by vm.prayerTimes.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val note by vm.note.collectAsStateWithLifecycle()
    val photos by vm.photos.collectAsStateWithLifecycle()
    val manualOffer by vm.manualOffer.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var showPastIntro by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var pendingType by rememberSaveable { mutableStateOf<CheckInType?>(null) }
    var toDelete by remember { mutableStateOf<CheckInEntity?>(null) }
    var cameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val type = pendingType
        pendingType = null
        // Without permission, checkIn() offers a manual check-in.
        if (type != null) vm.checkIn(type)
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.addPhoto(uri)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFilePath?.let(::File)
        cameraFilePath = null
        if (ok && f != null) vm.addPhoto(Uri.fromFile(f), deleteAfter = f) else f?.delete()
    }

    // Strings resolved here so snackbars follow the in-app language.
    val texts = mapOf(
        "visit" to stringResource(R.string.checkin_success_visit),
        "manual" to stringResource(R.string.checkin_manual_done),
        "past" to stringResource(R.string.past_visit_added),
        "deleted" to stringResource(R.string.checkin_deleted),
        "photoFailed" to stringResource(R.string.photo_failed),
    )
    val prayerLabels = mapOf(
        false to PrayerName.entries.associateWith { prayerLabel(it, false) },
        true to PrayerName.entries.associateWith { prayerLabel(it, true) },
    )
    val achievementTitles = remember { mutableStateMapOf<String, String>() }
    val allAchievements by (app as CamiDefteriApp).repository.achievements
        .collectAsStateWithLifecycle(initialValue = emptyList())
    allAchievements.forEach { (p, _) -> achievementTitles[p.def.id] = achievementTitle(p.def) }
    val res = context.resources

    LaunchedEffect(vm) {
        vm.messages.collect { msg ->
            val text = when (msg) {
                CheckInMessage.VisitRecorded -> texts["visit"]
                is CheckInMessage.PrayerRecorded ->
                    res.getString(R.string.checkin_success_prayer, prayerLabels[msg.friday]?.get(msg.prayer) ?: "")
                CheckInMessage.ManualRecorded -> texts["manual"]
                CheckInMessage.PastVisitAdded -> texts["past"]
                CheckInMessage.Deleted -> texts["deleted"]
                CheckInMessage.PhotoFailed -> texts["photoFailed"]
                is CheckInMessage.Unlocked ->
                    res.getString(R.string.achievement_unlocked, achievementTitles[msg.def.id] ?: msg.def.id)
            }
            if (text != null) snackbar.showSnackbar(text)
        }
    }

    fun requestCheckIn(type: CheckInType) {
        if (vm.hasLocationPermission()) vm.checkIn(type)
        else {
            pendingType = type
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    fun launchCamera() {
        val f = vm.newCameraFile()
        cameraFilePath = f.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        runCatching { takePhoto.launch(uri) }.onFailure { cameraFilePath = null }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(mosque?.let { mosqueName(it) } ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val m = mosque ?: return@Scaffold
        val status = statusMap(checkIns)[m.id] ?: MosqueStatus.NONE
        val description = mosqueDescription(m)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(m, status) }
            description?.let { desc -> item { Text(desc, style = MaterialTheme.typography.bodyLarge) } }
            item {
                Actions(
                    busy = busy,
                    onVisit = { requestCheckIn(CheckInType.VISIT) },
                    onPray = { requestCheckIn(CheckInType.PRAYER) },
                    onDirections = {
                        val uri = Uri.parse("geo:0,0?q=${m.lat},${m.lon}(${Uri.encode(m.name)})")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    },
                    onPastVisit = { showPastIntro = true },
                )
            }
            times?.let { t -> item { PrayerTimesCard(t) } }
            item {
                PhotosSection(
                    photos = photos,
                    fileOf = vm::photoFile,
                    onTake = ::launchCamera,
                    onPick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onDelete = vm::deletePhoto,
                )
            }
            item { NotesSection(note?.text.orEmpty(), onSave = vm::saveNote) }
            item { Text(stringResource(R.string.detail_history), style = MaterialTheme.typography.titleMedium) }
            if (checkIns.isEmpty()) {
                item { Text(stringResource(R.string.detail_no_history), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                items(checkIns, key = { it.id }) { CheckInRow(it, onDelete = { toDelete = it }) }
            }
        }
    }

    manualOffer?.let { offer ->
        ManualCheckInDialog(offer, onConfirm = vm::confirmManualCheckIn, onDismiss = vm::dismissManualOffer)
    }
    if (showPastIntro) {
        PastVisitIntroDialog(
            onChooseDate = { showPastIntro = false; showDatePicker = true },
            onDismiss = { showPastIntro = false },
        )
    }
    if (showDatePicker) {
        PastVisitDatePicker(
            onPicked = { date -> showDatePicker = false; vm.addPastVisit(date) },
            onDismiss = { showDatePicker = false },
        )
    }
    toDelete?.let { c ->
        ConfirmDialog(
            title = stringResource(R.string.delete_checkin_title),
            body = stringResource(R.string.delete_checkin_body),
            confirm = stringResource(R.string.delete),
            onConfirm = { toDelete = null; vm.deleteCheckIn(c) },
            onDismiss = { toDelete = null },
        )
    }
}

@Composable
private fun Actions(
    busy: Boolean,
    onVisit: () -> Unit,
    onPray: () -> Unit,
    onDirections: () -> Unit,
    onPastVisit: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.checking_location))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onVisit, enabled = !busy, modifier = Modifier.weight(1f)) {
                Text("📍 " + stringResource(R.string.detail_checkin_visit))
            }
            Button(
                onClick = onPray,
                enabled = !busy,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
            ) { Text("🤲 " + stringResource(R.string.detail_checkin_prayer)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDirections, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Directions, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.detail_directions))
            }
            OutlinedButton(onClick = onPastVisit, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.History, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.detail_add_past), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(m: MosqueEntity, status: MosqueStatus) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(status, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(mosqueName(m), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(statusLabel(status), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            m.district?.let { AssistChip(onClick = {}, label = { Text("📍 $it") }) }
            if (m.famous) AssistChip(onClick = {}, label = { Text("⭐ " + stringResource(R.string.detail_tag_famous)) })
            if (m.sinan) AssistChip(onClick = {}, label = { Text("📐 " + stringResource(R.string.detail_tag_sinan)) })
            if (m.selatin) AssistChip(onClick = {}, label = { Text("👑 " + stringResource(R.string.detail_tag_selatin)) })
        }
        if (m.yearBuilt != null || m.architect != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    m.yearBuilt?.let { InfoRow(stringResource(R.string.detail_year), it.toString()) }
                    m.architect?.let { InfoRow(stringResource(R.string.detail_architect), it) }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row {
        Text(label, Modifier.width(96.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}
