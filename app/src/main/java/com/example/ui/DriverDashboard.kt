package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ActiveRideRequest
import com.example.data.DriverEntity
import com.example.data.TripEntity
import com.example.ui.theme.*
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class DriverOverview(
    val driver: DriverEntity?,
    val activeRide: TripEntity?,
    val completed: List<TripEntity>,
    val history: List<TripEntity>,
    val offers: List<ActiveRideRequest>,
) {
    val approved: Boolean
        get() = driver?.approvalStatus == "APPROVED" && driver.isVerified

    val recordedFares: Long
        get() = completed.sumOf { it.fareGmd.toLong() }
}

/**
 * Only the selected driver's records are eligible for display. There is no sample identity
 * fallback.
 */
internal fun driverOverview(
    id: String,
    drivers: List<DriverEntity>,
    trips: List<TripEntity>,
    offers: List<ActiveRideRequest>,
): DriverOverview {
    val driver = drivers.firstOrNull { id.isNotBlank() && it.id == id }
    if (driver == null) return DriverOverview(null, null, emptyList(), emptyList(), emptyList())
    val own = trips.filter { it.driverId == id }
    val active = own.firstOrNull { it.status in listOf("ACCEPTED", "ARRIVED", "EN_ROUTE") }
    return DriverOverview(
        driver,
        active,
        own.filter { it.status == "COMPLETED" }.sortedByDescending { it.timestamp },
        own.filter { it.status in listOf("COMPLETED", "CANCELLED") }
            .sortedByDescending { it.timestamp },
        if (
            driver.approvalStatus == "APPROVED" &&
                driver.isVerified &&
                driver.isOnline &&
                active == null
        )
            offers
        else emptyList(),
    )
}

private val DriverInk: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface
private val DriverCanvas: Color
    @Composable get() = MaterialTheme.colorScheme.background
private val DriverBorder: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
private val DriverMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
private val DriverAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primary
private val DriverTint: Color
    @Composable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)

private fun driverMoney(value: Long) =
    "${NumberFormat.getIntegerInstance(Locale.US).format(value)} GMD"

/**
 * Stateless operational content. Server responses, not button taps, change driver and ride state.
 */
