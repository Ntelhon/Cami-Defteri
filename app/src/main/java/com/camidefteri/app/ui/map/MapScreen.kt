package com.camidefteri.app.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.R
import com.camidefteri.app.data.SyncPhase
import com.camidefteri.app.data.SyncState
import com.camidefteri.app.domain.MosqueStatus
import com.camidefteri.app.domain.MosqueWithStatus
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.common.StatusDot
import com.camidefteri.app.ui.common.goalLabel
import com.camidefteri.app.ui.common.syncFailureText
import com.camidefteri.app.ui.common.mosqueName
import com.camidefteri.app.ui.common.statusLabel
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.has
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.match
import org.maplibre.android.style.expressions.Expression.not
import org.maplibre.android.style.expressions.Expression.step
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.switchCase
import org.maplibre.android.style.expressions.Expression.toString as exprToString
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/** Free vector tiles from OpenStreetMap data; no API key needed. */
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val SOURCE_ID = "mosques"
private const val LAYER_CLUSTERS = "mosque-clusters"
private const val LAYER_COUNT = "mosque-cluster-count"
private const val LAYER_POINTS = "mosque-points"

private enum class MapFilter { ALL, UNVISITED, VISITED }

@Composable
fun MapScreen(vm: MainViewModel, onOpenMosque: (String) -> Unit, onOpenFind: () -> Unit) {
    val context = LocalContext.current
    val items by vm.mosques.collectAsStateWithLifecycle()
    val sync by vm.syncState.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(MapFilter.ALL) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var hasLocation by remember { mutableStateOf(vm.location.hasPermission()) }
    val goal by vm.goal.collectAsStateWithLifecycle()
    var showGoalPicker by rememberSaveable { mutableStateOf(false) }

    val byId = remember(items) { items.associateBy { it.mosque.id } }
    val byIdState = rememberUpdatedState(byId)
    val selected = selectedId?.let { byId[it] }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result -> hasLocation = result.values.any { it } }
    LaunchedEffect(Unit) {
        if (!hasLocation) {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    val mapView = rememberMapViewWithLifecycle(onDispose = { m ->
        m?.cameraPosition?.target?.let {
            vm.cameraLat = it.latitude; vm.cameraLon = it.longitude; vm.cameraZoom = m.cameraPosition.zoom
        }
    }, mapProvider = { map })

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                mapView.apply {
                    getMapAsync { m ->
                        map = m
                        m.uiSettings.isRotateGesturesEnabled = false
                        m.cameraPosition = CameraPosition.Builder()
                            .target(LatLng(vm.cameraLat, vm.cameraLon)).zoom(vm.cameraZoom).build()
                        m.setStyle(Style.Builder().fromUri(STYLE_URL)) { s ->
                            addMosqueLayers(s)
                            style = s
                        }
                        m.addOnMapClickListener { latLng ->
                            val pt = m.projection.toScreenLocation(latLng)
                            val r = 24f
                            val features = m.queryRenderedFeatures(
                                RectF(pt.x - r, pt.y - r, pt.x + r, pt.y + r), LAYER_POINTS, LAYER_CLUSTERS,
                            )
                            val f = features.firstOrNull()
                            if (f == null) {
                                selectedId = null
                                return@addOnMapClickListener false
                            }
                            val point = f.geometry() as? Point
                            if (f.hasProperty("point_count") && point != null) {
                                val src = m.style?.getSourceAs<GeoJsonSource>(SOURCE_ID)
                                val zoom = src?.getClusterExpansionZoom(f)?.toDouble() ?: (m.cameraPosition.zoom + 2)
                                m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.latitude(), point.longitude()), zoom))
                            } else {
                                val id = f.getStringProperty("id")
                                if (id != null && byIdState.value.containsKey(id)) selectedId = id
                            }
                            true
                        }
                    }
                }
            },
        )

        // Push data into the map whenever it or the filter changes.
        LaunchedEffect(style, items, filter) {
            val s = style ?: return@LaunchedEffect
            val visible = items.filter {
                when (filter) {
                    MapFilter.ALL -> true
                    MapFilter.UNVISITED -> it.status == MosqueStatus.NONE
                    MapFilter.VISITED -> it.status != MosqueStatus.NONE
                }
            }
            s.getSourceAs<GeoJsonSource>(SOURCE_ID)?.setGeoJson(toFeatureCollection(visible))
        }

        LaunchedEffect(style, hasLocation) {
            val m = map
            val s = style
            if (m != null && s != null && hasLocation) {
                enableLocationComponent(context, m, s)
                // Once per app start, show the user's surroundings (where the first mosques load).
                if (!vm.centeredOnUser) {
                    val loc = vm.location.lastKnownLocation()
                        ?: kotlinx.coroutines.withTimeoutOrNull(10_000) { vm.location.currentLocation() }
                    if (loc != null) {
                        vm.centeredOnUser = true
                        m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 14.0))
                    }
                }
            }
        }

        // Top overlay: progress, filters and sync status.
        Column(
            Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val progress = remember(items, goal) { goal.progress(items) }
            Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(50), tonalElevation = 3.dp, shadowElevation = 3.dp,
                onClick = { showGoalPicker = true },
            ) {
                Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🕌", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            stringResource(R.string.progress_fraction, progress.visited, progress.total),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(goalLabel(goal), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.goal_title))
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(50), tonalElevation = 3.dp, shadowElevation = 3.dp, onClick = onOpenFind) {
                Icon(Icons.Filled.Search, stringResource(R.string.nearby_title), Modifier.padding(10.dp))
            }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = {
                            Text(stringResource(when (f) {
                                MapFilter.ALL -> R.string.map_filter_all
                                MapFilter.UNVISITED -> R.string.map_filter_unvisited
                                MapFilter.VISITED -> R.string.map_filter_visited
                            }))
                        },
                        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface),
                    )
                }
            }
            SyncBanner(sync, mosqueCount = items.size, onRetry = vm::sync, onDismiss = vm::dismissSyncMessage)
            if (!hasLocation) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.location_permission_needed), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }) { Text(stringResource(R.string.grant)) }
                    }
                }
            }
        }

        // Bottom: my-location button and selected mosque card.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (hasLocation) {
                SmallFloatingActionButton(onClick = {
                    val loc = map?.locationComponent?.takeIf { it.isLocationComponentActivated }?.lastKnownLocation
                    if (loc != null) {
                        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 15.0))
                    }
                }) { Icon(Icons.Filled.MyLocation, stringResource(R.string.map_my_location)) }
            }
            if (selected != null) {
                SelectedMosqueCard(selected, onOpen = { onOpenMosque(selected.mosque.id) }, onClose = { selectedId = null })
            }
        }
    }
    if (showGoalPicker) {
        GoalPickerSheet(
            items = items,
            current = goal,
            onPick = { vm.setGoal(it); showGoalPicker = false },
            onDismiss = { showGoalPicker = false },
        )
    }
}

