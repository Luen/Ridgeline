package space.wanderstories.ridgeline.domain

import space.wanderstories.ridgeline.data.MapLayerType
import kotlin.math.floor
import kotlin.math.pow

/** Zoom range the map can show. */
const val MIN_MAP_ZOOM = 5
const val MAX_MAP_ZOOM = 17

/**
 * Tiles to download so an area works offline.
 *
 * @property maxZoom the closest zoom level that covers the whole view.
 */
data class OfflineTilePlan(
    val keys: List<TileKey>,
    val maxZoom: Int
) {
    companion object {
        /**
         * Each closer zoom level needs about four times as many tiles, so a wide view cannot be
         * saved in full detail. The limit also protects the volunteer-run OpenTopoMap server, whose
         * terms ask apps not to overload it with mass downloads.
         */
        const val MAX_TILES = 4000
    }
}

private const val TILE_SIZE_PX = 256.0
private val OVERVIEW_ZOOMS = 11..14

/**
 * Plans a download of everything visible in a [viewWidthPx] x [viewHeightPx] map, from an overview
 * to the closest zoom level that fits in [OfflineTilePlan.MAX_TILES]. A level is included only if
 * all of it fits. A few tiles around the centre are added at the overview levels, so there is some
 * map beyond the edge of a close-up view.
 */
fun planOfflineTiles(
    layer: MapLayerType,
    centerLat: Double,
    centerLon: Double,
    viewZoom: Double,
    viewWidthPx: Int,
    viewHeightPx: Int
): OfflineTilePlan {
    val currentZoom = floor(viewZoom).toInt().coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
    val minZoom = minOf(currentZoom, OVERVIEW_ZOOMS.first)

    val keys = LinkedHashSet<TileKey>()
    for (z in OVERVIEW_ZOOMS) {
        val radius = if (z == OVERVIEW_ZOOMS.first) 1 else 2
        val cx = floor(GeoMath.lonToTileX(centerLon, z.toDouble())).toInt()
        val cy = floor(GeoMath.latToTileY(centerLat, z.toDouble())).toInt()
        keys.addTiles(layer, z, (cx - radius)..(cx + radius), (cy - radius)..(cy + radius))
    }

    var maxZoom = currentZoom
    for (z in minZoom..MAX_MAP_ZOOM) {
        // Half the view, measured in tiles of zoom level z.
        val tilesPerPx = 2.0.pow(z - viewZoom) / TILE_SIZE_PX
        val halfX = viewWidthPx / 2.0 * tilesPerPx
        val halfY = viewHeightPx / 2.0 * tilesPerPx
        val cx = GeoMath.lonToTileX(centerLon, z.toDouble())
        val cy = GeoMath.latToTileY(centerLat, z.toDouble())
        val xs = floor(cx - halfX).toInt()..floor(cx + halfX).toInt()
        val ys = floor(cy - halfY).toInt()..floor(cy + halfY).toInt()

        val levelSize = xs.count().toLong() * ys.count()
        if (z > currentZoom && keys.size + levelSize > OfflineTilePlan.MAX_TILES) break
        keys.addTiles(layer, z, xs, ys)
        maxZoom = maxOf(maxZoom, z)
    }
    return OfflineTilePlan(keys.sortedBy { it.z }, maxZoom)
}

private fun MutableSet<TileKey>.addTiles(layer: MapLayerType, z: Int, xs: IntRange, ys: IntRange) {
    val lastIndex = (1 shl z) - 1
    for (x in xs.first.coerceAtLeast(0)..xs.last.coerceAtMost(lastIndex)) {
        for (y in ys.first.coerceAtLeast(0)..ys.last.coerceAtMost(lastIndex)) {
            add(TileKey(layer, z, x, y))
        }
    }
}
