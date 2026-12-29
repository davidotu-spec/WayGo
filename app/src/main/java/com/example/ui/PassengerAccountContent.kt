package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.*
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class AccountHistoryState(
    val trips: List<TripEntity> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
) {
    val completed
        get() = trips.filter { it.status == "COMPLETED" }

    val recordedFares
        get() = completed.sumOf { it.fareGmd.toLong() }
}

/**
 * Account activity comes only from server records owned by this passenger, never demo/cache rows.
 */
internal fun passengerAccountHistory(
    uid: String,
    records: List<Map<String, Any?>>,
): List<TripEntity> {
    if (uid.isBlank()) return emptyList()
    return records
        .filter {
            it.string("passengerId") == uid &&
                it.string("requestId").isNotBlank() &&
                it.string("status") in listOf("COMPLETED", "CANCELLED")
        }
        .distinctBy { it.string("requestId") }
        .map {
            it.ride().trip().copy(verificationPin = "", rating = it.number("rating").toInt())
        }
        .sortedByDescending { it.timestamp }
}

internal fun accountPageForLegacyRoute(route: String) =
    when (route) {
        "TRIP_LOG",
        "PAST_RIDES",
        "HISTORY",
        "PAYMENT" -> "TRIPS"
        "SAVED_PLACES" -> "PLACES"
        "INBOX",
        "SAFETY" -> "HELP"
        "SETTINGS" -> "APPEARANCE"
        else -> "OVERVIEW"
    }

