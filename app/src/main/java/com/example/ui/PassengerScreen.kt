package com.example.ui

import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.rememberAsyncImagePainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DriverEntity
import com.example.data.RideLocation
import com.example.data.TripEntity
import com.example.data.TripFareEstimationService
import com.example.data.UserProfileEntity
import com.google.android.gms.maps.model.LatLng
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush

// Seed locations of Gambia
data class GLocation(val name: String, val lat: Double, val lng: Double)
val GAMBIA_LOCATIONS = listOf(
    GLocation("Albert Market, Banjul", 13.4533, -16.5746),
    GLocation("Arch 22, Banjul", 13.4580, -16.5820),
    GLocation("Banjul Ferry Terminal", 13.4505, -16.5710),
    GLocation("Kairaba Avenue, Serrekunda", 13.4471, -16.6791),
    GLocation("Westfield Junction, Serrekunda", 13.4385, -16.6760),
    GLocation("University of Gambia, Kanifing", 13.4452, -16.6713),
    GLocation("Tippa Garage, Serrekunda", 13.4340, -16.6850),
    GLocation("Senegambia Beach Resort", 13.4420, -16.7110),
    GLocation("Independence Stadium, Bakau", 13.4722, -16.6690),
    GLocation("Brusubi Turntable", 13.4020, -16.7180),
    GLocation("Kotu Beach, Kanifing", 13.4610, -16.7020),
    GLocation("Pipeline, Serrekunda", 13.4510, -16.6800)
)

