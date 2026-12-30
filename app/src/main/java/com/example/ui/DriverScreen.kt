package com.example.ui

import android.Manifest
import android.content.Intent
import android.location.Location
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DriverFusedLocationTracker
import com.example.data.FirebaseAuthManager
import com.example.ui.theme.*
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun DriverScreen(
    viewModel: WayGoViewModel,
    modifier: Modifier = Modifier,
    authViewModel: AuthenticationViewModel? = null,
    onOpenSectionSheet: (() -> Unit)? = null,
) {
    val loggedIn by viewModel.isDriverLoggedIn.collectAsState()
    BackHandler { viewModel.setRole("PASSENGER") }
    if (!loggedIn) {
        if (authViewModel != null)
            LoginScreen(
                authViewModel = authViewModel,
                initialRole = "DRIVER",
                onAuthSuccess = { viewModel.onAuthenticationSuccess(it) },
                onNavigateBack = { viewModel.setRole("PASSENGER") },
                onRoleChange = { viewModel.setRole(it) },
            )
        else DriverEmailSignIn(viewModel)
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drivers by viewModel.allDrivers.collectAsState()
    val trips by viewModel.allTrips.collectAsState()
    val offers by viewModel.nearbyVicinityRequests.collectAsState()
    val selectedDriverId by viewModel.activeDriverId.collectAsState()
    val theme by viewModel.themeMode.collectAsState()
    var showPasswordSetup by remember { mutableStateOf(false) }
    val location by DriverFusedLocationTracker.locationState.collectAsState()
    val actualUid = FirebaseAuthManager.getCurrentUser()?.uid.orEmpty()
    val uid = if (actualUid == selectedDriverId) actualUid else ""
    val overview =
        remember(uid, drivers, trips, offers) { driverOverview(uid, drivers, trips, offers) }
    val driver = overview.driver
    var busy by remember(uid) { mutableStateOf(false) }
    var operationMessage by remember(uid) { mutableStateOf<String?>(null) }
    var showChat by remember(uid) { mutableStateOf(false) }
    var showSignOut by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val freshLocation =
        location.driverId == uid &&
            location.hasPermission &&
            location.lastUpdateTimestamp > 0 &&
            now - location.lastUpdateTimestamp in 0..120000

    LaunchedEffect(driver?.isOnline, uid) {
        while (driver?.isOnline == true) {
            now = System.currentTimeMillis()
            delay(5000)
        }
    }
    LaunchedEffect(driver?.id, driver?.isOnline, driver?.approvalStatus, driver?.isVerified) {
        if (driver != null && overview.approved && driver.isOnline) {
            viewModel.startListeningToNearbyRidesForDriver(
                driver.id,
                driver.currentLat,
                driver.currentLng,
                driver.vehicleType,
            )
            if (DriverFusedLocationTracker.hasLocationPermission(context))
                viewModel.startDriverLiveTracking(context, driver.id)
        } else {
            viewModel.stopListeningToNearbyRides()
            viewModel.stopDriverLiveTracking()
        }
    }
    LaunchedEffect(overview.activeRide?.id) {
        overview.activeRide?.let { viewModel.listenToPassengerActiveRide(it.id) }
    }
    DisposableEffect(uid) {
        onDispose {
            viewModel.stopListeningToNearbyRides()
            viewModel.stopDriverLiveTracking()
        }
    }

    fun setAvailability(online: Boolean) {
        val own = overview.driver ?: return
        if (busy || !overview.approved || overview.activeRide != null) return
        scope.launch {
            busy = true
            operationMessage = null
            try {
                val fix =
                    if (online)
                        withTimeoutOrNull(20000) {
                            suspendCancellableCoroutine<Location?> { continuation ->
                                DriverFusedLocationTracker.requestOneShotLocation(context) { result
                                    ->
                                    if (continuation.isActive) continuation.resume(result)
                                }
                            }
                        }
                    else null
                if (
                    online && (fix == null || System.currentTimeMillis() - fix.time !in 0..120000)
                ) {
                    operationMessage =
                        "We couldn’t get a recent location. Turn on GPS and try again."
                    return@launch
                }
                val lat =
                    fix?.latitude
                        ?: if (location.driverId == own.id && location.lastUpdateTimestamp > 0)
                            location.latitude
                        else own.currentLat
                val lng =
                    fix?.longitude
                        ?: if (location.driverId == own.id && location.lastUpdateTimestamp > 0)
                            location.longitude
                        else own.currentLng
                if (
                    (lat == 0.0 && lng == 0.0) ||
                        !viewModel.setDriverAvailability(own.id, lat, lng, online)
                ) {
                    operationMessage =
                        "Availability wasn’t updated. Check your connection and service area, then try again."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                operationMessage = "We couldn’t update your availability. Please try again."
            } finally {
                busy = false
            }
        }
    }

    val requestLocation =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissions ->
            if (
                permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            )
                setAvailability(true)
            else operationMessage = "Location access is needed to receive nearby ride requests."
        }

    fun rideAction(tripId: String, status: String?, pin: String? = null) {
        if (busy || uid.isBlank()) return
        scope.launch {
            busy = true
            operationMessage = null
            try {
                if (!viewModel.performDriverRideAction(uid, tripId, status, pin)) {
                    operationMessage =
                        if (status == "EN_ROUTE")
                            "The PIN or ride status couldn’t be verified. Check with your passenger and try again."
                        else
                            "This ride couldn’t be updated. It may have changed; check your connection and try again."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                operationMessage = "We couldn’t update this ride. Please try again."
            } finally {
                busy = false
            }
        }
    }

    DriverDashboard(
        overview = overview,
        busy = busy,
        locationReady = freshLocation,
        locationLabel =
            when {
                !DriverFusedLocationTracker.hasLocationPermission(context) ->
                    "Location access needed for nearby rides"
                driver?.isOnline != true -> "Go online to start receiving requests"
                !freshLocation -> "Waiting for a fresh GPS update"
                else -> "GPS location is up to date"
            },
        email = FirebaseAuthManager.getCurrentUser()?.email.orEmpty(),
        message = operationMessage,
        onAvailability = { online ->
            if (online && !DriverFusedLocationTracker.hasLocationPermission(context))
                requestLocation.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            else setAvailability(online)
        },
        onAccept = { rideAction(it, null) },
        onSkip = { viewModel.declineBooking(it) },
        onRideAction = { status, pin ->
            overview.activeRide?.let { rideAction(it.id, status, pin) }
        },
        onNavigate = {
            overview.activeRide?.let { ride ->
                val lat = if (ride.status == "EN_ROUTE") ride.dropoffLat else ride.pickupLat
                val lng = if (ride.status == "EN_ROUTE") ride.dropoffLng else ride.pickupLng
                if (!lat.isFinite() || !lng.isFinite() || lat == 0.0 || lng == 0.0)
                    operationMessage = "This ride’s navigation location is not available."
                else
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng")),
                        )
                    } catch (e: android.content.ActivityNotFoundException) {
                        operationMessage = "Install a maps app to open navigation."
                    }
            }
        },
        onMessage = { showChat = true },
        onRefresh = {
            viewModel.onAuthenticationSuccess("DRIVER")
            viewModel.refreshTripHistoryFromFirestore()
            operationMessage = null
        },
        onSections = { onOpenSectionSheet?.invoke() ?: viewModel.setRole("PASSENGER") },
        onSignOut = { showSignOut = true },
        modifier = modifier,
        themeMode = theme,
        onTheme = viewModel::setThemeMode,
        onPasswordSetup = { showPasswordSetup = true },
        onPermissions = {
            try {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            } catch (_: android.content.ActivityNotFoundException) {
                operationMessage = "Open Android settings to manage location permissions."
            }
        },
    )
    if (showPasswordSetup)
        ForgotPasswordDialog(
            initialEmail = FirebaseAuthManager.getCurrentUser()?.email.orEmpty(),
            isDark = MaterialTheme.colorScheme.surface.luminance() < 0.2f,
            onDismiss = { showPasswordSetup = false },
        )
    if (showChat && overview.activeRide != null && driver != null)
        WayGoChatDialog(
            tripId = overview.activeRide.id,
            currentRole = "DRIVER",
            currentUserId = uid,
            currentUserName = driver.name,
            viewModel = viewModel,
            onDismiss = { showChat = false },
        )
    if (showSignOut)
        AlertDialog(
            onDismissRequest = { showSignOut = false },
            title = { Text("Sign out of WayGo?") },
            text = {
                Text(
                    if (overview.activeRide != null)
                        "You have a ride in progress. Signing out stops location updates for your passenger."
                    else "You can sign back in when you’re ready to drive again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOut = false
                        viewModel.logoutDriver()
                        authViewModel?.logoutDriver()
                    },
                ) {
                    Text("Sign out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOut = false }) { Text("Stay signed in") }
            },
        )
}

@Composable
private fun DriverEmailSignIn(viewModel: WayGoViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val busy by viewModel.isDriverAuthenticating.collectAsState()
    val error by viewModel.driverAuthError.collectAsState()
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text("WayGo Driver", fontSize = 29.sp, color = BrandBlueDark, fontWeight = FontWeight.Bold)
        Text("Sign in to your approved driver account.", color = NeutralGray)
        OutlinedTextField(
            email,
            { email = it },
            label = { Text("Email") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        OutlinedTextField(
            password,
            { password = it },
            label = { Text("Password") },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        if (error.isNotBlank()) Text(error, color = ErrorRed)
        Button(
            onClick = {
                viewModel.loginDriverWithEmail(
                    email,
                    password,
                    onSuccess = {
                        password = ""
                        viewModel.onAuthenticationSuccess("DRIVER")
                    },
                )
            },
            enabled = !busy && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(if (busy) "Signing in…" else "Sign in")
        }
        TextButton(onClick = { viewModel.setRole("PASSENGER") }) { Text("Back to passenger") }
    }
}
