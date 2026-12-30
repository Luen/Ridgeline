package space.wanderstories.ridgeline.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Terrain
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import space.wanderstories.ridgeline.R
import space.wanderstories.ridgeline.auth.AuthScreen
import space.wanderstories.ridgeline.auth.findActivity
import space.wanderstories.ridgeline.auth.reauthenticateWithGoogle
import space.wanderstories.ridgeline.auth.signOutFromGoogle
import space.wanderstories.ridgeline.data.LocalLogbookRepository
import space.wanderstories.ridgeline.data.NavigationRepository
import space.wanderstories.ridgeline.data.PreferencesRepository
import space.wanderstories.ridgeline.domain.TopoTileManager
import space.wanderstories.ridgeline.recording.RecordingService
import space.wanderstories.ridgeline.sensors.BackcountrySensorManager
import space.wanderstories.ridgeline.ui.compass.CompassScreen
import space.wanderstories.ridgeline.ui.logbook.LogbookScreen
import space.wanderstories.ridgeline.ui.map.TopoMapScreen
import space.wanderstories.ridgeline.ui.theme.RidgelineTheme
import space.wanderstories.ridgeline.ui.tools.FieldToolsScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

enum class RidgelineTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    MAP("topo_map", R.string.nav_map, Icons.Rounded.Terrain, Icons.Outlined.Terrain),
    COMPASS("compass", R.string.nav_compass, Icons.Rounded.Explore, Icons.Outlined.Explore),
    LOGBOOK("logbook", R.string.nav_logbook, Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks),
    TOOLS("field_tools", R.string.nav_tools, Icons.Rounded.Build, Icons.Outlined.Build)
}

@Composable
fun RidgelineApp() {
    val context = LocalContext.current
    val preferences = remember(context) { PreferencesRepository(context) }
    val settings by preferences.settingsFlow.collectAsStateWithLifecycle(initialValue = space.wanderstories.ridgeline.data.AppSettings())

    val scope = rememberCoroutineScope()
    val useWithoutAccount: Boolean? by preferences.useWithoutAccountFlow
        .collectAsStateWithLifecycle(initialValue = null)

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    RidgelineTheme(darkTheme = settings.darkTheme) {
        val user = currentUser
        LaunchedEffect(user?.uid) {
            // So that signing out later shows the sign-in screen again.
            if (user != null) preferences.setUseWithoutAccount(false)
        }
        when {
            user != null -> key(user.uid) {
                NavigationShell(
                    accountId = user.uid,
                    preferences = preferences,
                    onSignIn = {}
                )
            }
            useWithoutAccount == true -> key(LOCAL_USER_ID) {
                NavigationShell(
                    accountId = null,
                    preferences = preferences,
                    onSignIn = { scope.launch { preferences.setUseWithoutAccount(false) } }
                )
            }
            useWithoutAccount == false -> AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUseWithoutAccount = { scope.launch { preferences.setUseWithoutAccount(true) } }
            )
            // Still reading the saved choice. Showing the sign-in screen now would make it flash.
            else -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        }
    }
}

private const val LOCAL_USER_ID = "local"