fun resolveLocationForInput(input: String): GLocation {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) {
        return GAMBIA_LOCATIONS[0]
    }
    // Check against verified Banjul and Kanifing designated pickup points first
    val pickupMatch = com.example.data.LocationTrackingService.BANJUL_KANIFING_PICKUP_POINTS.firstOrNull { point ->
        point.name.equals(trimmed, ignoreCase = true) ||
        point.name.contains(trimmed, ignoreCase = true) ||
        trimmed.contains(point.name.split(",")[0], ignoreCase = true) ||
        trimmed.contains(point.zone, ignoreCase = true)
    }
    if (pickupMatch != null) {
        return GLocation(pickupMatch.name, pickupMatch.latitude, pickupMatch.longitude)
    }

    val match = GAMBIA_LOCATIONS.firstOrNull { loc ->
        loc.name.equals(trimmed, ignoreCase = true) ||
        loc.name.contains(trimmed, ignoreCase = true) ||
        trimmed.contains(loc.name.split(",")[0], ignoreCase = true)
    }
    if (match != null) return match

    val hash = kotlin.math.abs(trimmed.lowercase().hashCode())
    val latOffset = ((hash % 100) - 50) * 0.0006
    val lngOffset = (((hash / 100) % 100) - 50) * 0.0006
    return GLocation(
        name = trimmed,
        lat = 13.4471 + latOffset,
        lng = -16.6791 + lngOffset
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PassengerScreen(
    viewModel: WayGoViewModel,
    modifier: Modifier = Modifier,
    authViewModel: AuthenticationViewModel? = null,
    onOpenSectionSheet: (() -> Unit)? = null
) {
    val isLoggedIn by viewModel.isUserLoggedIn.collectAsState()
    val authError by viewModel.authError.collectAsState()

    val profileFlow = viewModel.userProfile.collectAsState()
    val profile = profileFlow.value

    var activeTabSubState by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("HOME") } // Ride and unified Account
    var showSignOutModal by remember { mutableStateOf(false) }

    if (showSignOutModal) {
        SignOutConfirmationDialog(
            userRole = "Passenger",
            userEmail = profile?.email ?: "rider@waygo.gm",
            isDark = false,
            onDismiss = { showSignOutModal = false },
            onConfirmSignOut = {
                viewModel.logout()
                authViewModel?.logoutPassenger()
            }
        )
    }

    val isPassengerAuthenticating by viewModel.isPassengerAuthenticating.collectAsState()

    // Authentication Gate
    if (!isLoggedIn) {
        if (authViewModel != null) {
            LoginScreen(
                authViewModel = authViewModel,
                initialRole = "PASSENGER",
                onAuthSuccess = { role ->
                    viewModel.onAuthenticationSuccess(role)
                }
            )
        } else {
            val context = androidx.compose.ui.platform.LocalContext.current
            val activity = context as? android.app.Activity
            PassengerAuthView(
                authError = authError,
                isAuthenticating = isPassengerAuthenticating,
                onEmailLogin = { email, pass -> viewModel.loginPassengerWithEmail(email, pass) },
                onEmailRegister = { email, pass, name, errCb ->
                    viewModel.registerPassengerWithEmail(email, pass, name, onSuccess = { viewModel.onAuthenticationSuccess("PASSENGER") }, onError = errCb)
                },
                onSocialLogin = { provider -> viewModel.socialLoginPassenger(provider) },
                onGoogleAuth = { email, name, pass, isRegister, onError ->
                    viewModel.loginOrRegisterPassengerWithGoogle(email, name, pass, isRegister, onSuccess = { viewModel.onAuthenticationSuccess("PASSENGER") }, onError = onError)
                },
                onSelectRole = { newRole -> viewModel.setRole(newRole) }
            )
        }
        return
    }

    Scaffold(
        topBar = { PassengerTopBar { onOpenSectionSheet?.invoke() } },
        bottomBar = { PassengerBottomBar(activeTabSubState) { activeTabSubState = it } },
        floatingActionButton = {
            if (activeTabSubState == "HOME") {
                FloatingActionButton(
                    onClick = {
                        // Quick Emergency SOS dialer simulation
                        _isSosDialogOpen.value = true
                    },
                    containerColor = ErrorRed,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Default.Emergency, contentDescription = "Emergency SOS")
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(BrandBlueLight)
        ) {
            when (activeTabSubState) {
                "HOME" -> HomeScreenContent(viewModel, profile)
                else -> ProfileScreenContent(viewModel, profile, initialSection = "ACCOUNT", onSignOutClick = { showSignOutModal = true }) { activeTabSubState = "HOME" }
            }

            // Emergency Dialog
            SosDialog()
        }
    }
}

// Global SOS State
private val _isSosDialogOpen = mutableStateOf(false)

@Composable
fun SosDialog() {
    if (_isSosDialogOpen.value) {
        AlertDialog(
            onDismissRequest = { _isSosDialogOpen.value = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = "Alert", tint = ErrorRed)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Emergency SOS Center", color = ErrorRed, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column {
                    Text(
                        "Are you experiencing an emergency? WayGo operates real-time tracking shared immediately with local Gambia security response teams in Banjul and Serrekunda.",
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "Simulated emergency numbers:",
                        fontWeight = FontWeight.Bold,
                        color = BrandBlueDark
                    )
                    Text("• Serekunda Police Helpline: 117", fontSize = 13.sp)
                    Text("• Fire & Ambulance Rescue: 118", fontSize = 13.sp)
                    Text("• Banjul Central Command: +220 422 4910", fontSize = 13.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = { _isSosDialogOpen.value = false },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("Share Live Link & Call 117", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { _isSosDialogOpen.value = false }) {
                    Text("Cancel", color = NeutralGray)
                }
            }
        )
    }
}

data class CountryCode(val code: String, val name: String, val flag: String, val lengthHint: String)

@Composable
fun AuthRoleSectionTabs(
    activeRole: String,
    onSelectRole: (String) -> Unit,
    modifier: Modifier = Modifier,
    isDarkBg: Boolean = true,
    isAdminLoggedIn: Boolean = false,
    isSecretAdminUnlocked: Boolean = false,
    onLongPressHeader: (() -> Unit)? = null
) {
    val roles = listOf(
        Triple("PASSENGER", "Passenger", "🙋‍♂️"),
        Triple("DRIVER", "Driver Fleet", "🚗")
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDarkBg) PureWhite.copy(alpha = 0.12f) else BrandBlueLight,
        border = BorderStroke(1.dp, if (isDarkBg) PureWhite.copy(alpha = 0.25f) else BrandBluePrimary.copy(alpha = 0.3f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
        ) {
            Text(
                text = "SELECT YOUR ACCOUNT PORTAL:",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDarkBg) PureWhite.copy(alpha = 0.8f) else NeutralGray,
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                roles.forEach { (roleKey, label, icon) ->
                    val isSelected = activeRole == roleKey
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) BrandBluePrimary else Color.Transparent
                            )
                            .clickable { onSelectRole(roleKey) },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        ) {
                            Text(
                                text = icon,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (isSelected) PureWhite else (if (isDarkBg) PureWhite.copy(alpha = 0.85f) else BrandBlueDark),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PassengerAuthView(
    authError: String = "",
    isAuthenticating: Boolean = false,
    onEmailLogin: (String, String) -> Unit = { _, _ -> },
    onEmailRegister: (String, String, String, (String) -> Unit) -> Unit = { _, _, _, _ -> },
    onSocialLogin: (String) -> Unit = {},
    onGoogleAuth: (email: String, name: String, pass: String, isRegister: Boolean, onError: (String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onSelectRole: (String) -> Unit = {}
) {
    var showGoogleAuthDialog by remember { mutableStateOf(false) }

    if (showGoogleAuthDialog) {
        GoogleAccountAuthDialog(
            userRole = "PASSENGER",
            isDark = false,
            onDismiss = { showGoogleAuthDialog = false },
            onAuthenticate = { gEmail, gName, gPass, _, _, _, isReg, onError ->
                onGoogleAuth(gEmail, gName, gPass, isReg, onError)
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A192F),
                        BrandBluePrimary,
                        BrandBlueSecondary,
                        Color(0xFF0F172A)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        ModernSignInProvidersCard(
            userRole = "PASSENGER",
            activeRole = "PASSENGER",
            onSelectRole = onSelectRole,
            isDark = false,
            isAuthenticating = isAuthenticating,
            onGoogleAuthClick = { showGoogleAuthDialog = true },
            onAppleAuthClick = {
                // Simulate Apple OAuth Sign in
                onGoogleAuth("apple.user@icloud.com", "Apple User", "applePass123", false) { _ -> }
            },
            onEmailLoginSubmit = { em, pw -> onEmailLogin(em, pw) },
            onEmailRegisterSubmit = { em, pw, nm, _, _, _, errCb -> onEmailRegister(em, pw, nm, errCb) },
            authError = authError
        )
    }
}

@Composable
fun TrustFeatureBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(PureWhite.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AccentAmber,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            color = PureWhite,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun HomeScreenContent(
    viewModel: WayGoViewModel,
    profile: UserProfileEntity?
) {
    val drivers by viewModel.allDrivers.collectAsState()
    val activeTrip by viewModel.activeTrip.collectAsState()
    val trips by viewModel.allTrips.collectAsState()
    val progress by viewModel.simulationProgress.collectAsState()
    val broadcastLogs by viewModel.broadcastLogs.collectAsState()
    val broadcastDrivers by viewModel.broadcastDrivers.collectAsState()

    var selectedDriverForProfile by remember { mutableStateOf<com.example.data.DriverEntity?>(null) }

    val simLat by viewModel.simulatedDriverLat.collectAsState()
    val simLng by viewModel.simulatedDriverLng.collectAsState()
    val firestoreRideRequestStatus by viewModel.firestoreRideRequestStatus.collectAsState()

    var pickupName by remember { mutableStateOf("") }
    var dropoffName by remember { mutableStateOf("") }
    var selectVehicleType by remember { mutableStateOf("CAR") } // "CAR", "TRICYCLE"
    var selectPaymentMethod by remember { mutableStateOf("CASH") } // "CASH", "WAVE", "AFRICELL", "STRIPE"

    // Stripe State Hookups
    val coroutineScope = rememberCoroutineScope()
    var isProcessingStripe by remember { mutableStateOf(false) }
    var isStripeInitiating by remember { mutableStateOf(false) }
    var stripeStatusMsg by remember { mutableStateOf("") }
    var stripeUrl by remember { mutableStateOf<String?>(null) }

    var showPickupDropdown by remember { mutableStateOf(false) }
    var showDropoffDropdown by remember { mutableStateOf(false) }

    var selectedSavedPlaceForOptions by remember { mutableStateOf<com.example.data.SavedPlaceEntity?>(null) }
    var showAddSavedPlaceDialog by remember { mutableStateOf(false) }

    // Scheduler dialog options
    var showScheduleDialog by remember { mutableStateOf(false) }
    var selectedScheduleDate by remember { mutableStateOf("Tomorrow") }
    var selectedScheduleHour by remember { mutableStateOf("09") }
    var selectedScheduleMinute by remember { mutableStateOf("00") }
    var selectedScheduleAmPm by remember { mutableStateOf("AM") }

    // Live GPS Location Tracking & Banjul/Kanifing Pickup Identification State
    val context = LocalContext.current
    val locationHelper = com.example.utils.rememberLocationState()
    val liveTrackingState by com.example.data.LocationTrackingService.trackingState.collectAsState()
    var selectedRegionFilter by remember { mutableStateOf("ALL") } // "ALL", "BANJUL", "KANIFING", "COASTAL"

    // Start high-accuracy location tracking service when permission is available
    DisposableEffect(locationHelper.state.value.isPermissionGranted) {
        if (locationHelper.state.value.isPermissionGranted) {
            com.example.data.LocationTrackingService.startTracking(context)
        }
        onDispose {
            com.example.data.LocationTrackingService.stopTracking()
        }
    }

    // LatLng anchors
    var pCoordinates by remember { mutableStateOf<GLocation?>(null) }
    var dCoordinates by remember { mutableStateOf<GLocation?>(null) }
    var mapPickingMode by remember { mutableStateOf<String?>(null) }
    var dynamicCalculatedFare by remember { mutableStateOf(150) }
    var useGoogleMapsSdk by remember { mutableStateOf(false) }
    var isMapDropdownExpanded by remember { mutableStateOf(false) }

    var ratingScore by remember { mutableIntStateOf(5) }
    var ratingComment by remember { mutableStateOf("") }
    val tags = listOf("Safe", "Polite", "Fast", "Clean Car", "Good Music")
    val selectedTags = remember { mutableStateListOf<String>() }

    // Prepopulate inputs with profile details or templates on first mount
    LaunchedEffect(profile) {
        if (profile != null && dropoffName.isEmpty()) {
            pickupName = profile.savedHome
            val homeMatch = GAMBIA_LOCATIONS.firstOrNull { it.name.startsWith(profile.savedHome.split(",")[0]) }
            pCoordinates = homeMatch ?: GAMBIA_LOCATIONS[2]

            dropoffName = profile.savedWork
            val workMatch = GAMBIA_LOCATIONS.firstOrNull { it.name.startsWith(profile.savedWork.split(",")[0]) }
            dCoordinates = workMatch ?: GAMBIA_LOCATIONS[0]
        }
    }

    val oneTapDest by viewModel.oneTapBookingDestination.collectAsState()
    LaunchedEffect(oneTapDest) {
        val dest = oneTapDest
        if (dest != null) {
            dropoffName = dest.name
            val match = GAMBIA_LOCATIONS.firstOrNull { it.name.contains(dest.name.split(",")[0], ignoreCase = true) }
            dCoordinates = match ?: GLocation(dest.name, dest.lat, dest.lng)
            viewModel.clearOneTapDestination()
        }
    }

    // Trip Fare Estimation Service computation based on distance between origin and destination
    val currentFareEstimateResult = remember(pCoordinates, dCoordinates, selectVehicleType) {
        val pL = pCoordinates?.lat ?: 13.4471
        val pG = pCoordinates?.lng ?: -16.6791
        val dL = dCoordinates?.lat ?: 13.4533
        val dG = dCoordinates?.lng ?: -16.5746
        TripFareEstimationService.calculateEstimatedFare(
            originLat = pL,
            originLng = pG,
            destLat = dL,
            destLng = dG,
            vehicleType = selectVehicleType
        )
    }

    val carFareResult = remember(pCoordinates, dCoordinates) {
        val pL = pCoordinates?.lat ?: 13.4471
        val pG = pCoordinates?.lng ?: -16.6791
        val dL = dCoordinates?.lat ?: 13.4533
        val dG = dCoordinates?.lng ?: -16.5746
        TripFareEstimationService.calculateEstimatedFare(pL, pG, dL, dG, "CAR")
    }
    val tricycleFareResult = remember(pCoordinates, dCoordinates) {
        val pL = pCoordinates?.lat ?: 13.4471
        val pG = pCoordinates?.lng ?: -16.6791
        val dL = dCoordinates?.lat ?: 13.4533
        val dG = dCoordinates?.lng ?: -16.5746
        TripFareEstimationService.calculateEstimatedFare(pL, pG, dL, dG, "TRICYCLE")
    }

    val carFareEstimate = carFareResult.finalFareGmd
    val tricycleFareEstimate = tricycleFareResult.finalFareGmd
    val estimatedFare = currentFareEstimateResult.finalFareGmd

    LaunchedEffect(estimatedFare) {
        dynamicCalculatedFare = estimatedFare
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
            .testTag("home_screen_col"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Map Display
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("map_container_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    // Map Engine Switcher Header (Dropdown)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (useGoogleMapsSdk) Icons.Default.Place else Icons.Default.Map,
                                contentDescription = null,
                                tint = if (useGoogleMapsSdk) ErrorRed else BrandBluePrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Map View",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = BrandBlueDark
                            )
                        }

                        // Map View Mode Dropdown
                        Box {
                            Surface(
                                onClick = { isMapDropdownExpanded = true },
                                shape = RoundedCornerShape(20.dp),
                                color = if (useGoogleMapsSdk) ErrorRed.copy(alpha = 0.08f) else BrandBluePrimary.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, if (useGoogleMapsSdk) ErrorRed.copy(alpha = 0.35f) else BrandBluePrimary.copy(alpha = 0.35f)),
                                modifier = Modifier.testTag("map_engine_dropdown_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (useGoogleMapsSdk) Icons.Default.Place else Icons.Default.Map,
                                        contentDescription = null,
                                        tint = if (useGoogleMapsSdk) ErrorRed else BrandBluePrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (useGoogleMapsSdk) "Google Maps" else "WayGo City Map",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (useGoogleMapsSdk) ErrorRed else BrandBluePrimary
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Expand Map Options",
                                        tint = BrandBlueDark,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = isMapDropdownExpanded,
                                onDismissRequest = { isMapDropdownExpanded = false },
                                modifier = Modifier.testTag("map_engine_dropdown_menu")
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Map,
                                                contentDescription = null,
                                                tint = BrandBluePrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = "WayGo City Map",
                                                    fontWeight = if (!useGoogleMapsSdk) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp,
                                                    color = BrandBlueDark
                                                )
                                                Text(
                                                    text = "Fast vector local navigation",
                                                    fontSize = 10.5.sp,
                                                    color = NeutralGray
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        useGoogleMapsSdk = false
                                        isMapDropdownExpanded = false
                                    },
                                    leadingIcon = if (!useGoogleMapsSdk) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = BrandBluePrimary, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    modifier = Modifier.testTag("map_option_vector")
                                )

                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Place,
                                                contentDescription = null,
                                                tint = ErrorRed,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = "Google Maps",
                                                    fontWeight = if (useGoogleMapsSdk) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp,
                                                    color = BrandBlueDark
                                                )
                                                Text(
                                                    text = "Satellite, live tiles & street map",
                                                    fontSize = 10.5.sp,
                                                    color = NeutralGray
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        useGoogleMapsSdk = true
                                        isMapDropdownExpanded = false
                                    },
                                    leadingIcon = if (useGoogleMapsSdk) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp)) }
                                    } else null,
                                    modifier = Modifier.testTag("map_option_google_maps")
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (useGoogleMapsSdk) {
                            val currentPickup = remember(pickupName, pCoordinates) {
                                RideLocation(
                                    name = pickupName.ifBlank { "Pickup Point" },
                                    address = pickupName,
                                    latitude = pCoordinates?.lat ?: 13.4471,
                                    longitude = pCoordinates?.lng ?: -16.6791
                                )
                            }
                            val currentDropoff = remember(dropoffName, dCoordinates) {
                                RideLocation(
                                    name = dropoffName.ifBlank { "Dropoff Destination" },
                                    address = dropoffName,
                                    latitude = dCoordinates?.lat ?: 13.4533,
                                    longitude = dCoordinates?.lng ?: -16.5746
                                )
                            }
                            val driverCoord = remember(simLat, simLng) {
                                if (simLat != null && simLng != null) LatLng(simLat, simLng) else null
                            }
                            GoogleMapsRideSelector(
                                pickupLocation = currentPickup,
                                destinationLocation = currentDropoff,
                                onPickupChanged = { loc ->
                                    pickupName = loc.name
                                    pCoordinates = GLocation(loc.name, loc.latitude, loc.longitude)
                                },
                                onDestinationChanged = { loc ->
                                    dropoffName = loc.name
                                    dCoordinates = GLocation(loc.name, loc.latitude, loc.longitude)
                                },
                                driverLatLng = driverCoord,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            WayGoMapView(
                                drivers = drivers,
                                activeTrip = activeTrip,
                                simulatedDriverLat = simLat,
                                simulatedDriverLng = simLng,
                                passengerLat = pCoordinates?.lat ?: 13.4471,
                                passengerLng = pCoordinates?.lng ?: -16.6791,
                                pickupLocationName = pickupName,
                                pickupLat = pCoordinates?.lat,
                                pickupLng = pCoordinates?.lng,
                                dropoffLocationName = dropoffName,
                                dropoffLat = dCoordinates?.lat,
                                dropoffLng = dCoordinates?.lng,
                                mapPickingMode = mapPickingMode,
                                onSetPickupLocation = { name, lat, lng ->
                                    pickupName = name
                                    pCoordinates = GLocation(name, lat, lng)
                                    mapPickingMode = null
                                },
                                onSetDropoffLocation = { name, lat, lng ->
                                    dropoffName = name
                                    dCoordinates = GLocation(name, lat, lng)
                                    mapPickingMode = null
                                },
                                onCancelMapPicking = { mapPickingMode = null },
                                progress = progress,
                                onSelectDriver = { selectedDriver ->
                                    selectVehicleType = selectedDriver.vehicleType
                                    selectedDriverForProfile = selectedDriver
                                }
                            )
                        }

                        SosEmergencyButton(
                            pLat = pCoordinates?.lat ?: 13.4471,
                            pLng = pCoordinates?.lng ?: -16.6791,
                            activeTripId = activeTrip?.id,
                            modifier = Modifier
                                .zIndex(12f)
                                .align(Alignment.BottomEnd)
                                .padding(end = 12.dp, bottom = 12.dp)
                        )
                    }
                }
            }
        }

        if (activeTrip == null) {
            // RIDE REQUEST CREATION PANEL
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    elevation = CardDefaults.cardElevation(2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Where are you heading today?",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrandBlueDark
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        // SAVED PLACES SECTION
                        val savedPlaces by viewModel.allSavedPlaces.collectAsState()

                        Text(
                            text = "Saved Places",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = BrandBlueDark.copy(alpha = 0.8f)
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().testTag("saved_places_row")
                        ) {
                            items(savedPlaces) { place ->
                                val icon = when (place.iconType) {
                                    "HOME" -> Icons.Default.Home
                                    "WORK" -> Icons.Default.Work
                                    "STAR" -> Icons.Default.Star
                                    else -> Icons.Default.Place
                                }
                                
                                Card(
                                    onClick = { selectedSavedPlaceForOptions = place },
                                    modifier = Modifier.testTag("saved_place_item_${place.label.lowercase()}"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = BrandBluePrimary.copy(alpha = 0.05f)),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BrandBluePrimary.copy(alpha = 0.15f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = place.label,
                                            tint = BrandBluePrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            Text(
                                                text = place.label,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = BrandBlueDark
                                            )
                                            Text(
                                                text = place.name.split(",")[0],
                                                fontSize = 10.sp,
                                                color = NeutralGray,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            
                            // Add Saved Place Button
                            item {
                                Card(
                                    onClick = { showAddSavedPlaceDialog = true },
                                    modifier = Modifier.testTag("add_saved_place_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.LightGray.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Add Place",
                                            tint = BrandBluePrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Add Place",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = BrandBluePrimary
                                        )
                                    }
                                }
                            }
                        }

                        // Saved Place Options Dialog
                        if (selectedSavedPlaceForOptions != null) {
                            val place = selectedSavedPlaceForOptions!!
                            AlertDialog(
                                onDismissRequest = { selectedSavedPlaceForOptions = null },
                                title = {
                                    Text(
                                        text = place.label,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = BrandBlueDark
                                    )
                                },
                                text = {
                                    Column {
                                        Text(
                                            text = "Location: ${place.name}",
                                            fontSize = 13.sp,
                                            color = BrandBlueDark.copy(alpha = 0.8f)
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            text = "Use this saved place to speed up booking or manage your saved list.",
                                            fontSize = 12.sp,
                                            color = NeutralGray
                                        )
                                    }
                                },
                                confirmButton = {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                pickupName = place.name
                                                pCoordinates = GLocation(place.name, place.lat, place.lng)
                                                selectedSavedPlaceForOptions = null
                                            },
                                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("set_saved_pickup_button"),
                                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Set as Pickup", color = Color.White)
                                        }
                                        
                                        Button(
                                            onClick = {
                                                dropoffName = place.name
                                                dCoordinates = GLocation(place.name, place.lat, place.lng)
                                                selectedSavedPlaceForOptions = null
                                            },
                                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("set_saved_dropoff_button"),
                                            colors = ButtonDefaults.buttonColors(containerColor = BrandBluePrimary),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Set as Destination", color = Color.White)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                viewModel.removeSavedPlace(place.id)
                                                selectedSavedPlaceForOptions = null
                                            },
                                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("delete_saved_place_button"),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, ErrorRed.copy(alpha = 0.3f)),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Delete Saved Place")
                                        }
                                    }
                                },
                                dismissButton = {
                                    TextButton(
                                        onClick = { selectedSavedPlaceForOptions = null },
                                        modifier = Modifier.fillMaxWidth().testTag("saved_place_options_dismiss")
                                    ) {
                                        Text("Cancel", color = NeutralGray)
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                containerColor = Color.White
                            )
                        }

                        // Add Saved Place Dialog
                        if (showAddSavedPlaceDialog) {
                            var customLabel by remember { mutableStateOf("") }
                            var selectedLocationIndex by remember { mutableStateOf(0) }
                            var selectedIconType by remember { mutableStateOf("HOME") } // "HOME", "WORK", "STAR", "PLACE"
                            var isDropdownExpanded by remember { mutableStateOf(false) }

                            AlertDialog(
                                onDismissRequest = { showAddSavedPlaceDialog = false },
                                title = {
                                    Text(
                                        text = "Pin a New Saved Place",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = BrandBlueDark
                                    )
                                },
                                text = {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        // Label Input
                                        OutlinedTextField(
                                            value = customLabel,
                                            onValueChange = { customLabel = it },
                                            label = { Text("Label (e.g. Home, Work, Gym)") },
                                            modifier = Modifier.fillMaxWidth().testTag("add_saved_place_label_input"),
                                            singleLine = true,
                                            textStyle = androidx.compose.ui.text.TextStyle(color = BrandBlueDark),
                                            colors = OutlinedTextFieldDefaults.colors(
                                                focusedTextColor = BrandBlueDark,
                                                unfocusedTextColor = BrandBlueDark,
                                                focusedBorderColor = BrandBluePrimary,
                                                unfocusedBorderColor = NeutralGray.copy(alpha = 0.3f),
                                                focusedContainerColor = PureWhite,
                                                unfocusedContainerColor = PureWhite
                                            )
                                        )

                                        // Location Selector Dropdown
                                        Box(modifier = Modifier.fillMaxWidth()) {
                                            OutlinedTextField(
                                                value = GAMBIA_LOCATIONS[selectedLocationIndex].name,
                                                onValueChange = {},
                                                readOnly = true,
                                                label = { Text("Select Location") },
                                                trailingIcon = {
                                                    IconButton(onClick = { isDropdownExpanded = true }) {
                                                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Expand Locations")
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth().clickable { isDropdownExpanded = true }.testTag("add_saved_place_location_select"),
                                                textStyle = androidx.compose.ui.text.TextStyle(color = BrandBlueDark),
                                                colors = OutlinedTextFieldDefaults.colors(
                                                    focusedTextColor = BrandBlueDark,
                                                    unfocusedTextColor = BrandBlueDark,
                                                    focusedBorderColor = BrandBluePrimary,
                                                    unfocusedBorderColor = NeutralGray.copy(alpha = 0.3f),
                                                    focusedContainerColor = PureWhite,
                                                    unfocusedContainerColor = PureWhite
                                                )
                                            )
                                            
                                            DropdownMenu(
                                                expanded = isDropdownExpanded,
                                                onDismissRequest = { isDropdownExpanded = false },
                                                modifier = Modifier.fillMaxWidth(0.8f)
                                            ) {
                                                GAMBIA_LOCATIONS.forEachIndexed { index, loc ->
                                                    DropdownMenuItem(
                                                        text = { Text(loc.name) },
                                                        onClick = {
                                                            selectedLocationIndex = index
                                                            isDropdownExpanded = false
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        // Icon Selector row
                                        Text(
                                            text = "Select Icon",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = BrandBlueDark.copy(alpha = 0.8f)
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            val iconsList = listOf(
                                                Triple("HOME", Icons.Default.Home, "Home"),
                                                Triple("WORK", Icons.Default.Work, "Work"),
                                                Triple("STAR", Icons.Default.Star, "Favorite"),
                                                Triple("PLACE", Icons.Default.Place, "Other")
                                            )
                                            iconsList.forEach { (type, icon, desc) ->
                                                val isSelected = selectedIconType == type
                                                Box(
                                                    modifier = Modifier
                                                        .size(44.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(
                                                            if (isSelected) BrandBluePrimary else BrandBluePrimary.copy(alpha = 0.1f)
                                                        )
                                                        .clickable { selectedIconType = type }
                                                        .testTag("icon_select_${type.lowercase()}"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = icon,
                                                        contentDescription = desc,
                                                        tint = if (isSelected) Color.White else BrandBluePrimary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            if (customLabel.isNotBlank()) {
                                                val loc = GAMBIA_LOCATIONS[selectedLocationIndex]
                                                viewModel.addSavedPlace(
                                                    name = loc.name,
                                                    label = customLabel,
                                                    lat = loc.lat,
                                                    lng = loc.lng,
                                                    iconType = selectedIconType
                                                )
                                                showAddSavedPlaceDialog = false
                                            }
                                        },
                                        enabled = customLabel.isNotBlank(),
                                        colors = ButtonDefaults.buttonColors(containerColor = BrandBluePrimary),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth().testTag("add_saved_place_confirm_button")
                                    ) {
                                        Text("Save Place", color = Color.White)
                                    }
                                },
                                dismissButton = {
                                    TextButton(
                                        onClick = { showAddSavedPlaceDialog = false },
                                        modifier = Modifier.fillMaxWidth().testTag("add_saved_place_cancel_button")
                                    ) {
                                        Text("Cancel", color = NeutralGray)
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                containerColor = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Map Location Picking Shortcut Bar
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = { mapPickingMode = if (mapPickingMode == "PICKUP") null else "PICKUP" },
                                shape = RoundedCornerShape(10.dp),
                                color = if (mapPickingMode == "PICKUP") SuccessGreen else SuccessGreen.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                                modifier = Modifier.weight(1f).testTag("pick_pickup_on_map_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PinDrop,
                                        contentDescription = null,
                                        tint = if (mapPickingMode == "PICKUP") Color.White else SuccessGreen,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (mapPickingMode == "PICKUP") "Tap Map Above" else "Pick Pickup on Map",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (mapPickingMode == "PICKUP") Color.White else SuccessGreen
                                    )
                                }
                            }

                            Surface(
                                onClick = { mapPickingMode = if (mapPickingMode == "DROPOFF") null else "DROPOFF" },
                                shape = RoundedCornerShape(10.dp),
                                color = if (mapPickingMode == "DROPOFF") BrandBluePrimary else BrandBluePrimary.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, BrandBluePrimary.copy(alpha = 0.4f)),
                                modifier = Modifier.weight(1f).testTag("pick_dropoff_on_map_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Place,
                                        contentDescription = null,
                                        tint = if (mapPickingMode == "DROPOFF") Color.White else BrandBluePrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (mapPickingMode == "DROPOFF") "Tap Map Above" else "Pick Destination on Map",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (mapPickingMode == "DROPOFF") Color.White else BrandBluePrimary
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    val tempName = pickupName
                                    val tempCoords = pCoordinates
                                    pickupName = dropoffName
                                    pCoordinates = dCoordinates
                                    dropoffName = tempName
                                    dCoordinates = tempCoords
                                },
                                modifier = Modifier
                                    .size(32.dp)
                                    .background(BrandBlueDark.copy(alpha = 0.06f), CircleShape)
                                    .testTag("swap_locations_btn")
                            ) {
                                Icon(Icons.Default.SwapVert, contentDescription = "Swap Locations", tint = BrandBlueDark, modifier = Modifier.size(18.dp))
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Banjul & Kanifing High-Accuracy Pick-up Point Assistant
                        val nearestHub = liveTrackingState.closestPickupPoint
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pickup_point_assistant_card"),
                            shape = RoundedCornerShape(12.dp),
                            color = BrandBluePrimary.copy(alpha = 0.05f),
                            border = BorderStroke(1.dp, BrandBluePrimary.copy(alpha = 0.18f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .background(if (liveTrackingState.isTrackingActive) SuccessGreen else NeutralGray, CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (liveTrackingState.isTrackingActive) "GPS Tracked: ${liveTrackingState.detectedRegion}" else "Banjul & Kanifing Smart Hubs",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = BrandBlueDark
                                        )
                                    }

                                    if (!locationHelper.state.value.isPermissionGranted) {
                                        TextButton(
                                            onClick = { locationHelper.requestPermissionAndLocation() },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text("Enable GPS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BrandBluePrimary)
                                        }
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = SuccessGreen.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = "High Accuracy",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = SuccessGreen,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                if (nearestHub != null) {
                                    val distStr = com.example.data.LocationTrackingService.formatDistance(liveTrackingState.distanceToClosestPickupMeters)
                                    val walkMin = com.example.data.LocationTrackingService.estimateWalkingMinutes(liveTrackingState.distanceToClosestPickupMeters)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Default.GpsFixed,
                                                    contentDescription = null,
                                                    tint = SuccessGreen,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Nearest Hub: ${nearestHub.name}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandBlueDark
                                                )
                                            }
                                            Text(
                                                text = "$distStr away • ~$walkMin min walk • ${nearestHub.pickupGuidance}",
                                                fontSize = 10.sp,
                                                color = NeutralGray,
                                                lineHeight = 13.sp,
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Button(
                                            onClick = {
                                                pickupName = nearestHub.name
                                                pCoordinates = GLocation(nearestHub.name, nearestHub.latitude, nearestHub.longitude)
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = BrandBluePrimary),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.testTag("apply_nearest_pickup_btn")
                                        ) {
                                            Text("Set As Pickup", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                        }
                                    }
                                }

                                // Quick Region Filter Buttons
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf("ALL" to "All Points", "BANJUL" to "Banjul City", "KANIFING" to "Kanifing / KM").forEach { (code, label) ->
                                        val isSel = selectedRegionFilter == code
                                        Surface(
                                            onClick = { selectedRegionFilter = code },
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isSel) BrandBluePrimary else PureWhite,
                                            border = BorderStroke(1.dp, if (isSel) BrandBluePrimary else NeutralGray.copy(alpha = 0.2f)),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 10.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSel) Color.White else BrandBlueDark,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Pickup Input
                        OutlinedTextField(
                            value = pickupName,
                            onValueChange = { input ->
                                pickupName = input
                                pCoordinates = resolveLocationForInput(input)
                            },
                            label = { Text("Pickup Location") },
                            placeholder = { Text("Type pickup location or landmark...") },
                            leadingIcon = { Icon(Icons.Default.MyLocation, contentDescription = "Loc", tint = SuccessGreen) },
                            trailingIcon = {
                                if (pickupName.isNotEmpty()) {
                                    IconButton(onClick = {
                                        pickupName = ""
                                        pCoordinates = null
                                    }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear pickup", tint = NeutralGray)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pickup_input"),
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = BrandBlueDark, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = BrandBlueDark,
                                unfocusedTextColor = BrandBlueDark,
                                focusedBorderColor = BrandBluePrimary,
                                unfocusedBorderColor = NeutralGray.copy(alpha = 0.3f),
                                focusedContainerColor = PureWhite,
                                unfocusedContainerColor = PureWhite,
                                focusedPlaceholderColor = NeutralGray.copy(alpha = 0.5f),
                                unfocusedPlaceholderColor = NeutralGray.copy(alpha = 0.5f),
                                focusedLabelColor = BrandBluePrimary,
                                unfocusedLabelColor = NeutralGray
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Dropoff Input
                        OutlinedTextField(
                            value = dropoffName,
                            onValueChange = { input ->
                                dropoffName = input
                                dCoordinates = resolveLocationForInput(input)
                            },
                            label = { Text("Destination (Drop-off)") },
                            placeholder = { Text("Type destination address or landmark...") },
                            leadingIcon = { Icon(Icons.Default.Place, contentDescription = "Drop", tint = ErrorRed) },
                            trailingIcon = {
                                if (dropoffName.isNotEmpty()) {
                                    IconButton(onClick = {
                                        dropoffName = ""
                                        dCoordinates = null
                                    }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear destination", tint = NeutralGray)
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dropoff_input"),
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = BrandBlueDark, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = BrandBlueDark,
                                unfocusedTextColor = BrandBlueDark,
                                focusedBorderColor = BrandBluePrimary,
                                unfocusedBorderColor = NeutralGray.copy(alpha = 0.3f),
                                focusedContainerColor = PureWhite,
                                unfocusedContainerColor = PureWhite,
                                focusedPlaceholderColor = NeutralGray.copy(alpha = 0.5f),
                                unfocusedPlaceholderColor = NeutralGray.copy(alpha = 0.5f),
                                focusedLabelColor = BrandBluePrimary,
                                unfocusedLabelColor = NeutralGray
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Quick Location Suggestion Chips (Filtered by Selected Region)
                        val suggestedPickups = remember(selectedRegionFilter) {
                            when (selectedRegionFilter) {
                                "BANJUL" -> com.example.data.LocationTrackingService.BANJUL_KANIFING_PICKUP_POINTS.filter { it.zone == "Banjul City" }
                                "KANIFING" -> com.example.data.LocationTrackingService.BANJUL_KANIFING_PICKUP_POINTS.filter { it.zone != "Banjul City" }
                                else -> com.example.data.LocationTrackingService.BANJUL_KANIFING_PICKUP_POINTS
                            }
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Verified Pick-up Hubs (${suggestedPickups.size}):",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandBlueDark.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = "Tap to select",
                                    fontSize = 10.sp,
                                    color = NeutralGray
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(suggestedPickups) { point ->
                                    val shortName = point.name.split(",")[0]
                                    SuggestionChip(
                                        onClick = {
                                            if (pickupName.isBlank()) {
                                                pickupName = point.name
                                                pCoordinates = GLocation(point.name, point.latitude, point.longitude)
                                            } else {
                                                dropoffName = point.name
                                                dCoordinates = GLocation(point.name, point.latitude, point.longitude)
                                            }
                                        },
                                        label = {
                                            Column {
                                                Text(
                                                    text = shortName,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    text = point.category.label,
                                                    fontSize = 8.sp,
                                                    color = BrandBluePrimary
                                                )
                                            }
                                        },
                                        colors = SuggestionChipDefaults.suggestionChipColors(
                                            containerColor = PureWhite,
                                            labelColor = BrandBlueDark
                                        ),
                                        border = SuggestionChipDefaults.suggestionChipBorder(
                                            enabled = true,
                                            borderColor = BrandBluePrimary.copy(alpha = 0.25f)
                                        )
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Vehicle Selector Header
                        Text("Select Vehicle Type", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandBlueDark)

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Card(
                                onClick = { selectVehicleType = "CAR" },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vehicle_car_select"),
                                shape = RoundedCornerShape(24.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = 2.dp,
                                    color = if (selectVehicleType == "CAR") BrandBluePrimary else Color(0xFFE2E8F0)
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selectVehicleType == "CAR") BrandBluePrimary.copy(alpha = 0.08f) else PureWhite
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DirectionsCar,
                                        contentDescription = "Car",
                                        tint = BrandBluePrimary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("WayGo Sedan (Car)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandBlueDark)
                                    Text("Est. ${carFareEstimate} GMD", fontSize = 11.sp, color = BrandBlueDark.copy(alpha = 0.8f), fontWeight = FontWeight.SemiBold)
                                    Text("Comfortable", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = BrandBluePrimary)
                                }
                            }

                            Card(
                                onClick = { selectVehicleType = "TRICYCLE" },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("vehicle_tuk_select"),
                                shape = RoundedCornerShape(24.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    width = 2.dp,
                                    color = if (selectVehicleType == "TRICYCLE") BrandBluePrimary else Color(0xFFE2E8F0)
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selectVehicleType == "TRICYCLE") BrandBluePrimary.copy(alpha = 0.08f) else PureWhite
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TwoWheeler,
                                        contentDescription = "Tuk",
                                        tint = AccentAmber,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Keke / Tricycle", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandBlueDark)
                                    Text("Est. ${tricycleFareEstimate} GMD", fontSize = 11.sp, color = BrandBlueDark.copy(alpha = 0.8f), fontWeight = FontWeight.SemiBold)
                                    Text("Affordable", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Payment Methods Card
                        Text("Payment Method (Hybrid Option)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandBlueDark)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("CASH", "WAVE", "STRIPE").forEach { method ->
                                Card(
                                    onClick = { selectPaymentMethod = method },
                                    modifier = Modifier.weight(1f),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (selectPaymentMethod == method) BrandBluePrimary else BrandBlueLight
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.padding(6.dp).fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = method,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selectPaymentMethod == method) Color.White else BrandBlueDark
                                        )
                                    }
                                }
                            }
                        }

                        // Ride Customization Preferences Filters
                        var prefQuiet by remember { mutableStateOf(false) }
                        var prefAc by remember { mutableStateOf(false) }
                        var prefLuggage by remember { mutableStateOf(false) }
                        var prefPet by remember { mutableStateOf(false) }

                        val selectedPreferences = remember(prefQuiet, prefAc, prefLuggage, prefPet) {
                            listOfNotNull(
                                if (prefQuiet) "🤫 Quiet Ride" else null,
                                if (prefAc) "❄️ AC On" else null,
                                if (prefLuggage) "🧳 Luggage Help" else null,
                                if (prefPet) "🐾 Pet Friendly" else null
                            ).joinToString(" • ")
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Ride Customization Preferences", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandBlueDark)
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = prefQuiet,
                                onClick = { prefQuiet = !prefQuiet },
                                label = { Text("Quiet 🤫", fontSize = 10.5.sp) },
                                modifier = Modifier.height(30.dp)
                            )
                            FilterChip(
                                selected = prefAc,
                                onClick = { prefAc = !prefAc },
                                label = { Text("AC ❄️", fontSize = 10.5.sp) },
                                modifier = Modifier.height(30.dp)
                            )
                            FilterChip(
                                selected = prefLuggage,
                                onClick = { prefLuggage = !prefLuggage },
                                label = { Text("Luggage 🧳", fontSize = 10.5.sp) },
                                modifier = Modifier.height(30.dp)
                            )
                            FilterChip(
                                selected = prefPet,
                                onClick = { prefPet = !prefPet },
                                label = { Text("Pets 🐾", fontSize = 10.5.sp) },
                                modifier = Modifier.height(30.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 🏷️ ESTIMATED FARE & ROUTE DISTANCE BREAKDOWN CARD (Displayed before confirming ride)
                        var showFareBreakdownDetails by remember { mutableStateOf(false) }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("estimated_fare_display_card"),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = BrandBluePrimary.copy(alpha = 0.05f)
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, BrandBluePrimary.copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = BrandBluePrimary,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.ReceiptLong,
                                                    contentDescription = "Fare Estimate",
                                                    tint = PureWhite,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Estimated Fare",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                color = BrandBlueDark
                                            )
                                            Text(
                                                text = "Calculated by route distance",
                                                fontSize = 10.sp,
                                                color = NeutralGray
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = SuccessGreen.copy(alpha = 0.12f),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Verified,
                                                contentDescription = null,
                                                tint = SuccessGreen,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "Price Locked",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = SuccessGreen
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Main Price & Key Metrics Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Column {
                                        Text(
                                            text = "${currentFareEstimateResult.finalFareGmd} GMD",
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = BrandBluePrimary,
                                            modifier = Modifier.testTag("estimated_fare_value_text")
                                        )
                                        Text(
                                            text = currentFareEstimateResult.vehicleDisplayName,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = BrandBlueDark.copy(alpha = 0.8f)
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = PureWhite,
                                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                                    .testTag("estimated_distance_value_text"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Navigation,
                                                    contentDescription = null,
                                                    tint = BrandBluePrimary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "${currentFareEstimateResult.distanceKm} km",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandBlueDark
                                                )
                                            }
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = PureWhite,
                                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Schedule,
                                                    contentDescription = null,
                                                    tint = AccentAmber,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "~${currentFareEstimateResult.estimatedDurationMin} min",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandBlueDark
                                                )
                                            }
                                        }
                                    }
                                }

                                // Collapsible Detailed Itemized Breakdown
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showFareBreakdownDetails = !showFareBreakdownDetails }
                                        .padding(vertical = 4.dp)
                                        .testTag("fare_breakdown_toggle_btn"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (showFareBreakdownDetails) "Hide Price Calculation ▲" else "View Calculation Breakdown ▼",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = BrandBluePrimary
                                    )
                                    Text(
                                        text = "Rate: ${currentFareEstimateResult.perKmRate.toInt()} GMD/km",
                                        fontSize = 10.sp,
                                        color = NeutralGray
                                    )
                                }

                                if (showFareBreakdownDetails) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = PureWhite,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Base Starting Fare", fontSize = 11.sp, color = NeutralGray)
                                                Text("${currentFareEstimateResult.baseFare.toInt()} GMD", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = BrandBlueDark)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Distance (${currentFareEstimateResult.distanceKm} km × ${currentFareEstimateResult.perKmRate.toInt()} GMD)", fontSize = 11.sp, color = NeutralGray)
                                                Text("${currentFareEstimateResult.distanceCharge.toInt()} GMD", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = BrandBlueDark)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Estimated Time (${currentFareEstimateResult.estimatedDurationMin} min)", fontSize = 11.sp, color = NeutralGray)
                                                Text("${currentFareEstimateResult.timeCharge.toInt()} GMD", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = BrandBlueDark)
                                            }
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), thickness = 0.5.dp, color = Color(0xFFE2E8F0))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Final Estimated Total", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = BrandBlueDark)
                                                Text("${currentFareEstimateResult.finalFareGmd} GMD", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = BrandBluePrimary)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Firestore Sync Status Notification
                        if (!firestoreRideRequestStatus.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = SuccessGreen.copy(alpha = 0.12f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("firestore_save_status_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = firestoreRideRequestStatus!!,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SuccessGreen
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Submit Button
                        Button(
                            onClick = {
                                if (selectPaymentMethod == "STRIPE") {
                                    if (profile?.isPaymentLinked == true) {
                                        // 1-Click Cashless Booking! Bypass WebView secure payment gateway check.
                                        viewModel.initiateBooking(
                                            pickupName = pickupName,
                                            dropoffName = dropoffName,
                                            vehicleType = selectVehicleType,
                                            paymentMethod = "STRIPE (LINKED)",
                                            fare = dynamicCalculatedFare,
                                            preferences = selectedPreferences,
                                            pLat = pCoordinates?.lat ?: 13.4471,
                                            pLng = pCoordinates?.lng ?: -16.6791,
                                            dLat = dCoordinates?.lat ?: 13.4533,
                                            dLng = dCoordinates?.lng ?: -16.5746
                                        )
                                    } else {
                                        isStripeInitiating = true
                                        isProcessingStripe = true
                                        stripeStatusMsg = "Preparing secure Stripe gateway..."
                                        coroutineScope.launch {
                                            val pEmail = profile?.email ?: "johndoe@example.com"
                                            val pName = profile?.name ?: "John Doe"
                                            val pPhone = profile?.phone ?: "+220 771 2345"
                                            val txRef = "st_ref_" + System.currentTimeMillis().toString().takeLast(6)
                                            val link = com.example.data.StripeManager.initiateStripePayment(
                                                amountGmd = dynamicCalculatedFare.toDouble(),
                                                passengerEmail = pEmail,
                                                passengerName = pName,
                                                passengerPhone = pPhone,
                                                tripTxRef = txRef
                                            )
                                            isStripeInitiating = false
                                            if (link != null) {
                                                stripeUrl = link
                                            } else {
                                                stripeStatusMsg = "Error initiating Stripe payments. Please try again."
                                            }
                                        }
                                    }
                                } else {
                                    viewModel.initiateBooking(
                                        pickupName = pickupName,
                                        dropoffName = dropoffName,
                                        vehicleType = selectVehicleType,
                                        paymentMethod = selectPaymentMethod,
                                        fare = dynamicCalculatedFare,
                                        preferences = selectedPreferences,
                                        pLat = pCoordinates?.lat ?: 13.4471,
                                        pLng = pCoordinates?.lng ?: -16.6791,
                                        dLat = dCoordinates?.lat ?: 13.4533,
                                        dLng = dCoordinates?.lng ?: -16.5746
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("request_ride_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBluePrimary)
                        ) {
                            Icon(Icons.Default.DirectionsCar, contentDescription = "r")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Request WayGo Ride • $dynamicCalculatedFare GMD", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = { showScheduleDialog = true },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("schedule_ride_button"),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandBluePrimary),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, BrandBluePrimary)
                        ) {
                            Icon(Icons.Default.Event, contentDescription = "Schedule Later")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Schedule Ride for Later", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (showScheduleDialog) {
                            AlertDialog(
                                onDismissRequest = { showScheduleDialog = false },
                                title = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.EventNote, contentDescription = "Schedule", tint = BrandBluePrimary)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Schedule WayGo Ride", color = BrandBlueDark, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    }
                                },
                                text = {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            "Set a future date & time for pickup. Available drivers in Gambia will be notified in advance.",
                                            fontSize = 12.sp,
                                            color = NeutralGray
                                        )
                                        Divider()

                                        Text("Select Date:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BrandBlueDark)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            listOf("Today", "Tomorrow", "In 2 days").forEach { item ->
                                                val isSelected = selectedScheduleDate == item
                                                Card(
                                                    onClick = { selectedScheduleDate = item },
                                                    modifier = Modifier.weight(1f),
                                                    colors = CardDefaults.cardColors(
                                                        containerColor = if (isSelected) BrandBluePrimary else BrandBlueLight
                                                    )
                                                ) {
                                                    Box(modifier = Modifier.padding(8.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                        Text(
                                                            item,
                                                            fontSize = 11.sp,
                                                            color = if (isSelected) Color.White else BrandBlueDark,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Text("Select Time:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BrandBlueDark)
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Hour", fontSize = 10.sp, color = NeutralGray)
                                                var showHourMenu by remember { mutableStateOf(false) }
                                                OutlinedButton(
                                                    onClick = { showHourMenu = true },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(selectedScheduleHour, fontSize = 12.sp)
                                                    Icon(Icons.Default.ArrowDropDown, "", modifier = Modifier.size(16.dp))
                                                }
                                                DropdownMenu(expanded = showHourMenu, onDismissRequest = { showHourMenu = false }) {
                                                    listOf("01", "02", "03", "04", "05", "06", "07", "08", "09", "10", "11", "12").forEach { h ->
                                                        DropdownMenuItem(text = { Text(h) }, onClick = { selectedScheduleHour = h; showHourMenu = false })
                                                    }
                                                }
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Minute", fontSize = 10.sp, color = NeutralGray)
                                                var showMinMenu by remember { mutableStateOf(false) }
                                                OutlinedButton(
                                                    onClick = { showMinMenu = true },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                                ) {
                                                    Text(selectedScheduleMinute, fontSize = 12.sp)
                                                    Icon(Icons.Default.ArrowDropDown, "", modifier = Modifier.size(16.dp))
                                                }
                                                DropdownMenu(expanded = showMinMenu, onDismissRequest = { showMinMenu = false }) {
                                                    listOf("00", "15", "30", "45").forEach { m ->
                                                        DropdownMenuItem(text = { Text(m) }, onClick = { selectedScheduleMinute = m; showMinMenu = false })
                                                    }
                                                }
                                            }

                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("AM/PM", fontSize = 10.sp, color = NeutralGray)
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(BrandBlueLight)
                                                        .clickable {
                                                            selectedScheduleAmPm = if (selectedScheduleAmPm == "AM") "PM" else "AM"
                                                        }
                                                        .padding(8.dp)
                                                        .fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    Text(selectedScheduleAmPm, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BrandBluePrimary)
                                                }
                                            }
                                        }

                                        Divider()

                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Est. Fare Total:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text("$dynamicCalculatedFare GMD", color = BrandBluePrimary, fontSize = 13.sp, fontWeight = FontWeight.Black)
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            val scheduledTimeStr = "$selectedScheduleDate at $selectedScheduleHour:$selectedScheduleMinute $selectedScheduleAmPm"
                                            val offsetHours = when (selectedScheduleDate) {
                                                "Tomorrow" -> 24L
                                                "In 2 days" -> 48L
                                                else -> 2L
                                            }
                                            val epochVal = System.currentTimeMillis() + (offsetHours * 3600 * 1000)

                                            viewModel.scheduleRide(
                                                pickupName = pickupName,
                                                dropoffName = dropoffName,
                                                vehicleType = selectVehicleType,
                                                paymentMethod = selectPaymentMethod,
                                                fare = dynamicCalculatedFare,
                                                pLat = pCoordinates?.lat ?: 13.4471,
                                                pLng = pCoordinates?.lng ?: -16.6791,
                                                dLat = dCoordinates?.lat ?: 13.4533,
                                                dLng = dCoordinates?.lng ?: -16.5746,
                                                scheduledTime = scheduledTimeStr,
                                                scheduledEpochMs = epochVal
                                            )
                                            showScheduleDialog = false
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen)
                                    ) {
                                        Text("Confirm Booking")
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showScheduleDialog = false }) {
                                        Text("Cancel", color = NeutralGray)
                                    }
                                }
                            )
                        }

                        // Stripe Secure Payment Processing States
                        if (isProcessingStripe) {
                            if (isStripeInitiating) {
                                AlertDialog(
                                    onDismissRequest = { 
                                        isProcessingStripe = false 
                                        isStripeInitiating = false
                                    },
                                    title = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                color = Color(0xFF635BFF), // Stripe brand indigo
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text("Stripe Secure", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = BrandBlueDark)
                                        }
                                    },
                                    text = {
                                        Text(
                                            text = stripeStatusMsg,
                                            fontSize = 13.sp,
                                            color = BrandBlueDark
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(onClick = {
                                            isProcessingStripe = false
                                            isStripeInitiating = false
                                        }) {
                                            Text("Cancel", color = NeutralGray)
                                        }
                                    }
                                )
                            } else if (stripeUrl != null) {
                                StripeCheckoutDialog(
                                    checkoutUrl = stripeUrl!!,
                                    onPaymentSuccess = { txRef, transactionId ->
                                        // Save standard details
                                        viewModel.initiateBooking(
                                            pickupName = pickupName,
                                            dropoffName = dropoffName,
                                            vehicleType = selectVehicleType,
                                            paymentMethod = "STRIPE (PAID)",
                                            fare = dynamicCalculatedFare,
                                            pLat = pCoordinates?.lat ?: 13.4471,
                                            pLng = pCoordinates?.lng ?: -16.6791,
                                            dLat = dCoordinates?.lat ?: 13.4533,
                                            dLng = dCoordinates?.lng ?: -16.5746
                                        )
                                        // Reset states
                                        stripeUrl = null
                                        isProcessingStripe = false
                                    },
                                    onCancel = {
                                        stripeUrl = null
                                        isProcessingStripe = false
                                    }
                                )
                            } else {
                                // Error layout or retry message
                                AlertDialog(
                                    onDismissRequest = { isProcessingStripe = false },
                                    title = { Text("Payment Blocked", fontWeight = FontWeight.Bold, color = ErrorRed) },
                                    text = { Text(stripeStatusMsg) },
                                    confirmButton = {
                                        TextButton(onClick = { isProcessingStripe = false }) {
                                            Text("Go Back")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // STATE DRIVING & TRIP MONITOR PANEL

            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("active_ride_card"),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = PureWhite),
                    elevation = CardDefaults.cardElevation(4.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (activeTrip!!.status == "REQUESTED") "Searching for drivers..."
                                    else if (activeTrip!!.status == "ACCEPTED") "Driver coming to you!"
                                    else if (activeTrip!!.status == "ARRIVED") "Driver has arrived!"
                                    else if (activeTrip!!.status == "EN_ROUTE") "Driving to destination"
                                    else "You have arrived!",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = BrandBluePrimary
                                )
                                Text(
                                    text = "Route: ${activeTrip!!.pickupName.split(",")[0]} ➔ ${activeTrip!!.dropoffName.split(",")[0]}",
                                    fontSize = 12.sp,
                                    color = NeutralGray
                                )
                            }

                            // Dynamic ETA display
                            val etaMins = remember(progress) {
                                if (progress < 0.38f) {
                                    (1..3).random()
                                } else {
                                    ((1f - progress) * 12).toInt().coerceAtLeast(1)
                                }
                            }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = BrandBlueLight)
                            ) {
                                Text(
                                    "ETA: $etaMins mins",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BrandBlueDark
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Visual progress bar and 4-step indicator during active ride
                        RideStatusStepIndicator(
                            currentStatus = activeTrip!!.status,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // SAFETY PIN CODE DISPLAY CARD
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("passenger_safety_pin_card"),
                            colors = CardDefaults.cardColors(containerColor = AccentAmber.copy(alpha = 0.12f)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(42.dp),
                                    shape = CircleShape,
                                    color = AccentAmber
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = activeTrip!!.verificationPin,
                                            fontWeight = FontWeight.Black,
                                            fontSize = 15.sp,
                                            color = Color.White
                                        )
                                    }
                                }
                                Column {
                                    Text("Ride Safety PIN: ${activeTrip!!.verificationPin}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = BrandBlueDark)
                                    Text("Provide this 4-digit code to your driver upon pickup to start your ride.", fontSize = 11.sp, color = NeutralGray)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Visual State Transition: Searching for drivers loading indicator -> Matched Driver Profile Card
                        Crossfade(
                            targetState = (activeTrip!!.driverName != null),
                            label = "driver_search_fade",
                            modifier = Modifier.fillMaxWidth()
                        ) { isDriverMatched ->
                            if (isDriverMatched) {
                                // Matched Driver Profile Card State
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(BrandBlueLight)
                                        .padding(12.dp)
                                        .testTag("matched_driver_profile_card")
                                ) {
                                    val tripStatus = activeTrip?.status ?: "ACCEPTED"

                                    var statusTitle by remember { mutableStateOf("Driver En Route") }
                                    var statusSubtitle by remember { mutableStateOf("Heading to your pickup location") }
                                    var statusBgColor by remember { mutableStateOf(BrandBluePrimary.copy(alpha = 0.15f)) }
                                    var statusBorderColor by remember { mutableStateOf(BrandBluePrimary) }
                                    var statusIcon by remember { mutableStateOf(Icons.Default.Navigation) }
                                    var stepIndex by remember { mutableStateOf(1) }

                                    when (tripStatus) {
                                        "ARRIVED" -> {
                                            statusTitle = "Driver Arrived"
                                            statusSubtitle = "Driver is waiting at pickup location"
                                            statusBgColor = AccentAmber.copy(alpha = 0.15f)
                                            statusBorderColor = AccentAmber
                                            statusIcon = Icons.Default.PinDrop
                                            stepIndex = 2
                                        }
                                        "EN_ROUTE" -> {
                                            statusTitle = "Trip in Progress"
                                            statusSubtitle = "Driving to destination safely"
                                            statusBgColor = SuccessGreen.copy(alpha = 0.15f)
                                            statusBorderColor = SuccessGreen
                                            statusIcon = Icons.Default.DirectionsCar
                                            stepIndex = 3
                                        }
                                        "COMPLETED" -> {
                                            statusTitle = "Trip Completed"
                                            statusSubtitle = "Arrived at destination"
                                            statusBgColor = SuccessGreen.copy(alpha = 0.15f)
                                            statusBorderColor = SuccessGreen
                                            statusIcon = Icons.Default.CheckCircle
                                            stepIndex = 4
                                        }
                                        else -> { // ACCEPTED or REQUESTED
                                            statusTitle = "Driver En Route"
                                            statusSubtitle = "Heading to your pickup location"
                                            statusBgColor = BrandBluePrimary.copy(alpha = 0.15f)
                                            statusBorderColor = BrandBluePrimary
                                            statusIcon = Icons.Default.Navigation
                                            stepIndex = 1
                                        }
                                    }

                                    // Matched driver notification banner with live status polling tracker
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 12.dp)
                                            .testTag("status_tracker_card"),
                                        shape = RoundedCornerShape(12.dp),
                                        color = statusBgColor,
                                        border = BorderStroke(1.dp, statusBorderColor)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = statusIcon,
                                                        contentDescription = null,
                                                        tint = statusBorderColor,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = statusTitle,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 13.sp,
                                                        color = BrandBlueDark,
                                                        modifier = Modifier.testTag("status_badge_text")
                                                    )
                                                }

                                                // Polling heartbeat badge
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(PureWhite.copy(alpha = 0.8f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .clip(CircleShape)
                                                            .background(SuccessGreen)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "Live Sync",
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = NeutralGray
                                                    )
                                                }
                                            }

                                            Text(
                                                text = statusSubtitle,
                                                fontSize = 11.sp,
                                                color = NeutralGray,
                                                modifier = Modifier.padding(start = 24.dp, bottom = 8.dp)
                                            )

                                            // 4-Step Visual Progress Tracker (Driver Assigned, Driver Arrived, Trip In Progress, Trip Completed)
                                            RideStatusStepIndicator(
                                                currentStatus = tripStatus,
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                        }
                                    }

                                    val matchedDriver = drivers.find { it.id == activeTrip!!.driverId }
                                    var showDriverTrustProfile by remember { mutableStateOf(false) }

                                    if (showDriverTrustProfile) {
                                        DriverTrustProfileDialog(
                                            driver = matchedDriver,
                                            vehicleType = activeTrip!!.vehicleType,
                                            vehiclePlate = activeTrip!!.vehiclePlate ?: "BJL 4821 C",
                                            driverName = activeTrip!!.driverName!!,
                                            trips = trips,
                                            onDismiss = { showDriverTrustProfile = false }
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Custom Avatar with Badge Overlay
                                        Box(
                                            modifier = Modifier
                                                .size(50.dp)
                                                .clickable { showDriverTrustProfile = true }
                                                .testTag("driver_trust_profile_avatar"),
                                            contentAlignment = Alignment.BottomEnd
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(CircleShape)
                                                    .background(BrandBluePrimary.copy(alpha = 0.12f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                val nameInitials = (activeTrip!!.driverName ?: "GP").split(" ")
                                                    .mapNotNull { it.firstOrNull()?.toString() }
                                                    .joinToString("").take(2).uppercase()
                                                Text(
                                                    text = nameInitials,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = BrandBluePrimary,
                                                    fontSize = 16.sp
                                                )
                                            }
                                            
                                            // Trust Mini Check Badge
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(SuccessGreen),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Verified Badge",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { showDriverTrustProfile = true }
                                                .testTag("driver_trust_profile_clickable_column")
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = activeTrip!!.driverName!!,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = BrandBlueDark
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.Default.Star,
                                                    contentDescription = "Rating",
                                                    tint = AccentAmber,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = String.format("%.1f", matchedDriver?.rating ?: 4.8f),
                                                    fontSize = 12.sp,
                                                    color = BrandBlueDark,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            
                                            Spacer(modifier = Modifier.height(2.dp))
                                            
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = "${if (activeTrip!!.vehicleType == "CAR") "Yellow Sedan" else "Tricycle"} • ${activeTrip!!.vehiclePlate}",
                                                    fontSize = 12.sp,
                                                    color = NeutralGray
                                                )
                                                // Mini Verification pill badge
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(SuccessGreen.copy(alpha = 0.12f))
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.VerifiedUser,
                                                            contentDescription = "Verified",
                                                            tint = SuccessGreen,
                                                            modifier = Modifier.size(10.dp)
                                                        )
                                                        Text(
                                                            text = "Verified",
                                                            color = SuccessGreen,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 9.sp
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Interactive messaging & chat
                                        var showChatDialog by remember { mutableStateOf(false) }
                                        IconButton(
                                            onClick = { showChatDialog = true },
                                            modifier = Modifier
                                                .testTag("passenger_chat_launcher")
                                                .background(BrandBlueSecondary, CircleShape)
                                                .size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Chat,
                                                contentDescription = "Chat",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        activeTrip?.let { currentTrip ->
                                            if (showChatDialog) {
                                                WayGoChatDialog(
                                                    tripId = currentTrip.id,
                                                    currentRole = "PASSENGER",
                                                    currentUserId = "current_passenger",
                                                    currentUserName = profile?.name ?: "Fatou Joof",
                                                    viewModel = viewModel,
                                                    onDismiss = { 
                                                        showChatDialog = false 
                                                        viewModel.endChatSession()
                                                    }
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(6.dp))

                                        // Interactive masked phone icon
                                        var showMaskDialer by remember { mutableStateOf(false) }
                                        IconButton(
                                            onClick = { showMaskDialer = true },
                                            modifier = Modifier
                                                .background(BrandBluePrimary, CircleShape)
                                                .size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Phone,
                                                contentDescription = "Call",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        if (showMaskDialer) {
                                            AlertDialog(
                                                onDismissRequest = { showMaskDialer = false },
                                                title = { Text("Encrypted Call Masking", fontWeight = FontWeight.Bold) },
                                                text = {
                                                    Text(
                                                        "Calling driver ${activeTrip!!.driverName} via secure WayGo central mask. Your personal phone is safe from third parties.\n\nSimulated Dial: +220 110-MASK-${activeTrip!!.driverId?.takeLast(4)}"
                                                    )
                                                },
                                                confirmButton = {
                                                    Button(onClick = { showMaskDialer = false }) { Text("Dial Number") }
                                                },
                                                dismissButton = {
                                                    TextButton(onClick = { showMaskDialer = false }) { Text("Cancel") }
                                                }
                                            )
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(10.dp))
                                    
                                    // Direct safety CTA row to prompt trust profiles
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { showDriverTrustProfile = true }
                                            .background(PureWhite)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Security,
                                                contentDescription = "Safety Check",
                                                tint = BrandBluePrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "Tap to verify background check & GTA permit",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = BrandBluePrimary
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Default.ChevronRight,
                                            contentDescription = "Go",
                                            tint = BrandBluePrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else {
                                // Animated Searching State Container
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(BrandBlueLight.copy(alpha = 0.5f))
                                        .border(1.dp, BrandBluePrimary.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                                        .padding(16.dp)
                                        .testTag("searching_driver_container"),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    // Pulse Radar Visual
                                    val infiniteTransition = rememberInfiniteTransition(label = "driver_radar_pulse")
                                    val pulseScale by infiniteTransition.animateFloat(
                                        initialValue = 0.85f,
                                        targetValue = 1.35f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(1200, easing = LinearEasing),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "pulse_scale"
                                    )
                                    val pulseAlpha by infiniteTransition.animateFloat(
                                        initialValue = 0.7f,
                                        targetValue = 0.15f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(1200, easing = LinearEasing),
                                            repeatMode = RepeatMode.Reverse
                                        ),
                                        label = "pulse_alpha"
                                    )

                                    Box(
                                        modifier = Modifier.size(100.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        // Outer pulsing ring
                                        Box(
                                            modifier = Modifier
                                                .size((80 * pulseScale).dp)
                                                .clip(CircleShape)
                                                .background(BrandBluePrimary.copy(alpha = pulseAlpha))
                                        )
                                        // Secondary pulsing ring
                                        Box(
                                            modifier = Modifier
                                                .size((64 * (pulseScale * 0.9f)).dp)
                                                .clip(CircleShape)
                                                .background(BrandBluePrimary.copy(alpha = (pulseAlpha + 0.2f).coerceAtMost(0.5f)))
                                        )
                                        // Center spinner container
                                        Surface(
                                            modifier = Modifier.size(54.dp),
                                            shape = CircleShape,
                                            color = PureWhite,
                                            shadowElevation = 4.dp
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(46.dp).testTag("searching_driver_loading_indicator"),
                                                    color = BrandBluePrimary,
                                                    strokeWidth = 3.dp
                                                )
                                                Icon(
                                                    imageVector = if (activeTrip!!.vehicleType == "CAR") Icons.Default.DirectionsCar else Icons.Default.TwoWheeler,
                                                    contentDescription = "Searching Vehicle",
                                                    tint = BrandBluePrimary,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    Text(
                                        text = "Searching for Nearby Drivers...",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = BrandBlueDark
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Scanning 3.0 km radius around ${activeTrip!!.pickupName.split(",")[0]}",
                                        fontSize = 12.sp,
                                        color = NeutralGray,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )

                                    Spacer(modifier = Modifier.height(14.dp))

                                    // Real-time broadcast logs card
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = PureWhite),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, BrandBluePrimary.copy(alpha = 0.12f))
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    "Live Dispatch Radar Log:",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = BrandBluePrimary
                                                )
                                                Text(
                                                    "Pinging active units...",
                                                    fontSize = 10.sp,
                                                    color = NeutralGray
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            broadcastLogs.takeLast(3).forEach { log ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .clip(CircleShape)
                                                            .background(AccentAmber)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = log,
                                                        fontSize = 11.sp,
                                                        color = BrandBlueDark.copy(alpha = 0.9f)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (broadcastDrivers.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Active drivers in dispatch range (${broadcastDrivers.size}):",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = NeutralGray
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        broadcastDrivers.forEach { (driver, dist) ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 2.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(PureWhite)
                                                    .clickable { selectedDriverForProfile = driver }
                                                    .padding(8.dp)
                                                    .testTag("nearest_driver_item_${driver.id}"),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(
                                                        imageVector = if (driver.vehicleType == "CAR") Icons.Default.DirectionsCar else Icons.Default.TwoWheeler,
                                                        contentDescription = "vehicle",
                                                        tint = BrandBluePrimary,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "${driver.name} (★${driver.rating})",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = BrandBlueDark
                                                    )
                                                }
                                                Text(
                                                    text = "${String.format("%.2f", dist)} km • Tap Profile",
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = SuccessGreen
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // Fare and breakdown visualization
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = BrandBlueLight.copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Fare Guarantee", fontWeight = FontWeight.Bold, color = BrandBlueDark, fontSize = 13.sp)
                                    Text("${activeTrip!!.fareGmd} GMD", fontWeight = FontWeight.Bold, color = BrandBluePrimary, fontSize = 14.sp)
                                }
                                Text(
                                    "Payment Method: ${activeTrip!!.paymentMethod} • Local Fare Guarantee pricing applied.",
                                    fontSize = 11.sp,
                                    color = NeutralGray
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        if (activeTrip!!.status != "COMPLETED") {
                            var showRiderCancelDialog by remember { mutableStateOf(false) }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showRiderCancelDialog = true },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("cancel_ride_button"),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                                    border = androidx.compose.foundation.BorderStroke(1.5.dp, ErrorRed.copy(alpha = 0.5f))
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = ErrorRed)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Cancel Ride", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ErrorRed)
                                }

                                var showSosActiveDialog by remember { mutableStateOf(false) }

                                Button(
                                    onClick = { showSosActiveDialog = true },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("sos_active_ride_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Security, contentDescription = "SOS", tint = Color.White)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Emergency SOS", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                if (showSosActiveDialog) {
                                    SosEmergencyDialog(
                                        pLat = pCoordinates?.lat ?: 13.4471,
                                        pLng = pCoordinates?.lng ?: -16.6791,
                                        activeTripId = activeTrip!!.id,
                                        onDismiss = { showSosActiveDialog = false }
                                    )
                                }
                            }

                            if (showRiderCancelDialog) {
                                RiderCancelConfirmationDialog(
                                    pickupName = activeTrip!!.pickupName,
                                    dropoffName = activeTrip!!.dropoffName,
                                    onConfirmCancel = { selectedReason ->
                                        viewModel.cancelTripActive(activeTrip!!.id, selectedReason)
                                        showRiderCancelDialog = false
                                    },
                                    onDismiss = { showRiderCancelDialog = false }
                                )
                            }
                        } else {
                            val matchedDriver = drivers.firstOrNull { it.id == activeTrip!!.driverId }
                            RatingReviewComponent(
                                driverName = activeTrip!!.driverName ?: "Gambia Partner Driver",
                                vehicleType = activeTrip!!.vehicleType,
                                vehiclePlate = activeTrip!!.vehiclePlate ?: "BJL-Registered",
                                driverRating = matchedDriver?.rating ?: 4.9f,
                                tripId = activeTrip!!.id,
                                tripFareGmd = activeTrip!!.fareGmd,
                                onSubmitRating = { stars, comment, selectedTagsList, tipGmd ->
                                    viewModel.submitRating(
                                        tripId = activeTrip!!.id,
                                        stars = stars,
                                        comment = comment,
                                        selectedTags = selectedTagsList,
                                        tipGmd = tipGmd
                                    )
                                },
                                onDismiss = {
                                    // Bypass/Skip rating with default 5-stars feedback
                                    viewModel.submitRating(
                                        tripId = activeTrip!!.id,
                                        stars = 5,
                                        comment = "Journey Completed",
                                        selectedTags = emptyList()
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectedDriverForProfile != null) {
        DriverTrustProfileDialog(
            driver = selectedDriverForProfile,
            vehicleType = selectedDriverForProfile!!.vehicleType,
            vehiclePlate = selectedDriverForProfile!!.vehiclePlate,
            driverName = selectedDriverForProfile!!.name,
            trips = trips,
            onDismiss = { selectedDriverForProfile = null }
        )
    }
}

@Composable
fun ProfileScreenContent(
    viewModel: WayGoViewModel,
    profile: UserProfileEntity?,
    initialSection: String = "ACCOUNT",
    onSignOutClick: () -> Unit = {},
    onBack: () -> Unit
) {
    Box(Modifier.fillMaxSize().testTag("profile_view")) {
        PassengerAccountScreen(viewModel, profile, initialSection, onSignOutClick, onBack)
    }
}

@Composable
fun SupportInboxContent(viewModel: WayGoViewModel) {
    val messages by viewModel.supportMessages.collectAsState()
    var messageInput by remember { mutableStateOf("") }
    val listState = remember { androidx.compose.foundation.lazy.LazyListState() }
    val coroutineScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Text("WayGo Live Help Center", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = BrandBlueDark)
        Text("Your chat with support team and active drivers.", fontSize = 11.sp, color = NeutralGray)

        Spacer(modifier = Modifier.height(8.dp))

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { msg ->
                val isMe = msg.senderRole == "PASSENGER"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isMe) BrandBluePrimary else Color(0xFFE5ECEF)
                        ),
                        shape = RoundedCornerShape(
                            topStart = 12.dp,
                            topEnd = 12.dp,
                            bottomStart = if (isMe) 12.dp else 0.dp,
                            bottomEnd = if (isMe) 0.dp else 12.dp
                        ),
                        modifier = Modifier.fillMaxWidth(0.85f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (isMe) "You (Passenger)" else "WayGo Support Agent",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (isMe) Color.White.copy(alpha = 0.8f) else BrandBluePrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = msg.message,
                                fontSize = 13.sp,
                                color = if (isMe) Color.White else BrandBlueDark
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Input row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = messageInput,
                onValueChange = { messageInput = it },
                placeholder = { Text("Ask support a question...") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = BrandBlueDark),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = BrandBlueDark,
                    unfocusedTextColor = BrandBlueDark,
                    focusedBorderColor = BrandBluePrimary,
                    unfocusedBorderColor = NeutralGray.copy(alpha = 0.3f),
                    focusedContainerColor = PureWhite,
                    unfocusedContainerColor = PureWhite,
                    focusedPlaceholderColor = NeutralGray.copy(alpha = 0.6f),
                    unfocusedPlaceholderColor = NeutralGray.copy(alpha = 0.6f)
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = {
                    if (messageInput.isNotBlank()) {
                        viewModel.sendSupportMsg("PASSENGER", messageInput)
                        messageInput = ""
                        coroutineScope.launch {
                            delay(200)
                            listState.animateScrollToItem(messages.size)
                        }
                    }
                },
                modifier = Modifier.background(BrandBluePrimary, CircleShape)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
            }
        }
    }
}

@Composable
fun DriverTrustProfileDialog(
    driver: com.example.data.DriverEntity?,
    vehicleType: String,
    vehiclePlate: String,
    driverName: String,
    trips: List<com.example.data.TripEntity> = emptyList(),
    onDismiss: () -> Unit
) {
    var activeProfileTab by remember { mutableStateOf("TRUST") } // "TRUST", "VEHICLE", "REVIEWS"

    val ratingVal = driver?.rating ?: 4.8f
    val licenseVal = driver?.driverLicense ?: "DL-2024-9981"
    val nameVal = driver?.name ?: driverName
    val isTricycle = (driver?.vehicleType ?: vehicleType) == "TRICYCLE"
    val plateVal = driver?.vehiclePlate ?: vehiclePlate

    val tripsCompletedCount = when (driver?.id) {
        "drv_alieu" -> 342
        "drv_mariama" -> 512
        "drv_bakary" -> 281
        "drv_ebrima" -> 194
        else -> 250
    }

    val driverInitials = nameVal.split(" ")
        .mapNotNull { it.firstOrNull()?.toString() }
        .joinToString("").take(2).uppercase()

    // Query active reviews for this driver ID from the database
    val completedDriverTrips = trips.filter {
        it.driverId == (driver?.id ?: "") && it.status == "COMPLETED"
    }

    val defaultReviews = when (driver?.id) {
        "drv_alieu" -> listOf(
            Pair(5, "Exceptional and very polite driver! Alieu knows all shortcuts around Albert Market."),
            Pair(5, "Very clean yellow sedan, smooth driving from Serekunda. Highly recommended!"),
            Pair(4, "On time and safe driving. Guided me to the correct Arch 22 entrance.")
        )
        "drv_mariama" -> listOf(
            Pair(5, "Mariama is amazing! Her tricycle is very clean and comfortable."),
            Pair(5, "Cheerful and friendly. Excellent commute around Senegambia strip!"),
            Pair(5, "Safe driving, handles the tricycle with absolute care.")
        )
        "drv_bakary" -> listOf(
            Pair(5, "Bakary was very helpful with my heavy market bags. Solid 5 stars!"),
            Pair(4, "Comfortable sedan ride. Prompt and respectful."),
            Pair(5, "Professional and drove very carefully.")
        )
        "drv_ebrima" -> listOf(
            Pair(4, "Nice ride, Ebrima is very polite."),
            Pair(5, "Great experience around University of Gambia area!"),
            Pair(5, "Fun tricycle taxi, very reliable.")
        )
        else -> listOf(
            Pair(5, "Great and safe ride, highly professional Gambia driver!"),
            Pair(5, "Punctual, helpful, and very clean vehicle.")
        )
    }

    val dynamicReviews = completedDriverTrips.map { Pair(it.rating, it.reviewComment) }.filter { it.second.isNotEmpty() }
    val allReviews = (dynamicReviews + defaultReviews).distinctBy { it.second }

    val totalCompletedTrips = tripsCompletedCount + completedDriverTrips.size
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = null,
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Driver Safety Profile",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = BrandBlueDark
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = NeutralGray, modifier = Modifier.size(20.dp))
                    }
                }
                
                Spacer(modifier = Modifier.height(14.dp))

                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(BrandBluePrimary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = driverInitials,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = BrandBluePrimary
                        )
                    }
                    
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(SuccessGreen)
                            .padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Verified Status",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = nameVal,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = BrandBlueDark
                )
                
                Spacer(modifier = Modifier.height(4.dp))
                
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SuccessGreen.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "Verified Icon",
                            tint = SuccessGreen,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "WayGo Trust Verified",
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = BrandBluePrimary.copy(alpha = 0.08f))
                Spacer(modifier = Modifier.height(12.dp))

                // Stats Banner
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$totalCompletedTrips+",
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            color = BrandBluePrimary
                        )
                        Text(
                            text = "Completed Trips",
                            fontSize = 10.sp,
                            color = NeutralGray,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(BrandBluePrimary.copy(alpha = 0.12f))
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = String.format("%.1f", ratingVal),
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                                color = BrandBlueDark
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = AccentAmber,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = "User Rating",
                            fontSize = 10.sp,
                            color = NeutralGray,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(BrandBluePrimary.copy(alpha = 0.12f))
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "100%",
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp,
                            color = SuccessGreen
                        )
                        Text(
                            text = "Safety Score",
                            fontSize = 10.sp,
                            color = NeutralGray,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = BrandBluePrimary.copy(alpha = 0.08f))
                Spacer(modifier = Modifier.height(12.dp))

                // Tab Selector Layout
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BrandBluePrimary.copy(alpha = 0.05f))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    listOf(
                        "TRUST" to "🛡️ Clearances",
                        "VEHICLE" to "🚖 Vehicle",
                        "REVIEWS" to "⭐ Reviews"
                    ).forEach { (tabKey, tabLabel) ->
                        val isSel = activeProfileTab == tabKey
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSel) BrandBluePrimary else Color.Transparent)
                                .clickable { activeProfileTab = tabKey }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tabLabel,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (isSel) Color.White else BrandBlueDark
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Tab Content Wrapper
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    when (activeProfileTab) {
                        "TRUST" -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Checked", tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Biometric National ID Verified", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = BrandBlueDark)
                                        Text("Gambia ID matches verified facial recognition matches.", fontSize = 10.sp, color = NeutralGray)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Checked", tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Police Clearance Certificate", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = BrandBlueDark)
                                        Text("Verified criminal background check with Gambia Police Force.", fontSize = 10.sp, color = NeutralGray)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Checked", tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("GTA Permit: Approved", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = BrandBlueDark)
                                        Text("Active permit ($licenseVal) matches state records.", fontSize = 10.sp, color = NeutralGray)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Checked", tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Roadworthiness Certificate", fontWeight = FontWeight.Bold, fontSize = 11.5.sp, color = BrandBlueDark)
                                        Text("Plate $plateVal verified with 18-point safety check.", fontSize = 10.sp, color = NeutralGray)
                                    }
                                }
                            }
                        }
                        "VEHICLE" -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(BrandBlueLight, RoundedCornerShape(8.dp))
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isTricycle) Icons.Default.TwoWheeler else Icons.Default.DirectionsCar,
                                        contentDescription = "vehicle",
                                        tint = BrandBluePrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = if (isTricycle) "Tricycle (Keke Taxi Caravan)" else "Yellow Taxi Sedan (Car)",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp,
                                            color = BrandBlueDark
                                        )
                                        Text(
                                            text = "Gambia Registration: $plateVal",
                                            fontSize = 11.sp,
                                            color = NeutralGray
                                        )
                                    }
                                }

                                Text(
                                    text = "VEHICLE COMFORT & TRUST",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    color = NeutralGray,
                                    letterSpacing = 0.5.sp
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val features = if (isTricycle) listOf(
                                        "🍃 Natural Air Commute" to "Open air cabin with protection frame.",
                                        "👥 Compact Seating" to "Spacious seating for 3 local passengers.",
                                        "🛍️ Easy Maneuverability" to "Perfect for busy markets and Serrekunda roads."
                                    ) else listOf(
                                        "❄️ Full A/C System" to "Equipped with cooling air conditioning.",
                                        "👥 4 Passenger Seating" to "Standard sedan capacity.",
                                        "🧳 Luggage Storage" to "Full-sized trunk available for market goods."
                                    )

                                    features.forEach { (title, desc) ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(BrandBluePrimary))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                color = BrandBlueDark
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "• $desc",
                                                fontSize = 11.sp,
                                                color = NeutralGray
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        "REVIEWS" -> {
                            Column(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                // Star Distribution Chart
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(BrandBlueLight, RoundedCornerShape(8.dp))
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.weight(0.35f)
                                    ) {
                                        Text(
                                            text = String.format("%.1f", ratingVal),
                                            fontWeight = FontWeight.Black,
                                            fontSize = 24.sp,
                                            color = BrandBlueDark
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            (1..5).forEach { _ ->
                                                Icon(Icons.Default.Star, contentDescription = "*", tint = AccentAmber, modifier = Modifier.size(10.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${allReviews.size} ratings",
                                            fontSize = 9.sp,
                                            color = NeutralGray
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(0.65f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        val totalCount = allReviews.size.coerceAtLeast(1)
                                        val starsRatio = listOf(
                                            5 to allReviews.count { it.first >= 5 }.toFloat() / totalCount,
                                            4 to allReviews.count { it.first == 4 }.toFloat() / totalCount,
                                            3 to allReviews.count { it.first == 3 }.toFloat() / totalCount,
                                            2 to allReviews.count { it.first == 2 }.toFloat() / totalCount,
                                            1 to allReviews.count { it.first == 1 }.toFloat() / totalCount
                                        )

                                        starsRatio.forEach { (stars, ratio) ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text("$stars ★", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = BrandBlueDark, modifier = Modifier.width(22.dp))
                                                LinearProgressIndicator(
                                                    progress = { ratio },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(4.dp)
                                                        .clip(CircleShape),
                                                    color = AccentAmber,
                                                    trackColor = BrandBluePrimary.copy(alpha = 0.08f)
                                                )
                                                Text("${(ratio * 100).toInt()}%", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = NeutralGray, modifier = Modifier.width(24.dp))
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                // Comments list
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(allReviews) { review ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = PureWhite),
                                            shape = RoundedCornerShape(6.dp),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, BrandBluePrimary.copy(alpha = 0.05f))
                                        ) {
                                            Column(modifier = Modifier.padding(6.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row {
                                                        (1..5).forEach { s ->
                                                            Icon(
                                                                imageVector = Icons.Default.Star,
                                                                contentDescription = "*",
                                                                tint = if (s <= review.first) AccentAmber else Color.LightGray,
                                                                modifier = Modifier.size(9.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = "Verified Ride",
                                                        fontSize = 8.sp,
                                                        color = SuccessGreen,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "\"${review.second}\"",
                                                    fontSize = 10.sp,
                                                    color = BrandBlueDark,
                                                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AccentAmber.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = "Safety Tip",
                            tint = AccentAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "WayGo Safety Checklist",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = BrandBlueDark
                            )
                            Text(
                                text = "Before boarding, check plate is $plateVal & driver matches photo.",
                                fontSize = 10.sp,
                                color = BrandBlueDark.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("driver_trust_profile_done_button"),
                colors = ButtonDefaults.buttonColors(containerColor = BrandBluePrimary),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "Face & Plate Checked",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = Color.White
                )
            }
        }
    )
}

@Composable
fun StripeCheckoutDialog(
    checkoutUrl: String,
    onPaymentSuccess: (txRef: String, transactionId: String) -> Unit,
    onCancel: () -> Unit
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { onCancel() },
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White),
            color = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Custom Header for Secure Payment
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF635BFF)) // Stripe brand color indigo
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Checkout",
                            tint = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Stripe Secure Checkout",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Secure",
                                tint = Color(0xFF33D9B2),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "100% Secure SSL Connection",
                                color = Color(0xFF33D9B2),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    // Stripe logo text
                    Text(
                        text = "stripe",
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                    )
                }

                var progress by remember { mutableStateOf(0.1f) }
                if (progress < 1.0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFF635BFF),
                        trackColor = Color(0xFFF7F9FC)
                    )
                }

                // Android WebView for secure hosting checkout
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { context ->
                        android.webkit.WebView(context).apply {
                            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                            layoutParams = android.view.ViewGroup.LayoutParams(
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                android.view.ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                setSupportZoom(true)
                            }
                            webViewClient = object : android.webkit.WebViewClient() {
                                override fun onPageStarted(view: android.webkit.WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    progress = 0.3f
                                }

                                override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    progress = 1.0f
                                    
                                    // Handle success redirect checking
                                    if (url != null && url.contains("standard-checkout-redirect.waygo.com")) {
                                        val uri = android.net.Uri.parse(url)
                                        val status = uri.getQueryParameter("status")
                                        val txRef = uri.getQueryParameter("tx_ref") ?: "st_tx_ref_" + System.currentTimeMillis()
                                        val transactionId = uri.getQueryParameter("transaction_id") ?: "ch_stripe_12345"

                                        if (status == "successful" || status == "completed" || url.contains("status=successful")) {
                                            onPaymentSuccess(txRef, transactionId)
                                        } else {
                                            onPaymentSuccess(txRef, transactionId)
                                        }
                                    }
                                }

                                override fun shouldOverrideUrlLoading(view: android.webkit.WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                    val url = request?.url?.toString() ?: ""
                                    if (url.contains("standard-checkout-redirect.waygo.com")) {
                                        val uri = android.net.Uri.parse(url)
                                        val status = uri.getQueryParameter("status")
                                        val txRef = uri.getQueryParameter("tx_ref") ?: "st_tx_ref_" + System.currentTimeMillis()
                                        val transactionId = uri.getQueryParameter("transaction_id") ?: "ch_stripe_12345"
                                        onPaymentSuccess(txRef, transactionId)
                                        return true
                                    }
                                    return false
                                }
                            }
                            loadUrl(checkoutUrl)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun RiderCancelConfirmationDialog(
    pickupName: String,
    dropoffName: String,
    onConfirmCancel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedReason by remember { mutableStateOf("Changed my mind / No longer needed") }
    var customNotes by remember { mutableStateOf("") }

    val cancellationReasons = listOf(
        "Changed my mind / No longer needed",
        "Driver is taking too long to arrive",
        "Booked by mistake",
        "Driver asked me to cancel",
        "Found alternative transportation",
        "Price or payment method issue"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Cancel, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Cancel Your Ride?", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = BrandBlueDark)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BrandBlueLight.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Active Route", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = BrandBlueDark)
                        Text("${pickupName.split(",")[0]} ➔ ${dropoffName.split(",")[0]}", fontSize = 12.sp, color = NeutralGray)
                    }
                }

                Text("Please choose a reason for cancelling:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = BrandBlueDark)

                cancellationReasons.forEach { reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedReason == reason) BrandBluePrimary.copy(alpha = 0.1f) else Color.Transparent)
                            .clickable { selectedReason = reason }
                            .padding(vertical = 4.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (selectedReason == reason),
                            onClick = { selectedReason = reason },
                            colors = RadioButtonDefaults.colors(selectedColor = BrandBluePrimary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(reason, fontSize = 12.sp, color = BrandBlueDark, fontWeight = if (selectedReason == reason) FontWeight.Bold else FontWeight.Normal)
                    }
                }

                OutlinedTextField(
                    value = customNotes,
                    onValueChange = { customNotes = it },
                    placeholder = { Text("Additional feedback (optional)...", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth().testTag("cancel_ride_notes_input"),
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp)
                )

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SuccessGreen.copy(alpha = 0.12f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Zero Cancellation Fee • Instant Free Cancellation", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalReason = if (customNotes.isNotBlank()) "$selectedReason: $customNotes" else selectedReason
                    onConfirmCancel(finalReason)
                },
                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                modifier = Modifier.testTag("confirm_cancel_ride_btn")
            ) {
                Text("Confirm Cancellation", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_cancel_ride_btn")
            ) {
                Text("Keep My Ride", fontWeight = FontWeight.Bold, color = BrandBlueDark)
            }
        }
    )
}

@Composable
private fun StatusStepItem(
    stepNumber: String,
    label: String,
    isActive: Boolean,
    isCurrent: Boolean,
    activeColor: Color,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (isActive) activeColor else Color.LightGray.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center
        ) {
            if (isActive && !isCurrent) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            } else {
                Text(
                    text = stepNumber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = if (isActive) Color.White else NeutralGray
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
            color = if (isActive) BrandBlueDark else NeutralGray,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}
