package space.wanderstories.ridgeline.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import space.wanderstories.ridgeline.data.AppSettings
import space.wanderstories.ridgeline.data.MapLayerType
import space.wanderstories.ridgeline.data.LogbookRepository
import space.wanderstories.ridgeline.data.PreferencesRepository
import space.wanderstories.ridgeline.data.RecordedTrack
import space.wanderstories.ridgeline.data.SyncState
import space.wanderstories.ridgeline.data.TrackPoint
import space.wanderstories.ridgeline.data.UiState
import space.wanderstories.ridgeline.data.Waypoint
import space.wanderstories.ridgeline.data.WaypointCategory
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.domain.GpxParser
import space.wanderstories.ridgeline.domain.MAX_MAP_ZOOM
import space.wanderstories.ridgeline.domain.TopoTileManager
import space.wanderstories.ridgeline.domain.planOfflineTiles
import space.wanderstories.ridgeline.sensors.BackcountrySensorManager
import space.wanderstories.ridgeline.sensors.BarometerTelemetry
import space.wanderstories.ridgeline.sensors.CompassTelemetry
import space.wanderstories.ridgeline.sensors.LocationTelemetry
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

data class RecordingSessionState(
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val isSaving: Boolean = false,
    val points: List<TrackPoint> = emptyList(),
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val elevationLossMeters: Double = 0.0,
    val minElevationMeters: Double = 0.0,
    val maxElevationMeters: Double = 0.0,
    val elapsedMillis: Long = 0L
)

data class OfflineCacheProgress(
    val isDownloading: Boolean = false,
    val completedTiles: Int = 0,
    val totalTiles: Int = 0,
    val cachedTileCount: Int = 0,
    val cachedBytes: Long = 0L
)

data class NavigationOverlayState(
    val activeTargetWaypoint: Waypoint? = null,
    val lockedBearingDeg: Double? = null,
    val bearingOriginLat: Double? = null,
    val bearingOriginLon: Double? = null,
    val displayedTrack: RecordedTrack? = null,
    val backtrackPoints: List<TrackPoint> = emptyList(),
    val isBacktrackActive: Boolean = false,
    val isPlanningRoute: Boolean = false,
    val plannedRoutePoints: List<TrackPoint> = emptyList(),
    val mapCenterLat: Double = 46.8523,
    val mapCenterLon: Double = -121.7603,
    val mapZoom: Double = 13.0,
    val followGps: Boolean = true,
    val courseUpMode: Boolean = false
)

