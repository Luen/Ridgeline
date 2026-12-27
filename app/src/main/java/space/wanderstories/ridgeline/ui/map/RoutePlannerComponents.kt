package space.wanderstories.ridgeline.ui.map

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import space.wanderstories.ridgeline.data.TerrainFactor
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun RoutePlannerHudCard(
    points: List<TrackPoint>,
    useMetric: Boolean,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onShowBearingSheet: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalDistanceMeters = remember(points) {
        var total = 0.0
        for (i in 1 until points.size) {
            total += GeoMath.distanceMeters(
                points[i - 1].lat,
                points[i - 1].lon,
                points[i].lat,
                points[i].lon
            )
        }
        total
    }
    val estMinutes = remember(totalDistanceMeters) {
        GeoMath.estimateHikingMinutes(
            distanceKm = totalDistanceMeters / 1000.0,
            elevationGainM = 0.0,
            elevationLossM = 0.0,
            terrain = TerrainFactor.OFF_TRACK_OPEN
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("route_planner_hud_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Route,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "ROUTE PLANNER",
                            style = TelemetrySmallStyle,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = if (points.isEmpty()) "Tap map to place start point"
                            else "${points.size} pts  •  ${GeoMath.formatDistance(totalDistanceMeters, useMetric)}  •  ~${estMinutes / 60}h ${estMinutes % 60}m",
                            style = TelemetryMediumStyle,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_route_planner_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Exit route planner")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onUndo,
                    enabled = points.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("route_planner_undo_button")
                ) {
                    Icon(Icons.Rounded.Undo, contentDescription = "Undo point", modifier = Modifier.size(18.dp))
                }
                OutlinedButton(
                    onClick = onClear,
                    enabled = points.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("route_planner_clear_button")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear route", modifier = Modifier.size(18.dp))
                }
                OutlinedButton(
                    onClick = onShowBearingSheet,
                    enabled = points.size >= 2,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("route_planner_sheet_button")
                ) {
                    Icon(Icons.Rounded.ListAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Legs")
                }
                Button(
                    onClick = onSave,
                    enabled = points.size >= 2,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("route_planner_save_button")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save")
                }
            }
        }
    }
}

@Composable
fun SavePlannedRouteDialog(
    points: List<TrackPoint>,
    useMetric: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, notes: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    val totalMeters = remember(points) {
        var total = 0.0
        for (i in 1 until points.size) {
            total += GeoMath.distanceMeters(points[i - 1].lat, points[i - 1].lon, points[i].lat, points[i].lon)
        }
        total
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Planned Route", style = MaterialTheme.typography.headlineSmall) },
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
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("LEGS", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${(points.size - 1).coerceAtLeast(0)}", style = TelemetryMediumStyle)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("TOTAL DISTANCE", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                GeoMath.formatDistance(totalMeters, useMetric),
                                style = TelemetryMediumStyle,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 100) { name = it; showError = false } },
                    label = { Text("Route Name") },
                    placeholder = { Text("e.g., North Col Traverse") },
                    singleLine = true,
                    isError = showError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("planned_route_name_input")
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 500) notes = it },
                    label = { Text("Route Notes (optional)") },
                    placeholder = { Text("Crux gullies, bailout bearing, water notes...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = name.trim()
                    if (clean.isEmpty()) {
                        showError = true
                    } else {
                        onConfirm(clean, notes.trim())
                    }
                },
                modifier = Modifier.testTag("confirm_save_planned_route_button")
            ) {
                Text("Save Route")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun BearingSheetDialog(
    routeName: String,
    points: List<TrackPoint>,
    declinationDeg: Double,
    useMetric: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val legs = remember(points, declinationDeg) {
        GeoMath.computeRouteLegs(points, declinationDeg)
    }
    val declSign = if (declinationDeg >= 0) "E" else "W"
    val declLabel = String.format(Locale.US, "%.1f° %s", abs(declinationDeg), declSign)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Route Bearing Sheet", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "$routeName  •  Decl $declLabel",
                    style = TelemetrySmallStyle,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (legs.isEmpty()) {
                    Text(
                        text = "Need at least 2 distinct points to generate compass legs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("LEG", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.7f))
                        Text("TRUE / MAG", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.4f))
                        Text("DIST", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text("CUMUL", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    legs.forEach { leg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "L${leg.index}",
                                style = TelemetrySmallStyle,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(0.7f)
                            )
                            Text(
                                text = "${leg.trueBearingDeg.roundToInt().toString().padStart(3, '0')}°T / ${leg.magneticBearingDeg.roundToInt().toString().padStart(3, '0')}°M",
                                style = TelemetrySmallStyle,
                                modifier = Modifier.weight(1.4f)
                            )
                            Text(
                                text = GeoMath.formatDistance(leg.distanceMeters, useMetric),
                                style = TelemetrySmallStyle,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = GeoMath.formatDistance(leg.cumulativeMeters, useMetric),
                                style = TelemetrySmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sheetText = GeoMath.formatBearingSheet(routeName, legs, useMetric, declinationDeg)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Bearing Sheet: $routeName")
                        putExtra(Intent.EXTRA_TEXT, sheetText)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share Bearing Sheet"))
                },
                enabled = legs.isNotEmpty(),
                modifier = Modifier.testTag("share_bearing_sheet_button")
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
