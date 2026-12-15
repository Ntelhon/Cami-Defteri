package com.camidefteri.app.ui.detail

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.data.Geo
import com.camidefteri.app.data.db.CheckInEntity
import com.camidefteri.app.data.db.CheckInType
import com.camidefteri.app.data.db.MosqueEntity
import com.camidefteri.app.data.db.MosqueNoteEntity
import com.camidefteri.app.data.db.PhotoEntity
import com.camidefteri.app.data.db.PrayerName
import com.camidefteri.app.domain.AchievementDef
import com.camidefteri.app.domain.DailyPrayerTimes
import com.camidefteri.app.domain.PrayerTimesHelper
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.min

sealed interface CheckInMessage {
    data object VisitRecorded : CheckInMessage
    data class PrayerRecorded(val prayer: PrayerName, val friday: Boolean) : CheckInMessage
    data object ManualRecorded : CheckInMessage
    data object PastVisitAdded : CheckInMessage
    data object Deleted : CheckInMessage
    data object PhotoFailed : CheckInMessage
    data class Unlocked(val def: AchievementDef) : CheckInMessage
}

/** Shown when GPS can't confirm the visit: the user may check in manually instead. */
data class ManualOffer(val type: CheckInType, val distanceMeters: Int?)

class MosqueDetailViewModel(app: Application, private val mosqueId: String) : AndroidViewModel(app) {
    private val container = app as CamiDefteriApp
    private val repo = container.repository
    private val location = container.location

    val mosque: StateFlow<MosqueEntity?> =
        repo.mosque(mosqueId).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val checkIns: StateFlow<List<CheckInEntity>> =
        repo.checkInsFor(mosqueId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val note: StateFlow<MosqueNoteEntity?> =
        repo.noteFor(mosqueId).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val photos: StateFlow<List<PhotoEntity>> =
        repo.photosFor(mosqueId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val prayerTimes: StateFlow<DailyPrayerTimes?> = repo.mosque(mosqueId)
        .map { m -> m?.let { PrayerTimesHelper.forDate(it.lat, it.lon, LocalDate.now(PrayerTimesHelper.ZONE)) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _manualOffer = MutableStateFlow<ManualOffer?>(null)
    val manualOffer: StateFlow<ManualOffer?> = _manualOffer.asStateFlow()

    private val _messages = Channel<CheckInMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun hasLocationPermission() = location.hasPermission()

    fun photoFile(p: PhotoEntity): File = repo.photos.file(p.fileName)
    fun newCameraFile(): File = repo.photos.newCameraFile()

    /** GPS-verified check-in; if GPS can't confirm it, offers a manual check-in instead. */
    fun checkIn(type: CheckInType) {
        val m = mosque.value ?: return
        if (_busy.value) return
        viewModelScope.launch {
            if (!location.hasPermission()) {
                _manualOffer.value = ManualOffer(type, null); return@launch
            }
            _busy.value = true
            val loc = try { location.currentLocation() } finally { _busy.value = false }
            if (loc == null) {
                _manualOffer.value = ManualOffer(type, null); return@launch
            }
            val distance = Geo.distanceMeters(loc.latitude, loc.longitude, m.lat, m.lon)
            // Forgive part of the GPS error, but never more than 50 m.
            val tolerance = if (loc.hasAccuracy()) min(loc.accuracy.toDouble(), 50.0) else 0.0
            if (distance - tolerance > CHECK_IN_RADIUS_M) {
                _manualOffer.value = ManualOffer(type, distance.toInt()); return@launch
            }
            val now = Instant.now()
            val prayer = if (type == CheckInType.PRAYER) PrayerTimesHelper.prayerAt(m.lat, m.lon, now) else null
            val unlocked = repo.addCheckIn(
                mosque = m, type = type, prayer = prayer,
                lat = loc.latitude, lon = loc.longitude,
                accuracy = if (loc.hasAccuracy()) loc.accuracy else null,
                verified = true, timestamp = now.toEpochMilli(),
            )
            _messages.send(
                if (prayer != null) CheckInMessage.PrayerRecorded(prayer, PrayerTimesHelper.isFriday(now))
                else CheckInMessage.VisitRecorded
            )
            unlocked.forEach { _messages.send(CheckInMessage.Unlocked(it)) }
        }
    }

    fun dismissManualOffer() {
        _manualOffer.value = null
    }

    fun confirmManualCheckIn() {
        val offer = _manualOffer.value ?: return
        val m = mosque.value ?: return
        _manualOffer.value = null
        viewModelScope.launch {
            val now = Instant.now()
            val prayer = if (offer.type == CheckInType.PRAYER) PrayerTimesHelper.prayerAt(m.lat, m.lon, now) else null
            repo.addCheckIn(m, offer.type, prayer, null, null, null, verified = false, manual = true, timestamp = now.toEpochMilli())
            _messages.send(CheckInMessage.ManualRecorded)
        }
    }

    /** A visit on an earlier date (recorded at noon that day), always manual. */
    fun addPastVisit(date: LocalDate) {
        val m = mosque.value ?: return
        viewModelScope.launch {
            val ts = date.atTime(LocalTime.NOON).atZone(PrayerTimesHelper.ZONE).toInstant().toEpochMilli()
            repo.addCheckIn(m, CheckInType.VISIT, null, null, null, null, verified = false, manual = true, timestamp = ts)
            _messages.send(CheckInMessage.PastVisitAdded)
        }
    }

    fun deleteCheckIn(c: CheckInEntity) {
        viewModelScope.launch {
            repo.deleteCheckIn(c.uid)
            _messages.send(CheckInMessage.Deleted)
        }
    }

    fun saveNote(text: String) {
        viewModelScope.launch { repo.saveNote(mosqueId, text) }
    }

    fun addPhoto(uri: Uri, deleteAfter: File? = null) {
        viewModelScope.launch {
            try {
                repo.addPhoto(mosqueId, uri)
            } catch (e: Exception) {
                _messages.send(CheckInMessage.PhotoFailed)
            } finally {
                deleteAfter?.delete()
            }
        }
    }

    fun deletePhoto(p: PhotoEntity) {
        viewModelScope.launch { repo.deletePhoto(p) }
    }

    companion object {
        const val CHECK_IN_RADIUS_M = 100.0
    }
}
