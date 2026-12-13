package com.example.ui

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

private val DriverInk = Color(0xFF10283F)
private val DriverCanvas = Color(0xFFF4F7FA)
private val DriverBorder = Color(0xFFE2E9F0)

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
) {
    var tab by rememberSaveable { mutableStateOf("Overview") }
    val driver = overview.driver
    val online = driver?.isOnline == true
    val active = overview.activeRide
    LaunchedEffect(active?.id) { if (active != null) tab = "Overview" }
    val nav =
        listOf(
            "Overview" to Icons.Default.SpaceDashboard,
            "Trips" to Icons.Default.Route,
            "Earnings" to Icons.Default.AccountBalanceWallet,
            "Account" to Icons.Default.PersonOutline,
        )
    Scaffold(
        modifier = modifier.fillMaxSize().testTag("driver_dashboard"),
        containerColor = DriverCanvas,
        topBar = {
            Column(Modifier.background(Color.White).statusBarsPadding()) {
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
                            "DRIVER WORKSPACE",
                            fontSize = 9.sp,
                            letterSpacing = 1.5.sp,
                            color = NeutralGray,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { tab = "Account" },
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = BrandBlueLight
                            ),
                    ) {
                        Icon(Icons.Default.PersonOutline, "Driver account", tint = BrandBluePrimary)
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
            NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                nav.forEach { (label, icon) ->
                    NavigationBarItem(
                        selected = tab == label,
                        onClick = { tab = label },
                        icon = { Icon(icon, label) },
                        label = { Text(label, fontSize = 11.sp) },
                        modifier = Modifier.testTag("driver_tab_${label.lowercase()}"),
                        colors =
                            NavigationBarItemDefaults.colors(
                                selectedIconColor = BrandBluePrimary,
                                selectedTextColor = BrandBluePrimary,
                                indicatorColor = Color(0xFFE8F2FB),
                                unselectedIconColor = NeutralGray,
                                unselectedTextColor = NeutralGray,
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
                        if (tab == "Overview") "YOUR WORKDAY" else "YOUR ${tab.uppercase()}",
                        color = BrandBluePrimary,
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
                            "Trips" -> "Your journeys"
                            "Earnings" -> "Every ride counts."
                            else -> "Made for you."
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
                            DriverFareSummary(
                                overview.recordedFares,
                                overview.completed.size,
                                overview.completed.take(7).reversed().map { it.fareGmd },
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
                                    "Driver rating",
                                    if (driver.rating > 0)
                                        String.format(Locale.US, "%.1f", driver.rating)
                                    else "New driver",
                                    Icons.Default.StarOutline,
                                    Modifier.weight(1f),
                                )
                            }
                        }
                        if (overview.history.isNotEmpty()) {
                            item {
                                DriverSectionTitle(
                                    "Recent activity",
                                    "${overview.history.size} recorded",
                                )
                            }
                            items(overview.history.take(3), key = { "recent_${it.id}" }) {
                                DriverTripRow(it)
                            }
                        }
                    }
                    "Trips" -> {
                        if (active != null)
                            item {
                                DriverActiveRideCard(
                                    active,
                                    busy,
                                    onRideAction,
                                    onNavigate,
                                    onMessage,
                                )
                            }
                        item {
                            DriverSectionTitle("Ride history", "${overview.history.size} rides")
                        }
                        if (overview.history.isEmpty())
                            item {
                                DriverEmptyCard(
                                    Icons.Default.Route,
                                    "Your trips will live here",
                                    "Completed and cancelled rides appear after they’ve been recorded.",
                                )
                            }
                        items(overview.history, key = { it.id }) { DriverTripRow(it) }
                    }
                    "Earnings" -> {
                        item {
                            DriverFareSummary(
                                overview.recordedFares,
                                overview.completed.size,
                                overview.completed.take(7).reversed().map { it.fareGmd },
                            )
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DriverMetric(
                                    "Average fare",
                                    if (overview.completed.isEmpty()) "—"
                                    else
                                        driverMoney(
                                            overview.recordedFares / overview.completed.size
                                        ),
                                    Icons.Default.Payments,
                                    Modifier.weight(1f),
                                )
                                DriverMetric(
                                    "Completed rides",
                                    overview.completed.size.toString(),
                                    Icons.Default.TaskAlt,
                                    Modifier.weight(1f),
                                )
                            }
                        }
                        item {
                            Text(
                                "Recorded fares are trip totals before fees. Cash is collected from passengers after each ride.",
                                color = NeutralGray,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        item {
                            DriverSectionTitle(
                                "Completed rides",
                                "${overview.completed.size} recorded",
                            )
                        }
                        if (overview.completed.isEmpty())
                            item {
                                DriverEmptyCard(
                                    Icons.Default.AccountBalanceWallet,
                                    "A fresh start",
                                    "Your completed ride fares appear here. Your first ride is the beginning.",
                                )
                            }
                        items(overview.completed, key = { it.id }) { DriverTripRow(it) }
                    }
                    "Account" -> {
                        item {
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, DriverBorder),
                            ) {
                                Column(
                                    Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Surface(
                                            color = BrandBlueLight,
                                            shape = CircleShape,
                                            modifier = Modifier.size(54.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Default.PersonOutline,
                                                    null,
                                                    tint = BrandBluePrimary,
                                                )
                                            }
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                driver.name.ifBlank { "Driver" },
                                                color = DriverInk,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp,
                                            )
                                            Text(
                                                driver.approvalStatus.lowercase().replaceFirstChar {
                                                    it.uppercase()
                                                },
                                                color =
                                                    if (overview.approved) SuccessGreen
                                                    else NeutralGray,
                                                fontSize = 12.sp,
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = DriverBorder)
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
                                    DriverDetail("Phone", driver.phone.ifBlank { "Not provided" })
                                    if (email.isNotBlank()) DriverDetail("Email", email)
                                    DriverDetail("Driver ID", driver.id)
                                }
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = onRefresh,
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Refresh account")
                            }
                        }
                        item {
                            TextButton(onClick = onSections, modifier = Modifier.fillMaxWidth()) {
                                Text("Switch app section")
                            }
                        }
                        item {
                            TextButton(
                                onClick = onSignOut,
                                modifier = Modifier.fillMaxWidth().testTag("driver_sign_out"),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Sign out")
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
        color = Color.White,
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
                    color = if (online && locationReady) Color(0xFFE9F8F0) else BrandBlueLight,
                    shape = CircleShape,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (active) Icons.Default.NearMe else Icons.Default.PowerSettingsNew,
                            null,
                            tint = if (online && locationReady) SuccessGreen else BrandBluePrimary,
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
                        color = NeutralGray,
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
                        color = if (online) Color(0xFF147A4B) else NeutralGray,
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
                        containerColor = if (online) DriverInk else BrandBluePrimary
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
private fun DriverFareSummary(gross: Long, count: Int, values: List<Int>) {
    Surface(
        color = DriverInk,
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
                if (values.isNotEmpty())
                    Row(
                        Modifier.height(32.dp).width(82.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1
                        values.forEach { value ->
                            Box(
                                Modifier.weight(1f)
                                    .height((6 + 26f * value.coerceAtLeast(0) / max).dp)
                                    .background(
                                        Color(0xFF77BDED),
                                        RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                                    )
                            )
                        }
                    }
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
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(20.dp), tint = BrandBluePrimary)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = DriverInk)
            Text(label, fontSize = 11.sp, color = NeutralGray)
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
        color = Color.White,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, BrandBluePrimary.copy(alpha = 0.3f)),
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
                    color = BrandBluePrimary,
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
                Icon(Icons.Default.Payments, null, Modifier.size(16.dp), tint = NeutralGray)
                Text(
                    if (offer.paymentMethod == "CASH") "Cash after the ride"
                    else
                        "${offer.paymentMethod.lowercase().replaceFirstChar { it.uppercase() }} payment",
                    fontSize = 12.sp,
                    color = NeutralGray,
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
        color = Color.White,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, BrandBluePrimary),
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
                    color = BrandBluePrimary,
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
                        color = if (index <= stage) BrandBlueLight else DriverCanvas,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            label,
                            Modifier.padding(vertical = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = 10.sp,
                            fontWeight = if (index == stage) FontWeight.Bold else FontWeight.Medium,
                            color = if (index <= stage) BrandBluePrimary else NeutralGray,
                        )
                    }
                }
            }
            DriverRoute(ride.pickupName, ride.dropoffName)
            if (ride.preferences.isNotBlank())
                Text(ride.preferences, color = NeutralGray, fontSize = 12.sp)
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
                        color = NeutralGray,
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
                    tint = if (start) BrandBluePrimary else DriverInk,
                    modifier = Modifier.size(18.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        if (start) "Pickup" else "Destination",
                        fontSize = 10.sp,
                        color = NeutralGray,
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
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    SimpleDateFormat("d MMM · HH:mm", Locale.getDefault())
                        .format(Date(trip.timestamp)),
                    fontSize = 10.sp,
                    color = NeutralGray,
                )
                Text(
                    trip.status.lowercase().replaceFirstChar { it.uppercase() },
                    fontSize = 10.sp,
                    color = if (trip.status == "COMPLETED") Color(0xFF147A4B) else NeutralGray,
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
        color = Color.White,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, DriverBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, null, tint = BrandBluePrimary, modifier = Modifier.size(27.dp))
            Text(title, color = DriverInk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(text, color = NeutralGray, fontSize = 12.sp, lineHeight = 18.sp)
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
        Text(detail, fontSize = 11.sp, color = NeutralGray)
    }
}

@Composable
private fun DriverDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = NeutralGray, fontSize = 11.sp)
        Text(value, color = DriverInk, fontSize = 14.sp)
    }
}
