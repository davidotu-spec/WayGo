package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*

/**
 * The passenger's single booking entry point. Fares are reviewed with the server before booking.
 */
@Composable
fun RideBookingCard(
    pickup: String,
    destination: String,
    locations: List<GLocation>,
    selectedVehicle: String,
    routeReady: Boolean,
    loading: Boolean,
    error: String?,
    onPickup: (GLocation) -> Unit,
    onDestination: (GLocation) -> Unit,
    onSwap: () -> Unit,
    onVehicle: (String) -> Unit,
    onCurrentLocation: () -> Unit,
    onOpenMap: () -> Unit,
    onReviewFare: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingPickup by remember { mutableStateOf<Boolean?>(null) }
    var expandedPreferences by remember { mutableStateOf(false) }
    var preferences by remember { mutableStateOf(setOf<String>()) }
    editingPickup?.let { isPickup ->
        androidx.activity.compose.BackHandler { editingPickup = null }
        BookingLocationPicker(
            isPickup,
            locations,
            onDismiss = { editingPickup = null },
            onSelect = {
                if (isPickup) onPickup(it) else onDestination(it)
                editingPickup = null
            },
            onMap = {
                editingPickup = null
                onOpenMap()
            },
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth().testTag("ride_booking_card"),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "YOUR NEXT RIDE",
                fontSize = 11.sp,
                letterSpacing = 1.6.sp,
                color = BrandBluePrimary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Where to?",
                fontSize = 32.sp,
                lineHeight = 38.sp,
                color = BrandBlueDark,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Choose your route. We’ll take it from here.",
                color = NeutralGray,
                fontSize = 14.sp,
            )
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = PureWhite,
            border = BorderStroke(1.dp, Color(0xFFE4EAF0)),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        BookingLocationRow(
                            "Pickup",
                            pickup.ifBlank { "Choose pickup" },
                            Icons.Default.MyLocation,
                            BrandBluePrimary,
                            Modifier.testTag("pickup_location_field"),
                            !loading,
                        ) {
                            editingPickup = true
                        }
                        HorizontalDivider(
                            Modifier.padding(start = 42.dp),
                            color = Color(0xFFEEF1F5),
                        )
                        BookingLocationRow(
                            "Destination",
                            destination.ifBlank { "Where are you going?" },
                            Icons.Default.LocationOn,
                            BrandBlueDark,
                            Modifier.testTag("destination_location_field"),
                            !loading,
                        ) {
                            editingPickup = false
                        }
                    }
                    FilledTonalIconButton(
                        onClick = onSwap,
                        enabled = !loading && pickup.isNotBlank() && destination.isNotBlank(),
                        modifier = Modifier.size(48.dp).testTag("swap_route_button"),
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = BrandBlueLight,
                                contentColor = BrandBluePrimary,
                            ),
                    ) {
                        Icon(
                            Icons.Default.SwapVert,
                            contentDescription = "Swap pickup and destination",
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onCurrentLocation,
                        enabled = !loading,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.GpsFixed, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Use my location", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = onOpenMap,
                        enabled = !loading,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Map, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Choose on map", fontSize = 12.sp)
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Choose your ride",
                color = BrandBlueDark,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            AVAILABLE_VEHICLE_OPTIONS.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { vehicle ->
                        val selected = selectedVehicle == vehicle.typeId
                        val tag =
                            when (vehicle.typeId) {
                                "CAR" -> "vehicle_car_select"
                                "TRICYCLE" -> "vehicle_tuk_select"
                                else -> "vehicle_${vehicle.typeId.lowercase()}_select"
                            }
                        Surface(
                            onClick = { onVehicle(vehicle.typeId) },
                            enabled = !loading,
                            modifier =
                                Modifier.weight(1f).testTag(tag).semantics {
                                    this.selected = selected
                                    role = Role.RadioButton
                                },
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) Color(0xFFEAF4FC) else PureWhite,
                            border =
                                BorderStroke(
                                    if (selected) 1.5.dp else 1.dp,
                                    if (selected) BrandBluePrimary else Color(0xFFE4EAF0),
                                ),
                        ) {
                            Column(
                                Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        vehicle.iconVector,
                                        null,
                                        Modifier.size(28.dp),
                                        tint = if (selected) BrandBluePrimary else BrandBlueDark,
                                    )
                                    if (selected)
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            "Selected",
                                            Modifier.size(18.dp),
                                            tint = BrandBluePrimary,
                                        )
                                }
                                Text(
                                    vehicle.displayName,
                                    color = BrandBlueDark,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(vehicle.capacity, color = NeutralGray, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
        Surface(
            color = PureWhite,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, Color(0xFFE4EAF0)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Default.Payments, null, tint = BrandBluePrimary)
                Column(Modifier.weight(1f)) {
                    Text(
                        "Cash",
                        fontWeight = FontWeight.SemiBold,
                        color = BrandBlueDark,
                        fontSize = 14.sp,
                    )
                    Text("Pay your driver after the ride", color = NeutralGray, fontSize = 12.sp)
                }
                Icon(
                    Icons.Default.CheckCircle,
                    "Cash selected",
                    tint = BrandBluePrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column {
            TextButton(
                onClick = { expandedPreferences = !expandedPreferences },
                enabled = !loading,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text("Ride preferences", color = NeutralGray, fontSize = 13.sp)
                Icon(
                    if (expandedPreferences) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    null,
                    Modifier.size(20.dp),
                    tint = NeutralGray,
                )
            }
            if (expandedPreferences)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf("Quiet ride", "Air conditioning", "Luggage help", "Pet friendly")
                    ) { label ->
                        FilterChip(
                            selected = label in preferences,
                            enabled = !loading,
                            onClick = {
                                preferences =
                                    if (label in preferences) preferences - label
                                    else preferences + label
                            },
                            label = { Text(label) },
                        )
                    }
                }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (error != null)
                Text(
                    error,
                    color = ErrorRed,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            Button(
                onClick = { onReviewFare(preferences.joinToString(" • ")) },
                enabled = routeReady && !loading,
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("request_ride_button"),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandBluePrimary),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    if (loading) "Checking your fare…" else "Review fare",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!loading) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.ArrowForward, null, Modifier.size(20.dp))
                }
            }
            Text(
                if (routeReady) "See your exact fare before you confirm."
                else "Choose pickup and destination to continue.",
                color = NeutralGray,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun BookingLocationRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color.Transparent,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            Modifier.padding(vertical = 14.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = tint)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, fontSize = 11.sp, color = NeutralGray)
                Text(
                    value,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 14.sp,
                    color = BrandBlueDark,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun BookingLocationPicker(
    pickup: Boolean,
    locations: List<GLocation>,
    onDismiss: () -> Unit,
    onSelect: (GLocation) -> Unit,
    onMap: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered =
        remember(locations, query) {
            locations
                .distinctBy { it.name }
                .filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
    Column(
        Modifier.fillMaxWidth().testTag("booking_location_picker"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.ArrowBack, "Back to your ride", tint = BrandBlueDark)
            }
            Text(
                if (pickup) "Choose pickup" else "Choose destination",
                color = BrandBlueDark,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        OutlinedTextField(
            query,
            { query = it },
            modifier = Modifier.fillMaxWidth().testTag("booking_location_search"),
            singleLine = true,
            placeholder = { Text("Search places") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(16.dp),
        )
        Text(
            "SAVED & POPULAR PLACES",
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            fontWeight = FontWeight.SemiBold,
            color = NeutralGray,
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = PureWhite,
            border = BorderStroke(1.dp, Color(0xFFE4EAF0)),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .height(340.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                filtered.forEach { place ->
                    TextButton(
                        onClick = { onSelect(place) },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 14.dp),
                    ) {
                        Icon(Icons.Default.LocationOn, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            place.name,
                            modifier = Modifier.weight(1f),
                            color = BrandBlueDark,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Icon(
                            Icons.Default.ChevronRight,
                            null,
                            Modifier.size(18.dp),
                            tint = NeutralGray,
                        )
                    }
                }
                if (filtered.isEmpty())
                    Text(
                        "No matching places. Choose a precise point on the map.",
                        modifier = Modifier.padding(16.dp),
                        color = NeutralGray,
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
        }
        OutlinedButton(
            onClick = onMap,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Map, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Choose on map")
        }
    }
}
