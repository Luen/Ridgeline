package space.wanderstories.ridgeline.domain

import android.util.Xml
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.data.WaypointCategory
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ParsedGpxWaypoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double,
    val notes: String,
    val category: WaypointCategory = WaypointCategory.LANDMARK
)

data class ParsedGpxTrack(
    val name: String,
    val notes: String,
    val points: List<TrackPoint>,
    val distanceMeters: Double,
    val elevationGainMeters: Double,
    val elevationLossMeters: Double,
    val minElevationMeters: Double,
    val maxElevationMeters: Double,
    val durationMillis: Long
)

data class ParsedGpxBundle(
    val tracks: List<ParsedGpxTrack>,
    val waypoints: List<ParsedGpxWaypoint>
)

object GpxParser {

    fun parse(inputStream: InputStream, fallbackTrackName: String = "Imported GPX Route"): ParsedGpxBundle {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, null)

        val tracks = mutableListOf<ParsedGpxTrack>()
        val waypoints = mutableListOf<ParsedGpxWaypoint>()

        var inWpt = false
        var inTrk = false
        var inRte = false
        var inPoint = false

        var curWptLat = 0.0
        var curWptLon = 0.0
        var curWptEle = 0.0
        var curWptName = ""
        var curWptDesc = ""

        var curTrackName = ""
        var curTrackDesc = ""
        val curTrackPoints = mutableListOf<TrackPoint>()

        var curPtLat = 0.0
        var curPtLon = 0.0
        var curPtEle = 0.0
        var curPtTime = 0L

        var currentTag: String? = null
        val textBuffer = StringBuilder()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase(Locale.US) ?: ""
                    currentTag = tag
                    textBuffer.setLength(0)

