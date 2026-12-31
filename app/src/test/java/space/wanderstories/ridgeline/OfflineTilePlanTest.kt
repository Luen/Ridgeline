package space.wanderstories.ridgeline

import space.wanderstories.ridgeline.data.MapLayerType
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.domain.OfflineTilePlan
import space.wanderstories.ridgeline.domain.TileKey
import space.wanderstories.ridgeline.domain.planOfflineTiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import kotlin.math.pow

class OfflineTilePlanTest {

    private val lat = 46.8523
    private val lon = -121.7603
    private val width = 1080
    private val height = 2410

    private fun plan(zoom: Double, lat: Double = this.lat, lon: Double = this.lon): OfflineTilePlan =
        planOfflineTiles(MapLayerType.USGS_TOPO, lat, lon, zoom, width, height)

    /** The tile at [tileZoom] under a screen position, given as a fraction of the view from its centre. */
    private fun tileUnder(viewZoom: Double, tileZoom: Int, fx: Double, fy: Double): TileKey {
        val scale = 2.0.pow(tileZoom - viewZoom)
        val x = (GeoMath.lonToTileX(lon, viewZoom) + fx * width / 256.0) * scale
        val y = (GeoMath.latToTileY(lat, viewZoom) + fy * height / 256.0) * scale
        return TileKey(MapLayerType.USGS_TOPO, tileZoom, floor(x).toInt(), floor(y).toInt())
    }

    @Test
    fun coversWholeViewAtEveryZoomDownToTheDeepest() {
        val viewZoom = 14.6
        val plan = plan(viewZoom)
        val keys = plan.keys.toSet()

        assertEquals(17, plan.maxZoom)
        for (z in 11..17) {
            for (fx in listOf(-0.499, -0.2, 0.0, 0.3, 0.499)) {
                for (fy in listOf(-0.499, -0.25, 0.0, 0.4, 0.499)) {
                    val key = tileUnder(viewZoom, z, fx, fy)
                    assertTrue("missing $key at ($fx, $fy)", key in keys)
                }
            }
        }
    }

    @Test
    fun stopsAtTheDeepestZoomThatFitsTheTileLimit() {
        val plan = plan(11.0)

        assertTrue("${plan.keys.size} tiles", plan.keys.size <= OfflineTilePlan.MAX_TILES)
        assertTrue("stopped at ${plan.maxZoom}", plan.maxZoom in 12..16)
        // The deepest zoom it reports must be complete, not cut off part way.
        val keys = plan.keys.toSet()
        for (fx in listOf(-0.499, 0.0, 0.499)) for (fy in listOf(-0.499, 0.0, 0.499)) {
            assertTrue(tileUnder(11.0, plan.maxZoom, fx, fy) in keys)
        }
    }

    @Test
    fun keepsTheSurroundingAreaWhenZoomedRightIn() {
        val cx = floor(GeoMath.lonToTileX(lon, 14.0)).toInt()
        val cy = floor(GeoMath.latToTileY(lat, 14.0)).toInt()
        val keys = plan(17.0).keys.toSet()

        for (dx in -2..2) for (dy in -2..2) {
            assertTrue(TileKey(MapLayerType.USGS_TOPO, 14, cx + dx, cy + dy) in keys)
        }
    }

    @Test
    fun staysInsideTheWorldAndHasNoDuplicates() {
        val plan = plan(5.0, lat = 84.9, lon = 179.9)

        assertEquals(plan.keys.size, plan.keys.toSet().size)
        plan.keys.forEach { key ->
            val last = (1 shl key.z) - 1
            assertTrue("$key", key.x in 0..last && key.y in 0..last)
        }
    }
}
