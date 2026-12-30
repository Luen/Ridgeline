package space.wanderstories.ridgeline.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Looper
import androidx.core.content.ContextCompat
import space.wanderstories.ridgeline.domain.GeoMath
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LocationTelemetry(
    val latitude: Double = 46.8523,   // Default fallback view (Mt. Rainier Alpine Basin) until GPS fixes
    val longitude: Double = -121.7603,
    val altitudeMeters: Double = 1650.0,
    val accuracyMeters: Float = 0f,
    val speedMps: Float = 0f,
    val gpsBearingDeg: Float = 0f,
    val declinationDeg: Float = 14.2f,
    val hasGpsFix: Boolean = false,
    val timestampMs: Long = 0L
)

data class CompassTelemetry(
    val magneticAzimuthDeg: Float = 0f,
    val trueAzimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val slopeAngleDeg: Float = 0f,
    val accuracyLevel: Int = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
    val hasHardwareCompass: Boolean = true
)

data class BarometerTelemetry(
    val pressureHpa: Float = 1013.25f,
    val barometricAltitudeMeters: Float = 0f,
    val hasBarometer: Boolean = false
)

class BackcountrySensorManager(context: Context) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)

    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val pressureSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    private val _location = MutableStateFlow(LocationTelemetry())
    val location: StateFlow<LocationTelemetry> = _location.asStateFlow()

    private val _compass = MutableStateFlow(
        CompassTelemetry(
            hasHardwareCompass = (rotationSensor != null) || (accelSensor != null && magnetSensor != null)
        )
    )
    val compass: StateFlow<CompassTelemetry> = _compass.asStateFlow()

    private val _barometer = MutableStateFlow(
        BarometerTelemetry(hasBarometer = pressureSensor != null)
    )
    val barometer: StateFlow<BarometerTelemetry> = _barometer.asStateFlow()

    @Volatile
    private var seaLevelPressureHpa: Float = 1013.25f

    private var sensorsStarted = false
    private var locationStarted = false

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private var hasGravity = false
    private var hasGeomagnetic = false

    // Circular low-pass filter state for smooth azimuth without 0/360 jump artifacts
    private var smoothSin = 0.0
    private var smoothCos = 1.0
    private var smoothPitch = 0f
    private var smoothRoll = 0f
    private var isAzimuthInitialized = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { applyLocation(it) }
        }
    }

    fun updateSeaLevelPressure(hpa: Double) {
        seaLevelPressureHpa = hpa.toFloat().coerceIn(900f, 1100f)
        val current = _barometer.value
        if (current.hasBarometer) {
            val alt = SensorManager.getAltitude(seaLevelPressureHpa, current.pressureHpa)
            _barometer.value = current.copy(barometricAltitudeMeters = alt)
        }
    }

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun startSensors() {
        if (sensorsStarted) return
        sensorsStarted = true
        if (rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            accelSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
            magnetSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        }
        pressureSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        if (locationStarted || !hasLocationPermission()) return
        locationStarted = true

        fusedClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) applyLocation(loc)
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
            .setMinUpdateIntervalMillis(1000L)
            .setMinUpdateDistanceMeters(1.5f)
            .build()

        runCatching {
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        }
    }

    fun stopSensors() {
        if (!sensorsStarted) return
        sensorManager.unregisterListener(this)
        sensorsStarted = false
    }

    fun stopAll() {
        stopSensors()
        if (locationStarted) {
            runCatching { fusedClient.removeLocationUpdates(locationCallback) }
            locationStarted = false
        }
    }

    private fun applyLocation(loc: Location) {
        val field = GeomagneticField(
            loc.latitude.toFloat(),
            loc.longitude.toFloat(),
            loc.altitude.toFloat(),
            loc.time.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        val decl = field.declination
        _location.value = LocationTelemetry(
            latitude = loc.latitude,
            longitude = loc.longitude,
            altitudeMeters = if (loc.hasAltitude()) loc.altitude else _location.value.altitudeMeters,
            accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else 0f,
            speedMps = if (loc.hasSpeed()) loc.speed else 0f,
            gpsBearingDeg = if (loc.hasBearing()) loc.bearing else _location.value.gpsBearingDeg,
            declinationDeg = decl,
            hasGpsFix = true,
            timestampMs = loc.time.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        val c = _compass.value
        _compass.value = c.copy(
            trueAzimuthDeg = GeoMath.normalizeDegrees(c.magneticAzimuthDeg.toDouble() + decl).toFloat()
        )
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                updateOrientation(
                    azimuthRad = orientationAngles[0],
                    pitchRad = orientationAngles[1],
                    rollRad = orientationAngles[2]
                )
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val alpha = 0.8f
                gravity[0] = alpha * gravity[0] + (1 - alpha) * event.values[0]
                gravity[1] = alpha * gravity[1] + (1 - alpha) * event.values[1]
                gravity[2] = alpha * gravity[2] + (1 - alpha) * event.values[2]
                hasGravity = true
                computeFallbackOrientation()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val alpha = 0.8f
                geomagnetic[0] = alpha * geomagnetic[0] + (1 - alpha) * event.values[0]
                geomagnetic[1] = alpha * geomagnetic[1] + (1 - alpha) * event.values[1]
                geomagnetic[2] = alpha * geomagnetic[2] + (1 - alpha) * event.values[2]
                hasGeomagnetic = true
                computeFallbackOrientation()
            }
            Sensor.TYPE_PRESSURE -> {
                val hpa = event.values[0]
                if (hpa in 300f..1150f) {
                    val alt = SensorManager.getAltitude(seaLevelPressureHpa, hpa)
                    _barometer.value = BarometerTelemetry(
                        pressureHpa = hpa,
                        barometricAltitudeMeters = alt,
                        hasBarometer = true
                    )
                }
            }
        }
    }

    private fun computeFallbackOrientation() {
        if (!hasGravity || !hasGeomagnetic) return
        if (SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
            SensorManager.getOrientation(rotationMatrix, orientationAngles)
            updateOrientation(
                azimuthRad = orientationAngles[0],
                pitchRad = orientationAngles[1],
                rollRad = orientationAngles[2]
            )
        }
    }

    private fun updateOrientation(azimuthRad: Float, pitchRad: Float, rollRad: Float) {
        val rawAzDeg = GeoMath.normalizeDegrees(Math.toDegrees(azimuthRad.toDouble()))
        val rawSin = sin(Math.toRadians(rawAzDeg))
        val rawCos = cos(Math.toRadians(rawAzDeg))

        if (!isAzimuthInitialized) {
            smoothSin = rawSin
            smoothCos = rawCos
            isAzimuthInitialized = true
        } else {
            val alpha = 0.16
            smoothSin += alpha * (rawSin - smoothSin)
            smoothCos += alpha * (rawCos - smoothCos)
        }

        val magAz = GeoMath.normalizeDegrees(Math.toDegrees(atan2(smoothSin, smoothCos))).toFloat()
        val decl = _location.value.declinationDeg
        val trueAz = GeoMath.normalizeDegrees(magAz.toDouble() + decl).toFloat()

        val pitchDeg = Math.toDegrees(pitchRad.toDouble()).toFloat()
        val rollDeg = Math.toDegrees(rollRad.toDouble()).toFloat()
        smoothPitch += 0.2f * (pitchDeg - smoothPitch)
        smoothRoll += 0.2f * (rollDeg - smoothRoll)

        // Combined tilt/slope inclination angle (0° flat .. 90° vertical)
        val slope = sqrt(smoothPitch * smoothPitch + smoothRoll * smoothRoll)
            .coerceIn(0f, 90f)

        _compass.value = _compass.value.copy(
            magneticAzimuthDeg = magAz,
            trueAzimuthDeg = trueAz,
            pitchDeg = abs(smoothPitch),
            rollDeg = smoothRoll,
            slopeAngleDeg = slope
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD || sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
            _compass.value = _compass.value.copy(accuracyLevel = accuracy)
        }
    }
}
