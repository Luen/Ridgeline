package space.wanderstories.ridgeline.ui.map

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GpsNotFixed
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import space.wanderstories.ridgeline.data.UiState
import space.wanderstories.ridgeline.data.Waypoint
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.RidgelineViewModel
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TopoMapScreen(
    viewModel: RidgelineViewModel,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val compass by viewModel.compass.collectAsStateWithLifecycle()
    val recording by viewModel.recording.collectAsStateWithLifecycle()
    val overlay by viewModel.navOverlay.collectAsStateWithLifecycle()
    val waypointsUi by viewModel.waypointsState.collectAsStateWithLifecycle()
    val cacheProgress by viewModel.cacheProgress.collectAsStateWithLifecycle()
    val hasLocationPerm by viewModel.hasLocationPermission.collectAsStateWithLifecycle()

    // Recording works without this permission, but its notification would be hidden.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) viewModel.refreshRecordingNotification()
    }
    val onStartRecording: () -> Unit = {
        if (hasLocationPerm) {
            viewModel.startTrackRecording()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            onRequestLocationPermission()
        }
    }

    val waypoints = (waypointsUi as? UiState.Success)?.data ?: emptyList()

    var mapSize by remember { mutableStateOf(IntSize.Zero) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var dropWaypointCoords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var longPressedPoint by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var showSaveTrackDialog by remember { mutableStateOf(false) }
    var showSavePlannedRouteDialog by remember { mutableStateOf(false) }
    var showPlannedBearingSheet by remember { mutableStateOf(false) }
    var tappedWaypoint by remember { mutableStateOf<Waypoint?>(null) }

    val headingDeg = if (settings.useTrueNorth) compass.trueAzimuthDeg else compass.magneticAzimuthDeg
    val northTag = if (settings.useTrueNorth) "T" else "M"

    Box(modifier = modifier.fillMaxSize()) {
        // Full-bleed interactive topographic slippy-tile canvas
        TopoMapCanvas(
            tileManager = viewModel.tileManager,
            mapLayer = settings.mapLayer,
            darkTheme = settings.darkTheme,
            showGrid = settings.showGridOverlay,
            showRangeRings = settings.showRangeRings,
            useMetric = settings.useMetricUnits,
            useTrueNorth = settings.useTrueNorth,
            centerLat = overlay.mapCenterLat,
            centerLon = overlay.mapCenterLon,
            zoom = overlay.mapZoom,
            courseUpMode = overlay.courseUpMode,
            followGps = overlay.followGps,
            location = location,
            compass = compass,
            waypoints = waypoints,
            activeTargetWaypoint = overlay.activeTargetWaypoint,
            lockedBearingDeg = overlay.lockedBearingDeg,
            bearingOriginLat = overlay.bearingOriginLat,
            bearingOriginLon = overlay.bearingOriginLon,
            liveRecordingPoints = recording.points,
            displayedTrackPoints = overlay.displayedTrack?.parsedPoints() ?: emptyList(),
            backtrackPoints = overlay.backtrackPoints,
            isBacktrackActive = overlay.isBacktrackActive,
            isPlanningRoute = overlay.isPlanningRoute,
            plannedRoutePoints = overlay.plannedRoutePoints,
            onPanTo = { lat, lon -> viewModel.panMap(lat, lon) },
            onZoomChange = { z -> viewModel.setMapZoom(z) },
            onLongPressCoordinate = { lat, lon -> longPressedPoint = Pair(lat, lon) },
            onTapCoordinate = { lat, lon -> viewModel.addPlannedRoutePoint(lat, lon) },
            onWaypointTapped = { wp -> tappedWaypoint = wp },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { mapSize = it }
        )

        // Top HUD stack (safe under status bar)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Compact Telemetry Bar
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Heading telemetry
                    Column {
                        Text(
                            text = "HDG ($northTag)",
                            style = TelemetrySmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${headingDeg.roundToInt().toString().padStart(3, '0')}° ${GeoMath.cardinalDirection(headingDeg.toDouble())}",
                            style = TelemetryMediumStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Elevation telemetry
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "ELEV",
                            style = TelemetrySmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = GeoMath.formatElevation(location.altitudeMeters, settings.useMetricUnits),
                            style = TelemetryMediumStyle,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    // GPS Fix Accuracy Badge
                    Surface(
                        color = if (location.hasGpsFix) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (location.hasGpsFix) Icons.Rounded.GpsFixed else Icons.Rounded.GpsNotFixed,
                                contentDescription = "GPS fix status",
                                tint = if (location.hasGpsFix) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (location.hasGpsFix) "±${location.accuracyMeters.roundToInt()}m" else "NO FIX",
                                style = TelemetrySmallStyle,
                                color = if (location.hasGpsFix) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            // Runtime Location Permission Banner (if not granted)
            AnimatedVisibility(visible = !hasLocationPerm) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Enable GPS for live backcountry position & tracking",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestLocationPermission,
                            modifier = Modifier.testTag("grant_gps_button")
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            // Active Go-To Waypoint / Sight-n-Go / Backtrack Navigation Banner
            val targetWp = overlay.activeTargetWaypoint
            val lockedBrng = overlay.lockedBearingDeg
            if (targetWp != null) {
                val dist = GeoMath.distanceMeters(location.latitude, location.longitude, targetWp.latitude, targetWp.longitude)
                val brngTrue = GeoMath.bearingDegrees(location.latitude, location.longitude, targetWp.latitude, targetWp.longitude)
                val displayBrng = if (settings.useTrueNorth) brngTrue else GeoMath.normalizeDegrees(brngTrue - location.declinationDeg)
                val delta = GeoMath.shortestAngleDiff(headingDeg.toDouble(), displayBrng)
                val steer = when {
                    abs(delta) < 8 -> "ON COURSE"
                    delta > 0 -> "STEER ${abs(delta).roundToInt()}° R"
                    else -> "STEER ${abs(delta).roundToInt()}° L"
                }
                ActiveGuidanceCard(
                    title = "TO: ${targetWp.name}",
                    primaryMetric = "${GeoMath.formatDistance(dist, settings.useMetricUnits)}  •  ${displayBrng.roundToInt()}°$northTag",
                    secondaryMetric = steer,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    onClear = { viewModel.clearActiveWaypoint() }
                )
            } else if (overlay.isBacktrackActive && overlay.backtrackPoints.isNotEmpty()) {
                val dest = overlay.backtrackPoints.last()
                val dist = GeoMath.distanceMeters(location.latitude, location.longitude, dest.lat, dest.lon)
                val brng = GeoMath.bearingDegrees(location.latitude, location.longitude, dest.lat, dest.lon)
                ActiveGuidanceCard(
                    title = "BACKTRACK TO START",
                    primaryMetric = "${GeoMath.formatDistance(dist, settings.useMetricUnits)}  •  ${brng.roundToInt()}°T",
                    secondaryMetric = "${overlay.backtrackPoints.size} breadcrumbs",
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    onClear = { viewModel.stopBacktrack() }
                )
            } else if (lockedBrng != null) {
                val xte = if (overlay.bearingOriginLat != null && overlay.bearingOriginLon != null) {
                    GeoMath.crossTrackErrorMeters(
                        overlay.bearingOriginLat!!,
                        overlay.bearingOriginLon!!,
                        lockedBrng,
                        location.latitude,
                        location.longitude
                    )
                } else 0.0
                val xteText = if (abs(xte) < 5.0) "ON LINE" else {
                    val side = if (xte > 0) "R" else "L"
                    "XTE ${GeoMath.formatDistance(abs(xte), settings.useMetricUnits)} $side"
                }
                ActiveGuidanceCard(
                    title = "LOCKED BEARING  •  BACK ${GeoMath.reciprocalBearing(lockedBrng).roundToInt()}°",
                    primaryMetric = "${lockedBrng.roundToInt()}°T (${GeoMath.cardinalDirection(lockedBrng)})",
                    secondaryMetric = xteText,
                    accentColor = MaterialTheme.colorScheme.primary,
                    onClear = { viewModel.clearBearingLock() }
                )
            }

            // Crosshair coordinate readout when panned away from GPS
            if (!overlay.followGps) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = "${GeoMath.formatDD(overlay.mapCenterLat, overlay.mapCenterLon)}  (Hold map to pin)",
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Right-side Map Controls Column (all >= 48.dp touch targets!)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            FilledTonalIconButton(
                onClick = { showLayersSheet = true },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                modifier = Modifier.testTag("map_layers_button")
            ) {
                Icon(Icons.Rounded.Layers, contentDescription = "Map layers and offline cache")
            }

            FilledTonalIconButton(
                onClick = { viewModel.toggleRoutePlanning() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (overlay.isPlanningRoute) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                modifier = Modifier.testTag("map_plan_route_button")
            ) {
                Icon(
                    Icons.Rounded.Route,
                    contentDescription = "Plan and measure off-track route",
                    tint = if (overlay.isPlanningRoute) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.onSurface
                )
            }

            FilledTonalIconButton(
                onClick = { viewModel.setMapZoom(overlay.mapZoom + 1.0) },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                modifier = Modifier.testTag("map_zoom_in_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Zoom in")
            }

            FilledTonalIconButton(
                onClick = { viewModel.setMapZoom(overlay.mapZoom - 1.0) },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                modifier = Modifier.testTag("map_zoom_out_button")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Zoom out")
            }

            FilledTonalIconButton(
                onClick = { viewModel.toggleCourseUp() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (overlay.courseUpMode) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                modifier = Modifier.testTag("map_course_up_button")
            ) {
                Icon(
                    imageVector = if (overlay.courseUpMode) Icons.Rounded.Navigation else Icons.Rounded.Explore,
                    contentDescription = "Toggle North-Up or Course-Up",
                    tint = if (overlay.courseUpMode) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
            }

            FilledTonalIconButton(
                onClick = { viewModel.recenterOnGps() },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (overlay.followGps) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ),
                modifier = Modifier.testTag("map_recenter_button")
            ) {
                Icon(
                    Icons.Rounded.MyLocation,
                    contentDescription = "Center on GPS",
                    tint = if (overlay.followGps) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Bottom Floating Scale Bar + Track Recorder & Waypoint Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Credit required by the tile providers; it must stay visible on the map
            settings.mapLayer.attribution?.let { credit ->
                val uriHandler = LocalUriHandler.current
                Text(
                    text = credit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .align(Alignment.End)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                            RoundedCornerShape(4.dp)
                        )
                        .clickable { settings.mapLayer.attributionUrl?.let(uriHandler::openUri) }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("map_attribution")
                )
            }

            // Dynamic Map Scale Indicator
            val metersPerPx = GeoMath.metersPerPixel(overlay.mapCenterLat, overlay.mapZoom)
            val barMeters = (metersPerPx * 180.0).coerceAtLeast(10.0)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "${settings.mapLayer.label}  •  Z${overlay.mapZoom.roundToInt()}  •  ~${GeoMath.formatDistance(barMeters, settings.useMetricUnits)}",
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                if (overlay.displayedTrack != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50),
                        onClick = { viewModel.showTrackOnMap(null) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Hide Track",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Hide track overlay",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // Interactive Route Planner HUD or Track Recorder Control Bar
            if (overlay.isPlanningRoute) {
                RoutePlannerHudCard(
                    points = overlay.plannedRoutePoints,
                    useMetric = settings.useMetricUnits,
                    onUndo = { viewModel.undoPlannedRoutePoint() },
                    onClear = { viewModel.clearPlannedRoute() },
                    onShowBearingSheet = { showPlannedBearingSheet = true },
                    onSave = { showSavePlannedRouteDialog = true },
                    onClose = { viewModel.toggleRoutePlanning() }
                )
            } else if (!recording.isRecording) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onStartRecording,
                        shape = MaterialTheme.shapes.large,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(52.dp)
                            .testTag("start_recording_button")
                    ) {
                        Icon(Icons.Rounded.FiberManualRecord, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Record Track", style = MaterialTheme.typography.titleSmall)
                    }

                    Button(
                        onClick = {
                            val targetLat = if (overlay.followGps) location.latitude else overlay.mapCenterLat
                            val targetLon = if (overlay.followGps) location.longitude else overlay.mapCenterLon
                            dropWaypointCoords = Pair(targetLat, targetLon)
                        },
                        shape = MaterialTheme.shapes.large,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("drop_waypoint_button")
                    ) {
                        Icon(
                            Icons.Rounded.AddLocationAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pin", style = MaterialTheme.typography.titleSmall)
                    }
                }
            } else {
                // Active Live Recording HUD Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (recording.isPaused) MaterialTheme.colorScheme.tertiary
                                            else MaterialTheme.colorScheme.primary
                                        )
                                )
                                Text(
                                    text = when {
                                        recording.isSaving -> "SAVING"
                                        recording.isPaused -> "PAUSED"
                                        else -> "REC"
                                    },
                                    style = TelemetrySmallStyle,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = GeoMath.formatDistance(recording.distanceMeters, settings.useMetricUnits),
                                style = TelemetryMediumStyle
                            )
                            Text(
                                text = "+${GeoMath.formatElevation(recording.elevationGainMeters, settings.useMetricUnits)}",
                                style = TelemetryMediumStyle,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = GeoMath.formatDuration(recording.elapsedMillis),
                                style = TelemetryMediumStyle
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { viewModel.togglePauseRecording() },
                                enabled = !recording.isSaving,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("pause_recording_button")
                            ) {
                                Icon(
                                    imageVector = if (recording.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (recording.isPaused) "Resume" else "Pause")
                            }

                            Button(
                                onClick = {
                                    if (overlay.isBacktrackActive) viewModel.stopBacktrack()
                                    else viewModel.startBacktrackFromRecording()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (overlay.isBacktrackActive) MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (overlay.isBacktrackActive) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("backtrack_recording_button")
                            ) {
                                Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Back")
                            }

                            Button(
                                onClick = { showSaveTrackDialog = true },
                                enabled = !recording.isSaving,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("finish_recording_button")
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Finish")
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialogs & Sheets
    if (showLayersSheet) {
        MapLayersSheet(
            settings = settings,
            cacheProgress = cacheProgress,
            onSelectLayer = { viewModel.setMapLayer(it) },
            onToggleGrid = { viewModel.setShowGridOverlay(it) },
            onToggleRings = { viewModel.setShowRangeRings(it) },
            onDownloadOfflineRegion = { viewModel.cacheCurrentRegionOffline(mapSize.width, mapSize.height) },
            onStopOfflineDownload = { viewModel.stopOfflineDownload() },
            onClearOfflineCache = { viewModel.clearOfflineTileCache() },
            onDismiss = { showLayersSheet = false }
        )
    }

    longPressedPoint?.let { (lat, lon) ->
        MapPointActionSheet(
            targetLat = lat,
            targetLon = lon,
            fromLat = location.latitude,
            fromLon = location.longitude,
            useMetric = settings.useMetricUnits,
            onDropWaypoint = {
                longPressedPoint = null
                dropWaypointCoords = Pair(lat, lon)
            },
            onLockBearing = { brng ->
                longPressedPoint = null
                viewModel.lockBearing(brng)
            },
            onDismiss = { longPressedPoint = null }
        )
    }

    dropWaypointCoords?.let { (lat, lon) ->
        DropWaypointDialog(
            initialLat = lat,
            initialLon = lon,
            initialElevationMeters = location.altitudeMeters,
            onDismiss = { dropWaypointCoords = null },
            onConfirm = { name, cat, fLat, fLon, fEle, notes ->
                dropWaypointCoords = null
                viewModel.addWaypoint(name, cat, fLat, fLon, fEle, notes)
            }
        )
    }

    if (showSaveTrackDialog) {
        SaveTrackDialog(
            recording = recording,
            useMetric = settings.useMetricUnits,
            isLocalOnly = viewModel.isLocalOnly,
            onDismiss = { showSaveTrackDialog = false },
            onDiscard = {
                showSaveTrackDialog = false
                viewModel.discardRecording()
            },
            onSave = { name, notes ->
                showSaveTrackDialog = false
                viewModel.saveRecording(name, notes)
            }
        )
    }

    if (showSavePlannedRouteDialog) {
        SavePlannedRouteDialog(
            points = overlay.plannedRoutePoints,
            useMetric = settings.useMetricUnits,
            onDismiss = { showSavePlannedRouteDialog = false },
            onConfirm = { name, notes ->
                showSavePlannedRouteDialog = false
                viewModel.savePlannedRoute(name, notes)
            }
        )
    }

    if (showPlannedBearingSheet) {
        BearingSheetDialog(
            routeName = "Planned Route",
            points = overlay.plannedRoutePoints,
            declinationDeg = location.declinationDeg.toDouble(),
            useMetric = settings.useMetricUnits,
            onDismiss = { showPlannedBearingSheet = false }
        )
    }

    tappedWaypoint?.let { wp ->
        val dist = GeoMath.distanceMeters(location.latitude, location.longitude, wp.latitude, wp.longitude)
        val brng = GeoMath.bearingDegrees(location.latitude, location.longitude, wp.latitude, wp.longitude)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { tappedWaypoint = null },
            title = { Text(wp.name, style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${wp.parsedCategory().label}  •  ${GeoMath.formatElevation(wp.elevationMeters, settings.useMetricUnits)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(GeoMath.formatDD(wp.latitude, wp.longitude), style = TelemetrySmallStyle)
                    Text(
                        text = "Distance: ${GeoMath.formatDistance(dist, settings.useMetricUnits)}  •  Bearing: ${brng.roundToInt()}°T",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (wp.notes.isNotBlank()) {
                        Text(wp.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.navigateToWaypoint(wp)
                    tappedWaypoint = null
                }) {
                    Text("Navigate To")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { tappedWaypoint = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun ActiveGuidanceCard(
    title: String,
    primaryMetric: String,
    secondaryMetric: String,
    accentColor: Color,
    onClear: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.5.dp, accentColor),
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = TelemetrySmallStyle, color = accentColor)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(primaryMetric, style = TelemetryMediumStyle, color = MaterialTheme.colorScheme.onSurface)
                    Text(secondaryMetric, style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onClear, modifier = Modifier.testTag("clear_guidance_button")) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear active navigation target")
            }
        }
    }
}
