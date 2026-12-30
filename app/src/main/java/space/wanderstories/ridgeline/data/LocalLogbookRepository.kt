package space.wanderstories.ridgeline.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date
import java.util.UUID

/**
 * Keeps the logbook only on this phone, for people using the app without an account.
 *
 * Each waypoint and track has its own file, so one damaged file cannot take the rest with it.
 * Values are limited to what the Firestore rules accept, so everything can move to an account later.
 */
class LocalLogbookRepository(root: File) : LogbookRepository {
    private val waypoints = JsonStore(File(root, "waypoints"), Waypoint::id, ::waypointToJson, ::waypointFromJson)
    private val tracks = JsonStore(File(root, "tracks"), RecordedTrack::id, ::trackToJson, ::trackFromJson)

    override fun observeWaypoints(userId: String): Flow<List<Waypoint>> = waypoints.observe()

    override fun observeTracks(userId: String): Flow<List<RecordedTrack>> = tracks.observe()

    override suspend fun addWaypoint(
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ): Result<SyncState> = change {
        val now = now()
        waypoints.put(
            Waypoint(
                id = newId(),
                name = cleanName(name, "Waypoint", 80),
                category = category.name,
                latitude = checkLatitude(latitude),
                longitude = checkLongitude(longitude),
                elevationMeters = elevationMeters.coerceIn(-500.0, 9000.0),
                notes = notes.trim().take(500),
                createdAt = now,
                updatedAt = now
            )
        )
    }

    override suspend fun updateWaypoint(
        waypointId: String,
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ): Result<SyncState> = change {
        waypoints.modify(waypointId) {
            it.copy(
                name = cleanName(name, "Waypoint", 80),
                category = category.name,
                latitude = checkLatitude(latitude),
                longitude = checkLongitude(longitude),
                elevationMeters = elevationMeters.coerceIn(-500.0, 9000.0),
                notes = notes.trim().take(500),
                updatedAt = now()
            )
        }
    }

    override suspend fun deleteWaypoint(waypointId: String): Result<SyncState> =
        change { waypoints.remove(waypointId) }

    override suspend fun saveRecordedTrack(
        name: String,
        notes: String,
        distanceMeters: Double,
        elevationGainMeters: Double,
        elevationLossMeters: Double,
        minElevationMeters: Double,
        maxElevationMeters: Double,
        durationMillis: Long,
        rawPoints: List<TrackPoint>
    ): Result<SyncState> = change {
        val now = now()
        tracks.put(
            RecordedTrack(
                id = newId(),
                name = cleanName(name, "Track", 100),
                notes = notes.trim().take(500),
                distanceMeters = distanceMeters.coerceIn(0.0, 1000000.0),
                elevationGainMeters = elevationGainMeters.coerceIn(0.0, 50000.0),
                elevationLossMeters = elevationLossMeters.coerceIn(0.0, 50000.0),
                minElevationMeters = minElevationMeters.coerceIn(-500.0, 9000.0),
                maxElevationMeters = maxElevationMeters.coerceIn(-500.0, 9000.0),
                durationMillis = durationMillis.coerceIn(0L, 31536000000L),
                points = downsampleTrackPoints(rawPoints, maxPoints = 480).map { it.toFirestoreMap() },
                createdAt = now,
                updatedAt = now
            )
        )
    }

    override suspend fun updateTrackMetadata(trackId: String, name: String, notes: String): Result<SyncState> =
        change {
            tracks.modify(trackId) {
                it.copy(
                    name = cleanName(name, "Track", 100),
                    notes = notes.trim().take(500),
                    updatedAt = now()
                )
            }
        }

    override suspend fun deleteTrack(trackId: String): Result<SyncState> = change { tracks.remove(trackId) }

    override suspend fun deleteAccount(): Result<Unit> =
        Result.failure(IllegalStateException("There is no account to delete."))

    /**
     * Moves everything into [account] and returns how many items the server confirmed.
     *
     * An item is only removed from the phone once the server has it. Anything else stays and is
     * tried again next time; items keep their ID, so trying twice cannot create a duplicate.
     */
    suspend fun moveTo(account: NavigationRepository): Int {
        var moved = 0
        for (waypoint in waypoints.observe().first()) {
            if (account.importWaypoint(waypoint).getOrNull() == SyncState.SYNCED) {
                if (deleteWaypoint(waypoint.id).isSuccess) moved++
            }
        }
        for (track in tracks.observe().first()) {
            if (account.importTrack(track).getOrNull() == SyncState.SYNCED) {
                if (deleteTrack(track.id).isSuccess) moved++
            }
        }
        return moved
    }

    private suspend fun change(block: suspend () -> Unit): Result<SyncState> = try {
        block()
        Result.success(SyncState.LOCAL)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not change the logbook on this phone: ${e.javaClass.simpleName}")
        Result.failure(e)
    }

    companion object {
        private const val TAG = "LocalLogbook"

        @Volatile
        private var instance: LocalLogbookRepository? = null

        /** Shared, so that items moved to an account also disappear from the no-account logbook. */
        fun get(context: Context): LocalLogbookRepository = instance ?: synchronized(this) {
            instance ?: LocalLogbookRepository(File(context.applicationContext.filesDir, "logbook"))
                .also { instance = it }
        }

        private fun newId() = UUID.randomUUID().toString()

        private fun now() = Timestamp(Date())

        private fun cleanName(name: String, kind: String, maxLength: Int): String =
            name.trim().take(maxLength).also { require(it.isNotEmpty()) { "$kind name cannot be empty." } }

        private fun checkLatitude(value: Double) =
            value.also { require(it in -90.0..90.0) { "Latitude must be between -90 and 90." } }

        private fun checkLongitude(value: Double) =
            value.also { require(it in -180.0..180.0) { "Longitude must be between -180 and 180." } }
    }
}