internal fun validatePassengerAccountProfile(name: String, phone: String): String? =
    when {
        name.trim().length !in 2..80 -> "Enter a name between 2 and 80 characters."
        phone.isNotBlank() &&
            !phone.trim().replace(" ", "").matches(Regex("\\+[1-9][0-9]{7,14}")) ->
            "Use an international contact number, including the country code."
        else -> null
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PassengerTopBar(onOpenSections: () -> Unit) {
    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "W",
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                        )
                    }
                }
                Column {
                    Text(
                        "WayGo",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                    )
                    Text(
                        "Passenger",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                    )
                }
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        actions = {
            IconButton(
                onClick = onOpenSections,
                modifier = Modifier.testTag("open_section_sheet_btn"),
            ) {
                Icon(
                    Icons.Default.GridView,
                    "Switch app section",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

@Composable
internal fun PassengerBottomBar(selectedTab: String, onSelectTab: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
        listOf("HOME" to "Ride", "ACCOUNT" to "Account").forEach { (id, label) ->
            NavigationBarItem(
                selected = selectedTab == id,
                onClick = { onSelectTab(id) },
                icon = {
                    Icon(
                        if (id == "HOME") Icons.Default.DirectionsCar
                        else Icons.Default.PersonOutline,
                        null,
                    )
                },
                label = { Text(label, fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.testTag(if (id == "HOME") "tab_ride" else "tab_account"),
                colors =
                    NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.primary,
                        selectedTextColor = colors.primary,
                        unselectedIconColor = colors.onSurface.copy(alpha = 0.6f),
                        unselectedTextColor = colors.onSurface.copy(alpha = 0.6f),
                        indicatorColor = colors.primary.copy(alpha = 0.12f),
                    ),
            )
        }
    }
}

@Composable
internal fun PassengerAccountContent(
    profile: UserProfileEntity?,
    email: String,
    emailVerified: Boolean,
    providers: List<String>,
    history: AccountHistoryState,
    places: List<SavedPlaceEntity>,
    themeMode: ThemeMode,
    busy: Boolean,
    message: String?,
    initialPage: String = "OVERVIEW",
    onRide: () -> Unit,
    onRefresh: () -> Unit,
    onSaveProfile: (String, String, () -> Unit) -> Unit,
    onAddPlace: (GLocation, String) -> Unit,
    onRemovePlace: (Long) -> Unit,
    onUsePlace: (SavedPlaceEntity) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onPasswordSetup: () -> Unit,
    onPermissions: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var page by rememberSaveable { mutableStateOf(initialPage) }
    var selectedTripId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var name by rememberSaveable { mutableStateOf(profile?.name.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(profile?.phone.orEmpty()) }
    var validation by remember { mutableStateOf<String?>(null) }
    var addingPlace by rememberSaveable { mutableStateOf(false) }
    var placeSearch by rememberSaveable { mutableStateOf("") }
    var placeLabel by rememberSaveable { mutableStateOf("Favorite") }
    var chosenPlace by remember { mutableStateOf<GLocation?>(null) }
    var previousPlaceCount by remember { mutableIntStateOf(places.size) }
    LaunchedEffect(places.size) {
        if (places.size > previousPlaceCount) {
            addingPlace = false
            chosenPlace = null
            placeSearch = ""
        }
        previousPlaceCount = places.size
    }
    fun goBack() {
        validation = null
        page = if (page == "DETAILS") "TRIPS" else "OVERVIEW"
    }
    BackHandler {
        if (!busy) {
            if (page == "OVERVIEW") onRide() else goBack()
        }
    }
    val secondary = colors.onSurface.copy(alpha = 0.65f)
    val title =
        when (page) {
            "TRIPS" -> "Your trips"
            "DETAILS" -> "Ride details"
            "EDIT" -> "Personal information"
            "PLACES" -> "Saved places"
            "SECURITY" -> "Sign-in & security"
            "HELP" -> "Help & safety"
            "APPEARANCE" -> "Appearance"
            else -> "Account"
        }
    LazyColumn(
        modifier.fillMaxSize().background(colors.background).testTag("passenger_account"),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page != "OVERVIEW") {
                    IconButton(
                        onClick = { goBack() },
                        enabled = !busy,
                        modifier = Modifier.testTag("account_back"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = colors.onSurface)
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = colors.onSurface,
                        fontSize = 29.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (page == "OVERVIEW")
                        Text(
                            "Trips, profile and preferences",
                            color = secondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 5.dp),
                        )
                }
                if (page == "OVERVIEW" || page == "TRIPS")
                    IconButton(
                        onClick = onRefresh,
                        enabled = !history.loading && !busy,
                        modifier = Modifier.testTag("account_refresh"),
                    ) {
                        Icon(Icons.Default.Refresh, "Refresh trips", tint = colors.primary)
                    }
            }
        }
        if (message != null)
            item {
                Surface(
                    color = colors.primary.copy(alpha = 0.09f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        message,
                        color = colors.onSurface,
                        fontSize = 13.sp,
                        modifier =
                            Modifier.fillMaxWidth().padding(14.dp).semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                    )
                }
            }
        when (page) {
            "OVERVIEW" -> {
                item {
                    AccountPanel {
                        Row(
                            Modifier.fillMaxWidth().padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                color = colors.primary.copy(alpha = 0.12f),
                                shape = CircleShape,
                                modifier = Modifier.size(58.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val initials =
                                        profile
                                            ?.name
                                            .orEmpty()
                                            .split(" ")
                                            .filter { it.isNotBlank() }
                                            .take(2)
                                            .joinToString("") { it.take(1) }
                                            .uppercase()
                                            .ifBlank { "WG" }
                                    Text(
                                        initials,
                                        color = colors.primary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp,
                                    )
                                }
                            }
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    profile?.name?.ifBlank { "Your profile" } ?: "Your profile",
                                    color = colors.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 18.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    profile?.phone?.ifBlank {
                                        email.ifBlank { "Add your contact details" }
                                    } ?: email.ifBlank { "Add your contact details" },
                                    color = secondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    name = profile?.name.orEmpty()
                                    phone = profile?.phone.orEmpty()
                                    page = "EDIT"
                                },
                                enabled = !busy,
                                modifier = Modifier.testTag("account_edit_profile"),
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    "Edit profile",
                                    tint = colors.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AccountMetric(
                            "Completed trips",
                            if (history.loaded) history.completed.size.toString() else "—",
                            Icons.Default.Route,
                            Modifier.weight(1f),
                        )
                        AccountMetric(
                            "Recorded fares",
                            if (history.loaded) accountMoney(history.recordedFares) else "—",
                            Icons.Default.Payments,
                            Modifier.weight(1f),
                        )
                    }
                }
                item { AccountSectionHeading("Your trips", "See all") { page = "TRIPS" } }
                if (history.trips.isNotEmpty())
                    items(history.trips.take(3), key = { it.id }) { trip ->
                        AccountTripRow(trip) {
                            selectedTripId = trip.id
                            page = "DETAILS"
                        }
                    }
                else item { AccountHistoryPlaceholder(history, onRefresh, onRide) }
                if (history.error != null && history.trips.isNotEmpty())
                    item { Text(history.error, color = secondary, fontSize = 12.sp) }
                item {
                    AccountPanel {
                        Column {
                            AccountMenuRow(
                                "Saved places",
                                "Home, work and favorite stops",
                                Icons.Default.BookmarkBorder,
                                "account_places",
                            ) {
                                page = "PLACES"
                            }
                            AccountLine()
                            AccountMenuRow(
                                "Sign-in & security",
                                "Email and password options",
                                Icons.Default.Lock,
                                "account_security",
                            ) {
                                page = "SECURITY"
                            }
                            AccountLine()
                            AccountMenuRow(
                                "Help & safety",
                                "Ride help and app permissions",
                                Icons.Default.HelpOutline,
                                "account_help",
                            ) {
                                page = "HELP"
                            }
                            AccountLine()
                            AccountMenuRow(
                                "Appearance",
                                "${themeMode.name.lowercase().replaceFirstChar { it.uppercase() }} theme",
                                Icons.Default.Palette,
                                "account_appearance",
                            ) {
                                page = "APPEARANCE"
                            }
                        }
                    }
                }
                item {
                    TextButton(
                        onClick = onSignOut,
                        enabled = !busy,
                        modifier =
                            Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("account_sign_out"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Logout,
                            null,
                            Modifier.size(18.dp),
                            tint = colors.error,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Sign out", color = colors.error, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            "TRIPS" -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                                "ALL" to "All",
                                "COMPLETED" to "Completed",
                                "CANCELLED" to "Cancelled",
                            )
                            .forEach { (id, label) ->
                                FilterChip(
                                    selected = filter == id,
                                    onClick = { filter = id },
                                    label = { Text(label) },
                                    colors =
                                        FilterChipDefaults.filterChipColors(
                                            selectedContainerColor =
                                                colors.primary.copy(alpha = 0.12f),
                                            selectedLabelColor = colors.primary,
                                        ),
                                    modifier = Modifier.testTag("account_filter_${id.lowercase()}"),
                                )
                            }
                    }
                }
                val visible = history.trips.filter { filter == "ALL" || it.status == filter }
                if (visible.isEmpty())
                    item {
                        if (history.trips.isEmpty())
                            AccountHistoryPlaceholder(history, onRefresh, onRide)
                        else
                            AccountEmpty(
                                "No ${filter.lowercase()} trips to show",
                                "Try another filter to see your recorded rides.",
                                Icons.Default.Route,
                            )
                    }
                items(visible, key = { it.id }) { trip ->
                    AccountTripRow(trip) {
                        selectedTripId = trip.id
                        page = "DETAILS"
                    }
                }
                if (history.error != null && visible.isNotEmpty())
                    item { Text(history.error, color = secondary, fontSize = 12.sp) }
            }
            "DETAILS" -> {
                val trip = history.trips.firstOrNull { it.id == selectedTripId }
                if (trip == null)
                    item {
                        AccountEmpty(
                            "Ride details are unavailable",
                            "Go back to your trips and refresh to try again.",
                            Icons.Default.Route,
                        )
                    }
                else {
                    item {
                        AccountPanel {
                            Column(
                                Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                Text(
                                    accountMoney(trip.fareGmd.toLong()),
                                    fontSize = 31.sp,
                                    color = colors.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "Recorded fare · ${accountTripStatus(trip.status)}",
                                    color = secondary,
                                    fontSize = 12.sp,
                                )
                                AccountRoute(trip.pickupName, trip.dropoffName)
                                AccountLine()
                                AccountDetail("Requested", accountDate(trip.timestamp))
                                AccountDetail(
                                    "Payment method",
                                    if (trip.paymentMethod == "CASH") "Cash"
                                    else
                                        trip.paymentMethod.lowercase().replaceFirstChar {
                                            it.uppercase()
                                        },
                                )
                                if (!trip.driverName.isNullOrBlank())
                                    AccountDetail("Driver", trip.driverName)
                                if (!trip.vehiclePlate.isNullOrBlank())
                                    AccountDetail("Vehicle", trip.vehiclePlate)
                                AccountDetail("Ride reference", trip.id)
                            }
                        }
                    }
                    item {
                        Text(
                            "Keep the ride reference handy if you need help with this trip.",
                            color = secondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
            "EDIT" -> {
                item {
                    AccountPanel {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            OutlinedTextField(
                                name,
                                {
                                    name = it
                                    validation = null
                                },
                                label = { Text("Full name") },
                                singleLine = true,
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().testTag("account_name_input"),
                                shape = RoundedCornerShape(14.dp),
                            )
                            OutlinedTextField(
                                phone,
                                {
                                    phone = it
                                    validation = null
                                },
                                label = { Text("Contact phone") },
                                placeholder = { Text("+220…") },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.fillMaxWidth().testTag("account_phone_input"),
                                shape = RoundedCornerShape(14.dp),
                            )
                            Text(
                                "Use an international contact number your driver can reach.",
                                color = secondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                            if (email.isNotBlank()) AccountDetail("Sign-in email", email)
                            if (validation != null)
                                Text(
                                    validation!!,
                                    color = colors.error,
                                    fontSize = 12.sp,
                                    modifier =
                                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            Button(
                                onClick = {
                                    validation = validatePassengerAccountProfile(name, phone)
                                    if (validation == null)
                                        onSaveProfile(name.trim(), phone.trim().replace(" ", "")) {
                                            page = "OVERVIEW"
                                        }
                                },
                                enabled = !busy,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("account_save_profile"),
                                shape = RoundedCornerShape(15.dp),
                            ) {
                                Text(
                                    if (busy) "Saving…" else "Save changes",
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
            "PLACES" -> {
                item {
                    Text(
                        "Choose a saved stop to use it as your next destination.",
                        color = secondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
                items(places, key = { it.id }) { place ->
                    AccountPanel {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                Modifier.weight(1f).clickable { onUsePlace(place) }.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    if (place.iconType == "HOME") Icons.Default.Home
                                    else if (place.iconType == "WORK") Icons.Default.WorkOutline
                                    else Icons.Default.BookmarkBorder,
                                    null,
                                    tint = colors.primary,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        place.label.ifBlank { "Saved place" },
                                        color = colors.onSurface,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        place.name,
                                        color = secondary,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onRemovePlace(place.id) },
                                enabled = !busy,
                                modifier = Modifier.testTag("account_remove_place_${place.id}"),
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    "Remove ${place.label}",
                                    tint = secondary,
                                )
                            }
                        }
                    }
                }
                if (places.isEmpty() && !addingPlace)
                    item {
                        AccountEmpty(
                            "Your regular stops, one tap away",
                            "Save a place to make the next booking easier.",
                            Icons.Default.BookmarkBorder,
                        )
                    }
                item {
                    if (!addingPlace)
                        OutlinedButton(
                            onClick = { addingPlace = true },
                            enabled = !busy,
                            modifier =
                                Modifier.fillMaxWidth().height(52.dp).testTag("account_add_place"),
                            shape = RoundedCornerShape(15.dp),
                        ) {
                            Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Add a saved place")
                        }
                    else
                        AccountPanel {
                            Column(
                                Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    "Add a place",
                                    color = colors.onSurface,
                                    fontWeight = FontWeight.Bold,
                                )
                                OutlinedTextField(
                                    placeLabel,
                                    { placeLabel = it.take(40) },
                                    label = { Text("Label") },
                                    singleLine = true,
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                OutlinedTextField(
                                    placeSearch,
                                    {
                                        placeSearch = it
                                        chosenPlace = null
                                    },
                                    label = { Text("Find a pickup point") },
                                    singleLine = true,
                                    enabled = !busy,
                                    modifier =
                                        Modifier.fillMaxWidth().testTag("account_place_search"),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                if (chosenPlace == null)
                                    GAMBIA_LOCATIONS.filter {
                                            placeSearch.isNotBlank() &&
                                                it.name.contains(placeSearch, true)
                                        }
                                        .take(5)
                                        .forEach { location ->
                                            TextButton(
                                                onClick = {
                                                    chosenPlace = location
                                                    placeSearch = location.name
                                                },
                                                enabled = !busy,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    location.name,
                                                    modifier = Modifier.fillMaxWidth(),
                                                    color = colors.primary,
                                                    fontSize = 13.sp,
                                                )
                                            }
                                        }
                                if (chosenPlace != null)
                                    Text(
                                        "Selected: ${chosenPlace!!.name}",
                                        color = colors.primary,
                                        fontSize = 12.sp,
                                    )
                                Button(
                                    onClick = {
                                        chosenPlace?.let {
                                            onAddPlace(it, placeLabel.trim().ifBlank { "Favorite" })
                                        }
                                    },
                                    enabled = !busy && chosenPlace != null,
                                    modifier =
                                        Modifier.fillMaxWidth().testTag("account_save_place"),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text(if (busy) "Saving…" else "Save place")
                                }
                                TextButton(
                                    onClick = {
                                        addingPlace = false
                                        chosenPlace = null
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                }
            }
            "SECURITY" -> {
                item {
                    AccountPanel {
                        Column(
                            Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            AccountDetail("Email", email.ifBlank { "No email linked" })
                            if (email.isNotBlank())
                                AccountDetail(
                                    "Email status",
                                    if (emailVerified) "Verified" else "Not verified",
                                )
                            val methods =
                                providers
                                    .mapNotNull {
                                        when (it) {
                                            "google.com" -> "Google"
                                            "password" -> "Email & password"
                                            "phone" -> "Phone"
                                            else -> null
                                        }
                                    }
                                    .distinct()
                            AccountDetail(
                                "Sign-in methods",
                                methods.joinToString(" · ").ifBlank { "Not available" },
                            )
                            HorizontalDivider(color = colors.onSurface.copy(alpha = 0.08f))
                            Text(
                                "Use a Firebase email link to choose a WayGo password. Your Google password is not automatically a WayGo password.",
                                color = secondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                            )
                            OutlinedButton(
                                onClick = onPasswordSetup,
                                enabled = email.isNotBlank() && !busy,
                                modifier =
                                    Modifier.fillMaxWidth().testTag("account_password_setup"),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text("Set or reset password")
                            }
                        }
                    }
                }
            }
            "HELP" -> {
                item {
                    AccountEmpty(
                        "Help with a ride",
                        "For a current ride, return to Ride to message your driver. For a past trip, find its ride reference in Your trips.",
                        Icons.Default.SupportAgent,
                    )
                }
                item {
                    Button(
                        onClick = onRide,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(15.dp),
                    ) {
                        Text("Go to Ride")
                    }
                }
                item {
                    AccountPanel {
                        AccountMenuRow(
                            "App permissions",
                            "Manage location and notifications in Android",
                            Icons.Default.Settings,
                            "account_permissions",
                            onPermissions,
                        )
                    }
                }
                item {
                    Text(
                        "If you need urgent assistance, use your phone’s emergency calling features.",
                        color = secondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
            "APPEARANCE" -> {
                item {
                    AccountPanel {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            listOf(
                                    ThemeMode.SYSTEM to "Use device setting",
                                    ThemeMode.LIGHT to "Light",
                                    ThemeMode.DARK to "Dark",
                                )
                                .forEach { (mode, label) ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .selectable(
                                                selected = themeMode == mode,
                                                onClick = { onTheme(mode) },
                                                role = Role.RadioButton,
                                            )
                                            .padding(horizontal = 18.dp, vertical = 14.dp)
                                            .testTag("account_theme_${mode.name.lowercase()}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            label,
                                            modifier = Modifier.weight(1f),
                                            color = colors.onSurface,
                                        )
                                        RadioButton(selected = themeMode == mode, onClick = null)
                                    }
                                }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(4.dp)) }
    }
}

private fun accountMoney(value: Long) =
    "${NumberFormat.getIntegerInstance(Locale.US).format(value)} GMD"

private fun accountTripStatus(status: String) =
    if (status == "COMPLETED") "Completed" else "Cancelled"

private fun accountDate(time: Long) =
    if (time > 0) SimpleDateFormat("d MMM yyyy · HH:mm", Locale.getDefault()).format(Date(time))
    else "Date unavailable"

@Composable
private fun accountPanelColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() < 0.2f) Color(0xFF142D44)
    else MaterialTheme.colorScheme.surface

@Composable
private fun AccountPanel(content: @Composable () -> Unit) {
    Surface(
        color = accountPanelColor(),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        content()
    }
}

@Composable
private fun AccountLine() {
    HorizontalDivider(
        Modifier.padding(horizontal = 18.dp),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
    )
}

@Composable
private fun AccountDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            fontSize = 11.sp,
        )
        Text(value, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
    }
}

@Composable
private fun AccountMenuRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(18.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = c.primary, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = c.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = c.onSurface.copy(alpha = 0.6f), fontSize = 11.sp)
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            null,
            tint = c.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun AccountMetric(label: String, value: String, icon: ImageVector, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(
        color = c.primary.copy(alpha = 0.07f),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier,
    ) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, null, Modifier.size(19.dp), tint = c.primary)
            Text(
                value,
                color = c.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(label, color = c.onSurface.copy(alpha = 0.65f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun AccountSectionHeading(title: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClick, modifier = Modifier.testTag("account_all_trips")) {
            Text(action)
        }
    }
}

@Composable
private fun AccountHistoryPlaceholder(
    history: AccountHistoryState,
    onRetry: () -> Unit,
    onRide: () -> Unit,
) {
    when {
        history.loading ->
            AccountPanel {
                Row(
                    Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        "Loading your trips…",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                    )
                }
            }
        history.error != null || !history.loaded ->
            AccountPanel {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        history.error ?: "Your trips are not available yet.",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                    )
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("account_retry_history"),
                    ) {
                        Text("Try again")
                    }
                }
            }
        else ->
            AccountPanel {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Route, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "Your next journey starts here",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Completed and cancelled rides will appear here.",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                    )
                    FilledTonalButton(
                        onClick = onRide,
                        shape = RoundedCornerShape(12.dp),
                        colors =
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor =
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                contentColor = MaterialTheme.colorScheme.primary,
                            ),
                    ) {
                        Text("Book a ride")
                    }
                }
            }
    }
}

@Composable
private fun AccountEmpty(title: String, description: String, icon: ImageVector) {
    AccountPanel {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                description,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun AccountTripRow(trip: TripEntity, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    AccountPanel {
        Column(
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(17.dp)
                .testTag("account_trip_${trip.id}"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    accountDate(trip.timestamp),
                    color = c.onSurface.copy(alpha = 0.6f),
                    fontSize = 11.sp,
                )
                Text(
                    accountTripStatus(trip.status),
                    color =
                        if (trip.status == "COMPLETED")
                            (if (c.surface.luminance() < 0.2f) Color(0xFF72DDB0)
                            else Color(0xFF147A4B))
                        else c.onSurface.copy(alpha = 0.6f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            AccountRoute(trip.pickupName, trip.dropoffName)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    accountMoney(trip.fareGmd.toLong()),
                    color = c.onSurface,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    "Ride details",
                    tint = c.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AccountRoute(pickup: String, destination: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(pickup to true, destination to false).forEach { (name, start) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    if (start) Icons.Default.MyLocation else Icons.Default.LocationOn,
                    null,
                    Modifier.size(16.dp),
                    tint =
                        if (start) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Text(
                    name.ifBlank { "Location unavailable" },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = if (start) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