class RidgelineViewModel(
    private val repository: LogbookRepository,
    private val preferences: PreferencesRepository,
    val tileManager: TopoTileManager,
    private val sensorManager: BackcountrySensorManager,
    val currentUserId: String,
    /** True when there is no account, so everything stays on this phone. */
    val isLocalOnly: Boolean,
    private val moveLocalLogbookToAccount: suspend () -> Int,
    private val startRecordingService: (isPaused: Boolean) -> Unit,
    private val stopRecordingService: () -> Unit
) : ViewModel() {

    val location: StateFlow<LocationTelemetry> = sensorManager.location
    val compass: StateFlow<CompassTelemetry> = sensorManager.compass
    val barometer: StateFlow<BarometerTelemetry> = sensorManager.barometer

    val settings: StateFlow<AppSettings> = preferences.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = AppSettings()
        )

    val waypointsState: StateFlow<UiState<List<Waypoint>>> = repository.observeWaypoints(currentUserId)
        .map<List<Waypoint>, UiState<List<Waypoint>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing waypoints", rootError)
            emit(UiState.Error(rootError.message ?: "Unable to sync waypoints"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val tracksState: StateFlow<UiState<List<RecordedTrack>>> = repository.observeTracks(currentUserId)
        .map<List<RecordedTrack>, UiState<List<RecordedTrack>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing tracks", rootError)
            emit(UiState.Error(rootError.message ?: "Unable to sync recorded tracks"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _recording = MutableStateFlow(RecordingSessionState())
    val recording: StateFlow<RecordingSessionState> = _recording.asStateFlow()

    private val _navOverlay = MutableStateFlow(NavigationOverlayState())
    val navOverlay: StateFlow<NavigationOverlayState> = _navOverlay.asStateFlow()

    private val _cacheProgress = MutableStateFlow(OfflineCacheProgress())
    val cacheProgress: StateFlow<OfflineCacheProgress> = _cacheProgress.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(sensorManager.hasLocationPermission())
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private var timerJob: Job? = null
    private var lastTickMillis: Long = 0L

    init {
        if (sensorManager.hasLocationPermission()) {
            sensorManager.startLocationUpdates()
        }
        refreshCacheStats()

        viewModelScope.launch {
            val moved = moveLocalLogbookToAccount()
            if (moved > 0) showBanner("Moved $moved saved item${if (moved == 1) "" else "s"} from this phone to your account")
        }

        // Keep barometer calibration synced with saved preference
        viewModelScope.launch {
            settings.collect { appSettings ->
                sensorManager.updateSeaLevelPressure(appSettings.seaLevelPressureHpa)
            }
        }

        // Feed live GPS fixes into map camera follow + active track recording
        viewModelScope.launch {
            location.collect { loc ->
                if (loc.hasGpsFix) {
                    if (_navOverlay.value.followGps) {
                        _navOverlay.update {
                            it.copy(mapCenterLat = loc.latitude, mapCenterLon = loc.longitude)
                        }
                    }
                    appendRecordingPointIfActive(loc)
                }
            }
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _hasLocationPermission.value = granted || sensorManager.hasLocationPermission()
        if (_hasLocationPermission.value) {
            sensorManager.startLocationUpdates()
        }
    }

    /** The compass and barometer are only needed on screen. Location keeps running for recording. */
    fun onScreenVisible() {
        sensorManager.startSensors()
        sensorManager.startLocationUpdates()
    }

    fun onScreenHidden() = sensorManager.stopSensors()

    /** This view model outlives a switch to an account, so stop its GPS until it is shown again. */
    fun onLeavingForSignIn() = sensorManager.stopAll()

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun showBanner(msg: String) {
        _bannerMessage.value = msg
    }

    // --- Map Camera Controls ---
    fun panMap(newLat: Double, newLon: Double) {
        _navOverlay.update {
            it.copy(
                mapCenterLat = newLat.coerceIn(-85.0, 85.0),
                mapCenterLon = ((newLon + 540.0) % 360.0) - 180.0,
                followGps = false
            )
        }
    }

    fun setMapZoom(zoom: Double) {
        _navOverlay.update { it.copy(mapZoom = zoom.coerceIn(5.0, 17.0)) }
    }

    fun recenterOnGps() {
        val loc = location.value
        _navOverlay.update {
            it.copy(
                mapCenterLat = loc.latitude,
                mapCenterLon = loc.longitude,
                followGps = true
            )
        }
    }

    fun centerMapOn(lat: Double, lon: Double, zoom: Double? = null) {
        _navOverlay.update {
            it.copy(
                mapCenterLat = lat.coerceIn(-85.0, 85.0),
                mapCenterLon = lon.coerceIn(-180.0, 180.0),
                mapZoom = zoom ?: it.mapZoom.coerceAtLeast(13.5),
                followGps = false
            )
        }
    }

    fun toggleCourseUp() {
        _navOverlay.update { it.copy(courseUpMode = !it.courseUpMode) }
    }

    // --- Sight-n-Go Bearing Lock & Go-To Waypoint ---
    fun lockBearing(bearingTrueDeg: Double) {
        val loc = location.value
        _navOverlay.update {
            it.copy(
                lockedBearingDeg = GeoMath.normalizeDegrees(bearingTrueDeg),
                bearingOriginLat = loc.latitude,
                bearingOriginLon = loc.longitude
            )
        }
        showBanner("Bearing locked at ${GeoMath.normalizeDegrees(bearingTrueDeg).toInt()}°T")
    }

    fun clearBearingLock() {
        _navOverlay.update {
            it.copy(lockedBearingDeg = null, bearingOriginLat = null, bearingOriginLon = null)
        }
    }

    fun navigateToWaypoint(waypoint: Waypoint) {
        _navOverlay.update {
            it.copy(
                activeTargetWaypoint = waypoint,
                mapCenterLat = waypoint.latitude,
                mapCenterLon = waypoint.longitude,
                followGps = false
            )
        }
        showBanner("Navigating to ${waypoint.name}")
    }

    fun clearActiveWaypoint() {
        _navOverlay.update { it.copy(activeTargetWaypoint = null) }
    }

    // --- Backtrack / Retrace Mode ---
    fun startBacktrackFromRecording() {
        val pts = _recording.value.points
        if (pts.size < 2) {
            showBanner("Record at least 2 breadcrumbs to activate Backtrack")
            return
        }
        val reversed = pts.reversed()
        _navOverlay.update {
            it.copy(
                backtrackPoints = reversed,
                isBacktrackActive = true
            )
        }
        showBanner("Backtrack active: following ${reversed.size} breadcrumbs to start")
    }

    fun startBacktrackFromTrack(track: RecordedTrack) {
        val pts = track.parsedPoints()
        if (pts.size < 2) {
            showBanner("Track has too few points for Backtrack")
            return
        }
        val reversed = pts.reversed()
        val focus = reversed.first()
        _navOverlay.update {
            it.copy(
                displayedTrack = track,
                backtrackPoints = reversed,
                isBacktrackActive = true,
                mapCenterLat = focus.lat,
                mapCenterLon = focus.lon,
                followGps = false
            )
        }
        showBanner("Backtrack active along ${track.name}")
    }

    fun stopBacktrack() {
        _navOverlay.update { it.copy(isBacktrackActive = false, backtrackPoints = emptyList()) }
    }

    fun showTrackOnMap(track: RecordedTrack?) {
        val first = track?.parsedPoints()?.firstOrNull()
        _navOverlay.update {
            it.copy(
                displayedTrack = track,
                mapCenterLat = first?.lat ?: it.mapCenterLat,
                mapCenterLon = first?.lon ?: it.mapCenterLon,
                mapZoom = if (first != null) 13.5 else it.mapZoom,
                followGps = first == null
            )
        }
    }

    // --- Interactive Map Route Planner & Measure Tool ---
    fun toggleRoutePlanning() {
        val currentlyPlanning = _navOverlay.value.isPlanningRoute
        if (currentlyPlanning) {
            _navOverlay.update { it.copy(isPlanningRoute = false, plannedRoutePoints = emptyList()) }
        } else {
            _navOverlay.update {
                it.copy(
                    isPlanningRoute = true,
                    plannedRoutePoints = emptyList(),
                    followGps = false
                )
            }
            showBanner("Tap the map to plot off-track route legs")
        }
    }

    fun addPlannedRoutePoint(lat: Double, lon: Double) {
        val pt = TrackPoint(
            lat = lat.coerceIn(-90.0, 90.0),
            lon = lon.coerceIn(-180.0, 180.0),
            ele = location.value.altitudeMeters,
            timestampMs = System.currentTimeMillis()
        )
        _navOverlay.update { cur ->
            if (!cur.isPlanningRoute) cur
            else cur.copy(plannedRoutePoints = cur.plannedRoutePoints + pt)
        }
    }

    fun undoPlannedRoutePoint() {
        _navOverlay.update { cur ->
            if (cur.plannedRoutePoints.isEmpty()) cur
            else cur.copy(plannedRoutePoints = cur.plannedRoutePoints.dropLast(1))
        }
    }

    fun clearPlannedRoute() {
        _navOverlay.update { it.copy(plannedRoutePoints = emptyList()) }
    }

    fun savePlannedRoute(name: String, notes: String) {
        val pts = _navOverlay.value.plannedRoutePoints
        if (pts.size < 2) {
            showBanner("Plot at least 2 points to save a route")
            return
        }
        val parsed = GpxParser.buildParsedTrack(
            name = name.ifBlank { "Planned Off-Track Route" },
            notes = notes,
            points = pts
        )
        viewModelScope.launch {
            val res = repository.saveRecordedTrack(
                name = parsed.name,
                notes = parsed.notes,
                distanceMeters = parsed.distanceMeters,
                elevationGainMeters = parsed.elevationGainMeters,
                elevationLossMeters = parsed.elevationLossMeters,
                minElevationMeters = parsed.minElevationMeters,
                maxElevationMeters = parsed.maxElevationMeters,
                durationMillis = 0L,
                rawPoints = parsed.points
            )
            res.onSuccess { sync ->
                _navOverlay.update {
                    it.copy(
                        isPlanningRoute = false,
                        plannedRoutePoints = emptyList()
                    )
                }
                showBanner("Route \"${parsed.name}\" saved to Logbook" + sync.note())
            }.onFailure { err ->
                showBanner("Could not save route: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    // --- Bearing-Distance Waypoint Projection ---
    fun projectAndAddWaypoint(
        name: String,
        category: WaypointCategory,
        bearingDeg: Double,
        isTrueNorthBearing: Boolean,
        distanceMeters: Double,
        notes: String
    ) {
        val loc = location.value
        val trueBearing = if (isTrueNorthBearing) {
            GeoMath.normalizeDegrees(bearingDeg)
        } else {
            GeoMath.normalizeDegrees(bearingDeg + loc.declinationDeg)
        }
        val clampedDist = distanceMeters.coerceIn(1.0, 250_000.0)
        val (targetLat, targetLon) = GeoMath.destinationPoint(
            loc.latitude,
            loc.longitude,
            trueBearing,
            clampedDist
        )
        val noteWithOrigin = buildString {
            if (notes.isNotBlank()) appendLine(notes.trim())
            append("Projected ${GeoMath.formatDistance(clampedDist, settings.value.useMetricUnits)} @ ${trueBearing.toInt()}°T")
        }.take(500)

        viewModelScope.launch {
            val res = repository.addWaypoint(
                name = name.ifBlank { "Projected Pin" },
                category = category,
                latitude = targetLat,
                longitude = targetLon,
                elevationMeters = loc.altitudeMeters,
                notes = noteWithOrigin
            )
            res.onSuccess { sync ->
                centerMapOn(targetLat, targetLon, 14.0)
                showBanner("Projected \"${name.ifBlank { "Projected Pin" }}\" saved" + sync.note())
            }.onFailure { err ->
                showBanner("Projection failed: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    // --- GPX File Importer (Android SAF stream) ---
    fun importGpxFromStream(inputStream: InputStream, fallbackName: String) {
        viewModelScope.launch {
            val parsedResult = withContext(Dispatchers.IO) {
                runCatching {
                    inputStream.use { stream ->
                        GpxParser.parse(stream, fallbackTrackName = fallbackName.ifBlank { "Imported GPX Track" })
                    }
                }
            }
            parsedResult.onFailure { err ->
                Log.w(TAG, "GPX parse error", err)
                showBanner("Unable to parse GPX file: ${err.localizedMessage ?: "Invalid XML"}")
                return@launch
            }
            val bundle = parsedResult.getOrNull() ?: return@launch
            if (bundle.tracks.isEmpty() && bundle.waypoints.isEmpty()) {
                showBanner("No tracks, routes, or waypoints found in GPX")
                return@launch
            }

            var savedTracks = 0
            var savedWaypoints = 0
            var isQueued = false
            var focusLat: Double? = null
            var focusLon: Double? = null

            for (trk in bundle.tracks) {
                if (focusLat == null && trk.points.isNotEmpty()) {
                    focusLat = trk.points.first().lat
                    focusLon = trk.points.first().lon
                }
                val res = repository.saveRecordedTrack(
                    name = trk.name,
                    notes = trk.notes,
                    distanceMeters = trk.distanceMeters.coerceIn(0.0, 1_000_000.0),
                    elevationGainMeters = trk.elevationGainMeters.coerceAtLeast(0.0),
                    elevationLossMeters = trk.elevationLossMeters.coerceAtLeast(0.0),
                    minElevationMeters = trk.minElevationMeters,
                    maxElevationMeters = trk.maxElevationMeters,
                    durationMillis = trk.durationMillis.coerceIn(0L, 31_536_000_000L),
                    rawPoints = trk.points
                )
                if (res.isSuccess) savedTracks++
                if (res.getOrNull() == SyncState.QUEUED) isQueued = true
            }

            for (wpt in bundle.waypoints) {
                if (focusLat == null) {
                    focusLat = wpt.latitude
                    focusLon = wpt.longitude
                }
                val res = repository.addWaypoint(
                    name = wpt.name,
                    category = wpt.category,
                    latitude = wpt.latitude,
                    longitude = wpt.longitude,
                    elevationMeters = wpt.elevationMeters,
                    notes = wpt.notes
                )
                if (res.isSuccess) savedWaypoints++
                if (res.getOrNull() == SyncState.QUEUED) isQueued = true
            }

            if (focusLat != null && focusLon != null) {
                centerMapOn(focusLat, focusLon, 13.5)
            }

            val summary = buildList {
                if (savedTracks > 0) add("$savedTracks track${if (savedTracks == 1) "" else "s"}")
                if (savedWaypoints > 0) add("$savedWaypoints waypoint${if (savedWaypoints == 1) "" else "s"}")
            }.joinToString(" & ")

            val sync = if (isQueued) SyncState.QUEUED else SyncState.SYNCED
            showBanner(
                if (summary.isNotEmpty()) "Imported $summary" + sync.note() else "GPX import failed to save"
            )
        }
    }

    fun focusMapCoordinate(lat: Double, lon: Double) {
        centerMapOn(lat, lon, 14.0)
    }

    // --- Live GPS Track Recording ---
    fun startTrackRecording() {
        if (!sensorManager.hasLocationPermission()) {
            showBanner("Allow location access to record a track")
            return
        }
        val loc = location.value
        val seedPoints = if (loc.hasGpsFix) {
            listOf(
                TrackPoint(
                    lat = loc.latitude,
                    lon = loc.longitude,
                    ele = loc.altitudeMeters,
                    timestampMs = System.currentTimeMillis()
                )
            )
        } else {
            emptyList()
        }
        _recording.value = RecordingSessionState(
            isRecording = true,
            isPaused = false,
            points = seedPoints,
            minElevationMeters = loc.altitudeMeters,
            maxElevationMeters = loc.altitudeMeters
        )
        startElapsedTimer()
        if (updateRecordingService(isPaused = false)) {
            showBanner("Track recording started")
        } else {
            showBanner("Recording started. Keep Ridgeline open: it can't record in the background")
        }
    }

    fun togglePauseRecording() {
        val cur = _recording.value
        if (!cur.isRecording || cur.isSaving) return
        if (cur.isPaused) {
            _recording.update { it.copy(isPaused = false) }
            startElapsedTimer()
        } else {
            timerJob?.cancel()
            _recording.update { it.copy(isPaused = true) }
        }
        updateRecordingService(isPaused = !cur.isPaused)
    }

    /** Android hides a notification posted before permission was granted, so post it again. */
    fun refreshRecordingNotification() {
        val cur = _recording.value
        if (cur.isRecording) updateRecordingService(isPaused = cur.isPaused)
    }

    private fun updateRecordingService(isPaused: Boolean): Boolean =
        runCatching { startRecordingService(isPaused) }
            .onFailure { Log.w(TAG, "Recording service unavailable: ${it.javaClass.simpleName}") }
            .isSuccess

    private fun endRecording() {
        timerJob?.cancel()
        _recording.value = RecordingSessionState()
        stopRecordingService()
    }

    fun discardRecording() {
        if (_recording.value.isSaving) return
        endRecording()
        showBanner("Recording discarded")
    }

    fun saveRecording(name: String, notes: String) {
        val session = _recording.value
        if (!session.isRecording || session.isSaving) return
        if (session.points.isEmpty()) {
            showBanner("No GPS position recorded yet, so there is nothing to save")
            return
        }
        timerJob?.cancel()
        _recording.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val result = repository.saveRecordedTrack(
                name = name.ifBlank { "Backcountry Track" },
                notes = notes,
                distanceMeters = session.distanceMeters,
                elevationGainMeters = session.elevationGainMeters,
                elevationLossMeters = session.elevationLossMeters,
                minElevationMeters = session.minElevationMeters,
                maxElevationMeters = session.maxElevationMeters,
                durationMillis = session.elapsedMillis,
                rawPoints = session.points
            )
            result.onSuccess { sync ->
                endRecording()
                showBanner(
                    when (sync) {
                        SyncState.SYNCED -> "Track saved & synced"
                        SyncState.QUEUED -> "Track saved on this phone. It will sync when you're online"
                        SyncState.LOCAL -> "Track saved on this phone"
                    }
                )
            }.onFailure { err ->
                _recording.update { it.copy(isSaving = false) }
                if (!_recording.value.isPaused) startElapsedTimer()
                showBanner("Save failed: ${err.localizedMessage ?: "Check connection"}")
            }
        }
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        lastTickMillis = System.currentTimeMillis()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val now = System.currentTimeMillis()
                val delta = (now - lastTickMillis).coerceAtLeast(0L)
                lastTickMillis = now
                _recording.update { state ->
                    if (state.isRecording && !state.isPaused) {
                        state.copy(elapsedMillis = state.elapsedMillis + delta)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun appendRecordingPointIfActive(loc: LocationTelemetry) {
        val state = _recording.value
        if (!state.isRecording || state.isPaused || state.isSaving) return
        // Reject very noisy fixes if we already have points
        if (loc.accuracyMeters > 35f && state.points.isNotEmpty()) return

        val newPt = TrackPoint(
            lat = loc.latitude,
            lon = loc.longitude,
            ele = loc.altitudeMeters,
            timestampMs = loc.timestampMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        val prev = state.points.lastOrNull()
        if (prev == null) {
            _recording.update {
                it.copy(
                    points = listOf(newPt),
                    minElevationMeters = newPt.ele,
                    maxElevationMeters = newPt.ele
                )
            }
            return
        }
        val segDist = GeoMath.distanceMeters(prev.lat, prev.lon, newPt.lat, newPt.lon)
        // Filter stationary GPS jitter (< 4m movement)
        if (segDist < 4.0) return

        val dEle = newPt.ele - prev.ele
        // Smooth elevation hysteresis (> 2.5m delta)
        val gain = if (dEle > 2.5) dEle else 0.0
        val loss = if (dEle < -2.5) -dEle else 0.0

        _recording.update { cur ->
            cur.copy(
                points = cur.points + newPt,
                distanceMeters = cur.distanceMeters + segDist,
                elevationGainMeters = cur.elevationGainMeters + gain,
                elevationLossMeters = cur.elevationLossMeters + loss,
                minElevationMeters = minOf(cur.minElevationMeters, newPt.ele),
                maxElevationMeters = maxOf(cur.maxElevationMeters, newPt.ele)
            )
        }
    }

    // --- Waypoint & Track Firestore CRUD ---
    fun addWaypoint(
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ) {
        viewModelScope.launch {
            val res = repository.addWaypoint(
                name = name,
                category = category,
                latitude = latitude,
                longitude = longitude,
                elevationMeters = elevationMeters,
                notes = notes
            )
            res.onSuccess { sync ->
                showBanner("Waypoint \"$name\" saved" + sync.note())
            }.onFailure { err ->
                showBanner("Failed to save waypoint: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun updateWaypoint(
        waypointId: String,
        name: String,
        category: WaypointCategory,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double,
        notes: String
    ) {
        viewModelScope.launch {
            val res = repository.updateWaypoint(
                waypointId = waypointId,
                name = name,
                category = category,
                latitude = latitude,
                longitude = longitude,
                elevationMeters = elevationMeters,
                notes = notes
            )
            res.onSuccess { sync ->
                showBanner("Waypoint updated" + sync.note())
            }.onFailure { err ->
                showBanner("Update failed: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun deleteWaypoint(waypointId: String) {
        viewModelScope.launch {
            if (_navOverlay.value.activeTargetWaypoint?.id == waypointId) {
                clearActiveWaypoint()
            }
            val res = repository.deleteWaypoint(waypointId)
            res.onSuccess { sync -> showBanner("Waypoint removed" + sync.note()) }
                .onFailure { err -> showBanner("Delete failed: ${err.localizedMessage ?: "Error"}") }
        }
    }

    fun updateTrackMetadata(trackId: String, name: String, notes: String) {
        viewModelScope.launch {
            val res = repository.updateTrackMetadata(trackId, name, notes)
            res.onSuccess { sync -> showBanner("Track updated" + sync.note()) }
                .onFailure { err -> showBanner("Update failed: ${err.localizedMessage ?: "Error"}") }
        }
    }

    fun deleteTrack(trackId: String) {
        viewModelScope.launch {
            if (_navOverlay.value.displayedTrack?.id == trackId) {
                showTrackOnMap(null)
            }
            val res = repository.deleteTrack(trackId)
            res.onSuccess { sync -> showBanner("Track deleted" + sync.note()) }
                .onFailure { err -> showBanner("Delete failed: ${err.localizedMessage ?: "Error"}") }
        }
    }

    // --- Account ---
    private val _isDeletingAccount = MutableStateFlow(false)
    val isDeletingAccount: StateFlow<Boolean> = _isDeletingAccount.asStateFlow()

    /** Call only after the user has confirmed and reauthenticated. */
    fun deleteAccount() {
        if (_isDeletingAccount.value) return
        _isDeletingAccount.value = true
        viewModelScope.launch {
            repository.deleteAccount()
                .onSuccess {
                    discardRecording()
                    tileManager.clearCache()
                }
                .onFailure {
                    showBanner("Couldn't finish deleting your account. Check your connection and try again.")
                }
            _isDeletingAccount.value = false
        }
    }

    // --- Offline Map Caching ---
    private var offlineDownloadJob: Job? = null

    /** Saves the area on screen, given the size of the map in pixels. */
    fun cacheCurrentRegionOffline(viewWidthPx: Int, viewHeightPx: Int) {
        if (_cacheProgress.value.isDownloading) return
        val layer = settings.value.mapLayer
        if (layer == MapLayerType.OFFLINE_CONTOUR) {
            showBanner("Vector Contour Grid already works 100% offline")
            return
        }
        if (!layer.allowsOfflineDownload) {
            showBanner("${layer.label} does not allow offline downloads")
            return
        }
        val overlay = _navOverlay.value
        val plan = planOfflineTiles(
            layer = layer,
            centerLat = overlay.mapCenterLat,
            centerLon = overlay.mapCenterLon,
            viewZoom = overlay.mapZoom,
            viewWidthPx = viewWidthPx,
            viewHeightPx = viewHeightPx
        )
        _cacheProgress.update {
            it.copy(isDownloading = true, completedTiles = 0, totalTiles = plan.keys.size)
        }
        offlineDownloadJob = viewModelScope.launch {
            try {
                val count = tileManager.cacheOfflineRegion(plan) { done, total ->
                    _cacheProgress.update { it.copy(completedTiles = done, totalTiles = total) }
                }
                showBanner(
                    when {
                        count < plan.keys.size ->
                            "Saved $count of ${plan.keys.size} tiles. Check your connection and tap Cache Area again to get the rest."
                        plan.maxZoom < MAX_MAP_ZOOM ->
                            "Saved this area, except the closest zoom levels. Zoom in and cache again for more detail."
                        else -> "Saved this area at every zoom level"
                    }
                )
            } finally {
                _cacheProgress.update { it.copy(isDownloading = false) }
                refreshCacheStats()
            }
        }
    }

    fun stopOfflineDownload() {
        val job = offlineDownloadJob?.takeIf { it.isActive } ?: return
        job.cancel()
        showBanner("Download stopped. Tiles saved so far are kept.")
    }

    fun clearOfflineTileCache() {
        viewModelScope.launch {
            tileManager.clearCache()
            refreshCacheStats()
            showBanner("Offline topo cache cleared")
        }
    }

    private fun refreshCacheStats() {
        viewModelScope.launch {
            val (count, bytes) = tileManager.getCacheStats()
            _cacheProgress.update { it.copy(cachedTileCount = count, cachedBytes = bytes) }
        }
    }

    // --- Preferences ---
    fun setUseMetricUnits(enabled: Boolean) = viewModelScope.launch { preferences.setUseMetricUnits(enabled) }
    fun setUseTrueNorth(enabled: Boolean) = viewModelScope.launch { preferences.setUseTrueNorth(enabled) }
    fun setDarkTheme(enabled: Boolean) = viewModelScope.launch { preferences.setDarkTheme(enabled) }
    fun setMapLayer(layer: MapLayerType) = viewModelScope.launch { preferences.setMapLayer(layer) }
    fun setShowGridOverlay(enabled: Boolean) = viewModelScope.launch { preferences.setShowGridOverlay(enabled) }
    fun setShowRangeRings(enabled: Boolean) = viewModelScope.launch { preferences.setShowRangeRings(enabled) }
    fun calibrateBarometerWithGps() {
        val baro = barometer.value
        val loc = location.value
        if (!baro.hasBarometer) {
            showBanner("No hardware barometer detected on this device")
            return
        }
        // Invert international barometric formula: P0 = P / (1 - h / 44330)^5.255
        val factor = (1.0 - loc.altitudeMeters / 44330.0).coerceIn(0.1, 1.2)
        val estimatedSeaLevel = baro.pressureHpa / Math.pow(factor, 5.255)
        viewModelScope.launch {
            preferences.setSeaLevelPressureHpa(estimatedSeaLevel)
            showBanner("Barometer calibrated to ${loc.altitudeMeters.toInt()} m")
        }
    }

    fun setSeaLevelPressure(hpa: Double) = viewModelScope.launch {
        preferences.setSeaLevelPressureHpa(hpa)
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        stopRecordingService()
        sensorManager.stopAll()
    }

    private fun SyncState.note(): String =
        if (this == SyncState.QUEUED) ". It will sync when you're online" else ""

    private companion object {
        const val TAG = "RidgelineVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
