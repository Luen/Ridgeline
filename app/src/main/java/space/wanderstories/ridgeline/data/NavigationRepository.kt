package space.wanderstories.ridgeline.data

import android.content.Context
import space.wanderstories.ridgeline.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class NavigationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : LogbookRepository {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val writes = WriteTracker()

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    override fun observeWaypoints(userId: String): Flow<List<Waypoint>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/waypoints"
        emitAll(
            db.collection("users").document(userId).collection("waypoints")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Waypoint::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override fun observeTracks(userId: String): Flow<List<RecordedTrack>> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val path = "users/$userId/tracks"
        emitAll(
            db.collection("users").document(userId).collection("tracks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RecordedTrack::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    override suspend fun addWaypoint(
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ): Result<SyncState> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/waypoints"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Waypoint name cannot be empty." }
            require(latitude in -90.0..90.0) { "Latitude must be between -90 and 90." }
            require(longitude in -180.0..180.0) { "Longitude must be between -180 and 180." }
            val clampedEle = elevationMeters.coerceIn(-500.0, 9000.0)
            val cleanNotes = notes.trim().take(500)

            val docRef = db.collection("users").document(uid).collection("waypoints").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "category" to category.name,
                "latitude" to latitude,
                "longitude" to longitude,
                "elevationMeters" to clampedEle,
                "notes" to cleanNotes,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            Result.success(
                writes.await(docRef.set(payload)) { handleFirestoreError(it, OperationType.CREATE, docPath) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateWaypoint(
        waypointId: String,
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ): Result<SyncState> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/waypoints/$waypointId"
        return try {
            val uid = requireUserId()
            require(waypointId.isNotBlank()) { "Waypoint ID must not be blank." }
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "Waypoint name cannot be empty." }
            require(latitude in -90.0..90.0) { "Latitude must be between -90 and 90." }
            require(longitude in -180.0..180.0) { "Longitude must be between -180 and 180." }
            val clampedEle = elevationMeters.coerceIn(-500.0, 9000.0)
            val cleanNotes = notes.trim().take(500)

            val docRef = db.collection("users").document(uid)
                .collection("waypoints").document(waypointId)
            docPath = docRef.path
            val update = docRef.update(
                mapOf(
                    "name" to cleanName,
                    "category" to category.name,
                    "latitude" to latitude,
                    "longitude" to longitude,
                    "elevationMeters" to clampedEle,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            Result.success(
                writes.await(update) { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteWaypoint(waypointId: String): Result<SyncState> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/waypoints/$waypointId"
        return try {
            val uid = requireUserId()
            require(waypointId.isNotBlank()) { "Waypoint ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("waypoints").document(waypointId)
            docPath = docRef.path
            Result.success(
                writes.await(docRef.delete()) { handleFirestoreError(it, OperationType.DELETE, docPath) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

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
    ): Result<SyncState> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tracks"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(100)
            require(cleanName.isNotEmpty()) { "Track name cannot be empty." }
            val cleanNotes = notes.trim().take(500)
            val sampled = downsampleTrackPoints(rawPoints, maxPoints = 480)
                .map { it.toFirestoreMap() }

            val docRef = db.collection("users").document(uid).collection("tracks").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "notes" to cleanNotes,
                "distanceMeters" to distanceMeters.coerceIn(0.0, 1000000.0),
                "elevationGainMeters" to elevationGainMeters.coerceIn(0.0, 50000.0),
                "elevationLossMeters" to elevationLossMeters.coerceIn(0.0, 50000.0),
                "minElevationMeters" to minElevationMeters.coerceIn(-500.0, 9000.0),
                "maxElevationMeters" to maxElevationMeters.coerceIn(-500.0, 9000.0),
                "durationMillis" to durationMillis.coerceIn(0L, 31536000000L),
                "points" to sampled,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            Result.success(
                writes.await(docRef.set(payload)) { handleFirestoreError(it, OperationType.CREATE, docPath) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateTrackMetadata(
        trackId: String,
        name: String,
        notes: String
    ): Result<SyncState> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tracks/$trackId"
        return try {
            val uid = requireUserId()
            require(trackId.isNotBlank()) { "Track ID must not be blank." }
            val cleanName = name.trim().take(100)
            require(cleanName.isNotEmpty()) { "Track name cannot be empty." }
            val cleanNotes = notes.trim().take(500)

            val docRef = db.collection("users").document(uid)
                .collection("tracks").document(trackId)
            docPath = docRef.path
            val update = docRef.update(
                mapOf(
                    "name" to cleanName,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            Result.success(
                writes.await(update) { handleFirestoreError(it, OperationType.UPDATE, docPath) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun deleteTrack(trackId: String): Result<SyncState> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tracks/$trackId"
        return try {
            val uid = requireUserId()
            require(trackId.isNotBlank()) { "Track ID must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("tracks").document(trackId)
            docPath = docRef.path
            Result.success(
                writes.await(docRef.delete()) { handleFirestoreError(it, OperationType.DELETE, docPath) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    /** Copies a waypoint saved without an account, keeping its ID and date so a retry is harmless. */
    suspend fun importWaypoint(waypoint: Waypoint): Result<SyncState> =
        importDocument("waypoints", waypoint.id) { uid ->
            mapOf(
                "userId" to uid,
                "name" to waypoint.name,
                "category" to waypoint.category,
                "latitude" to waypoint.latitude,
                "longitude" to waypoint.longitude,
                "elevationMeters" to waypoint.elevationMeters,
                "notes" to waypoint.notes,
                "createdAt" to waypoint.createdAt,
                "updatedAt" to waypoint.updatedAt
            )
        }

    /** Copies a track saved without an account, keeping its ID and date so a retry is harmless. */
    suspend fun importTrack(track: RecordedTrack): Result<SyncState> =
        importDocument("tracks", track.id) { uid ->
            mapOf(
                "userId" to uid,
                "name" to track.name,
                "notes" to track.notes,
                "distanceMeters" to track.distanceMeters,
                "elevationGainMeters" to track.elevationGainMeters,
                "elevationLossMeters" to track.elevationLossMeters,
                "minElevationMeters" to track.minElevationMeters,
                "maxElevationMeters" to track.maxElevationMeters,
                "durationMillis" to track.durationMillis,
                "points" to track.points,
                "createdAt" to track.createdAt,
                "updatedAt" to track.updatedAt
            )
        }

    private suspend fun importDocument(
        collection: String,
        id: String,
        payload: (uid: String) -> Map<String, Any?>
    ): Result<SyncState> {
        val path = "users/-/$collection"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection(collection).document(id)
            Result.success(
                writes.await(docRef.set(payload(uid))) { handleFirestoreError(it, OperationType.CREATE, path) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes every waypoint and track, then the account itself.
     *
     * The account goes last so that a failure part-way leaves the user signed in and able to retry.
     * Firebase requires a recent sign-in, so reauthenticate before calling this.
     */
    override suspend fun deleteAccount(): Result<Unit> {
        return try {
            val uid = requireUserId()
            deleteAllDocuments(uid, "waypoints")
            deleteAllDocuments(uid, "tracks")
            checkNotNull(auth.currentUser).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/-/account")
            Result.failure(e)
        }
    }

    private suspend fun deleteAllDocuments(uid: String, collection: String) {
        val documents = db.collection("users").document(uid).collection(collection)
        while (true) {
            // Source.SERVER fails when offline, instead of queueing deletes that never complete.
            val page = documents.limit(DELETE_BATCH_SIZE).get(Source.SERVER).await()
            if (page.isEmpty) return
            val batch = db.batch()
            page.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
        }
    }

    private companion object {
        const val DELETE_BATCH_SIZE = 200L
    }
}