/** @param accountId the signed-in user, or null to keep everything on this phone. */
@Composable
private fun NavigationShell(
    accountId: String?,
    preferences: PreferencesRepository,
    onSignIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: RidgelineViewModel = viewModel(
        key = accountId ?: LOCAL_USER_ID,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val localLogbook = LocalLogbookRepository.get(app)
                val accountLogbook = accountId?.let {
                    NavigationRepository(
                        FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                    )
                }
                RidgelineViewModel(
                    repository = accountLogbook ?: localLogbook,
                    preferences = preferences,
                    tileManager = TopoTileManager(app),
                    sensorManager = BackcountrySensorManager(app),
                    currentUserId = accountId ?: LOCAL_USER_ID,
                    isLocalOnly = accountLogbook == null,
                    moveLocalLogbookToAccount = {
                        accountLogbook?.let { localLogbook.moveTo(it) } ?: 0
                    },
                    startRecordingService = { isPaused -> RecordingService.start(app, isPaused) },
                    stopRecordingService = { RecordingService.stop(app) }
                )
            }
        }
    )

    LifecycleStartEffect(viewModel) {
        viewModel.onScreenVisible()
        onStopOrDispose { viewModel.onScreenHidden() }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (result[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        viewModel.onLocationPermissionResult(granted)
    }

    // Request foreground GPS permission once on entering the shell if not granted yet
    LaunchedEffect(Unit) {
        if (!viewModel.hasLocationPermission.value) {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    var currentTabName by rememberSaveable { mutableStateOf(RidgelineTab.MAP.name) }
    val currentTab = remember(currentTabName) {
        RidgelineTab.entries.firstOrNull { it.name == currentTabName } ?: RidgelineTab.MAP
    }

    // Return to primary Topo Map tab on back press from secondary tabs
    BackHandler(enabled = currentTab != RidgelineTab.MAP) {
        currentTabName = RidgelineTab.MAP.name
    }

    // Before Android 12, Back would close the activity and lose the recording.
    val recording by viewModel.recording.collectAsStateWithLifecycle()
    BackHandler(
        enabled = Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            currentTab == RidgelineTab.MAP && recording.isRecording
    ) {
        context.findActivity()?.moveTaskToBack(true)
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    LaunchedEffect(bannerMessage) {
        bannerMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    val requestLocation: () -> Unit = {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    val handleSignOut: () -> Unit = {
        if (recording.isRecording) {
            viewModel.showBanner("Finish or discard your recording before signing out")
        } else {
            signOutFromGoogle(
                credentialManager = credentialManager,
                scope = scope
            )
        }
    }

    val handleSignIn: () -> Unit = {
        if (recording.isRecording) {
            viewModel.showBanner("Finish or discard your recording before signing in")
        } else {
            viewModel.onLeavingForSignIn()
            onSignIn()
        }
    }

    val handleDeleteAccount: () -> Unit = {
        reauthenticateWithGoogle(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onSuccess = { viewModel.deleteAccount() },
            onError = viewModel::showBanner
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        if (useRail) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        RidgelineTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTabName = tab.name },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        TabContent(
                            currentTab = currentTab,
                            viewModel = viewModel,
                            onRequestLocation = requestLocation,
                            onOpenMapTab = { currentTabName = RidgelineTab.MAP.name },
                            onSignIn = handleSignIn,
                            onSignOut = handleSignOut,
                            onDeleteAccount = handleDeleteAccount
                        )
                    }
                }
            }
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        RidgelineTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTabName = tab.name },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    TabContent(
                        currentTab = currentTab,
                        viewModel = viewModel,
                        onRequestLocation = requestLocation,
                        onOpenMapTab = { currentTabName = RidgelineTab.MAP.name },
                        onSignIn = handleSignIn,
                        onSignOut = handleSignOut,
                        onDeleteAccount = handleDeleteAccount
                    )
                }
            }
        }
    }
}

@Composable
private fun TabContent(
    currentTab: RidgelineTab,
    viewModel: RidgelineViewModel,
    onRequestLocation: () -> Unit,
    onOpenMapTab: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    when (currentTab) {
        RidgelineTab.MAP -> TopoMapScreen(
            viewModel = viewModel,
            onRequestLocationPermission = onRequestLocation
        )
        RidgelineTab.COMPASS -> CompassScreen(viewModel = viewModel)
        RidgelineTab.LOGBOOK -> LogbookScreen(
            viewModel = viewModel,
            onOpenMapTab = onOpenMapTab
        )
        RidgelineTab.TOOLS -> FieldToolsScreen(
            viewModel = viewModel,
            onOpenMapTab = onOpenMapTab,
            onSignIn = onSignIn,
            onSignOut = onSignOut,
            onDeleteAccount = onDeleteAccount
        )
    }
}
