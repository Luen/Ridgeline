package space.wanderstories.ridgeline.ui.map

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import space.wanderstories.ridgeline.data.MapLayerType
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.data.Waypoint
import space.wanderstories.ridgeline.data.WaypointCategory
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.domain.TileKey
import space.wanderstories.ridgeline.domain.TopoTileManager
import space.wanderstories.ridgeline.sensors.CompassTelemetry
import space.wanderstories.ridgeline.sensors.LocationTelemetry
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TILE_SIZE_PX = 256.0

@Composable
fun TopoMapCanvas(
    tileManager: TopoTileManager,
    mapLayer: MapLayerType,
    darkTheme: Boolean,
    showGrid: Boolean,
    showRangeRings: Boolean,
    useMetric: Boolean,
    useTrueNorth: Boolean,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    courseUpMode: Boolean,
    followGps: Boolean,
    location: LocationTelemetry,
    compass: CompassTelemetry,
    waypoints: List<Waypoint>,
    activeTargetWaypoint: Waypoint?,
    lockedBearingDeg: Double?,
    bearingOriginLat: Double?,
    bearingOriginLon: Double?,
    liveRecordingPoints: List<TrackPoint>,
    displayedTrackPoints: List<TrackPoint>,
    backtrackPoints: List<TrackPoint>,
    isBacktrackActive: Boolean,
    isPlanningRoute: Boolean = false,
    plannedRoutePoints: List<TrackPoint> = emptyList(),
    onPanTo: (Double, Double) -> Unit,
    onZoomChange: (Double) -> Unit,
    onLongPressCoordinate: (Double, Double) -> Unit,
    onTapCoordinate: (Double, Double) -> Unit = { _, _ -> },
    onWaypointTapped: (Waypoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val loadedTiles = remember { mutableStateMapOf<String, ImageBitmap>() }
    var tileTrigger by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val latestLat by rememberUpdatedState(centerLat)
    val latestLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestWaypoints by rememberUpdatedState(waypoints)
    val latestCourseUp by rememberUpdatedState(courseUpMode)
    val latestPlanningRoute by rememberUpdatedState(isPlanningRoute)
    val latestOnTapCoordinate by rememberUpdatedState(onTapCoordinate)
    val headingDeg = if (useTrueNorth) compass.trueAzimuthDeg else compass.magneticAzimuthDeg
    val latestHeading by rememberUpdatedState(headingDeg)

    val intZoom = floor(zoom).toInt().coerceIn(5, 17)
    val scaleFactor = 2.0.pow(zoom - intZoom)
    val renderedTileSize = TILE_SIZE_PX * scaleFactor

    // Determine visible tile keys and prefetch asynchronously
    val visibleKeys = remember(mapLayer, intZoom, centerLat, centerLon, canvasSize) {
        if (mapLayer == MapLayerType.OFFLINE_CONTOUR || canvasSize.width == 0 || canvasSize.height == 0) {
            emptyList()
        } else {
            val centerTileX = GeoMath.lonToTileX(centerLon, intZoom.toDouble())
            val centerTileY = GeoMath.latToTileY(centerLat, intZoom.toDouble())
            val halfTilesX = ceil((canvasSize.width / 2.0) / renderedTileSize).toInt() + 1
            val halfTilesY = ceil((canvasSize.height / 2.0) / renderedTileSize).toInt() + 1
            val maxIndex = (2.0.pow(intZoom).toInt() - 1).coerceAtLeast(0)
            buildList {
                for (tx in (floor(centerTileX).toInt() - halfTilesX)..(floor(centerTileX).toInt() + halfTilesX)) {
                    if (tx !in 0..maxIndex) continue
                    for (ty in (floor(centerTileY).toInt() - halfTilesY)..(floor(centerTileY).toInt() + halfTilesY)) {
                        if (ty !in 0..maxIndex) continue
                        add(TileKey(mapLayer, intZoom, tx, ty))
                    }
                }
            }
        }
    }

    LaunchedEffect(visibleKeys) {
        visibleKeys.forEach { key ->
            if (!loadedTiles.containsKey(key.cacheKey)) {
                tileManager.getFromMemory(key)?.let {
                    loadedTiles[key.cacheKey] = it
                    tileTrigger++
                } ?: launch {
                    val bmp = tileManager.loadTile(key)
                    if (bmp != null) {
                        loadedTiles[key.cacheKey] = bmp
                        tileTrigger++
                    }
                }
            }
        }
    }

    val bgColor = if (darkTheme) Color(0xFF0F1815) else Color(0xFFEDE8DC)
    val contourColor = if (darkTheme) Color(0xFF233930) else Color(0xFFC5B9A0)
    val contourAccentColor = if (darkTheme) Color(0xFF2E4D40) else Color(0xFFA99B7F)
    val gridColor = if (darkTheme) Color(0x384ADEB5) else Color(0x3312211A)
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val labelBgColor = if (darkTheme) Color(0xD90E1512) else Color(0xE6FAF7F0)
    val labelTextColor = if (darkTheme) Color(0xFFEDF2EC) else Color(0xFF12211A)

    fun screenToLatLon(offset: Offset, width: Int, height: Int): Pair<Double, Double> {
        var dx = (offset.x - width / 2.0)
        var dy = (offset.y - height / 2.0)
        if (latestCourseUp) {
            val rad = Math.toRadians(latestHeading.toDouble())
            val rx = dx * cos(rad) - dy * sin(rad)
            val ry = dx * sin(rad) + dy * cos(rad)
            dx = rx
            dy = ry
        }
        val z = latestZoom
        val centerWorldX = GeoMath.lonToTileX(latestLon, z) * TILE_SIZE_PX
        val centerWorldY = GeoMath.latToTileY(latestLat, z) * TILE_SIZE_PX
        val targetLon = GeoMath.tileXToLon((centerWorldX + dx) / TILE_SIZE_PX, z)
        val targetLat = GeoMath.tileYToLat((centerWorldY + dy) / TILE_SIZE_PX, z)
        return Pair(targetLat, targetLon)
    }

    fun latLonToScreen(lat: Double, lon: Double, width: Float, height: Float, z: Double, cLat: Double, cLon: Double): Offset {
        val centerWorldX = GeoMath.lonToTileX(cLon, z) * TILE_SIZE_PX
        val centerWorldY = GeoMath.latToTileY(cLat, z) * TILE_SIZE_PX
        val ptWorldX = GeoMath.lonToTileX(lon, z) * TILE_SIZE_PX
        val ptWorldY = GeoMath.latToTileY(lat, z) * TILE_SIZE_PX
        return Offset(
            x = (width / 2f + (ptWorldX - centerWorldX)).toFloat(),
            y = (height / 2f + (ptWorldY - centerWorldY)).toFloat()
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    val curZ = latestZoom
                    val newZ = if (zoomChange != 1f && zoomChange > 0f) {
                        (curZ + ln(zoomChange.toDouble()) / ln(2.0)).coerceIn(5.0, 17.0)
                    } else curZ
                    if (zoomChange != 1f) {
                        onZoomChange(newZ)
                    }
                    if (pan != Offset.Zero) {
                        var px = pan.x.toDouble()
                        var py = pan.y.toDouble()
                        if (latestCourseUp) {
                            val rad = Math.toRadians(latestHeading.toDouble())
                            val rx = px * cos(rad) - py * sin(rad)
                            val ry = px * sin(rad) + py * cos(rad)
                            px = rx
                            py = ry
                        }
                        val centerWorldX = GeoMath.lonToTileX(latestLon, newZ) * TILE_SIZE_PX
                        val centerWorldY = GeoMath.latToTileY(latestLat, newZ) * TILE_SIZE_PX
                        val newLon = GeoMath.tileXToLon((centerWorldX - px) / TILE_SIZE_PX, newZ)
                        val newLat = GeoMath.tileYToLat((centerWorldY - py) / TILE_SIZE_PX, newZ)
                        onPanTo(newLat, newLon)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = { offset ->
                        if (canvasSize.width > 0 && canvasSize.height > 0) {
                            val (lat, lon) = screenToLatLon(offset, canvasSize.width, canvasSize.height)
                            onLongPressCoordinate(lat, lon)
                        }
                    },
                    onTap = { offset ->
                        if (canvasSize.width > 0 && canvasSize.height > 0) {
                            if (latestPlanningRoute) {
                                val (lat, lon) = screenToLatLon(offset, canvasSize.width, canvasSize.height)
                                latestOnTapCoordinate(lat, lon)
                                return@detectTapGestures
                            }
                            val w = canvasSize.width.toFloat()
                            val h = canvasSize.height.toFloat()
                            val hit = latestWaypoints.minByOrNull { wp ->
                                var pt = latLonToScreen(wp.latitude, wp.longitude, w, h, latestZoom, latestLat, latestLon)
                                if (latestCourseUp) {
                                    val rad = Math.toRadians(-latestHeading.toDouble())
                                    val dx = pt.x - w / 2f
                                    val dy = pt.y - h / 2f
                                    pt = Offset(
                                        x = (w / 2f + dx * cos(rad) - dy * sin(rad)).toFloat(),
                                        y = (h / 2f + dx * sin(rad) + dy * cos(rad)).toFloat()
                                    )
                                }
                                (pt - offset).getDistance()
                            }
                            if (hit != null) {
                                var pt = latLonToScreen(hit.latitude, hit.longitude, w, h, latestZoom, latestLat, latestLon)
                                if (latestCourseUp) {
                                    val rad = Math.toRadians(-latestHeading.toDouble())
                                    val dx = pt.x - w / 2f
                                    val dy = pt.y - h / 2f
                                    pt = Offset(
                                        x = (w / 2f + dx * cos(rad) - dy * sin(rad)).toFloat(),
                                        y = (h / 2f + dx * sin(rad) + dy * cos(rad)).toFloat()
                                    )
                                }
                                if ((pt - offset).getDistance() < 64f) {
                                    onWaypointTapped(hit)
                                }
                            }
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read trigger so Canvas redraws as tiles stream in
            val _redraw = tileTrigger
            val w = size.width
            val h = size.height
            val rotationAngle = if (courseUpMode) -headingDeg else 0f

            // 1. Procedural offline contour terrain backdrop (always rendered as base & offline fallback)
            drawProceduralContours(
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                contourColor = contourColor,
                accentColor = contourAccentColor
            )

            rotate(degrees = rotationAngle, pivot = Offset(w / 2f, h / 2f)) {
                // 2. Slippy topographic map tiles
                if (mapLayer != MapLayerType.OFFLINE_CONTOUR) {
                    val centerTileX = GeoMath.lonToTileX(centerLon, intZoom.toDouble())
                    val centerTileY = GeoMath.latToTileY(centerLat, intZoom.toDouble())
                    visibleKeys.forEach { key ->
                        val bmp = loadedTiles[key.cacheKey]
                        if (bmp != null) {
                            val left = (w / 2.0 + (key.x - centerTileX) * renderedTileSize).roundToInt()
                            val top = (h / 2.0 + (key.y - centerTileY) * renderedTileSize).roundToInt()
                            val tilePx = ceil(renderedTileSize).toInt() + 1
                            drawImage(
                                image = bmp,
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize(tilePx, tilePx),
                                alpha = if (darkTheme) 0.80f else 0.96f
                            )
                        }
                    }
                    // Subtle dark tint veil in Field Dark mode so orange/mint vectors pop cleanly
                    if (darkTheme) {
                        drawRect(color = Color(0x3D0B1410))
                    }
                }

                // 3. Coordinate / UTM grid overlay
                if (showGrid) {
                    drawCoordGrid(w, h, gridColor)
                }

                val gpsOffset = latLonToScreen(location.latitude, location.longitude, w, h, zoom, centerLat, centerLon)
                val metersPerPx = GeoMath.metersPerPixel(centerLat, zoom).coerceAtLeast(0.05)

                // 4. Tactical Distance Range Rings centered on live GPS position
                if (showRangeRings) {
                    val ringRadiiMeters = when {
                        zoom >= 15.0 -> listOf(100.0, 250.0, 500.0)
                        zoom >= 13.0 -> listOf(250.0, 500.0, 1000.0)
                        zoom >= 11.0 -> listOf(1000.0, 2500.0, 5000.0)
                        else -> listOf(5000.0, 15000.0, 30000.0)
                    }
                    val ringPaint = Paint().apply {
                        color = labelTextColor.copy(alpha = 0.72f).toArgb()
                        textSize = 24f
                        isAntiAlias = true
                        typeface = Typeface.MONOSPACE
                    }
                    ringRadiiMeters.forEach { radiusM ->
                        val radiusPx = (radiusM / metersPerPx).toFloat()
                        if (radiusPx in 28f..(maxOf(w, h) * 0.9f)) {
                            drawCircle(
                                color = secondaryColor.copy(alpha = 0.32f),
                                radius = radiusPx,
                                center = gpsOffset,
                                style = Stroke(
                                    width = 1.6f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                                )
                            )
                            val tag = GeoMath.formatDistance(radiusM, useMetric)
                            drawContext.canvas.nativeCanvas.drawText(
                                tag,
                                gpsOffset.x + 8f,
                                gpsOffset.y - radiusPx + 24f,
                                ringPaint
                            )
                        }
                    }
                }

                // 5. Saved track overlay polyline
                if (displayedTrackPoints.size >= 2) {
                    drawTrackPolyline(
                        points = displayedTrackPoints,
                        color = secondaryColor,
                        strokeWidth = 6f,
                        dashed = false,
                        projector = { lat, lon -> latLonToScreen(lat, lon, w, h, zoom, centerLat, centerLon) }
                    )
                }

                // 6. Live breadcrumb GPS recording trail
                if (liveRecordingPoints.size >= 2) {
                    drawTrackPolyline(
                        points = liveRecordingPoints,
                        color = primaryColor,
                        strokeWidth = 7.5f,
                        dashed = false,
                        projector = { lat, lon -> latLonToScreen(lat, lon, w, h, zoom, centerLat, centerLon) }
                    )
                    // Start node
                    val startPt = liveRecordingPoints.first()
                    val startOff = latLonToScreen(startPt.lat, startPt.lon, w, h, zoom, centerLat, centerLon)
                    drawCircle(color = Color.White, radius = 9f, center = startOff)
                    drawCircle(color = secondaryColor, radius = 6f, center = startOff)
                }

                // 7. Backtrack return polyline
                if (isBacktrackActive && backtrackPoints.size >= 2) {
                    drawTrackPolyline(
                        points = backtrackPoints,
                        color = tertiaryColor,
                        strokeWidth = 8f,
                        dashed = true,
                        projector = { lat, lon -> latLonToScreen(lat, lon, w, h, zoom, centerLat, centerLon) }
                    )
                    val returnTarget = backtrackPoints.last()
                    val endOff = latLonToScreen(returnTarget.lat, returnTarget.lon, w, h, zoom, centerLat, centerLon)
                    drawCircle(color = tertiaryColor.copy(alpha = 0.25f), radius = 22f, center = endOff)
                    drawCircle(color = tertiaryColor, radius = 9f, center = endOff)
                }

                // 7b. Interactive Planned Route Polyline, Leg Labels & Numbered Nodes
                if (plannedRoutePoints.isNotEmpty()) {
                    val plannerColor = Color(0xFF38BDF8)
                    if (plannedRoutePoints.size >= 2) {
                        drawTrackPolyline(
                            points = plannedRoutePoints,
                            color = plannerColor,
                            strokeWidth = 7f,
                            dashed = false,
                            projector = { lat, lon -> latLonToScreen(lat, lon, w, h, zoom, centerLat, centerLon) }
                        )

                        val legPaint = Paint().apply {
                            color = labelTextColor.toArgb()
                            textSize = 22f
                            isAntiAlias = true
                            typeface = Typeface.MONOSPACE
                        }
                        for (i in 0 until plannedRoutePoints.lastIndex) {
                            val a = plannedRoutePoints[i]
                            val b = plannedRoutePoints[i + 1]
                            val offA = latLonToScreen(a.lat, a.lon, w, h, zoom, centerLat, centerLon)
                            val offB = latLonToScreen(b.lat, b.lon, w, h, zoom, centerLat, centerLon)
                            if ((offB - offA).getDistance() >= 90f) {
                                val mid = Offset((offA.x + offB.x) / 2f, (offA.y + offB.y) / 2f)
                                val legDist = GeoMath.distanceMeters(a.lat, a.lon, b.lat, b.lon)
                                val legBrng = GeoMath.bearingDegrees(a.lat, a.lon, b.lat, b.lon)
                                val legText = "${GeoMath.formatDistance(legDist, useMetric)} • ${legBrng.roundToInt()}°T"
                                val tw = legPaint.measureText(legText)
                                drawRoundRect(
                                    color = labelBgColor,
                                    topLeft = Offset(mid.x - tw / 2f - 8f, mid.y - 16f),
                                    size = Size(tw + 16f, 30f),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                                )
                                drawContext.canvas.nativeCanvas.drawText(
                                    legText,
                                    mid.x - tw / 2f,
                                    mid.y + 6f,
                                    legPaint
                                )
                            }
                        }
                    }

                    val nodePaint = Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = 22f
                        textAlign = Paint.Align.CENTER
                        isAntiAlias = true
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    plannedRoutePoints.forEachIndexed { idx, pt ->
                        val off = latLonToScreen(pt.lat, pt.lon, w, h, zoom, centerLat, centerLon)
                        drawCircle(color = Color.Black.copy(alpha = 0.5f), radius = 17f, center = off)
                        drawCircle(color = Color.White, radius = 15f, center = off)
                        drawCircle(color = plannerColor, radius = 12f, center = off)
                        drawContext.canvas.nativeCanvas.drawText(
                            (idx + 1).toString(),
                            off.x,
                            off.y + 7.5f,
                            nodePaint
                        )
                    }
                }

                // 8. Sight-n-Go Locked Bearing Ray
                if (lockedBearingDeg != null) {
                    val oLat = bearingOriginLat ?: location.latitude
                    val oLon = bearingOriginLon ?: location.longitude
                    val originOff = latLonToScreen(oLat, oLon, w, h, zoom, centerLat, centerLon)
                    val (endLat, endLon) = GeoMath.destinationPoint(oLat, oLon, lockedBearingDeg, 25000.0)
                    val endOff = latLonToScreen(endLat, endLon, w, h, zoom, centerLat, centerLon)
                    drawLine(
                        color = primaryColor.copy(alpha = 0.9f),
                        start = originOff,
                        end = endOff,
                        strokeWidth = 4.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 12f))
                    )
                }

                // 9. Go-To Active Waypoint Vector
                if (activeTargetWaypoint != null) {
                    val targetOff = latLonToScreen(
                        activeTargetWaypoint.latitude,
                        activeTargetWaypoint.longitude,
                        w,
                        h,
                        zoom,
                        centerLat,
                        centerLon
                    )
                    drawLine(
                        color = secondaryColor,
                        start = gpsOffset,
                        end = targetOff,
                        strokeWidth = 4.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                    )
                }

                // 10. Waypoint pins + crisp labels
                val textPaint = Paint().apply {
                    color = labelTextColor.toArgb()
                    textSize = 26f
                    isAntiAlias = true
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                waypoints.forEach { wp ->
                    val pt = latLonToScreen(wp.latitude, wp.longitude, w, h, zoom, centerLat, centerLon)
                    if (pt.x in -80f..(w + 80f) && pt.y in -80f..(h + 80f)) {
                        val isTarget = activeTargetWaypoint?.id == wp.id
                        val pinColor = waypointPinColor(wp.parsedCategory(), primaryColor, secondaryColor, tertiaryColor, errorColor)
                        if (isTarget) {
                            drawCircle(
                                color = secondaryColor.copy(alpha = 0.28f),
                                radius = 26f,
                                center = pt
                            )
                        }
                        drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = 14f, center = pt + Offset(0f, 3f))
                        drawCircle(color = Color.White, radius = 13f, center = pt)
                        drawCircle(color = pinColor, radius = 9.5f, center = pt)

                        val label = wp.name.take(18)
                        val textWidth = textPaint.measureText(label)
                        val pillLeft = pt.x - textWidth / 2f - 10f
                        val pillTop = pt.y + 18f
                        drawRoundRect(
                            color = labelBgColor,
                            topLeft = Offset(pillLeft, pillTop),
                            size = Size(textWidth + 20f, 34f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f)
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            label,
                            pt.x - textWidth / 2f,
                            pillTop + 25f,
                            textPaint
                        )
                    }
                }

                // 11. Live GPS Position Puck & Compass Heading Cone
                if (location.accuracyMeters > 0f) {
                    val accPx = (location.accuracyMeters / metersPerPx).toFloat().coerceIn(18f, 120f)
                    drawCircle(
                        color = secondaryColor.copy(alpha = 0.14f),
                        radius = accPx,
                        center = gpsOffset
                    )
                    drawCircle(
                        color = secondaryColor.copy(alpha = 0.35f),
                        radius = accPx,
                        center = gpsOffset,
                        style = Stroke(width = 1.5f)
                    )
                }

                // Heading vision cone
                val coneRadius = 74f
                val startSweep = headingDeg - 90f - 28f
                drawArc(
                    color = primaryColor.copy(alpha = 0.32f),
                    startAngle = startSweep,
                    sweepAngle = 56f,
                    useCenter = true,
                    topLeft = Offset(gpsOffset.x - coneRadius, gpsOffset.y - coneRadius),
                    size = Size(coneRadius * 2, coneRadius * 2)
                )

                // User GPS beacon dot
                drawCircle(color = Color.Black.copy(alpha = 0.4f), radius = 16f, center = gpsOffset)
                drawCircle(color = Color.White, radius = 13f, center = gpsOffset)
                drawCircle(
                    color = if (location.hasGpsFix) primaryColor else tertiaryColor,
                    radius = 8.5f,
                    center = gpsOffset
                )
            }

            // 12. Center crosshair reticle when panned away from GPS
            if (!followGps) {
                val cx = w / 2f
                val cy = h / 2f
                val crossColor = primaryColor.copy(alpha = 0.85f)
                drawLine(crossColor, Offset(cx - 22f, cy), Offset(cx - 7f, cy), strokeWidth = 2.5f)
                drawLine(crossColor, Offset(cx + 7f, cy), Offset(cx + 22f, cy), strokeWidth = 2.5f)
                drawLine(crossColor, Offset(cx, cy - 22f), Offset(cx, cy - 7f), strokeWidth = 2.5f)
                drawLine(crossColor, Offset(cx, cy + 7f), Offset(cx, cy + 22f), strokeWidth = 2.5f)
                drawCircle(crossColor, radius = 3.5f, center = Offset(cx, cy))
            }
        }
    }
}

private fun waypointPinColor(
    category: WaypointCategory,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    error: Color
): Color = when (category) {
    WaypointCategory.WATER -> Color(0xFF38BDF8)
    WaypointCategory.CAMP -> secondary
    WaypointCategory.SUMMIT -> primary
    WaypointCategory.PASS -> tertiary
    WaypointCategory.HAZARD -> error
    WaypointCategory.TRAILHEAD -> Color(0xFFA78BFA)
    WaypointCategory.SHELTER -> Color(0xFF34D399)
    WaypointCategory.LANDMARK -> primary
}

private fun DrawScope.drawTrackPolyline(
    points: List<TrackPoint>,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean,
    projector: (Double, Double) -> Offset
) {
    val path = Path()
    points.forEachIndexed { index, pt ->
        val off = projector(pt.lat, pt.lon)
        if (index == 0) path.moveTo(off.x, off.y) else path.lineTo(off.x, off.y)
    }
    // Outer dark casing for crisp legibility over bright topo tiles
    drawPath(
        path = path,
        color = Color.Black.copy(alpha = 0.5f),
        style = Stroke(
            width = strokeWidth + 4f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(18f, 12f)) else null
        )
    )
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidth,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(18f, 12f)) else null
        )
    )
}

