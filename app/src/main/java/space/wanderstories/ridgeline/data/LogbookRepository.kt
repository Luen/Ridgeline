package space.wanderstories.ridgeline.data

import kotlinx.coroutines.flow.Flow

/** Where waypoints and tracks are kept: in the user's account, or only on this phone. */
interface LogbookRepository {
    fun observeWaypoints(userId: String): Flow<List<Waypoint>>

    fun observeTracks(userId: String): Flow<List<RecordedTrack>>

    suspend fun addWaypoint(
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ): Result<SyncState>

    suspend fun updateWaypoint(
        waypointId: String,
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ): Result<SyncState>

    suspend fun deleteWaypoint(waypointId: String): Result<SyncState>

    suspend fun saveRecordedTrack(
        name: String,
        notes: String,
        distanceMeters: Double,
        elevationGainMeters: Double,
        elevationLossMeters: Double,
        minElevationMeters: Double,
        maxElevationMeters: Double,
        durationMillis: Long,
        rawPoints: List<TrackPoint>
    ): Result<SyncState>

    suspend fun updateTrackMetadata(trackId: String, name: String, notes: String): Result<SyncState>

    suspend fun deleteTrack(trackId: String): Result<SyncState>

    suspend fun deleteAccount(): Result<Unit>
}