                    when (tag) {
                        "wpt" -> {
                            inWpt = true
                            curWptLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            curWptLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            curWptEle = 0.0
                            curWptName = ""
                            curWptDesc = ""
                        }
                        "trk" -> {
                            inTrk = true
                            curTrackName = ""
                            curTrackDesc = ""
                            curTrackPoints.clear()
                        }
                        "rte" -> {
                            inRte = true
                            curTrackName = ""
                            curTrackDesc = ""
                            curTrackPoints.clear()
                        }
                        "trkpt", "rtept" -> {
                            inPoint = true
                            curPtLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                            curPtLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                            curPtEle = 0.0
                            curPtTime = 0L
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    textBuffer.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase(Locale.US) ?: ""
                    val text = textBuffer.toString().trim()

                    when {
                        inWpt && tag == "name" -> curWptName = text
                        inWpt && (tag == "desc" || tag == "cmt") && curWptDesc.isBlank() -> curWptDesc = text
                        inWpt && tag == "ele" -> curWptEle = text.toDoubleOrNull() ?: 0.0
                        inWpt && tag == "wpt" -> {
                            if (curWptLat in -90.0..90.0 && curWptLon in -180.0..180.0) {
                                waypoints.add(
                                    ParsedGpxWaypoint(
                                        name = curWptName.ifBlank { "Waypoint ${waypoints.size + 1}" }.take(80),
                                        latitude = curWptLat,
                                        longitude = curWptLon,
                                        elevationMeters = curWptEle.coerceIn(-500.0, 9000.0),
                                        notes = curWptDesc.take(500),
                                        category = inferCategory(curWptName, curWptDesc)
                                    )
                                )
                            }
                            inWpt = false
                        }

                        inPoint && tag == "ele" -> curPtEle = text.toDoubleOrNull() ?: 0.0
                        inPoint && tag == "time" -> curPtTime = parseIsoTime(text)
                        inPoint && (tag == "trkpt" || tag == "rtept") -> {
                            if (curPtLat in -90.0..90.0 && curPtLon in -180.0..180.0) {
                                curTrackPoints.add(
                                    TrackPoint(
                                        lat = curPtLat,
                                        lon = curPtLon,
                                        ele = curPtEle.coerceIn(-500.0, 9000.0),
                                        timestampMs = curPtTime
                                    )
                                )
                            }
                            inPoint = false
                        }

                        (inTrk || inRte) && !inPoint && tag == "name" && curTrackName.isBlank() -> {
                            curTrackName = text
                        }
                        (inTrk || inRte) && !inPoint && (tag == "desc" || tag == "cmt") && curTrackDesc.isBlank() -> {
                            curTrackDesc = text
                        }
                        tag == "trk" && inTrk -> {
                            if (curTrackPoints.isNotEmpty()) {
                                tracks.add(
                                    buildParsedTrack(
                                        name = curTrackName.ifBlank { fallbackTrackName },
                                        notes = curTrackDesc,
                                        points = curTrackPoints.toList()
                                    )
                                )
                            }
                            inTrk = false
                        }
                        tag == "rte" && inRte -> {
                            if (curTrackPoints.isNotEmpty()) {
                                tracks.add(
                                    buildParsedTrack(
                                        name = curTrackName.ifBlank { fallbackTrackName },
                                        notes = curTrackDesc,
                                        points = curTrackPoints.toList()
                                    )
                                )
                            }
                            inRte = false
                        }
                    }
                    currentTag = null
                }
            }
            eventType = parser.next()
        }

        return ParsedGpxBundle(tracks = tracks, waypoints = waypoints)
    }

    fun buildParsedTrack(name: String, notes: String, points: List<TrackPoint>): ParsedGpxTrack {
        var totalDist = 0.0
        var gain = 0.0
        var loss = 0.0
        var minEle = points.firstOrNull()?.ele ?: 0.0
        var maxEle = minEle

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            totalDist += GeoMath.distanceMeters(prev.lat, prev.lon, curr.lat, curr.lon)
            val dEle = curr.ele - prev.ele
            if (dEle > 2.0) gain += dEle else if (dEle < -2.0) loss += -dEle
            if (curr.ele < minEle) minEle = curr.ele
            if (curr.ele > maxEle) maxEle = curr.ele
        }

        val firstT = points.firstOrNull { it.timestampMs > 0L }?.timestampMs ?: 0L
        val lastT = points.lastOrNull { it.timestampMs > 0L }?.timestampMs ?: 0L
        val duration = if (firstT > 0L && lastT > firstT) (lastT - firstT) else 0L

        return ParsedGpxTrack(
            name = name.take(100),
            notes = notes.take(500),
            points = points,
            distanceMeters = totalDist,
            elevationGainMeters = gain,
            elevationLossMeters = loss,
            minElevationMeters = minEle,
            maxElevationMeters = maxEle,
            durationMillis = duration
        )
    }

    private fun inferCategory(name: String, desc: String): WaypointCategory {
        val combined = "$name $desc".lowercase(Locale.US)
        return when {
            combined.contains("water") || combined.contains("spring") || combined.contains("creek") || combined.contains("lake") -> WaypointCategory.WATER
            combined.contains("camp") || combined.contains("bivy") || combined.contains("tent") -> WaypointCategory.CAMP
            combined.contains("summit") || combined.contains("peak") || combined.contains("mt ") -> WaypointCategory.SUMMIT
            combined.contains("pass") || combined.contains("saddle") || combined.contains("col") || combined.contains("ridge") -> WaypointCategory.PASS
            combined.contains("hazard") || combined.contains("avy") || combined.contains("cliff") || combined.contains("danger") -> WaypointCategory.HAZARD
            combined.contains("hut") || combined.contains("shelter") || combined.contains("cabin") -> WaypointCategory.SHELTER
            combined.contains("trailhead") || combined.contains("parking") || combined.contains("th ") -> WaypointCategory.TRAILHEAD
            else -> WaypointCategory.LANDMARK
        }
    }

    private fun parseIsoTime(raw: String): Long {
        if (raw.isBlank()) return 0L
        val formats = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(raw)?.time
            }.getOrNull()?.let { return it }
        }
        return 0L
    }
}
