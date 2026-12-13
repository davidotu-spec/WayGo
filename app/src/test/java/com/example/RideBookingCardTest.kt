package com.example

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.ui.*
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class RideBookingCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w412dp-h1040dp-420dpi", sdk = [36])
    fun routeSelectionUsesRealCoordinatesAndOneFareAction() {
        var pickup: GLocation? = null
        var destination: GLocation? = null
        var requests = 0
        val pageScroll = ScrollState(0)
        compose.setContent {
            var start by remember { mutableStateOf<GLocation?>(null) }
            var end by remember { mutableStateOf<GLocation?>(null) }
            var vehicle by remember { mutableStateOf("CAR") }
            MyApplicationTheme {
                Column(
                    Modifier.fillMaxSize()
                        .background(Color(0xFFF7F9FC))
                        .verticalScroll(pageScroll)
                        .padding(20.dp)
                ) {
                    RideBookingCard(
                        start?.name.orEmpty(),
                        end?.name.orEmpty(),
                        GAMBIA_LOCATIONS,
                        vehicle,
                        start != null && end != null,
                        false,
                        null,
                        {
                            start = it
                            pickup = it
                        },
                        {
                            end = it
                            destination = it
                        },
                        {
                            val old = start
                            start = end
                            end = old
                        },
                        { vehicle = it },
                        {},
                        {},
                        { requests++ },
                    )
                }
            }
        }
        compose.onNodeWithTag("request_ride_button").assertIsNotEnabled()
        compose.onNodeWithTag("pickup_location_field").performClick()
        compose.onNodeWithText("Kairaba Avenue, Serrekunda").performClick()
        compose.onNodeWithTag("destination_location_field").performClick()
        compose.onNodeWithTag("booking_location_search").performTextInput("Ferry")
        compose.onNodeWithText("Banjul Ferry Terminal").performClick()
        compose
            .onNodeWithTag("vehicle_van_select")
            .performScrollTo()
            .performClick()
            .assertIsSelected()
        compose.onAllNodesWithTag("request_ride_button").assertCountEquals(1)
        compose
            .onNodeWithTag("request_ride_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, requests)
        assertEquals(13.4471, pickup!!.lat, 0.00001)
        assertEquals(-16.5710, destination!!.lng, 0.00001)
        // Capture the starting composition at the top so the route and vehicle hierarchy can be
        // inspected.
        compose.runOnIdle { runBlocking { pageScroll.scrollTo(0) } }
        compose.onRoot().captureRoboImage(filePath = "build/outputs/ui/ride-booking-ready.png")
    }

    @Test
    fun loadingDisablesDuplicateFareRequests() {
        var requests = 0
        compose.setContent {
            MyApplicationTheme {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
                ) {
                    RideBookingCard(
                        "Kairaba Avenue",
                        "Banjul Ferry Terminal",
                        GAMBIA_LOCATIONS,
                        "CAR",
                        true,
                        true,
                        null,
                        {},
                        {},
                        {},
                        {},
                        {},
                        {},
                        { requests++ },
                    )
                }
            }
        }
        compose.onNodeWithTag("request_ride_button").performScrollTo().assertIsNotEnabled()
        assertEquals(0, requests)
    }
}