private fun DrawScope.drawCoordGrid(w: Float, h: Float, gridColor: Color) {
    val spacing = 140f
    var x = spacing
    while (x < w) {
        drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        x += spacing
    }
    var y = spacing
    while (y < h) {
        drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        y += spacing
    }
}

private fun DrawScope.drawProceduralContours(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    contourColor: Color,
    accentColor: Color
) {
    val w = size.width
    val h = size.height
    val phaseX = (centerLon * 12.0 * (zoom / 12.0))
    val phaseY = (centerLat * 12.0 * (zoom / 12.0))
    val bands = 14
    for (i in 0..bands) {
        val baseY = (h / bands) * i
        val path = Path()
        val steps = 28
        for (s in 0..steps) {
            val px = (w / steps) * s
            val nx = (s.toDouble() / steps) * 2.0 * PI + phaseX
            val ny = (i.toDouble() / bands) * PI + phaseY
            val wave = (sin(nx * 1.4 + ny) * 26.0 + cos(nx * 0.7 - ny * 1.6) * 18.0).toFloat()
            val py = baseY + wave
            if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        val isIndexContour = i % 4 == 0
        drawPath(
            path = path,
            color = if (isIndexContour) accentColor else contourColor,
            style = Stroke(width = if (isIndexContour) 2.2f else 1.2f)
        )
    }
}