@Composable
private fun SelectedMosqueCard(item: MosqueWithStatus, onOpen: () -> Unit, onClose: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusDot(item.status, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    (if (item.mosque.famous) "⭐ " else "") + mosqueName(item.mosque),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(item.mosque.district, statusLabel(item.status)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onOpen) { Text(stringResource(R.string.map_open_details)) }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, null) }
        }
    }
}

@Composable
private fun SyncBanner(state: SyncState, mosqueCount: Int, onRetry: () -> Unit, onDismiss: () -> Unit) {
    when (state) {
        SyncState.Idle -> {}
        is SyncState.Running -> Card {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        state.phase == SyncPhase.NEARBY -> stringResource(R.string.sync_nearby)
                        state.total > 0 -> stringResource(R.string.sync_full_progress, state.done, state.total)
                        else -> stringResource(R.string.sync_full, mosqueCount)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        // Calm info, not an error: the background job tries again by itself.
        is SyncState.Retrying -> Card {
            Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⏳", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.total > 0) stringResource(R.string.sync_retrying, state.done, state.total)
                    else stringResource(R.string.sync_retrying_plain),
                    Modifier.weight(1f).padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, null) }
            }
        }
        is SyncState.Done -> {
            LaunchedEffect(state) {
                kotlinx.coroutines.delay(3_000)
                onDismiss()
            }
            Card {
                Text(stringResource(R.string.sync_done, state.count), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        is SyncState.Failed -> Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(syncFailureText(state), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onRetry) { Text(stringResource(R.string.sync_retry)) }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, null) }
            }
        }
    }
}

