package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.*
import com.example.ui.*
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h1040dp-420dpi", sdk = [36])
class DriverDashboardTest {
    @get:Rule val compose = createComposeRule()
    private val driver =
        DriverEntity(
            "own",
            "Awa Jallow",
            "+220 000 0000",
            "CAR",
            "BJL 2048",
            4.8f,
            "APPROVED",
            true,
            13.45,
            -16.67,
            "",
        )

    private fun trip(id: String, status: String, fare: Int = 350, owner: String = "own") =
        TripEntity(
            id,
            "Mariama",
            owner,
            "Awa Jallow",
            "CAR",
            "BJL 2048",
            "Westfield Junction",
            "Senegambia",
            13.44,
            -16.67,
            13.43,
            -16.7,
            fare,
            "CASH",
            status,
            timestamp = 1797116400000,
            verificationPin = "7394",
        )

    private fun show(
        state: DriverOverview,
        busy: Boolean = false,
        ready: Boolean = true,
        action: (String, String?) -> Unit = { _, _ -> },
        dark: Boolean = false,
        password: () -> Unit = {},
        permissions: () -> Unit = {},
        theme: (ThemeMode) -> Unit = {},
        signOut: () -> Unit = {},
    ) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                DriverDashboard(
                    state,
                    busy,
                    ready,
                    "GPS location is up to date",
                    "",
                    null,
                    {},
                    {},
                    {},
                    action,
                    {},
                    {},
                    {},
                    {},
                    signOut,
                    onPasswordSetup = password,
                    onPermissions = permissions,
                    onTheme = theme,
                )
            }
        }
    }

    @Test
    fun missingIdentityNeverUsesAnotherDriverOrFares() {
        val result =
            driverOverview("", listOf(driver), listOf(trip("other", "COMPLETED")), emptyList())
        assertNull(result.driver)
        assertEquals(0L, result.recordedFares)
        assertTrue(result.history.isEmpty())
        assertNull(driverOverview("missing", listOf(driver), emptyList(), emptyList()).driver)
    }

    @Test
    fun totalsExcludeOtherDriversAndUnfinishedRides() {
        val state =
            driverOverview(
                "own",
                listOf(driver),
                listOf(
                    trip("a", "COMPLETED", 500),
                    trip("b", "COMPLETED", 1250),
                    trip("c", "CANCELLED", 900),
                    trip("d", "COMPLETED", 8000, "other"),
                ),
                emptyList(),
            )
        assertEquals(1750L, state.recordedFares)
        assertEquals(2, state.completed.size)
        assertEquals(3, state.history.size)
    }

    @Test
    fun pendingDriverCannotGoOnlineOrSeeOffers() {
        val pending = driver.copy(approvalStatus = "PENDING", isOnline = false)
        val state =
            driverOverview(
                "own",
                listOf(pending),
                emptyList(),
                listOf(ActiveRideRequest(requestId = "offer")),
            )
        assertTrue(state.offers.isEmpty())
        show(state)
        compose.onNodeWithTag("driver_online_switch").assertIsNotEnabled()
    }

    @Test
    fun overviewPreviewAndBusyAcceptance() {
        val offer =
            ActiveRideRequest(
                requestId = "offer",
                pickupName = "Westfield Junction",
                dropoffName = "Senegambia",
                fareGmd = 350,
            )
        val state =
            driverOverview(
                "own",
                listOf(driver),
                listOf(trip("a", "COMPLETED", 500), trip("b", "COMPLETED", 1250)),
                listOf(offer),
            )
        show(state, busy = true)
        compose.onNodeWithTag("accept_button_offer").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun renderOverview() {
        val offer =
            ActiveRideRequest(
                requestId = "offer",
                pickupName = "Westfield Junction",
                dropoffName = "Senegambia",
                fareGmd = 350,
            )
        show(
            driverOverview(
                "own",
                listOf(driver),
                listOf(trip("a", "COMPLETED", 500), trip("b", "COMPLETED", 1250)),
                listOf(offer),
            ),
        )
        compose.onNodeWithText("1,750 GMD").assertExists()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose.onRoot().captureRoboImage(filePath = "build/outputs/ui/driver-overview.png")
        compose.onNodeWithTag("driver_tab_account").performClick()
        compose.onNodeWithText("BJL 2048").assertExists()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose
                .onRoot()
                .captureRoboImage(filePath = "build/outputs/ui/driver-account-light.png")
        compose.onNodeWithTag("driver_account_trips").performScrollTo().performClick()
        compose.onNodeWithText("Your trips").assertIsDisplayed()
        compose.onNodeWithTag("driver_recorded_fares").assertTextEquals("1,750 GMD")
        compose.onNodeWithTag("driver_account_back").performScrollTo().performClick()
        compose.onNodeWithText("Vehicle & approval").assertExists()
    }

    @Test
    fun pinMustBeEnteredAndStoredPinIsNeverShown() {
        var sent: Pair<String, String?>? = null
        show(
            driverOverview("own", listOf(driver), listOf(trip("active", "ARRIVED")), emptyList()),
            action = { status, pin -> sent = status to pin },
        )
        compose.onNodeWithText("7394").assertDoesNotExist()
        compose.onNodeWithTag("begin_transit_btn").performScrollTo().assertIsNotEnabled()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose.onRoot().captureRoboImage(filePath = "build/outputs/ui/driver-active-ride.png")
        compose.onNodeWithTag("driver_pin_input").performTextInput("1234")
        compose.onNodeWithTag("begin_transit_btn").performScrollTo().performClick()
        assertEquals("EN_ROUTE" to "1234", sent)
        compose.onNodeWithTag("active_execution_card").assertExists()
    }

    @Test
    fun completingRideRequiresConfirmation() {
        var calls = 0
        show(
            driverOverview("own", listOf(driver), listOf(trip("active", "EN_ROUTE")), emptyList()),
            action = { status, _ ->
                assertEquals("COMPLETED", status)
                calls++
            },
        )
        compose.onNodeWithTag("complete_drive_btn").performScrollTo().performClick()
        assertEquals(0, calls)
        compose.onNodeWithTag("confirm_complete_drive_btn").performScrollTo().performClick()
        assertEquals(1, calls)
    }

    @Test
    fun accountDarkThemeAndSettingsActions() {
        var passwordCalls = 0
        var permissionCalls = 0
        var signOutCalls = 0
        var selectedTheme = ThemeMode.SYSTEM
        show(
            driverOverview("own", listOf(driver), emptyList(), emptyList()),
            dark = true,
            password = { passwordCalls++ },
            permissions = { permissionCalls++ },
            theme = { selectedTheme = it },
            signOut = { signOutCalls++ },
        )
        compose.onNodeWithTag("driver_tab_trips").assertDoesNotExist()
        compose.onNodeWithTag("driver_tab_earnings").assertDoesNotExist()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose.onRoot().captureRoboImage(filePath = "build/outputs/ui/driver-fleet-dark.png")
        compose.onNodeWithTag("driver_tab_account").performClick()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose.onRoot().captureRoboImage(filePath = "build/outputs/ui/driver-account-dark.png")
        compose
            .onNodeWithTag("driver_screen_col")
            .performScrollToNode(hasTestTag("driver_account_security"))
        compose.onNodeWithTag("driver_account_security").performClick()
        assertEquals(1, passwordCalls)
        compose
            .onNodeWithTag("driver_screen_col")
            .performScrollToNode(hasTestTag("driver_theme_dark"))
        compose.onNodeWithTag("driver_theme_dark").performClick()
        assertEquals(ThemeMode.DARK, selectedTheme)
        compose
            .onNodeWithTag("driver_screen_col")
            .performScrollToNode(hasTestTag("driver_account_permissions"))
        compose.onNodeWithTag("driver_account_permissions").performClick()
        assertEquals(1, permissionCalls)
        compose
            .onNodeWithTag("driver_screen_col")
            .performScrollToNode(hasTestTag("driver_sign_out"))
        compose.onNodeWithTag("driver_sign_out").performClick()
        assertEquals(1, signOutCalls)
    }
}
