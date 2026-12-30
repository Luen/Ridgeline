package space.wanderstories.ridgeline.ui.compass

import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.SensorManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.RidgelineViewModel
import space.wanderstories.ridgeline.ui.theme.TelemetryLargeStyle
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import space.wanderstories.ridgeline.ui.tools.ProjectWaypointDialog
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CompassScreen(
    viewModel: RidgelineViewModel,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val compass by viewModel.compass.collectAsStateWithLifecycle()
    val overlay by viewModel.navOverlay.collectAsStateWithLifecycle()

    var showProjectDialog by remember { mutableStateOf(false) }

    val headingDeg = if (settings.useTrueNorth) compass.trueAzimuthDeg else compass.magneticAzimuthDeg
    val headingDouble = headingDeg.toDouble()
    val northLabel = if (settings.useTrueNorth) "TRUE NORTH" else "MAGNETIC NORTH"
    val declSign = if (location.declinationDeg >= 0) "E" else "W"
    val declText = String.format(Locale.US, "%.1f° %s", abs(location.declinationDeg), declSign)

    val solar = remember(location.latitude, location.longitude) {
        GeoMath.computeSolarInfo(location.latitude, location.longitude)
    }

    val waypointBearing: Double? = overlay.activeTargetWaypoint?.let { wp ->
        val trueB = GeoMath.bearingDegrees(location.latitude, location.longitude, wp.latitude, wp.longitude)
        if (settings.useTrueNorth) trueB else GeoMath.normalizeDegrees(trueB - location.declinationDeg)
    }

    val lockedDisplayBearing: Double? = overlay.lockedBearingDeg?.let { trueB ->
        if (settings.useTrueNorth) trueB else GeoMath.normalizeDegrees(trueB - location.declinationDeg)
    }

    val accuracyLabel = when (compass.accuracyLevel) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "HIGH CAL"
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "MED CAL"
        else -> "WAVE FIGURE-8"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row: Title + North Reference Toggle + Calibration badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Expedition Compass", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "WMM Declination $declText  •  $accuracyLabel",
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Surface(
                    onClick = { viewModel.setUseTrueNorth(!settings.useTrueNorth) },
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .testTag("toggle_north_reference_button")
                ) {
                    Text(
                        text = if (settings.useTrueNorth) "TRUE N" else "MAG N",
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }

            // Giant Tabular Heading Readout
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${headingDeg.roundToInt().toString().padStart(3, '0')}°",
                        style = TelemetryLargeStyle.copy(fontSize = 48.sp),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = GeoMath.cardinalDirection(headingDouble),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Text(
                    text = northLabel,
                    style = TelemetrySmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Custom Precision Baseplate Compass Dial
            BaseplateCompassDial(
                headingDeg = headingDeg,
                lockedBearingDeg = lockedDisplayBearing?.toFloat(),
                waypointBearingDeg = waypointBearing?.toFloat(),
                solarAzimuthDeg = if (solar.isDaylight) solar.solarAzimuthDeg.toFloat() else null,
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .widthIn(max = 340.dp)
                    .aspectRatio(1f)
            )

            // Sight-n-Go Bearing Lock Controls & Steering Feedback
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (lockedDisplayBearing != null) {
                        val diff = GeoMath.shortestAngleDiff(headingDouble, lockedDisplayBearing)
                        val backBearing = GeoMath.reciprocalBearing(lockedDisplayBearing)
                        val steerText = when {
                            abs(diff) < 4.0 -> "ON BEARING"
                            diff > 0 -> "TURN ${abs(diff).roundToInt()}° RIGHT"
                            else -> "TURN ${abs(diff).roundToInt()}° LEFT"
                        }
                        val onTrack = abs(diff) < 5.0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("SIGHT-N-GO LOCKED", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "${lockedDisplayBearing.roundToInt()}°  (Back: ${backBearing.roundToInt()}°)",
                                    style = TelemetryMediumStyle
                                )
                            }
                            Surface(
                                color = if (onTrack) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    text = steerText,
                                    style = TelemetrySmallStyle,
                                    color = if (onTrack) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.lockBearing((overlay.lockedBearingDeg ?: 0.0) - 5.0) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("-5°")
                            }
                            OutlinedButton(
                                onClick = { viewModel.lockBearing((overlay.lockedBearingDeg ?: 0.0) + 5.0) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("+5°")
                            }
                            Button(
                                onClick = { viewModel.clearBearingLock() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("clear_bearing_lock_button")
                            ) {
                                Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Unlock")
                            }
                        }
                    } else {
                        Button(
                            onClick = { viewModel.lockBearing(compass.trueAzimuthDeg.toDouble()) },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("lock_current_bearing_button")
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Lock Current Bearing (Sight-n-Go)", style = MaterialTheme.typography.titleSmall)
                        }
                    }

                    OutlinedButton(
                        onClick = { showProjectDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("compass_project_waypoint_button")
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Project Waypoint Along Bearing")
                    }

                    // Active Go-To Waypoint Row on Compass
                    overlay.activeTargetWaypoint?.let { wp ->
                        val dist = GeoMath.distanceMeters(location.latitude, location.longitude, wp.latitude, wp.longitude)
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("ACTIVE WAYPOINT", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.secondary)
                                    Text(
                                        "${wp.name}  •  ${GeoMath.formatDistance(dist, settings.useMetricUnits)} @ ${waypointBearing?.roundToInt() ?: 0}°",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                OutlinedButton(onClick = { viewModel.clearActiveWaypoint() }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear waypoint", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Alpine Slope Clinometer & Avalanche Terrain Angle Card
            SlopeClinometerCard(
                slopeDeg = compass.slopeAngleDeg,
                pitchDeg = compass.pitchDeg,
                solarAzimuthDeg = solar.solarAzimuthDeg,
                isDaylight = solar.isDaylight
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showProjectDialog) {
        val defaultBearing = lockedDisplayBearing ?: headingDouble
        ProjectWaypointDialog(
            originLat = location.latitude,
            originLon = location.longitude,
            declinationDeg = location.declinationDeg.toDouble(),
            initialBearingDeg = defaultBearing,
            defaultTrueNorth = settings.useTrueNorth,
            useMetric = settings.useMetricUnits,
            onDismiss = { showProjectDialog = false },
            onProject = { name, cat, bearing, isTrue, distM, notes ->
                showProjectDialog = false
                viewModel.projectAndAddWaypoint(name, cat, bearing, isTrue, distM, notes)
            }
        )
    }
}

private val Int.sp get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

@Composable
private fun BaseplateCompassDial(
    headingDeg: Float,
    lockedBearingDeg: Float?,
    waypointBearingDeg: Float?,
    solarAzimuthDeg: Float?,
    modifier: Modifier = Modifier
) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
    val ringBorder = MaterialTheme.colorScheme.outline
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val cardinalColor = MaterialTheme.colorScheme.onSurface
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f - 12f
            val center = Offset(size.width / 2f, size.height / 2f)

            // Outer bezel disc
            drawCircle(color = surfaceColor, radius = radius, center = center)
            drawCircle(color = ringBorder, radius = radius, center = center, style = Stroke(width = 3f))
            drawCircle(
                color = ringBorder.copy(alpha = 0.4f),
                radius = radius * 0.72f,
                center = center,
                style = Stroke(width = 1.5f)
            )

            // Fixed top Lubber Line (direction of travel arrow)
            drawLine(
                color = primaryColor,
                start = Offset(center.x, center.y - radius - 10f),
                end = Offset(center.x, center.y - radius + 24f),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )

            // Rotating Compass Rose (-headingDeg so North stays pointing toward actual North)
            rotate(degrees = -headingDeg, pivot = center) {
                // Degree ticks
                for (deg in 0 until 360 step 5) {
                    val isMajor = deg % 30 == 0
                    val isMid = deg % 15 == 0
                    val tickLen = when {
                        isMajor -> 22f
                        isMid -> 14f
                        else -> 8f
                    }
                    val angleRad = Math.toRadians((deg - 90).toDouble())
                    val outer = Offset(
                        x = center.x + (radius - 6f) * cos(angleRad).toFloat(),
                        y = center.y + (radius - 6f) * sin(angleRad).toFloat()
                    )
                    val inner = Offset(
                        x = center.x + (radius - 6f - tickLen) * cos(angleRad).toFloat(),
                        y = center.y + (radius - 6f - tickLen) * sin(angleRad).toFloat()
                    )
                    drawLine(
                        color = if (deg == 0) primaryColor else if (isMajor) cardinalColor else tickColor.copy(alpha = 0.55f),
                        start = inner,
                        end = outer,
                        strokeWidth = if (deg == 0) 5f else if (isMajor) 2.8f else 1.4f,
                        cap = StrokeCap.Round
                    )
                }

                // Cardinal & degree labels
                val cardinalPaint = Paint().apply {
                    textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textSize = radius * 0.145f
                }
                val degreePaint = Paint().apply {
                    textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                    typeface = Typeface.MONOSPACE
                    textSize = radius * 0.085f
                    color = tickColor.toArgb()
                }
                val cardinals = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
                cardinals.forEach { (deg, label) ->
                    val rad = Math.toRadians((deg - 90).toDouble())
                    val r = radius * 0.60f
                    val tx = center.x + r * cos(rad).toFloat()
                    val ty = center.y + r * sin(rad).toFloat() + cardinalPaint.textSize * 0.35f
                    cardinalPaint.color = if (deg == 0) primaryColor.toArgb() else cardinalColor.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(label, tx, ty, cardinalPaint)
                }

                listOf(30, 60, 120, 150, 210, 240, 300, 330).forEach { deg ->
                    val rad = Math.toRadians((deg - 90).toDouble())
                    val r = radius * 0.78f
                    val tx = center.x + r * cos(rad).toFloat()
                    val ty = center.y + r * sin(rad).toFloat() + degreePaint.textSize * 0.35f
                    drawContext.canvas.nativeCanvas.drawText(deg.toString(), tx, ty, degreePaint)
                }

                // Solar Azimuth dot on outer rim
                if (solarAzimuthDeg != null) {
                    val sRad = Math.toRadians((solarAzimuthDeg - 90f).toDouble())
                    val sx = center.x + (radius - 16f) * cos(sRad).toFloat()
                    val sy = center.y + (radius - 16f) * sin(sRad).toFloat()
                    drawCircle(color = tertiaryColor.copy(alpha = 0.28f), radius = 15f, center = Offset(sx, sy))
                    drawCircle(color = tertiaryColor, radius = 8f, center = Offset(sx, sy))
                }

                // Locked Bearing Sight-n-Go vector & Reciprocal Back-Bearing line
                if (lockedBearingDeg != null) {
                    val bRad = Math.toRadians((lockedBearingDeg - 90f).toDouble())
                    val bx = center.x + (radius - 12f) * cos(bRad).toFloat()
                    val by = center.y + (radius - 12f) * sin(bRad).toFloat()
                    val backX = center.x - (radius * 0.52f) * cos(bRad).toFloat()
                    val backY = center.y - (radius * 0.52f) * sin(bRad).toFloat()

                    drawLine(
                        color = primaryColor.copy(alpha = 0.45f),
                        start = center,
                        end = Offset(backX, backY),
                        strokeWidth = 3f
                    )
                    drawLine(
                        color = primaryColor,
                        start = center,
                        end = Offset(bx, by),
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = primaryColor, radius = 10f, center = Offset(bx, by))
                }

                // Active Waypoint Directional Pointer (Glacier Mint)
                if (waypointBearingDeg != null) {
                    val wRad = Math.toRadians((waypointBearingDeg - 90f).toDouble())
                    val tip = Offset(
                        x = center.x + (radius * 0.88f) * cos(wRad).toFloat(),
                        y = center.y + (radius * 0.88f) * sin(wRad).toFloat()
                    )
                    val leftWing = Offset(
                        x = center.x + (radius * 0.72f) * cos(wRad - 0.12).toFloat(),
                        y = center.y + (radius * 0.72f) * sin(wRad - 0.12).toFloat()
                    )
                    val rightWing = Offset(
                        x = center.x + (radius * 0.72f) * cos(wRad + 0.12).toFloat(),
                        y = center.y + (radius * 0.72f) * sin(wRad + 0.12).toFloat()
                    )
                    val arrow = Path().apply {
                        moveTo(tip.x, tip.y)
                        lineTo(leftWing.x, leftWing.y)
                        lineTo(rightWing.x, rightWing.y)
                        close()
                    }
                    drawPath(arrow, color = secondaryColor)
                }

                // Classic North/South Magnetic Needle
                val northTip = Offset(center.x, center.y - radius * 0.44f)
                val southTip = Offset(center.x, center.y + radius * 0.44f)
                val leftBase = Offset(center.x - 13f, center.y)
                val rightBase = Offset(center.x + 13f, center.y)

                val northNeedle = Path().apply {
                    moveTo(northTip.x, northTip.y)
                    lineTo(leftBase.x, leftBase.y)
                    lineTo(rightBase.x, rightBase.y)
                    close()
                }
                val southNeedle = Path().apply {
                    moveTo(southTip.x, southTip.y)
                    lineTo(leftBase.x, leftBase.y)
                    lineTo(rightBase.x, rightBase.y)
                    close()
                }
                drawPath(northNeedle, color = primaryColor)
                drawPath(southNeedle, color = tickColor.copy(alpha = 0.65f))
                drawCircle(color = surfaceColor, radius = 9f, center = center)
                drawCircle(color = cardinalColor, radius = 4f, center = center)
            }
        }
    }
}

@Composable
private fun SlopeClinometerCard(
    slopeDeg: Float,
    pitchDeg: Float,
    solarAzimuthDeg: Double,
    isDaylight: Boolean
) {
    val isAvalancheZone = slopeDeg in 28f..48f
    val zoneColor = when {
        isAvalancheZone -> MaterialTheme.colorScheme.error
        slopeDeg >= 20f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    val zoneLabel = when {
        isAvalancheZone -> "30°–45° AVALANCHE SLAB ZONE"
        slopeDeg > 48f -> "STEEP SCRAMBLE / CLIFF"
        slopeDeg >= 20f -> "MODERATE GRADE"
        else -> "LOW ANGLE TERRAIN"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, if (isAvalancheZone) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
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
                    Icon(
                        imageVector = if (isAvalancheZone) Icons.Rounded.Warning else Icons.Rounded.Terrain,
                        contentDescription = null,
                        tint = zoneColor
                    )
                    Column {
                        Text("Slope Clinometer", style = MaterialTheme.typography.titleMedium)
                        Text(zoneLabel, style = TelemetrySmallStyle, color = zoneColor)
                    }
                }
                Text(
                    text = "${slopeDeg.roundToInt()}°",
                    style = TelemetryLargeStyle,
                    color = zoneColor
                )
            }

            // Visual slope angle bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((slopeDeg / 60f).coerceIn(0.03f, 1f))
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(zoneColor)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Pitch: ${pitchDeg.roundToInt()}° (sight along phone edge)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isDaylight) "Sun ${solarAzimuthDeg.roundToInt()}°" else "Below horizon",
                        style = TelemetrySmallStyle,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }
    }
}