/** Creates a MapView and forwards the screen's lifecycle to it. */
@Composable
private fun rememberMapViewWithLifecycle(
    onDispose: (MapLibreMap?) -> Unit,
    mapProvider: () -> MapLibreMap?,
): MapView {
    val context = LocalContext.current
    val mapView = remember { MapView(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        var created = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> { mapView.onCreate(null); created = true }
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> {}
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            onDispose(mapProvider())
            lifecycle.removeObserver(observer)
            if (created) {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
                mapView.onDestroy()
            }
        }
    }
    return mapView
}

private fun addMosqueLayers(style: Style) {
    style.addSource(
        GeoJsonSource(
            SOURCE_ID,
            FeatureCollection.fromFeatures(emptyList<Feature>()),
            GeoJsonOptions().withCluster(true).withClusterMaxZoom(13).withClusterRadius(45),
        )
    )
    style.addLayer(
        CircleLayer(LAYER_CLUSTERS, SOURCE_ID).withFilter(has("point_count")).withProperties(
            circleColor(Color.parseColor("#0F5C55")),
            circleOpacity(0.88f),
            circleRadius(step(get("point_count"), literal(15f), stop(50, 20f), stop(200, 26f))),
            circleStrokeWidth(2f),
            circleStrokeColor(Color.WHITE),
        )
    )
    style.addLayer(
        SymbolLayer(LAYER_COUNT, SOURCE_ID).withFilter(has("point_count")).withProperties(
            textField(exprToString(get("point_count_abbreviated"))),
            textFont(arrayOf("Noto Sans Bold")),
            textSize(12f),
            textColor(Color.WHITE),
            textAllowOverlap(true),
            textIgnorePlacement(true),
        )
    )
    style.addLayer(
        CircleLayer(LAYER_POINTS, SOURCE_ID).withFilter(not(has("point_count"))).withProperties(
            circleColor(
                match(
                    get("status"), color(Color.parseColor("#9AA1A6")),
                    stop(literal(1), color(Color.parseColor("#2E9E5B"))),
                    stop(literal(2), color(Color.parseColor("#C9A227"))),
                )
            ),
            circleRadius(switchCase(eq(get("famous"), literal(true)), literal(9f), literal(6.5f))),
            circleStrokeWidth(2f),
            circleStrokeColor(Color.WHITE),
        )
    )
}

private fun toFeatureCollection(items: List<MosqueWithStatus>): FeatureCollection =
    FeatureCollection.fromFeatures(items.map { item ->
        Feature.fromGeometry(Point.fromLngLat(item.mosque.lon, item.mosque.lat)).apply {
            addStringProperty("id", item.mosque.id)
            addNumberProperty("status", item.status.ordinal)
            addBooleanProperty("famous", item.mosque.famous)
        }
    })

@SuppressLint("MissingPermission")
private fun enableLocationComponent(context: Context, map: MapLibreMap, style: Style) {
    val lc = map.locationComponent
    if (!lc.isLocationComponentActivated) {
        lc.activateLocationComponent(
            LocationComponentActivationOptions.builder(context, style).useDefaultLocationEngine(true).build()
        )
    }
    lc.isLocationComponentEnabled = true
    lc.renderMode = RenderMode.COMPASS
}