@Composable
internal fun DriverDashboard(
    overview: DriverOverview,
    busy: Boolean,
    locationReady: Boolean,
    locationLabel: String,
    email: String,
    message: String?,
    onAvailability: (Boolean) -> Unit,
    onAccept: (String) -> Unit,
    onSkip: (String) -> Unit,
    onRideAction: (String, String?) -> Unit,
    onNavigate: () -> Unit,
    onMessage: () -> Unit,
    onRefresh: () -> Unit,
    onSections: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onTheme: (ThemeMode) -> Unit = {},
    onPasswordSetup: () -> Unit = {},
    onPermissions: () -> Unit = {},
) {
    var accountPage by rememberSaveable { mutableStateOf("Overview") }
    var tab by rememberSaveable { mutableStateOf("Overview") }
    BackHandler(enabled = tab == "Account" && accountPage != "Overview") {
        accountPage = "Overview"
    }
    val driver = overview.driver
    val online = driver?.isOnline == true
    val active = overview.activeRide
    LaunchedEffect(active?.id) { if (active != null) tab = "Overview" }
    val nav =
        listOf(
            "Overview" to Icons.Default.DirectionsCar,
            "Account" to Icons.Default.PersonOutline,
        )
    Scaffold(
        modifier = modifier.fillMaxSize().testTag("driver_dashboard"),
        containerColor = DriverCanvas,
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onSections) {
                        Icon(Icons.Default.GridView, "Switch app section", tint = DriverInk)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "WayGo",
                            fontSize = 22.sp,
                            color = DriverInk,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Driver Fleet",
                            fontSize = 12.sp,
                            color = DriverMuted,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (active != null && tab != "Overview")
                    TextButton(onClick = { tab = "Overview" }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.NearMe, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Ride in progress · Return to ride")
                    }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                nav.forEach { (label, icon) ->
                    NavigationBarItem(
                        selected = tab == label,
                        onClick = { tab = label },
                        icon = { Icon(icon, if (label == "Overview") "Fleet" else label) },
                        label = {
                            Text(if (label == "Overview") "Fleet" else label, fontSize = 12.sp)
                        },
                        modifier = Modifier.testTag("driver_tab_${label.lowercase()}"),
                        colors =
                            NavigationBarItemDefaults.colors(
                                selectedIconColor = DriverAccent,
                                selectedTextColor = DriverAccent,
                                indicatorColor = DriverTint,
                                unselectedIconColor = DriverMuted,
                                unselectedTextColor = DriverMuted,
                            ),
                    )
                }
            }
        },
    ) { insets ->
        LazyColumn(
            Modifier.fillMaxSize().padding(insets).testTag("driver_screen_col"),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (tab == "Overview") "DRIVER FLEET" else "DRIVER ACCOUNT",
                        color = DriverAccent,
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when (tab) {
                            "Overview" ->
                                if (driver == null) "Your driver account"
                                else
                                    "Hello, ${driver.name.substringBefore(' ').ifBlank { "driver" }}."
                            else -> if (accountPage == "Trips") "Your trips" else "Account"
                        },
                        fontSize = 29.sp,
                        lineHeight = 35.sp,
                        color = DriverInk,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (message != null)
                item {
                    Surface(color = Color(0xFFFFF2E9), shape = RoundedCornerShape(16.dp)) {
                        Row(
                            Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Default.Info,
                                null,
                                tint = Color(0xFF9A4B17),
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                message,
                                color = Color(0xFF8C4316),
                                fontSize = 13.sp,
                                modifier =
                                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
            if (driver == null) {
                item {
                    DriverEmptyCard(
                        Icons.Default.Badge,
                        "Let’s load your driver profile",
                        "Connect to check your account and approval status.",
                    )
                }
                item {
                    Button(
                        onClick = onRefresh,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text("Reload account")
                    }
                }
                item {
                    TextButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                        Text("Sign out")
                    }
                }
            } else
                when (tab) {
                    "Overview" -> {
                        item {
                            DriverAvailabilityCard(
                                online,
                                overview.approved,
                                active != null,
                                busy,
                                locationReady,
                                locationLabel,
                                onClick = { onAvailability(!online) },
                            )
                        }
                        if (active != null)
                            item(key = active.id) {
                                DriverActiveRideCard(
                                    active,
                                    busy,
                                    onRideAction,
                                    onNavigate,
                                    onMessage,
                                )
                            }
                        else if (overview.offers.isNotEmpty()) {
                            item {
                                DriverSectionTitle(
                                    "Nearby requests",
                                    "${overview.offers.size} available",
                                )
                            }
                            items(overview.offers, key = { it.requestId }) { offer ->
                                DriverOfferCard(
                                    offer,
                                    busy || !locationReady,
                                    { onAccept(offer.requestId) },
                                    { onSkip(offer.requestId) },
                                )
                            }
                        } else
                            item {
                                DriverEmptyCard(
                                    if (online) Icons.Default.TravelExplore
                                    else Icons.Default.DirectionsCar,
                                    if (!overview.approved) "Your application is in review"
                                    else if (online && locationReady)
                                        "You’re ready for the next ride"
                                    else if (online) "A fresh location is needed"
                                    else "Your next ride starts here",
                                    if (!overview.approved)
                                        "Your approved driver account is needed before taking rides."
                                    else if (online && locationReady)
                                        "Nearby requests appear here when they’re available."
                                    else if (online)
                                        "Check location access to receive nearby requests."
                                    else "Go online when you’re ready to receive nearby requests.",
                                )
                            }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DriverMetric(
                                    "Completed rides",
                                    overview.completed.size.toString(),
                                    Icons.Default.TaskAlt,
                                    Modifier.weight(1f),
                                )
                                DriverMetric(
                                    "Recorded fares",
                                    driverMoney(overview.recordedFares),
                                    Icons.Default.Payments,
                                    Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    "Account" -> {
                        if (accountPage == "Trips") {
                            item {
                                TextButton(
                                    onClick = { accountPage = "Overview" },
                                    modifier = Modifier.testTag("driver_account_back"),
                                ) {
                                    Text("Back to account")
                                }
                            }
                            item {
                                DriverFareSummary(overview.recordedFares, overview.completed.size)
                            }
                            item {
                                Text(
                                    "Recorded fares are completed trip totals before fees, not a wallet balance or payout.",
                                    color = DriverMuted,
                                    fontSize = 13.sp,
                                )
                            }
                            if (overview.history.isEmpty())
                                item {
                                    DriverEmptyCard(
                                        Icons.Default.Route,
                                        "No recorded trips yet",
                                        "Completed and cancelled rides will appear here.",
                                    )
                                }
                            items(overview.history, key = { it.id }) { DriverTripRow(it) }
                        } else {
                            item { DriverAccountProfile(driver, overview.approved, email) }
                            item {
                                DriverAccountAction(
                                    "Your trips",
                                    "History and recorded fares",
                                    Icons.Default.Route,
                                    "driver_account_trips",
                                    onClick = { accountPage = "Trips" },
                                )
                            }
                            item {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(22.dp),
                                    border = BorderStroke(1.dp, DriverBorder),
                                ) {
                                    Column(
                                        Modifier.fillMaxWidth().padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Text(
                                            "Vehicle & approval",
                                            color = DriverInk,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                        )
                                        DriverDetail(
                                            "Vehicle",
                                            AVAILABLE_VEHICLE_OPTIONS.firstOrNull {
                                                    it.typeId == driver.vehicleType
                                                }
                                                ?.displayName ?: driver.vehicleType,
                                        )
                                        DriverDetail(
                                            "Registration",
                                            driver.vehiclePlate.ifBlank { "Not available" },
                                        )
                                        DriverDetail(
                                            "Driver rating",
                                            if (driver.rating > 0)
                                                String.format(Locale.US, "%.1f", driver.rating)
                                            else "New driver",
                                        )
                                        Text(
                                            "Vehicle and approval details are managed through driver verification.",
                                            color = DriverMuted,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                            item {
                                DriverAccountAction(
                                    "Sign-in & security",
                                    "Set or reset your email password",
                                    Icons.Default.Lock,
                                    "driver_account_security",
                                    onPasswordSetup,
                                )
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    DriverSectionTitle("Appearance", "")
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
                                            .forEach { mode ->
                                                FilterChip(
                                                    selected = themeMode == mode,
                                                    onClick = { onTheme(mode) },
                                                    label = {
                                                        Text(
                                                            mode.name.lowercase().replaceFirstChar {
                                                                it.uppercase()
                                                            },
                                                        )
                                                    },
                                                    modifier =
                                                        Modifier.testTag(
                                                            "driver_theme_${mode.name.lowercase()}",
                                                        ),
                                                    colors =
                                                        FilterChipDefaults.filterChipColors(
                                                            selectedContainerColor = DriverTint,
                                                            selectedLabelColor = DriverInk,
                                                            labelColor = DriverMuted,
                                                        ),
                                                )
                                            }
                                    }
                                }
                            }
                            item {
                                DriverAccountAction(
                                    "Location permissions",
                                    "Manage access in Android settings",
                                    Icons.Default.MyLocation,
                                    "driver_account_permissions",
                                    onPermissions,
                                )
                            }
                            item {
                                Text(
                                    "Ride help: use passenger chat during your active ride. For a past trip, keep its reference from Your trips. For urgent assistance, use your phone’s emergency calling features.",
                                    color = DriverMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                )
                            }
                            item {
                                DriverAccountAction(
                                    "Refresh account",
                                    "Reload driver details and ride records",
                                    Icons.Default.Refresh,
                                    "driver_account_refresh",
                                    onRefresh,
                                    !busy,
                                )
                            }
                            item {
                                TextButton(
                                    onClick = onSignOut,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().testTag("driver_sign_out"),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Logout,
                                        null,
                                        Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Sign out")
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun DriverAvailabilityCard(
    online: Boolean,
    approved: Boolean,
    active: Boolean,
    busy: Boolean,
    locationReady: Boolean,
    locationLabel: String,
    onClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = Modifier.testTag("driver_availability_banner"),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = if (online && locationReady) Color(0xFFE9F8F0) else DriverTint,
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (active) Icons.Default.NearMe else Icons.Default.PowerSettingsNew,
                            null,
                            tint = if (online && locationReady) SuccessGreen else DriverAccent,
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        when {
                            !approved -> "Approval pending"
                            active -> "Ride in progress"
                            online && !locationReady -> "Location needs attention"
                            online -> "You’re online"
                            else -> "Ready when you are"
                        },
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = DriverInk,
                    )
                    Text(
                        if (!approved) "You’ll be able to go online after approval."
                        else locationLabel,
                        fontSize = 12.sp,
                        color = DriverMuted,
                    )
                }
                Surface(
                    color = if (online) Color(0xFFE9F8F0) else DriverCanvas,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        if (active) "ON RIDE" else if (online) "ONLINE" else "OFFLINE",
                        Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (online) Color(0xFF147A4B) else DriverMuted,
                    )
                }
            }
            Button(
                onClick = onClick,
                enabled = approved && !active && !busy,
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("driver_online_switch"),
                shape = RoundedCornerShape(15.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = if (online) Color(0xFF10283F) else DriverAccent,
                    ),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        busy -> "Updating…"
                        active -> "Finish this ride to go offline"
                        online -> "Go offline"
                        else -> "Go online"
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                if (!busy && !active) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun DriverFareSummary(gross: Long, count: Int) {
    Surface(
        color = Color(0xFF10283F),
        shape = RoundedCornerShape(23.dp),
        modifier = Modifier.fillMaxWidth().testTag("driver_earnings_dashboard_card"),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "RECORDED FARES",
                    color = Color(0xFFAAC0D4),
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    Icons.Default.AccountBalanceWallet,
                    null,
                    tint = Color(0xFF7EC5FF),
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                driverMoney(gross),
                color = Color.White,
                fontSize = 31.sp,
                lineHeight = 37.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("driver_recorded_fares"),
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "$count completed ${if(count == 1) "ride" else "rides"} · Before fees",
                    color = Color(0xFFB3C7D9),
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DriverMetric(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = DriverAccent)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DriverInk)
            Text(label, fontSize = 11.sp, color = DriverMuted)
        }
    }
}

@Composable
private fun DriverOfferCard(
    offer: ActiveRideRequest,
    busy: Boolean,
    onAccept: () -> Unit,
    onSkip: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, DriverAccent.copy(alpha = 0.3f)),
        modifier = Modifier.testTag("incoming_request_card_${offer.requestId}"),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "RIDE REQUEST",
                    color = DriverAccent,
                    letterSpacing = 1.sp,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (offer.fareGmd > 0) driverMoney(offer.fareGmd.toLong())
                    else "Fare on acceptance",
                    color = DriverInk,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            DriverRoute(
                offer.pickupName.ifBlank { "Nearby pickup" },
                offer.dropoffName.ifBlank { "Destination shared on acceptance" },
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Payments, null, Modifier.size(16.dp), tint = DriverMuted)
                Text(
                    if (offer.paymentMethod == "CASH") "Cash after the ride"
                    else
                        "${offer.paymentMethod.lowercase().replaceFirstChar { it.uppercase() }} payment",
                    fontSize = 12.sp,
                    color = DriverMuted,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onSkip,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Skip")
                }
                Button(
                    onClick = onAccept,
                    enabled = !busy,
                    modifier =
                        Modifier.weight(1.7f)
                            .height(48.dp)
                            .testTag("accept_button_${offer.requestId}"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Accept ride", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DriverActiveRideCard(
    ride: TripEntity,
    busy: Boolean,
    onAction: (String, String?) -> Unit,
    onNavigate: () -> Unit,
    onMessage: () -> Unit,
) {
    var pin by remember(ride.id, ride.status) { mutableStateOf("") }
    var confirmComplete by remember(ride.id) { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, DriverAccent),
        modifier = Modifier.testTag("active_execution_card"),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "YOUR ACTIVE RIDE",
                    color = DriverAccent,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    driverMoney(ride.fareGmd.toLong()),
                    color = DriverInk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                )
            }
            Text(
                ride.passengerName.ifBlank { "Passenger" },
                color = DriverInk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Pickup", "PIN check", "Destination").forEachIndexed { index, label ->
                    val stage =
                        when (ride.status) {
                            "ACCEPTED" -> 0
                            "ARRIVED" -> 1
                            else -> 2
                        }
                    Surface(
                        color = if (index <= stage) DriverTint else DriverCanvas,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            label,
                            Modifier.padding(vertical = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = 10.sp,
                            fontWeight = if (index == stage) FontWeight.Bold else FontWeight.Medium,
                            color = if (index <= stage) DriverAccent else DriverMuted,
                        )
                    }
                }
            }
            DriverRoute(ride.pickupName, ride.dropoffName)
            if (ride.preferences.isNotBlank())
                Text(ride.preferences, color = DriverMuted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onNavigate,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Navigation, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Navigate", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onMessage,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).testTag("driver_chat_launcher"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Message, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Message", fontSize = 12.sp)
                }
            }
            when (ride.status) {
                "ACCEPTED" ->
                    Button(
                        onClick = { onAction("ARRIVED", null) },
                        enabled = !busy,
                        modifier =
                            Modifier.fillMaxWidth().height(52.dp).testTag("set_arrived_pickup_btn"),
                        shape = RoundedCornerShape(15.dp),
                    ) {
                        Text("I’ve arrived at pickup")
                    }
                "ARRIVED" -> {
                    Text(
                        "Ask your passenger for their 4-digit PIN.",
                        color = DriverMuted,
                        fontSize = 12.sp,
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(4) },
                        label = { Text("Passenger PIN") },
                        singleLine = true,
                        enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions =
                            KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth().testTag("driver_pin_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Button(
                        onClick = { onAction("EN_ROUTE", pin) },
                        enabled = !busy && pin.length == 4,
                        modifier =
                            Modifier.fillMaxWidth().height(52.dp).testTag("begin_transit_btn"),
                        shape = RoundedCornerShape(15.dp),
                    ) {
                        Text("Verify PIN & start ride")
                    }
                }
                "EN_ROUTE" -> {
                    if (confirmComplete) {
                        Text(
                            "Have you reached the destination?",
                            color = DriverInk,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { confirmComplete = false },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Keep driving")
                            }
                            Button(
                                onClick = {
                                    onAction("COMPLETED", null)
                                    confirmComplete = false
                                },
                                enabled = !busy,
                                modifier =
                                    Modifier.weight(1f).testTag("confirm_complete_drive_btn"),
                            ) {
                                Text("Complete ride")
                            }
                        }
                    } else
                        Button(
                            onClick = { confirmComplete = true },
                            enabled = !busy,
                            modifier =
                                Modifier.fillMaxWidth().height(52.dp).testTag("complete_drive_btn"),
                            shape = RoundedCornerShape(15.dp),
                        ) {
                            Text("Complete ride")
                        }
                }
            }
        }
    }
}

@Composable
private fun DriverRoute(pickup: String, destination: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(pickup to true, destination to false).forEach { (name, start) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    if (start) Icons.Default.MyLocation else Icons.Default.LocationOn,
                    null,
                    tint = if (start) DriverAccent else DriverInk,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        if (start) "Pickup" else "Destination",
                        fontSize = 10.sp,
                        color = DriverMuted,
                    )
                    Text(
                        name.ifBlank { "Location unavailable" },
                        color = DriverInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DriverTripRow(trip: TripEntity) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    SimpleDateFormat("d MMM · HH:mm", Locale.getDefault())
                        .format(Date(trip.timestamp)),
                    fontSize = 12.sp,
                    color = DriverMuted,
                )
                Text(
                    trip.status.lowercase().replaceFirstChar { it.uppercase() },
                    fontSize = 12.sp,
                    color = if (trip.status == "COMPLETED") Color(0xFF147A4B) else DriverMuted,
                )
            }
            Text(
                "${trip.pickupName} → ${trip.dropoffName}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = DriverInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Text("Reference · ${trip.id}", color = DriverMuted, fontSize = 12.sp)
            Text(
                driverMoney(trip.fareGmd.toLong()),
                color = DriverInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun DriverEmptyCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    text: String,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, null, tint = DriverAccent, modifier = Modifier.size(27.dp))
            Text(title, color = DriverInk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(text, color = DriverMuted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun DriverSectionTitle(title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = DriverInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(detail, fontSize = 11.sp, color = DriverMuted)
    }
}

@Composable
private fun DriverDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = DriverMuted, fontSize = 11.sp)
        Text(value, color = DriverInk, fontSize = 14.sp)
    }
}

