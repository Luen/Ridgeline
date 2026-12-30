package space.wanderstories.ridgeline.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import space.wanderstories.ridgeline.data.Waypoint
import space.wanderstories.ridgeline.data.WaypointCategory
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectWaypointDialog(
    originLat: Double,
    originLon: Double,
    declinationDeg: Double,
    initialBearingDeg: Double,
    defaultTrueNorth: Boolean,
    useMetric: Boolean,
    onDismiss: () -> Unit,
    onProject: (
        name: String,
        category: WaypointCategory,
        bearingDeg: Double,
        isTrueNorth: Boolean,
        distanceMeters: Double,
        notes: String
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var bearingText by remember { mutableStateOf(initialBearingDeg.roundToInt().toString()) }
    var distanceText by remember { mutableStateOf(if (useMetric) "500" else "1500") }
    var useLargeUnit by remember { mutableStateOf(false) } // km/mi vs m/ft
    var isTrueNorth by remember { mutableStateOf(defaultTrueNorth) }
    var selectedCategory by remember { mutableStateOf(WaypointCategory.LANDMARK) }
    var notes by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val parsedBearing = bearingText.toDoubleOrNull()
    val parsedDistRaw = distanceText.toDoubleOrNull()
    val distanceMeters: Double? = parsedDistRaw?.takeIf { it > 0.0 }?.let { raw ->
        when {
            useMetric && useLargeUnit -> raw * 1000.0
            useMetric && !useLargeUnit -> raw
            !useMetric && useLargeUnit -> raw * 1609.344
            else -> raw / 3.28084
        }
    }

    val previewCoords: Pair<Double, Double>? = remember(originLat, originLon, parsedBearing, distanceMeters, isTrueNorth, declinationDeg) {
        if (parsedBearing == null || distanceMeters == null || distanceMeters <= 0.0) null
        else {
            val trueB = if (isTrueNorth) {
                GeoMath.normalizeDegrees(parsedBearing)
            } else {
                GeoMath.normalizeDegrees(parsedBearing + declinationDeg)
            }
            GeoMath.destinationPoint(originLat, originLon, trueB, distanceMeters.coerceAtMost(250_000.0))
        }
    }

    val unitLabel = when {
        useMetric && useLargeUnit -> "km"
        useMetric && !useLargeUnit -> "m"
        !useMetric && useLargeUnit -> "mi"
        else -> "ft"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Project Waypoint", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Calculate a target coordinate from your current position using a compass bearing and distance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) { name = it; errorMsg = null } },
                    label = { Text("Waypoint Name") },
                    placeholder = { Text("e.g., East Ridge Saddle") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_wp_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bearingText,
                        onValueChange = { bearingText = it; errorMsg = null },
                        label = { Text("Bearing (°)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("project_wp_bearing_input")
                    )
                    OutlinedTextField(
                        value = distanceText,
                        onValueChange = { distanceText = it; errorMsg = null },
                        label = { Text("Dist ($unitLabel)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("project_wp_distance_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isTrueNorth,
                        onClick = { isTrueNorth = true },
                        label = { Text("True N") }
                    )
                    FilterChip(
                        selected = !isTrueNorth,
                        onClick = { isTrueNorth = false },
                        label = { Text("Mag N") }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    FilterChip(
                        selected = !useLargeUnit,
                        onClick = { useLargeUnit = false },
                        label = { Text(if (useMetric) "m" else "ft") }
                    )
                    FilterChip(
                        selected = useLargeUnit,
                        onClick = { useLargeUnit = true },
                        label = { Text(if (useMetric) "km" else "mi") }
                    )
                }

                if (previewCoords != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("PROJECTED TARGET", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.secondary)
                            Text(
                                GeoMath.formatDD(previewCoords.first, previewCoords.second),
                                style = TelemetrySmallStyle
                            )
                            Text(
                                GeoMath.toUtm(previewCoords.first, previewCoords.second).format(),
                                style = TelemetrySmallStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WaypointCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 400) notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val b = parsedBearing
                    val d = distanceMeters
                    when {
                        b == null -> errorMsg = "Enter a valid bearing in degrees."
                        d == null || d <= 0.0 -> errorMsg = "Enter a positive distance."
                        else -> onProject(
                            name.trim().ifBlank { "Projected ${b.roundToInt()}°" },
                            selectedCategory,
                            b,
                            isTrueNorth,
                            d,
                            notes.trim()
                        )
                    }
                },
                modifier = Modifier.testTag("confirm_project_wp_button")
            ) {
                Text("Save Pin")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ResectionTriangulationCard(
    waypoints: List<Waypoint>,
    defaultLat: Double,
    defaultLon: Double,
    declinationDeg: Double,
    defaultTrueNorth: Boolean,
    onShowOnMap: (lat: Double, lon: Double) -> Unit,
    onPinFix: (lat: Double, lon: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    var lat1Text by remember { mutableStateOf(String.format(Locale.US, "%.5f", defaultLat + 0.015)) }
    var lon1Text by remember { mutableStateOf(String.format(Locale.US, "%.5f", defaultLon - 0.012)) }
    var bearing1Text by remember { mutableStateOf("320") }

    var lat2Text by remember { mutableStateOf(String.format(Locale.US, "%.5f", defaultLat + 0.014)) }
    var lon2Text by remember { mutableStateOf(String.format(Locale.US, "%.5f", defaultLon + 0.016)) }
    var bearing2Text by remember { mutableStateOf("45") }

    var useTrueNorth by remember { mutableStateOf(defaultTrueNorth) }

    val intersectionResult: Pair<Double, Double>? = remember(
        lat1Text, lon1Text, bearing1Text, lat2Text, lon2Text, bearing2Text, useTrueNorth, declinationDeg
    ) {
        val lat1 = lat1Text.toDoubleOrNull() ?: return@remember null
        val lon1 = lon1Text.toDoubleOrNull() ?: return@remember null
        val b1Raw = bearing1Text.toDoubleOrNull() ?: return@remember null
        val lat2 = lat2Text.toDoubleOrNull() ?: return@remember null
        val lon2 = lon2Text.toDoubleOrNull() ?: return@remember null
        val b2Raw = bearing2Text.toDoubleOrNull() ?: return@remember null

        if (lat1 !in -89.0..89.0 || lat2 !in -89.0..89.0 || lon1 !in -180.0..180.0 || lon2 !in -180.0..180.0) {
            return@remember null
        }

        // Convert user's sighted bearing TO each landmark into True North back-bearing FROM each landmark
        val trueTo1 = if (useTrueNorth) GeoMath.normalizeDegrees(b1Raw) else GeoMath.normalizeDegrees(b1Raw + declinationDeg)
        val trueTo2 = if (useTrueNorth) GeoMath.normalizeDegrees(b2Raw) else GeoMath.normalizeDegrees(b2Raw + declinationDeg)
        val backFrom1 = GeoMath.reciprocalBearing(trueTo1)
        val backFrom2 = GeoMath.reciprocalBearing(trueTo2)

        GeoMath.intersectBearings(lat1, lon1, backFrom1, lat2, lon2, backFrom2)
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("resection_triangulation_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                    Icon(Icons.Rounded.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("2-Landmark Resection", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Triangulate position from compass sightings",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = useTrueNorth,
                    onClick = { useTrueNorth = true },
                    label = { Text("True N Sightings") }
                )
                FilterChip(
                    selected = !useTrueNorth,
                    onClick = { useTrueNorth = false },
                    label = { Text("Mag N Sightings") }
                )
            }

            // Landmark 1
            Text("LANDMARK 1", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.secondary)
            if (waypoints.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    waypoints.take(6).forEach { wp ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                lat1Text = String.format(Locale.US, "%.5f", wp.latitude)
                                lon1Text = String.format(Locale.US, "%.5f", wp.longitude)
                            },
                            label = { Text(wp.name.take(14)) }
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = lat1Text,
                    onValueChange = { lat1Text = it },
                    label = { Text("Lat 1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.1f)
                )
                OutlinedTextField(
                    value = lon1Text,
                    onValueChange = { lon1Text = it },
                    label = { Text("Lon 1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.1f)
                )
                OutlinedTextField(
                    value = bearing1Text,
                    onValueChange = { bearing1Text = it },
                    label = { Text("Brng°") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(0.8f)
                )
            }

            // Landmark 2
            Text("LANDMARK 2", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.secondary)
            if (waypoints.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    waypoints.take(6).forEach { wp ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                lat2Text = String.format(Locale.US, "%.5f", wp.latitude)
                                lon2Text = String.format(Locale.US, "%.5f", wp.longitude)
                            },
                            label = { Text(wp.name.take(14)) }
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = lat2Text,
                    onValueChange = { lat2Text = it },
                    label = { Text("Lat 2") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.1f)
                )
                OutlinedTextField(
                    value = lon2Text,
                    onValueChange = { lon2Text = it },
                    label = { Text("Lon 2") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.1f)
                )
                OutlinedTextField(
                    value = bearing2Text,
                    onValueChange = { bearing2Text = it },
                    label = { Text("Brng°") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(0.8f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (intersectionResult != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text("TRIANGULATED POSITION FIX", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.secondary)
                        }
                        Text(
                            text = GeoMath.formatDD(intersectionResult.first, intersectionResult.second),
                            style = TelemetryMediumStyle
                        )
                        Text(
                            text = GeoMath.toUtm(intersectionResult.first, intersectionResult.second).format(),
                            style = TelemetrySmallStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onShowOnMap(intersectionResult.first, intersectionResult.second) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("resection_show_map_button")
                    ) {
                        Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Show Map")
                    }
                    Button(
                        onClick = { onPinFix(intersectionResult.first, intersectionResult.second) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("resection_pin_fix_button")
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pin Fix")
                    }
                }
            } else {
                Text(
                    text = "Sightlines do not intersect cleanly — choose two landmarks separated by 30°–150°.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
