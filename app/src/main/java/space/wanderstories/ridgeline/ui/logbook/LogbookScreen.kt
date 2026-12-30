package space.wanderstories.ridgeline.ui.logbook

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Cabin
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import space.wanderstories.ridgeline.R
import space.wanderstories.ridgeline.data.RecordedTrack
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.data.UiState
import space.wanderstories.ridgeline.data.Waypoint
import space.wanderstories.ridgeline.data.WaypointCategory
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.RidgelineViewModel
import space.wanderstories.ridgeline.ui.map.BearingSheetDialog
import space.wanderstories.ridgeline.ui.map.DropWaypointDialog
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogbookScreen(
    viewModel: RidgelineViewModel,
    onOpenMapTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val waypointsState by viewModel.waypointsState.collectAsStateWithLifecycle()
    val tracksState by viewModel.tracksState.collectAsStateWithLifecycle()

    var selectedSegment by remember { mutableIntStateOf(0) } // 0 = Waypoints, 1 = Tracks
    var selectedCategory by remember { mutableStateOf<WaypointCategory?>(null) }
    var showCreateWaypoint by remember { mutableStateOf(false) }
    var editingWaypoint by remember { mutableStateOf<Waypoint?>(null) }
    var inspectingTrack by remember { mutableStateOf<RecordedTrack?>(null) }
    var bearingSheetTrack by remember { mutableStateOf<RecordedTrack?>(null) }
    var editingTrack by remember { mutableStateOf<RecordedTrack?>(null) }

    val gpxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fallbackName = uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.substringBeforeLast('.')
                ?.ifBlank { "Imported GPX" }
                ?: "Imported GPX"
            val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (stream != null) {
                viewModel.importGpxFromStream(stream, fallbackName)
            } else {
                viewModel.showBanner("Could not open selected GPX file")
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
        ) {
            // Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Expedition Logbook", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = if (viewModel.isLocalOnly) "Saved only on this phone"
                            else "Offline-cached & cloud-synced field records",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            gpxPickerLauncher.launch(
                                arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")
                            )
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("import_gpx_button")
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import GPX")
                    }
                }

                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val wpCount = (waypointsState as? UiState.Success)?.data?.size ?: 0
                    val trCount = (tracksState as? UiState.Success)?.data?.size ?: 0
                    SegmentedButton(
                        selected = selectedSegment == 0,
                        onClick = { selectedSegment = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("logbook_waypoints_tab")
                    ) {
                        Text("Waypoints ($wpCount)")
                    }
                    SegmentedButton(
                        selected = selectedSegment == 1,
                        onClick = { selectedSegment = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("logbook_tracks_tab")
                    ) {
                        Text("Tracks ($trCount)")
                    }
                }
            }

            if (selectedSegment == 0) {
                // Category filter row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("All") }
                    )
                    WaypointCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text(cat.label) }
                        )
                    }
                }

                when (val state = waypointsState) {
                    is UiState.Loading -> LoadingStateBox()
                    is UiState.Error -> ErrorStateBox(state.message)
                    is UiState.Success -> {
                        val filtered = state.data.filter {
                            selectedCategory == null || it.parsedCategory() == selectedCategory
                        }
                        if (filtered.isEmpty()) {
                            EmptyLogbookState(
                                title = "No Waypoints Logged Yet",
                                subtitle = "Pin water sources, alpine bivouacs, saddle passes, or hazards from the Topo map or tap + to enter coordinates.",
                                actionLabel = "Add Waypoint",
                                onAction = { showCreateWaypoint = true }
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(filtered, key = { it.id }) { wp ->
                                    WaypointCard(
                                        waypoint = wp,
                                        userLat = location.latitude,
                                        userLon = location.longitude,
                                        useMetric = settings.useMetricUnits,
                                        onNavigate = {
                                            viewModel.navigateToWaypoint(wp)
                                            onOpenMapTab()
                                        },
                                        onEdit = { editingWaypoint = wp },
                                        onDelete = { viewModel.deleteWaypoint(wp.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                when (val state = tracksState) {
                    is UiState.Loading -> LoadingStateBox()
                    is UiState.Error -> ErrorStateBox(state.message)
                    is UiState.Success -> {
                        if (state.data.isEmpty()) {
                            EmptyLogbookState(
                                title = "No Recorded Tracks Yet",
                                subtitle = "Start recording from the Topo tab to log your off-track GPS breadcrumb trail, elevation gain, and Backtrack return path.",
                                actionLabel = "Open Topo Map",
                                onAction = onOpenMapTab
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(state.data, key = { it.id }) { track ->
                                    TrackCard(
                                        track = track,
                                        useMetric = settings.useMetricUnits,
                                        onInspect = { inspectingTrack = track },
                                        onShowOnMap = {
                                            viewModel.showTrackOnMap(track)
                                            onOpenMapTab()
                                        },
                                        onBacktrack = {
                                            viewModel.startBacktrackFromTrack(track)
                                            onOpenMapTab()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedSegment == 0) {
            FloatingActionButton(
                onClick = { showCreateWaypoint = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("add_waypoint_fab")
            ) {
                Icon(Icons.Rounded.AddLocationAlt, contentDescription = "Add waypoint by coordinates")
            }
        }
    }

    if (showCreateWaypoint) {
        DropWaypointDialog(
            initialLat = location.latitude,
            initialLon = location.longitude,
            initialElevationMeters = location.altitudeMeters,
            onDismiss = { showCreateWaypoint = false },
            onConfirm = { name, cat, lat, lon, ele, notes ->
                showCreateWaypoint = false
                viewModel.addWaypoint(name, cat, lat, lon, ele, notes)
            }
        )
    }

    editingWaypoint?.let { wp ->
        DropWaypointDialog(
            initialLat = wp.latitude,
            initialLon = wp.longitude,
            initialElevationMeters = wp.elevationMeters,
            initialName = wp.name,
            initialCategory = wp.parsedCategory(),
            initialNotes = wp.notes,
            titleText = "Edit Waypoint",
            confirmLabel = "Update",
            onDismiss = { editingWaypoint = null },
            onConfirm = { name, cat, lat, lon, ele, notes ->
                editingWaypoint = null
                viewModel.updateWaypoint(wp.id, name, cat, lat, lon, ele, notes)
            }
        )
    }

    inspectingTrack?.let { track ->
        TrackDetailSheet(
            track = track,
            useMetric = settings.useMetricUnits,
            onShowOnMap = {
                inspectingTrack = null
                viewModel.showTrackOnMap(track)
                onOpenMapTab()
            },
            onBacktrack = {
                inspectingTrack = null
                viewModel.startBacktrackFromTrack(track)
                onOpenMapTab()
            },
            onExportGpx = {
                val gpx = GeoMath.buildGpxXml(track)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "${track.name}.gpx")
                    putExtra(Intent.EXTRA_TEXT, gpx)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Export GPX Track"))
            },
            onBearingSheet = {
                inspectingTrack = null
                bearingSheetTrack = track
            },
            onEdit = {
                inspectingTrack = null
                editingTrack = track
            },
            onDelete = {
                inspectingTrack = null
                viewModel.deleteTrack(track.id)
            },
            onDismiss = { inspectingTrack = null }
        )
    }

    bearingSheetTrack?.let { track ->
        BearingSheetDialog(
            routeName = track.name,
            points = track.parsedPoints(),
            declinationDeg = location.declinationDeg.toDouble(),
            useMetric = settings.useMetricUnits,
            onDismiss = { bearingSheetTrack = null }
        )
    }

    editingTrack?.let { track ->
        var editName by remember(track.id) { mutableStateOf(track.name) }
        var editNotes by remember(track.id) { mutableStateOf(track.notes) }
        AlertDialog(
            onDismissRequest = { editingTrack = null },
            title = { Text("Edit Track Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { if (it.length <= 100) editName = it },
                        label = { Text("Track Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editNotes,
                        onValueChange = { if (it.length <= 500) editNotes = it },
                        label = { Text("Field Notes") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val clean = editName.trim()
                    if (clean.isNotEmpty()) {
                        viewModel.updateTrackMetadata(track.id, clean, editNotes.trim())
                        editingTrack = null
                    }
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTrack = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun WaypointCard(
    waypoint: Waypoint,
    userLat: Double,
    userLon: Double,
    useMetric: Boolean,
    onNavigate: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val category = waypoint.parsedCategory()
    val dist = GeoMath.distanceMeters(userLat, userLon, waypoint.latitude, waypoint.longitude)
    val brng = GeoMath.bearingDegrees(userLat, userLon, waypoint.latitude, waypoint.longitude)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("waypoint_card_${waypoint.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = categoryIcon(category),
                            contentDescription = category.label,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(waypoint.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${category.label}  •  ${GeoMath.formatElevation(waypoint.elevationMeters, useMetric)}",
                            style = TelemetrySmallStyle,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = GeoMath.formatDistance(dist, useMetric),
                        style = TelemetryMediumStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${brng.roundToInt()}°T ${GeoMath.cardinalDirection(brng)}",
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = GeoMath.formatDD(waypoint.latitude, waypoint.longitude),
                style = TelemetrySmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (waypoint.notes.isNotBlank()) {
                Text(
                    text = waypoint.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onNavigate,
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Navigate")
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit waypoint")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete waypoint",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackCard(
    track: RecordedTrack,
    useMetric: Boolean,
    onInspect: () -> Unit,
    onShowOnMap: () -> Unit,
    onBacktrack: () -> Unit
) {
    val pts = remember(track.id, track.points.size) { track.parsedPoints() }
    val dateLabel = remember(track.createdAt) {
        val date = (track.createdAt ?: Timestamp.now()).toDate()
        SimpleDateFormat("MMM d, yyyy  •  HH:mm", Locale.US).format(date)
    }

    Surface(
        onClick = onInspect,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("track_card_${track.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.name, style = MaterialTheme.typography.titleMedium)
                    Text(dateLabel, style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = GeoMath.formatDuration(track.durationMillis),
                    style = TelemetryMediumStyle,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("DIST", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(GeoMath.formatDistance(track.distanceMeters, useMetric), style = TelemetryMediumStyle)
                }
                Column {
                    Text("GAIN", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "+${GeoMath.formatElevation(track.elevationGainMeters, useMetric)}",
                        style = TelemetryMediumStyle,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Column {
                    Text("MAX ELEV", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(GeoMath.formatElevation(track.maxElevationMeters, useMetric), style = TelemetryMediumStyle)
                }
            }

            if (pts.size >= 2) {
                ElevationProfileChart(
                    points = pts,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onShowOnMap,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Show Map")
                }
                Button(
                    onClick = onBacktrack,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backtrack")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackDetailSheet(
    track: RecordedTrack,
    useMetric: Boolean,
    onShowOnMap: () -> Unit,
    onBacktrack: () -> Unit,
    onExportGpx: () -> Unit,
    onBearingSheet: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val pts = remember(track.id) { track.parsedPoints() }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(track.name, style = MaterialTheme.typography.headlineSmall)
            if (track.notes.isNotBlank()) {
                Text(
                    track.notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("DISTANCE", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(GeoMath.formatDistance(track.distanceMeters, useMetric), style = TelemetryMediumStyle)
                        }
                        Column {
                            Text("GAIN / LOSS", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "+${GeoMath.formatElevation(track.elevationGainMeters, useMetric)} / -${GeoMath.formatElevation(track.elevationLossMeters, useMetric)}",
                                style = TelemetryMediumStyle,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("MIN / MAX ALT", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${GeoMath.formatElevation(track.minElevationMeters, useMetric)} – ${GeoMath.formatElevation(track.maxElevationMeters, useMetric)}",
                                style = TelemetrySmallStyle
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("BREADCRUMBS", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${pts.size} points", style = TelemetrySmallStyle)
                        }
                    }
                }
            }

            if (pts.size >= 2) {
                Text("Elevation Profile", style = MaterialTheme.typography.titleSmall)
                ElevationProfileChart(
                    points = pts,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onShowOnMap, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Map")
                }
                Button(onClick = onBacktrack, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backtrack")
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onBearingSheet,
                    enabled = pts.size >= 2,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("track_bearing_sheet_button")
                ) {
                    Icon(Icons.Rounded.ListAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bearing Sheet")
                }
                OutlinedButton(
                    onClick = onExportGpx,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export GPX")
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Rename track", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit Info")
                }
                OutlinedButton(onClick = onDelete, modifier = Modifier.height(48.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete track",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ElevationProfileChart(
    points: List<TrackPoint>,
    modifier: Modifier = Modifier
) {
    val strokeColor = MaterialTheme.colorScheme.secondary
    val fillTop = strokeColor.copy(alpha = 0.35f)
    val fillBottom = strokeColor.copy(alpha = 0.02f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 6.dp, vertical = 8.dp)
    ) {
        if (points.size < 2) return@Canvas
        val minEle = points.minOf { it.ele }
        val maxEle = points.maxOf { it.ele }
        val span = (maxEle - minEle).coerceAtLeast(10.0)

        // Subtle horizontal elevation reference lines
        for (i in 0..2) {
            val y = size.height * (i / 2f)
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }

        val linePath = Path()
        val fillPath = Path()
        points.forEachIndexed { idx, pt ->
            val x = (idx.toFloat() / (points.lastIndex).coerceAtLeast(1)) * size.width
            val norm = ((pt.ele - minEle) / span).toFloat().coerceIn(0f, 1f)
            val y = size.height * (1f - norm)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(colors = listOf(fillTop, fillBottom))
        )
        drawPath(
            path = linePath,
            color = strokeColor,
            style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun EmptyLogbookState(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_tracks),
            contentDescription = "Topographic map and compass illustration",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .height(170.dp)
                .clip(MaterialTheme.shapes.large)
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(18.dp))
        Button(onClick = onAction, modifier = Modifier.height(48.dp)) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun LoadingStateBox() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ErrorStateBox(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
}

private fun categoryIcon(category: WaypointCategory): ImageVector = when (category) {
    WaypointCategory.CAMP -> Icons.Rounded.Cabin
    WaypointCategory.WATER -> Icons.Rounded.WaterDrop
    WaypointCategory.SUMMIT -> Icons.Rounded.Landscape
    WaypointCategory.PASS -> Icons.Rounded.Terrain
    WaypointCategory.HAZARD -> Icons.Rounded.Warning
    WaypointCategory.TRAILHEAD -> Icons.Rounded.DirectionsWalk
    WaypointCategory.SHELTER -> Icons.Rounded.Cabin
    WaypointCategory.LANDMARK -> Icons.Rounded.Flag
}
