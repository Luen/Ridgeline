package space.wanderstories.ridgeline

import space.wanderstories.ridgeline.data.RecordedTrack
import space.wanderstories.ridgeline.data.TerrainFactor
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.domain.GeoMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeoMathTest {

    @Test
    fun destinationPoint_roundTripsDistanceAndBearing() {
        val startLat = 46.8523
        val startLon = -121.7603
        val bearing = 62.5
        val distMeters = 2500.0

        val (destLat, destLon) = GeoMath.destinationPoint(startLat, startLon, bearing, distMeters)
        val measuredDist = GeoMath.distanceMeters(startLat, startLon, destLat, destLon)
        val measuredBearing = GeoMath.bearingDegrees(startLat, startLon, destLat, destLon)

        assertEquals(distMeters, measuredDist, 2.0)
        assertEquals(bearing, measuredBearing, 0.2)
    }

    @Test
    fun crossTrackError_signIndicatesRightAndLeftOfCourse() {
        val originLat = 46.8500
        val originLon = -121.7600
        // Course due North (0°)
        val rightPt = GeoMath.destinationPoint(originLat, originLon, 45.0, 1000.0)
        val leftPt = GeoMath.destinationPoint(originLat, originLon, 315.0, 1000.0)

        val xteRight = GeoMath.crossTrackErrorMeters(originLat, originLon, 0.0, rightPt.first, rightPt.second)
        val xteLeft = GeoMath.crossTrackErrorMeters(originLat, originLon, 0.0, leftPt.first, leftPt.second)

        assertTrue("Expected positive XTE to the right, got $xteRight", xteRight > 650.0 && xteRight < 750.0)
        assertTrue("Expected negative XTE to the left, got $xteLeft", xteLeft < -650.0 && xteLeft > -750.0)
    }

    @Test
    fun intersectBearings_resectionTriangulatesTruePosition() {
        // True hiker position near Mt. Rainier
        val hikerLat = 46.8200
        val hikerLon = -121.7500

        // Two known landmarks (peaks)
        val peak1Lat = 46.8523
        val peak1Lon = -121.7603
        val peak2Lat = 46.8400
        val peak2Lon = -121.7000

        // Hiker sights bearings TO each landmark
        val sightToPeak1 = GeoMath.bearingDegrees(hikerLat, hikerLon, peak1Lat, peak1Lon)
        val sightToPeak2 = GeoMath.bearingDegrees(hikerLat, hikerLon, peak2Lat, peak2Lon)

        // Convert to reciprocal back-bearings FROM each landmark
        val backFromPeak1 = GeoMath.reciprocalBearing(sightToPeak1)
        val backFromPeak2 = GeoMath.reciprocalBearing(sightToPeak2)

        val fix = GeoMath.intersectBearings(peak1Lat, peak1Lon, backFromPeak1, peak2Lat, peak2Lon, backFromPeak2)
        assertNotNull("Expected valid resection intersection", fix)
        val errorMeters = GeoMath.distanceMeters(hikerLat, hikerLon, fix!!.first, fix.second)
        assertTrue("Expected resection fix within 25m of truth, got ${errorMeters}m", errorMeters < 25.0)
    }

    @Test
    fun intersectBearings_divergingRaysReturnNull() {
        val fix = GeoMath.intersectBearings(46.85, -121.76, 270.0, 46.85, -121.70, 90.0)
        assertNull(fix)
    }

    @Test
    fun computeRouteLegs_andFormatBearingSheet_computeCumulativeDistancesAndDeclination() {
        val p1 = TrackPoint(46.8500, -121.7600, 1500.0, 1000L)
        val (lat2, lon2) = GeoMath.destinationPoint(p1.lat, p1.lon, 90.0, 1000.0)
        val p2 = TrackPoint(lat2, lon2, 1600.0, 2000L)
        val (lat3, lon3) = GeoMath.destinationPoint(p2.lat, p2.lon, 0.0, 500.0)
        val p3 = TrackPoint(lat3, lon3, 1700.0, 3000L)

        val declination = 15.0 // 15°E
        val legs = GeoMath.computeRouteLegs(listOf(p1, p2, p3), declinationDeg = declination)
        assertEquals(2, legs.size)
        assertEquals(1000.0, legs[0].distanceMeters, 2.0)
        assertEquals(90.0, legs[0].trueBearingDeg, 0.5)
        assertEquals(75.0, legs[0].magneticBearingDeg, 0.5)
        assertEquals(1500.0, legs[1].cumulativeMeters, 3.0)

        val sheet = GeoMath.formatBearingSheet("Ridge Loop", legs, useMetric = true, declinationDeg = declination)
        assertTrue(sheet.contains("Route: Ridge Loop"))
        assertTrue(sheet.contains("Leg 01"))
        assertTrue(sheet.contains("Leg 02"))
    }

    @Test
    fun utmAndMgrsFormatting_producesValidZone10TForRainier() {
        val utm = GeoMath.toUtm(46.8523, -121.7603)
        assertEquals(10, utm.zone)
        assertEquals('T', utm.band)
        assertTrue(utm.easting in 590_000.0..600_000.0)
        assertTrue(utm.northing in 5_180_000.0..5_200_000.0)

        val mgrs = GeoMath.toMgrs(46.8523, -121.7603)
        assertTrue("Expected MGRS starting with 10T, got $mgrs", mgrs.startsWith("10T "))
    }

    @Test
    fun naismithEstimator_increasesTimeForHarderTerrain() {
        val trailMin = GeoMath.estimateHikingMinutes(10.0, 800.0, 500.0, TerrainFactor.TRAIL)
        val bushwhackMin = GeoMath.estimateHikingMinutes(10.0, 800.0, 500.0, TerrainFactor.BUSHWHACK)
        assertTrue("Bushwhack ($bushwhackMin) should take significantly longer than trail ($trailMin)", bushwhackMin > trailMin * 1.5)
    }

    @Test
    fun buildGpxXml_includesTrackNameAndPoints() {
        val pts = listOf(
            TrackPoint(46.85, -121.76, 1600.0, 1700000000000L),
            TrackPoint(46.86, -121.75, 1750.0, 1700000600000L)
        )
        val track = RecordedTrack(
            id = "t1",
            name = "West Ridge & Saddle",
            notes = "Exposed scramble",
            points = pts.map { it.toFirestoreMap() }
        )
        val xml = GeoMath.buildGpxXml(track)
        assertTrue(xml.contains("<gpx version=\"1.1\""))
        assertTrue(xml.contains("West Ridge &amp; Saddle"))
        assertTrue(xml.contains("<trkpt lat=\"46.85\" lon=\"-121.76\">"))
        assertTrue(abs(GeoMath.reciprocalBearing(45.0) - 225.0) < 0.001)
    }
}
