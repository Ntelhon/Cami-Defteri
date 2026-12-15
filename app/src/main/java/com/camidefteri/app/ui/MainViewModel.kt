package com.camidefteri.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.data.SyncState
import com.camidefteri.app.domain.AchievementProgress
import com.camidefteri.app.domain.MosqueWithStatus
import com.camidefteri.app.domain.withStatus
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Shared state for the top-level screens (map, collection, achievements, settings). */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app as CamiDefteriApp
    val repository = container.repository
    val location = container.location

    val mosques: StateFlow<List<MosqueWithStatus>> =
        combine(repository.mosques, repository.checkIns, ::withStatus)
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val achievements: StateFlow<List<Pair<AchievementProgress, Long?>>> =
        repository.achievements.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val syncState: StateFlow<SyncState> = repository.syncState

    /** Last map camera, so the map keeps its place when switching tabs. */
    var cameraLat = 41.0130
    var cameraLon = 28.9680
    var cameraZoom = 12.5

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            if (repository.needsInitialSync()) repository.syncFromOsm()
            repository.recordNewUnlocks()
        }
    }

    fun sync() {
        viewModelScope.launch { repository.syncFromOsm() }
    }

    fun dismissSyncMessage() = repository.dismissSyncMessage()
}
