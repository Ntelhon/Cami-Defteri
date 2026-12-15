package com.camidefteri.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.camidefteri.app.CamiDefteriApp
import com.camidefteri.app.data.FullSyncWorker
import com.camidefteri.app.data.SyncState
import com.camidefteri.app.domain.AchievementProgress
import com.camidefteri.app.domain.Goal
import com.camidefteri.app.domain.MosqueWithStatus
import com.camidefteri.app.domain.withStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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

    private val _goal = MutableStateFlow(Goal.parse(repository.goal))
    val goal: StateFlow<Goal> = _goal.asStateFlow()

    fun setGoal(goal: Goal) {
        repository.goal = goal.key
        _goal.value = goal
    }

    /** Last map camera, so the map keeps its place when switching tabs. */
    var cameraLat = 41.0130
    var cameraLon = 28.9680
    var cameraZoom = 12.5

    /** The map centres on the user once per app start. */
    var centeredOnUser = false

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            if (repository.needsInitialSync()) {
                if (!repository.nearbyLoaded) {
                    // Fast path: mosques around the user first (falls back to the historic peninsula).
                    val loc = waitForLocation()
                    repository.syncNearby(loc?.first ?: cameraLat, loc?.second ?: cameraLon)
                }
                FullSyncWorker.enqueue(getApplication())
            }
            repository.recordNewUnlocks()
        }
    }

    /** Gives the user a few seconds to answer the permission prompt, then asks for a fix. */
    private suspend fun waitForLocation(): Pair<Double, Double>? {
        withTimeoutOrNull(15_000) {
            while (!location.hasPermission()) delay(500)
        } ?: return null
        val loc = location.lastKnownLocation() ?: withTimeoutOrNull(10_000) { location.currentLocation() }
        return loc?.let { it.latitude to it.longitude }
    }

    /** Download all mosques again (Settings button and "Retry"). */
    fun sync() = FullSyncWorker.enqueue(getApplication(), force = true)

    fun dismissSyncMessage() = repository.dismissSyncMessage()
}
