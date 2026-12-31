package space.wanderstories.ridgeline.ui.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import space.wanderstories.ridgeline.data.AppSettings
import space.wanderstories.ridgeline.data.MapLayerType
import space.wanderstories.ridgeline.data.WaypointCategory
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.OfflineCacheProgress
import space.wanderstories.ridgeline.ui.RecordingSessionState
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DropWaypointDialog(
    initialLat: Double,
    initialLon: Double,
    initialElevationMeters: Double,
    initialName: String = "",
    initialCategory: WaypointCategory = WaypointCategory.LANDMARK,
    initialNotes: String = "",
    titleText: String = "Drop Waypoint",
    confirmLabel: String = "Save Waypoint",
    onDismiss: () -> Unit,
    onConfirm: (name: String, category: WaypointCategory, lat: Double, lon: Double, ele: Double, notes: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var category by remember { mutableStateOf(initialCategory) }
    var latText by remember { mutableStateOf(String.format(Locale.US, "%.5f", initialLat)) }
    var lonText by remember { mutableStateOf(String.format(Locale.US, "%.5f", initialLon)) }
    var eleText by remember { mutableStateOf(String.format(Locale.US, "%.0f", initialElevationMeters)) }
    var notes by remember { mutableStateOf(initialNotes) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = titleText, style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Waypoint Name") },
                    placeholder = { Text("e.g., Granite Saddle Camp") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("waypoint_name_input")
                )

                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WaypointCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = latText,
                        onValueChange = { latText = it },
                        label = { Text("Lat") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = lonText,
                        onValueChange = { lonText = it },
                        label = { Text("Lon") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = eleText,
                    onValueChange = { eleText = it },
                    label = { Text("Elevation (m)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 500) notes = it },
                    label = { Text("Field Notes (optional)") },
                    placeholder = { Text("Water reliability, wind exposure, route cues...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = latText.trim().toDoubleOrNull()
                    val lon = lonText.trim().toDoubleOrNull()
                    val ele = eleText.trim().toDoubleOrNull() ?: 0.0
                    when {
                        name.isBlank() -> errorText = "Enter a name for this waypoint."
                        lat == null || lat !in -90.0..90.0 -> errorText = "Latitude must be between -90 and 90."
                        lon == null || lon !in -180.0..180.0 -> errorText = "Longitude must be between -180 and 180."
                        else -> {
                            onConfirm(name.trim(), category, lat, lon, ele.coerceIn(-500.0, 9000.0), notes.trim())
                        }
                    }
                },
                modifier = Modifier.testTag("confirm_waypoint_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun SaveTrackDialog(
    recording: RecordingSessionState,
    useMetric: Boolean,
    isLocalOnly: Boolean,
    onDismiss: () -> Unit,
    onDiscard: () -> Unit,
    onSave: (name: String, notes: String) -> Unit
) {
    var name by remember { mutableStateOf("Off-Track Ridge Route") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Recorded Track", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("DISTANCE", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(GeoMath.formatDistance(recording.distanceMeters, useMetric), style = TelemetryMediumStyle)
                        }
                        Column {
                            Text("GAIN", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("+${GeoMath.formatElevation(recording.elevationGainMeters, useMetric)}", style = TelemetryMediumStyle)
                        }
                        Column {
                            Text("TIME", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(GeoMath.formatDuration(recording.elapsedMillis), style = TelemetryMediumStyle)
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 100) name = it },
                    label = { Text("Track Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_track_name_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 500) notes = it },
                    label = { Text("Conditions & Field Notes") },
                    placeholder = { Text("Snowline, bushwhack density, creek crossings...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim().ifBlank { "Backcountry Track" }, notes.trim()) },
                modifier = Modifier.testTag("save_track_confirm_button")
            ) {
                Text(if (isLocalOnly) "Save" else "Save & Sync")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDiscard,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Discard")
                }
                TextButton(onClick = onDismiss) {
                    Text("Resume")
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapLayersSheet(
    settings: AppSettings,
    cacheProgress: OfflineCacheProgress,
    onSelectLayer: (MapLayerType) -> Unit,
    onToggleGrid: (Boolean) -> Unit,
    onToggleRings: (Boolean) -> Unit,
    onDownloadOfflineRegion: () -> Unit,
    onStopOfflineDownload: () -> Unit,
    onClearOfflineCache: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Topographic Map Layers", style = MaterialTheme.typography.headlineSmall)
            }

            MapLayerType.entries.forEach { layer ->
                val selected = settings.mapLayer == layer
                Surface(
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectLayer(layer) }
                        .testTag("layer_${layer.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(layer.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                layer.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Selected layer",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Coordinate Grid Overlay", style = MaterialTheme.typography.titleSmall)
                    Text("Reference grid lines over topo tiles", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = settings.showGridOverlay, onCheckedChange = onToggleGrid)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Distance Range Rings", style = MaterialTheme.typography.titleSmall)
                    Text("Concentric distance markers around GPS", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = settings.showRangeRings, onCheckedChange = onToggleRings)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Offline Backcountry Cache", style = MaterialTheme.typography.titleMedium)
                    val mb = cacheProgress.cachedBytes / (1024.0 * 1024.0)
                    Text(
                        text = String.format(
                            Locale.US,
                            "%d tiles cached locally (%.2f MB)",
                            cacheProgress.cachedTileCount,
                            mb
                        ),
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    if (settings.mapLayer == MapLayerType.OSM_STANDARD) {
                        Text(
                            "OpenStreetMap does not allow offline downloads. Choose another layer to save an area.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (settings.mapLayer.allowsOfflineDownload && !cacheProgress.isDownloading) {
                        Text(
                            "Saves the area on screen, including closer zoom levels. Large areas are saved in less detail.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (cacheProgress.isDownloading) {
                        val frac = if (cacheProgress.totalTiles > 0) {
                            cacheProgress.completedTiles.toFloat() / cacheProgress.totalTiles.toFloat()
                        } else 0f
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Downloading ${cacheProgress.completedTiles} / ${cacheProgress.totalTiles} tiles...",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = if (cacheProgress.isDownloading) onStopOfflineDownload else onDownloadOfflineRegion,
                            enabled = cacheProgress.isDownloading || settings.mapLayer.allowsOfflineDownload,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_offline_area_button")
                        ) {
                            if (cacheProgress.isDownloading) {
                                Text("Stop")
                            } else {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Cache Area")
                            }
                        }
                        OutlinedButton(
                            onClick = onClearOfflineCache,
                            enabled = !cacheProgress.isDownloading && cacheProgress.cachedTileCount > 0
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear cache", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapPointActionSheet(
    targetLat: Double,
    targetLon: Double,
    fromLat: Double,
    fromLon: Double,
    useMetric: Boolean,
    onDropWaypoint: () -> Unit,
    onLockBearing: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    val dist = GeoMath.distanceMeters(fromLat, fromLon, targetLat, targetLon)
    val brng = GeoMath.bearingDegrees(fromLat, fromLon, targetLat, targetLon)
    val utm = GeoMath.toUtm(targetLat, targetLon).format()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Selected Terrain Point", style = MaterialTheme.typography.headlineSmall)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(GeoMath.formatDD(targetLat, targetLon), style = TelemetryMediumStyle)
                    Text("UTM: $utm", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.secondary)
                    Text(
                        "From GPS: ${GeoMath.formatDistance(dist, useMetric)}  •  ${brng.toInt()}°T (${GeoMath.cardinalDirection(brng)})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onDropWaypoint,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sheet_drop_waypoint_button")
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Drop Pin")
                }
                OutlinedButton(
                    onClick = { onLockBearing(brng) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sheet_lock_bearing_button")
                ) {
                    Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Lock Bearing")
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
