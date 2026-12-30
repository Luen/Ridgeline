package space.wanderstories.ridgeline.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class WaypointCategory(val label: String) {
    CAMP("Camp"),
    WATER("Water"),
    SUMMIT("Summit"),
    PASS("Ridge / Pass"),
    HAZARD("Hazard"),
    TRAILHEAD("Trailhead"),
    LANDMARK("Landmark"),
    SHELTER("Shelter");

    companion object {
        fun fromRaw(raw: String?): WaypointCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LANDMARK
    }
}

/**
 * @property attribution credit the tile provider requires on the map, or null if none is needed.
 * @property allowsOfflineDownload whether the provider's terms permit fetching tiles in advance.
 */
enum class MapLayerType(
    val label: String,
    val subtitle: String,
    val attribution: String? = null,
    val attributionUrl: String? = null,
    val allowsOfflineDownload: Boolean = false
) {
    OPEN_TOPO("OpenTopoMap", "Elevation contours, hillshade & backcountry features",
        attribution = "Map data: © OpenStreetMap contributors, SRTM | Map style: © OpenTopoMap (CC-BY-SA)",
        attributionUrl = "https://opentopomap.org/about",
        allowsOfflineDownload = true),
    USGS_TOPO("USGS National Topo", "High-detail topographic quadrangles (US)",
        attribution = "USGS The National Map",
        attributionUrl = "https://www.usgs.gov/programs/national-geospatial-program/national-map",
        allowsOfflineDownload = true),
    OSM_STANDARD("OpenStreetMap", "Roads, paths, rivers & trailheads",
        attribution = "© OpenStreetMap contributors",
        attributionUrl = "https://www.openstreetmap.org/copyright",
        // https://operations.osmfoundation.org/policies/tiles/ prohibits offline and bulk downloads.
        allowsOfflineDownload = false),
    OFFLINE_CONTOUR("Vector Grid (Offline)", "Zero-network procedural contours & UTM grid");

    companion object {
        fun fromRaw(raw: String?): MapLayerType =
            entries.firstOrNull { it.name == raw } ?: OPEN_TOPO
    }
}

enum class TerrainFactor(val label: String, val speedMultiplier: Double, val climbRateMPerHr: Double) {
    TRAIL("Maintained Trail", 1.0, 600.0),
    OFF_TRACK_OPEN("Open Off-Track / Alpine", 0.75, 450.0),
    SCREE_TALUS("Scree & Talus Field", 0.55, 350.0),
    BUSHWHACK("Dense Bushwhack / Scrub", 0.42, 300.0),
    SNOW_CRAMPON("Snow / Steep Alpine", 0.50, 320.0)
}

data class TrackPoint(
    val lat: Double,
    val lon: Double,
    val ele: Double = 0.0,
    val timestampMs: Long = 0L
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "lat" to lat,
        "lon" to lon,
        "ele" to ele,
        "t" to timestampMs
    )

    companion object {
        fun fromFirestoreMap(map: Map<String, Any>?): TrackPoint? {
            if (map == null) return null
            val lat = (map["lat"] as? Number)?.toDouble() ?: return null
            val lon = (map["lon"] as? Number)?.toDouble() ?: return null
            val ele = (map["ele"] as? Number)?.toDouble() ?: 0.0
            val t = (map["t"] as? Number)?.toLong() ?: 0L
            return TrackPoint(lat = lat, lon = lon, ele = ele, timestampMs = t)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class Waypoint(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = WaypointCategory.LANDMARK.name,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val elevationMeters: Double = 0.0,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedCategory(): WaypointCategory = WaypointCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class RecordedTrack(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val notes: String = "",
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val elevationLossMeters: Double = 0.0,
    val minElevationMeters: Double = 0.0,
    val maxElevationMeters: Double = 0.0,
    val durationMillis: Long = 0L,
    val points: List<Map<String, Any>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedPoints(): List<TrackPoint> = points.mapNotNull { TrackPoint.fromFirestoreMap(it) }
}

/**
 * Downsamples a list of GPS points to at most [maxPoints] while always keeping first and last points.
 */
fun downsampleTrackPoints(points: List<TrackPoint>, maxPoints: Int = 480): List<TrackPoint> {
    if (points.size <= maxPoints) return points
    val result = ArrayList<TrackPoint>(maxPoints)
    val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
    for (i in 0 until maxPoints) {
        val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
        result.add(points[idx])
    }
    return result
}
