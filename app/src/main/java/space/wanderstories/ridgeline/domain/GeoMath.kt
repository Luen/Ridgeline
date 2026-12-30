package space.wanderstories.ridgeline.domain

import space.wanderstories.ridgeline.data.RecordedTrack
import space.wanderstories.ridgeline.data.TerrainFactor
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.data.Waypoint
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

object GeoMath {
    private const val EARTH_RADIUS_M = 6371000.0
    private const val WGS84_A = 6378137.0
    private const val WGS84_E2 = 0.00669437999014

    fun normalizeDegrees(deg: Double): Double {
        val mod = deg % 360.0
        return if (mod < 0.0) mod + 360.0 else mod
    }

    fun shortestAngleDiff(fromDeg: Double, toDeg: Double): Double {
        var diff = (toDeg - fromDeg + 540.0) % 360.0 - 180.0
        if (diff < -180.0) diff += 360.0
        return diff
    }

    fun reciprocalBearing(bearingDeg: Double): Double = normalizeDegrees(bearingDeg + 180.0)

    /**
     * Haversine great-circle distance in meters.
     */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    /**
     * Initial forward azimuth in degrees (0..360 True North).
     */
    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        return normalizeDegrees(Math.toDegrees(atan2(y, x)))
    }

    /**
     * Dead-reckoning destination point given start coordinates, bearing (deg), and distance (m).
     */
    fun destinationPoint(
        lat: Double,
        lon: Double,
        bearingDeg: Double,
        distanceM: Double
    ): Pair<Double, Double> {
        val angDist = distanceM / EARTH_RADIUS_M
        val brng = Math.toRadians(bearingDeg)
        val lat1 = Math.toRadians(lat)
        val lon1 = Math.toRadians(lon)
        val lat2 = asin(sin(lat1) * cos(angDist) + cos(lat1) * sin(angDist) * cos(brng))
        val lon2 = lon1 + atan2(
            sin(brng) * sin(angDist) * cos(lat1),
            cos(angDist) - sin(lat1) * sin(lat2)
        )
        return Pair(
            Math.toDegrees(lat2).coerceIn(-89.9999, 89.9999),
            ((Math.toDegrees(lon2) + 540.0) % 360.0) - 180.0
        )
    }

    /**
     * Signed Cross-Track Error (XTE) in meters from a reference bearing line starting at (originLat, originLon).
     * Positive = right of course, Negative = left of course.
     */
    fun crossTrackErrorMeters(
        originLat: Double,
        originLon: Double,
        courseBearingDeg: Double,
        currentLat: Double,
        currentLon: Double
    ): Double {
        val d13 = distanceMeters(originLat, originLon, currentLat, currentLon) / EARTH_RADIUS_M
        val theta13 = Math.toRadians(bearingDegrees(originLat, originLon, currentLat, currentLon))
        val theta12 = Math.toRadians(courseBearingDeg)
        return asin((sin(d13) * sin(theta13 - theta12)).coerceIn(-1.0, 1.0)) * EARTH_RADIUS_M
    }

    /**
     * Spherical intersection of two paths starting at (lat1, lon1) along brng1Deg and
     * (lat2, lon2) along brng2Deg. Used for backcountry 2-landmark compass resection
     * (pass reciprocal back-bearings from landmarks to find your own location).
     * Returns null if bearings are nearly parallel or diverge.
     */
    fun intersectBearings(
        lat1: Double,
        lon1: Double,
        brng1Deg: Double,
        lat2: Double,
        lon2: Double,
        brng2Deg: Double
    ): Pair<Double, Double>? {
        val phi1 = Math.toRadians(lat1)
        val lam1 = Math.toRadians(lon1)
        val phi2 = Math.toRadians(lat2)
        val lam2 = Math.toRadians(lon2)
        val theta13 = Math.toRadians(normalizeDegrees(brng1Deg))
        val theta23 = Math.toRadians(normalizeDegrees(brng2Deg))
        val dPhi = phi2 - phi1
        val dLam = lam2 - lam1

        val delta12 = 2.0 * asin(
            sqrt(
                (sin(dPhi / 2).pow(2) + cos(phi1) * cos(phi2) * sin(dLam / 2).pow(2))
                    .coerceIn(0.0, 1.0)
            )
        )
        if (delta12 < 1e-9) return null

        val cosA = ((sin(phi2) - sin(phi1) * cos(delta12)) / (sin(delta12) * cos(phi1))).coerceIn(-1.0, 1.0)
        val cosB = ((sin(phi1) - sin(phi2) * cos(delta12)) / (sin(delta12) * cos(phi2))).coerceIn(-1.0, 1.0)
        val thetaA = acos(cosA)
        val thetaB = acos(cosB)

        val theta12 = if (sin(lam2 - lam1) > 0) thetaA else 2 * PI - thetaA
        val theta21 = if (sin(lam2 - lam1) > 0) 2 * PI - thetaB else thetaB

        fun wrapPi(rad: Double): Double {
            var r = (rad + PI) % (2 * PI)
            if (r < 0.0) r += 2 * PI
            return r - PI
        }

        val alpha1 = wrapPi(theta13 - theta12)
        val alpha2 = wrapPi(theta21 - theta23)

        val sinA1 = sin(alpha1)
        val sinA2 = sin(alpha2)
        if (abs(sinA1) < 1e-4 && abs(sinA2) < 1e-4) return null
        if (sinA1 * sinA2 < 0.0) return null

        val absA1 = abs(alpha1)
        val absA2 = abs(alpha2)
        val alpha3 = acos((-cos(absA1) * cos(absA2) + sin(absA1) * sin(absA2) * cos(delta12)).coerceIn(-1.0, 1.0))
        if (abs(sin(alpha3)) < 1e-4) return null

        val delta13 = atan2(
            sin(delta12) * sin(absA1) * sin(absA2),
            cos(absA2) + cos(absA1) * cos(alpha3)
        )
        if (delta13 <= 0.0 || delta13 > PI / 2.0) return null

        val phi3 = asin((sin(phi1) * cos(delta13) + cos(phi1) * sin(delta13) * cos(theta13)).coerceIn(-1.0, 1.0))
        val dLam13 = atan2(
            sin(theta13) * sin(delta13) * cos(phi1),
            cos(delta13) - sin(phi1) * sin(phi3)
        )
        val lam3 = ((lam1 + dLam13 + 3 * PI) % (2 * PI)) - PI
        val resLat = Math.toDegrees(phi3)
        val resLon = Math.toDegrees(lam3)

        // Verify the intersection lies along the forward direction of both bearing rays
        val checkB1 = bearingDegrees(lat1, lon1, resLat, resLon)
        val checkB2 = bearingDegrees(lat2, lon2, resLat, resLon)
        if (abs(shortestAngleDiff(normalizeDegrees(brng1Deg), checkB1)) > 5.0 ||
            abs(shortestAngleDiff(normalizeDegrees(brng2Deg), checkB2)) > 5.0
        ) {
            return null
        }

        return Pair(resLat, resLon)
    }

    data class RouteLeg(
        val index: Int,
        val fromLat: Double,
        val fromLon: Double,
        val toLat: Double,
        val toLon: Double,
        val distanceMeters: Double,
        val cumulativeMeters: Double,
        val trueBearingDeg: Double,
        val magneticBearingDeg: Double
    )

    fun computeRouteLegs(
        points: List<TrackPoint>,
        declinationDeg: Double = 0.0,
        maxLegs: Int = 20
    ): List<RouteLeg> {
        if (points.size < 2) return emptyList()
        val keyPoints = if (points.size <= maxLegs + 1) {
            points
        } else {
            val sampled = mutableListOf<TrackPoint>()
            val step = (points.size - 1).toDouble() / maxLegs.toDouble()
            for (i in 0..maxLegs) {
                sampled.add(points[(i * step).toInt().coerceIn(0, points.lastIndex)])
            }
            sampled
        }
        var cumulative = 0.0
        val legs = mutableListOf<RouteLeg>()
        for (i in 1 until keyPoints.size) {
            val a = keyPoints[i - 1]
            val b = keyPoints[i]
            val dist = distanceMeters(a.lat, a.lon, b.lat, b.lon)
            if (dist < 1.0) continue
            cumulative += dist
            val trueB = bearingDegrees(a.lat, a.lon, b.lat, b.lon)
            val magB = normalizeDegrees(trueB - declinationDeg)
            legs.add(
                RouteLeg(
                    index = legs.size + 1,
                    fromLat = a.lat,
                    fromLon = a.lon,
                    toLat = b.lat,
                    toLon = b.lon,
                    distanceMeters = dist,
                    cumulativeMeters = cumulative,
                    trueBearingDeg = trueB,
                    magneticBearingDeg = magB
                )
            )
        }
        return legs
    }

    fun formatBearingSheet(
        title: String,
        legs: List<RouteLeg>,
        useMetric: Boolean,
        declinationDeg: Double
    ): String = buildString {
        appendLine("RIDGELINE OFF-TRACK BEARING SHEET")
        appendLine("Route: $title")
        appendLine(String.format(Locale.US, "Declination: %.1f° %s", abs(declinationDeg), if (declinationDeg >= 0) "E" else "W"))
        appendLine("----------------------------------------")
        legs.forEach { leg ->
            appendLine(
                String.format(
                    Locale.US,
                    "Leg %02d | %03d°T (%03d°M %s) | %s | Total %s",
                    leg.index,
                    leg.trueBearingDeg.roundToInt(),
                    leg.magneticBearingDeg.roundToInt(),
                    cardinalDirection(leg.trueBearingDeg),
                    formatDistance(leg.distanceMeters, useMetric),
                    formatDistance(leg.cumulativeMeters, useMetric)
                )
            )
        }
    }

    fun cardinalDirection(deg: Double): String {
        val dirs = arrayOf(
            "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"
        )
        val idx = ((normalizeDegrees(deg) + 11.25) / 22.5).toInt() % 16
        return dirs[idx]
    }

    fun formatDD(lat: Double, lon: Double): String {
        val latHem = if (lat >= 0) "N" else "S"
        val lonHem = if (lon >= 0) "E" else "W"
        return String.format(Locale.US, "%.5f° %s, %.5f° %s", abs(lat), latHem, abs(lon), lonHem)
    }

    fun formatDMS(lat: Double, lon: Double): String {
        fun single(value: Double, pos: Char, neg: Char): String {
            val hem = if (value >= 0) pos else neg
            val absVal = abs(value)
            val d = absVal.toInt()
            val minFull = (absVal - d) * 60.0
            val m = minFull.toInt()
            val s = (minFull - m) * 60.0
            return String.format(Locale.US, "%d°%02d'%04.1f\"%c", d, m, s, hem)
        }
        return "${single(lat, 'N', 'S')}  ${single(lon, 'E', 'W')}"
    }

    data class UtmCoordinate(
        val zone: Int,
        val band: Char,
        val easting: Double,
        val northing: Double
    ) {
        fun format(): String = String.format(
            Locale.US,
            "%02d%c %06dE %07dN",
            zone,
            band,
            easting.roundToInt(),
            northing.roundToInt()
        )
    }

    fun toUtm(lat: Double, lon: Double): UtmCoordinate {
        val clampedLat = lat.coerceIn(-80.0, 84.0)
        val zone = (((lon + 180.0) / 6.0).toInt() + 1).coerceIn(1, 60)
        val bandLetters = "CDEFGHJKLMNPQRSTUVWX"
        val bandIdx = (((clampedLat + 80.0) / 8.0).toInt()).coerceIn(0, bandLetters.lastIndex)
        val band = bandLetters[bandIdx]

        val latRad = Math.toRadians(clampedLat)
        val lonRad = Math.toRadians(lon)
        val lonOrigin = Math.toRadians((zone - 1) * 6.0 - 180.0 + 3.0)

        val ePrime2 = WGS84_E2 / (1.0 - WGS84_E2)
        val n = WGS84_A / sqrt(1.0 - WGS84_E2 * sin(latRad).pow(2))
        val t = tan(latRad).pow(2)
        val c = ePrime2 * cos(latRad).pow(2)
        val a = cos(latRad) * (lonRad - lonOrigin)

        val m = WGS84_A * (
            (1 - WGS84_E2 / 4 - 3 * WGS84_E2.pow(2) / 64 - 5 * WGS84_E2.pow(3) / 256) * latRad -
                (3 * WGS84_E2 / 8 + 3 * WGS84_E2.pow(2) / 32 + 45 * WGS84_E2.pow(3) / 1024) * sin(2 * latRad) +
                (15 * WGS84_E2.pow(2) / 256 + 45 * WGS84_E2.pow(3) / 1024) * sin(4 * latRad) -
                (35 * WGS84_E2.pow(3) / 3072) * sin(6 * latRad)
            )

        val k0 = 0.9996
        val easting = k0 * n * (
            a + (1 - t + c) * a.pow(3) / 6 +
                (5 - 18 * t + t * t + 72 * c - 58 * ePrime2) * a.pow(5) / 120
            ) + 500000.0

        var northing = k0 * (
            m + n * tan(latRad) * (
                a * a / 2 + (5 - t + 9 * c + 4 * c * c) * a.pow(4) / 24 +
                    (61 - 58 * t + t * t + 600 * c - 330 * ePrime2) * a.pow(6) / 720
                )
            )
        if (clampedLat < 0) northing += 10000000.0
        return UtmCoordinate(zone = zone, band = band, easting = easting, northing = northing)
    }

    fun toMgrs(lat: Double, lon: Double): String {
        val utm = toUtm(lat, lon)
        val colSets = arrayOf("ABCDEFGH", "JKLMNPQR", "STUVWXYZ")
        val rowSets = arrayOf("ABCDEFGHJKLMNPQRSTUV", "FGHJKLMNPQRSTUVABCDE")
        val colSet = colSets[(utm.zone - 1) % 3]
        val rowSet = rowSets[(utm.zone - 1) % 2]

        val colIdx = ((floor(utm.easting / 100000.0).toInt() - 1) % 8 + 8) % 8
        val rowIdx = (floor(utm.northing / 100000.0).toInt() % 20 + 20) % 20
        val square = "${colSet[colIdx]}${rowSet[rowIdx]}"

        val eRem = (utm.easting.roundToInt() % 100000 + 100000) % 100000
        val nRem = (utm.northing.roundToInt() % 100000 + 100000) % 100000
        return String.format(Locale.US, "%02d%c %s %05d %05d", utm.zone, utm.band, square, eRem, nRem)
    }

    // --- Slippy Web Mercator projection helpers ---
    fun lonToTileX(lon: Double, zoom: Double): Double =
        (lon + 180.0) / 360.0 * 2.0.pow(zoom)

    fun latToTileY(lat: Double, zoom: Double): Double {
        val clamped = lat.coerceIn(-85.0511, 85.0511)
        val latRad = Math.toRadians(clamped)
        return (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * 2.0.pow(zoom)
    }

    fun tileXToLon(tileX: Double, zoom: Double): Double =
        tileX / 2.0.pow(zoom) * 360.0 - 180.0

    fun tileYToLat(tileY: Double, zoom: Double): Double {
        val n = PI - 2.0 * PI * tileY / 2.0.pow(zoom)
        return Math.toDegrees(atan2(0.5 * (kotlin.math.exp(n) - kotlin.math.exp(-n)), 1.0))
    }

    fun metersPerPixel(lat: Double, zoom: Double): Double =
        156543.03392 * cos(Math.toRadians(lat)) / 2.0.pow(zoom)

    // --- Offline Solar Ephemeris (NOAA approximation) ---
    data class SolarInfo(
        val sunriseLocal: String,
        val sunsetLocal: String,
        val civilTwilightEndLocal: String,
        val daylightRemainingText: String,
        val solarAzimuthDeg: Double,
        val solarElevationDeg: Double,
        val isDaylight: Boolean
    )

    fun computeSolarInfo(lat: Double, lon: Double, nowMillis: Long = System.currentTimeMillis()): SolarInfo {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val tzOffsetHours = TimeZone.getDefault().getOffset(nowMillis) / 3600000.0
        val localHours = cal.get(Calendar.HOUR_OF_DAY) +
            cal.get(Calendar.MINUTE) / 60.0 +
            cal.get(Calendar.SECOND) / 3600.0

        val gamma = 2.0 * PI / 365.0 * (dayOfYear - 1 + (localHours - 12.0) / 24.0)
        val eqTime = 229.18 * (
            0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
                0.014615 * cos(2 * gamma) - 0.040849 * sin(2 * gamma)
            )
        val decl = 0.006918 - 0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2 * gamma) + 0.000907 * sin(2 * gamma) -
            0.002697 * cos(3 * gamma) + 0.00148 * sin(3 * gamma)

        val latRad = Math.toRadians(lat)
        val timeOffset = eqTime + 4.0 * lon - 60.0 * tzOffsetHours
        val trueSolarTimeMin = (localHours * 60.0 + timeOffset).let { ((it % 1440.0) + 1440.0) % 1440.0 }
        val hourAngleDeg = trueSolarTimeMin / 4.0 - 180.0
        val haRad = Math.toRadians(hourAngleDeg)

        val cosZenith = (sin(latRad) * sin(decl) + cos(latRad) * cos(decl) * cos(haRad)).coerceIn(-1.0, 1.0)
        val zenithRad = acos(cosZenith)
        val solarElevDeg = 90.0 - Math.toDegrees(zenithRad)

        val azDenom = (cos(latRad) * sin(zenithRad)).let { if (abs(it) < 1e-6) 1e-6 else it }
        val cosAz = ((sin(latRad) * cos(zenithRad) - sin(decl)) / azDenom).coerceIn(-1.0, 1.0)
        val azBase = Math.toDegrees(acos(cosAz))
        val solarAzDeg = if (hourAngleDeg > 0) normalizeDegrees(azBase + 180.0) else normalizeDegrees(540.0 - azBase)

        fun calcEventHours(zenithDeg: Double, isRise: Boolean): Double? {
            val zRad = Math.toRadians(zenithDeg)
            val cosHa = (cos(zRad) / (cos(latRad) * cos(decl)) - tan(latRad) * tan(decl))
            if (cosHa !in -1.0..1.0) return null
            val haDeg = Math.toDegrees(acos(cosHa))
            val mins = if (isRise) {
                720.0 - 4.0 * (lon + haDeg) - eqTime + 60.0 * tzOffsetHours
            } else {
                720.0 - 4.0 * (lon - haDeg) - eqTime + 60.0 * tzOffsetHours
            }
            return ((mins % 1440.0) + 1440.0) % 1440.0 / 60.0
        }

        val riseHr = calcEventHours(90.833, isRise = true)
        val setHr = calcEventHours(90.833, isRise = false)
        val duskHr = calcEventHours(96.0, isRise = false)

        fun formatHr(hr: Double?): String {
            if (hr == null) return "--:--"
            val totalMin = (hr * 60.0).roundToInt()
            val h = (totalMin / 60) % 24
            val m = totalMin % 60
            return String.format(Locale.US, "%02d:%02d", h, m)
        }

        val remainingText = when {
            riseHr == null || setHr == null -> if (solarElevDeg > 0) "Polar Day" else "Polar Night"
            localHours < riseHr -> {
                val mins = ((riseHr - localHours) * 60).roundToInt()
                "Sunrise in ${mins / 60}h ${mins % 60}m"
            }
            localHours <= setHr -> {
                val mins = ((setHr - localHours) * 60).roundToInt()
                "${mins / 60}h ${mins % 60}m daylight left"
            }
            else -> "After sunset"
        }

        return SolarInfo(
            sunriseLocal = formatHr(riseHr),
            sunsetLocal = formatHr(setHr),
            civilTwilightEndLocal = formatHr(duskHr),
            daylightRemainingText = remainingText,
            solarAzimuthDeg = solarAzDeg,
            solarElevationDeg = solarElevDeg,
            isDaylight = solarElevDeg > -0.833
        )
    }

    /**
     * Estimates backcountry hiking time in minutes using Naismith's Rule adjusted for off-track terrain.
     */
    fun estimateHikingMinutes(
        distanceKm: Double,
        elevationGainM: Double,
        elevationLossM: Double,
        terrain: TerrainFactor
    ): Int {
        val baseFlatSpeedKmh = 4.8 * terrain.speedMultiplier
        val flatHours = if (baseFlatSpeedKmh > 0) distanceKm / baseFlatSpeedKmh else 0.0
        val climbHours = elevationGainM / terrain.climbRateMPerHr
        val steepDescentPenalty = (elevationLossM / 1200.0) * (1.0 / terrain.speedMultiplier) * 0.35
        return ((flatHours + climbHours + steepDescentPenalty) * 60.0).roundToInt().coerceAtLeast(1)
    }

    // --- Display formatting helpers ---
    fun formatDistance(meters: Double, useMetric: Boolean): String {
        return if (useMetric) {
            if (meters >= 1000.0) String.format(Locale.US, "%.2f km", meters / 1000.0)
            else String.format(Locale.US, "%d m", meters.roundToInt())
        } else {
            val feet = meters * 3.28084
            val miles = meters / 1609.344
            if (miles >= 0.25) String.format(Locale.US, "%.2f mi", miles)
            else String.format(Locale.US, "%d ft", feet.roundToInt())
        }
    }

    fun formatElevation(meters: Double, useMetric: Boolean): String {
        return if (useMetric) {
            String.format(Locale.US, "%d m", meters.roundToInt())
        } else {
            String.format(Locale.US, "%d ft", (meters * 3.28084).roundToInt())
        }
    }

    fun formatSpeed(mps: Double, useMetric: Boolean): String {
        return if (useMetric) {
            String.format(Locale.US, "%.1f km/h", mps * 3.6)
        } else {
            String.format(Locale.US, "%.1f mph", mps * 2.23694)
        }
    }

    fun formatDuration(millis: Long): String {
        val totalSec = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun buildGpxXml(track: RecordedTrack, waypoints: List<Waypoint> = emptyList()): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<gpx version="1.1" creator="Ridgeline Backcountry Nav" xmlns="http://www.topografix.com/GPX/1/1">""")
        for (wp in waypoints) {
            sb.appendLine("""  <wpt lat="${wp.latitude}" lon="${wp.longitude}">""")
            sb.appendLine("""    <ele>${wp.elevationMeters}</ele>""")
            sb.appendLine("""    <name>${escapeXml(wp.name)}</name>""")
            if (wp.notes.isNotBlank()) sb.appendLine("""    <desc>${escapeXml(wp.notes)}</desc>""")
            sb.appendLine("""  </wpt>""")
        }
        sb.appendLine("""  <trk>""")
        sb.appendLine("""    <name>${escapeXml(track.name)}</name>""")
        if (track.notes.isNotBlank()) sb.appendLine("""    <desc>${escapeXml(track.notes)}</desc>""")
        sb.appendLine("""    <trkseg>""")
        for (pt in track.parsedPoints()) {
            sb.appendLine("""      <trkpt lat="${pt.lat}" lon="${pt.lon}">""")
            sb.appendLine("""        <ele>${pt.ele}</ele>""")
            if (pt.timestampMs > 0L) {
                sb.appendLine("""        <time>${iso.format(Date(pt.timestampMs))}</time>""")
            }
            sb.appendLine("""      </trkpt>""")
        }
        sb.appendLine("""    </trkseg>""")
        sb.appendLine("""  </trk>""")
        sb.appendLine("""</gpx>""")
        return sb.toString()
    }

    private fun escapeXml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