@Composable
private fun DriverAccountProfile(driver: DriverEntity, approved: Boolean, email: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, DriverBorder),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(color = DriverTint, shape = CircleShape, modifier = Modifier.size(56.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            driver.name
                                .split(" ")
                                .filter { it.isNotBlank() }
                                .take(2)
                                .joinToString("") { it.take(1).uppercase() }
                                .ifBlank { "D" },
                            color = DriverAccent,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        driver.name.ifBlank { "Driver" },
                        color = DriverInk,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (approved) "Verified driver"
                        else driver.approvalStatus.lowercase().replaceFirstChar { it.uppercase() },
                        color = DriverMuted,
                        fontSize = 13.sp,
                    )
                }
                Icon(
                    if (approved) Icons.Default.Verified else Icons.Default.Pending,
                    null,
                    tint = DriverAccent,
                )
            }
            HorizontalDivider(color = DriverBorder)
            DriverDetail("Contact phone", driver.phone.ifBlank { "Not provided" })
            if (email.isNotBlank()) DriverDetail("Sign-in email", email)
        }
    }
}

@Composable
private fun DriverAccountAction(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, null, tint = DriverAccent)
            Column(Modifier.weight(1f)) {
                Text(title, color = DriverInk, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(subtitle, color = DriverMuted, fontSize = 12.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = DriverMuted)
        }
    }
}