/** One JSON file per item in [directory], with the current list held in memory. */
private class JsonStore<T : Any>(
    private val directory: File,
    private val idOf: (T) -> String,
    private val toJson: (T) -> JSONObject,
    private val fromJson: (JSONObject) -> T
) {
    private val items = MutableStateFlow<Map<String, T>?>(null)
    private val lock = Mutex()

    fun observe(): Flow<List<T>> = flow {
        lock.withLock { load() }
        emitAll(items.filterNotNull().mapToNewestFirst())
    }

    suspend fun put(item: T) = lock.withLock {
        load()
        write(item)
    }

    suspend fun modify(id: String, transform: (T) -> T) = lock.withLock {
        write(transform(checkNotNull(load()[id]) { "This item no longer exists." }))
    }

    suspend fun remove(id: String) = lock.withLock {
        if (id !in load()) return@withLock
        withContext(Dispatchers.IO) {
            val file = fileFor(id)
            AtomicFile(file).delete()
            check(!file.exists()) { "Could not delete the file." }
        }
        items.update { it.orEmpty() - id }
    }

    private suspend fun load(): Map<String, T> = items.value ?: withContext(Dispatchers.IO) {
        directory.listFiles { file -> file.name.endsWith(EXTENSION) }.orEmpty().mapNotNull { file ->
            // Leave a file that can't be read where it is, instead of losing it for good.
            runCatching { fromJson(JSONObject(AtomicFile(file).readFully().decodeToString())) }
                .onFailure { Log.w("LocalLogbook", "Skipped an unreadable file: ${it.javaClass.simpleName}") }
                .getOrNull()
        }.associateBy(idOf)
    }.also { items.value = it }

    private suspend fun write(item: T) {
        withContext(Dispatchers.IO) {
            check(directory.isDirectory || directory.mkdirs()) { "Could not create the logbook folder." }
            val file = AtomicFile(fileFor(idOf(item)))
            val bytes = toJson(item).toString().encodeToByteArray()
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }
        items.update { it.orEmpty() + (idOf(item) to item) }
    }

    private fun fileFor(id: String) = File(directory, id + EXTENSION)

    private fun Flow<Map<String, T>>.mapToNewestFirst(): Flow<List<T>> = flow {
        collect { map -> emit(map.values.sortedByDescending { createdAt(it) }) }
    }

    private fun createdAt(item: T): Timestamp = when (item) {
        is Waypoint -> item.createdAt
        is RecordedTrack -> item.createdAt
        else -> null
    } ?: Timestamp(0, 0)

    private companion object {
        const val EXTENSION = ".json"
    }
}

private fun JSONObject.putTime(key: String, time: Timestamp?) = put(key, time?.toDate()?.time ?: 0L)

private fun JSONObject.getTime(key: String) = Timestamp(Date(getLong(key)))

private fun waypointToJson(waypoint: Waypoint) = JSONObject()
    .put("id", waypoint.id)
    .put("name", waypoint.name)
    .put("category", waypoint.category)
    .put("latitude", waypoint.latitude)
    .put("longitude", waypoint.longitude)
    .put("elevationMeters", waypoint.elevationMeters)
    .put("notes", waypoint.notes)
    .putTime("createdAt", waypoint.createdAt)
    .putTime("updatedAt", waypoint.updatedAt)

private fun waypointFromJson(json: JSONObject) = Waypoint(
    id = json.getString("id"),
    name = json.getString("name"),
    category = json.getString("category"),
    latitude = json.getDouble("latitude"),
    longitude = json.getDouble("longitude"),
    elevationMeters = json.getDouble("elevationMeters"),
    notes = json.getString("notes"),
    createdAt = json.getTime("createdAt"),
    updatedAt = json.getTime("updatedAt")
)

private fun trackToJson(track: RecordedTrack) = JSONObject()
    .put("id", track.id)
    .put("name", track.name)
    .put("notes", track.notes)
    .put("distanceMeters", track.distanceMeters)
    .put("elevationGainMeters", track.elevationGainMeters)
    .put("elevationLossMeters", track.elevationLossMeters)
    .put("minElevationMeters", track.minElevationMeters)
    .put("maxElevationMeters", track.maxElevationMeters)
    .put("durationMillis", track.durationMillis)
    .put("points", JSONArray(track.points.map { JSONObject(it) }))
    .putTime("createdAt", track.createdAt)
    .putTime("updatedAt", track.updatedAt)

private fun trackFromJson(json: JSONObject): RecordedTrack {
    val points = json.getJSONArray("points")
    return RecordedTrack(
        id = json.getString("id"),
        name = json.getString("name"),
        notes = json.getString("notes"),
        distanceMeters = json.getDouble("distanceMeters"),
        elevationGainMeters = json.getDouble("elevationGainMeters"),
        elevationLossMeters = json.getDouble("elevationLossMeters"),
        minElevationMeters = json.getDouble("minElevationMeters"),
        maxElevationMeters = json.getDouble("maxElevationMeters"),
        durationMillis = json.getLong("durationMillis"),
        points = List(points.length()) { index ->
            val point = points.getJSONObject(index)
            TrackPoint(
                lat = point.getDouble("lat"),
                lon = point.getDouble("lon"),
                ele = point.getDouble("ele"),
                timestampMs = point.getLong("t")
            ).toFirestoreMap()
        },
        createdAt = json.getTime("createdAt"),
        updatedAt = json.getTime("updatedAt")
    )
}
