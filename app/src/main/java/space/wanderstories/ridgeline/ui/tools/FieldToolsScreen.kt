package space.wanderstories.ridgeline.ui.tools

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import space.wanderstories.ridgeline.BuildConfig
import space.wanderstories.ridgeline.R
import space.wanderstories.ridgeline.data.TerrainFactor
import space.wanderstories.ridgeline.data.UiState
import space.wanderstories.ridgeline.data.WaypointCategory
import space.wanderstories.ridgeline.domain.GeoMath
import space.wanderstories.ridgeline.ui.RidgelineViewModel
import space.wanderstories.ridgeline.ui.theme.TelemetryLargeStyle
import space.wanderstories.ridgeline.ui.theme.TelemetryMediumStyle
import space.wanderstories.ridgeline.ui.theme.TelemetrySmallStyle
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldToolsScreen(
    viewModel: RidgelineViewModel,
    onOpenMapTab: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val compass by viewModel.compass.collectAsStateWithLifecycle()
    val barometer by viewModel.barometer.collectAsStateWithLifecycle()
    val waypointsState by viewModel.waypointsState.collectAsStateWithLifecycle()
    val savedWaypoints = (waypointsState as? UiState.Success)?.data ?: emptyList()

    val isDeletingAccount by viewModel.isDeletingAccount.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val privacyPolicyUrl = stringResource(R.string.privacy_policy_url)
    val newIssueUrl = stringResource(R.string.feedback_github_url)

    var showProjectDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    val dd = GeoMath.formatDD(location.latitude, location.longitude)
    val dms = GeoMath.formatDMS(location.latitude, location.longitude)
    val utm = GeoMath.toUtm(location.latitude, location.longitude).format()
    val mgrs = GeoMath.toMgrs(location.latitude, location.longitude)
    val solar = remember(location.latitude, location.longitude) {
        GeoMath.computeSolarInfo(location.latitude, location.longitude)
    }

    // Naismith / Off-track estimator state
    var estDistanceKm by remember { mutableStateOf("8.5") }
    var estGainM by remember { mutableStateOf("650") }
    var estLossM by remember { mutableStateOf("400") }
    var selectedTerrain by remember { mutableStateOf(TerrainFactor.OFF_TRACK_OPEN) }

    val estMinutes = remember(estDistanceKm, estGainM, estLossM, selectedTerrain) {
        val d = (estDistanceKm.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        val g = (estGainM.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        val l = (estLossM.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
        GeoMath.estimateHikingMinutes(d, g, l, selectedTerrain)
    }

    val accountTitle = stringResource(
        if (viewModel.isLocalOnly) R.string.local_logbook_title else R.string.account_title
    )
    val accountDetail = if (viewModel.isLocalOnly) stringResource(R.string.local_logbook_body)
    else Firebase.auth.currentUser?.email ?: "Signed in with Google"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text("Backcountry Field Tools", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Offline coordinate datums, solar ephemeris, route planner & instruments",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Live Coordinates & Emergency Rescue Share Card
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Position & Datum Readout", style = MaterialTheme.typography.titleMedium)
                    }

                    CoordRow("WGS84 DD", dd)
                    CoordRow("DMS", dms)
                    CoordRow("UTM", utm)
                    CoordRow("MGRS", mgrs)

                    // Until the first fix, the location is a placeholder that must never be shared.
                    if (!location.hasGpsFix) {
                        Text(
                            text = stringResource(R.string.position_no_fix),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val text = "DD: $dd\nUTM: $utm\nMGRS: $mgrs\nElev: ${GeoMath.formatElevation(location.altitudeMeters, settings.useMetricUnits)}"
                                clipboard.setPrimaryClip(ClipData.newPlainText("Ridgeline Coordinates", text))
                                viewModel.showBanner("Coordinates copied to clipboard")
                            },
                            enabled = location.hasGpsFix,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("copy_coords_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy")
                        }
                        Button(
                            onClick = {
                                val payload = buildString {
                                    appendLine("Ridgeline Backcountry Position")
                                    appendLine("Lat/Lon: $dd")
                                    appendLine("DMS: $dms")
                                    appendLine("UTM: $utm")
                                    appendLine("MGRS: $mgrs")
                                    appendLine("Elevation: ${GeoMath.formatElevation(location.altitudeMeters, settings.useMetricUnits)}")
                                    append("Map: https://www.openstreetmap.org/?mlat=${location.latitude}&mlon=${location.longitude}#map=15/${location.latitude}/${location.longitude}")
                                }
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Backcountry GPS Position")
                                    putExtra(Intent.EXTRA_TEXT, payload)
                                }
                                context.startActivity(Intent.createChooser(intent, "Share Coordinates"))
                            },
                            enabled = location.hasGpsFix,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("share_coords_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share SOS")
                        }
                    }

                    OutlinedButton(
                        onClick = { showProjectDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("tools_project_waypoint_button")
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Project Waypoint (Bearing & Distance)")
                    }
                }
            }

            // 2. Solar Ephemeris & Barometric Altimeter Card
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Text("Daylight & Barometer", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = solar.daylightRemainingText,
                            style = TelemetrySmallStyle,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("SUNRISE", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(solar.sunriseLocal, style = TelemetryMediumStyle)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("SUNSET", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(solar.sunsetLocal, style = TelemetryMediumStyle)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("TWILIGHT END", style = TelemetrySmallStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(solar.civilTwilightEndLocal, style = TelemetryMediumStyle)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Column {
                                Text("Barometric Altimeter", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (barometer.hasBarometer) {
                                        String.format(
                                            Locale.US,
                                            "%.1f hPa  •  Baro Alt %s",
                                            barometer.pressureHpa,
                                            GeoMath.formatElevation(barometer.barometricAltitudeMeters.toDouble(), settings.useMetricUnits)
                                        )
                                    } else {
                                        "Hardware barometer unavailable on device"
                                    },
                                    style = TelemetrySmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (barometer.hasBarometer) {
                            OutlinedButton(onClick = { viewModel.calibrateBarometerWithGps() }) {
                                Text("Calibrate")
                            }
                        }
                    }
                }
            }

            // 2b. 2-Landmark Compass Resection Triangulation
            ResectionTriangulationCard(
                waypoints = savedWaypoints,
                defaultLat = location.latitude,
                defaultLon = location.longitude,
                declinationDeg = location.declinationDeg.toDouble(),
                defaultTrueNorth = settings.useTrueNorth,
                onShowOnMap = { lat, lon ->
                    viewModel.focusMapCoordinate(lat, lon)
                    onOpenMapTab()
                },
                onPinFix = { lat, lon ->
                    viewModel.addWaypoint(
                        name = "Resection Fix",
                        category = WaypointCategory.LANDMARK,
                        latitude = lat,
                        longitude = lon,
                        elevationMeters = location.altitudeMeters,
                        notes = "Triangulated from 2-landmark compass resection"
                    )
                    viewModel.focusMapCoordinate(lat, lon)
                    onOpenMapTab()
                }
            )

            // 3. Off-Track Route Time Estimator (Naismith's Rule)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Route, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text("Off-Track Time Estimator", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "${estMinutes / 60}h ${estMinutes % 60}m",
                            style = TelemetryLargeStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = estDistanceKm,
                            onValueChange = { estDistanceKm = it },
                            label = { Text("Dist (km)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = estGainM,
                            onValueChange = { estGainM = it },
                            label = { Text("Gain (m)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = estLossM,
                            onValueChange = { estLossM = it },
                            label = { Text("Loss (m)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TerrainFactor.entries.forEach { tf ->
                            FilterChip(
                                selected = selectedTerrain == tf,
                                onClick = { selectedTerrain = tf },
                                label = { Text(tf.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }

            // 4. Expedition Settings & Account Card
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Expedition Preferences", style = MaterialTheme.typography.titleMedium)
                    }

                    SettingToggleRow(
                        title = "Field Dark Theme",
                        subtitle = "Battery-saving dark alpine HUD vs Daylight Topo paper",
                        checked = settings.darkTheme,
                        onCheckedChange = { viewModel.setDarkTheme(it) }
                    )

                    SettingToggleRow(
                        title = "Metric Units (km / m)",
                        subtitle = "Switch off for Imperial miles & feet",
                        checked = settings.useMetricUnits,
                        onCheckedChange = { viewModel.setUseMetricUnits(it) }
                    )

                    SettingToggleRow(
                        title = "True North Reference",
                        subtitle = "Applies live WMM geomagnetic declination automatically",
                        checked = settings.useTrueNorth,
                        onCheckedChange = { viewModel.setUseTrueNorth(it) }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(32.dp)
                            )
                            Column {
                                Text(accountTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    accountDetail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (viewModel.isLocalOnly) Button(
                            onClick = onSignIn,
                            modifier = Modifier.testTag("sign_in_button")
                        ) {
                            Text(stringResource(R.string.action_sign_in))
                        } else Button(
                            onClick = onSignOut,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { uriHandler.openUri(privacyPolicyUrl) }) {
                            Text(stringResource(R.string.privacy_policy))
                        }
                        if (!viewModel.isLocalOnly) TextButton(
                            onClick = { showDeleteAccountDialog = true },
                            enabled = !isDeletingAccount,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.testTag("delete_account_button")
                        ) {
                            Text(
                                stringResource(
                                    if (isDeletingAccount) R.string.delete_account_in_progress
                                    else R.string.delete_account
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column {
                        Text(
                            stringResource(R.string.feedback_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            stringResource(R.string.feedback_detail),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = { sendFeedbackEmail(context) },
                                modifier = Modifier.testTag("feedback_email_button")
                            ) { Text(stringResource(R.string.feedback_email)) }
                            TextButton(
                                onClick = { uriHandler.openUri(newIssueUrl) },
                                modifier = Modifier.testTag("feedback_github_button")
                            ) { Text(stringResource(R.string.feedback_github)) }
                        }
                    }

                    Text(
                        stringResource(
                            R.string.app_version,
                            BuildConfig.VERSION_NAME,
                            BuildConfig.VERSION_CODE
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("app_version")
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text(stringResource(R.string.delete_account_title)) },
            text = { Text(stringResource(R.string.delete_account_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_delete_account_button")
                ) { Text(stringResource(R.string.delete_account)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showProjectDialog) {
        val currentBearing = if (settings.useTrueNorth) compass.trueAzimuthDeg.toDouble()
        else compass.magneticAzimuthDeg.toDouble()
        ProjectWaypointDialog(
            originLat = location.latitude,
            originLon = location.longitude,
            declinationDeg = location.declinationDeg.toDouble(),
            initialBearingDeg = currentBearing,
            defaultTrueNorth = settings.useTrueNorth,
            useMetric = settings.useMetricUnits,
            onDismiss = { showProjectDialog = false },
            onProject = { name, cat, bearing, isTrue, distM, notes ->
                showProjectDialog = false
                viewModel.projectAndAddWaypoint(name, cat, bearing, isTrue, distM, notes)
                onOpenMapTab()
            }
        )
    }
}

/** Opens a draft in the user's email app. The app and Android versions are visible and can be removed. */
private fun sendFeedbackEmail(context: Context) {
    val address = context.getString(R.string.feedback_email_address)
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.feedback_email_subject))
        putExtra(
            Intent.EXTRA_TEXT,
            context.getString(
                R.string.feedback_email_body,
                BuildConfig.VERSION_NAME,
                BuildConfig.VERSION_CODE,
                Build.VERSION.RELEASE,
                Build.MODEL
            )
        )
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(
            context,
            context.getString(R.string.feedback_no_email_app, address),
            Toast.LENGTH_LONG
        ).show()
    }
}

@Composable
private fun CoordRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = TelemetrySmallStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = TelemetrySmallStyle,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
