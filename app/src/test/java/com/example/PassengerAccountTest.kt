package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
class PassengerAccountTest {
    @get:Rule val compose = createComposeRule()
    private val profile =
        UserProfileEntity(name = "Awa Jallow", phone = "+2200000000", email = "awa@example.test")

    private fun trip(id: String, status: String = "COMPLETED", fare: Int = 350) =
        TripEntity(
            id,
            "Awa",
            "driver",
            "Driver",
            "CAR",
            "BJL 2048",
            "Westfield Junction",
            "Senegambia",
            13.44,
            -16.67,
            13.43,
            -16.71,
            fare,
            "CASH",
            status,
            timestamp = 1798560000000,
            verificationPin = "7394",
        )

    private fun show(
        history: AccountHistoryState = AccountHistoryState(listOf(trip("ride1")), loaded = true),
        dark: Boolean = false,
        page: String = "OVERVIEW",
        busy: Boolean = false,
        onRide: () -> Unit = {},
        onRetry: () -> Unit = {},
        onSignOut: () -> Unit = {},
        onSave: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
        onPassword: () -> Unit = {},
        onTheme: (ThemeMode) -> Unit = {},
        places: List<SavedPlaceEntity> = emptyList(),
        onAdd: (GLocation, String) -> Unit = { _, _ -> },
    ) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                Scaffold(
                    topBar = { PassengerTopBar {} },
                    bottomBar = { PassengerBottomBar("ACCOUNT") {} },
                ) { insets ->
                    PassengerAccountContent(
                        profile,
                        profile.email,
                        true,
                        listOf("google.com"),
                        history,
                        places,
                        ThemeMode.SYSTEM,
                        busy,
                        null,
                        initialPage = page,
                        onRide = onRide,
                        onRefresh = onRetry,
                        onSaveProfile = onSave,
                        onAddPlace = onAdd,
                        onRemovePlace = {},
                        onUsePlace = {},
                        onTheme = onTheme,
                        onPasswordSetup = onPassword,
                        onPermissions = {},
                        onSignOut = onSignOut,
                        modifier = Modifier.padding(insets),
                    )
                }
            }
        }
    }

    @Test
    fun bottomNavigationHasOneAccountAndNoDuplicateActivity() {
        var selected = ""
        compose.setContent {
            MyApplicationTheme { PassengerBottomBar("ACCOUNT") { selected = it } }
        }
        compose.onNodeWithTag("tab_account").assertIsSelected()
        compose.onNodeWithTag("tab_ride").performClick()
        assertEquals("HOME", selected)
        compose.onNodeWithText("Activity").assertDoesNotExist()
    }

    @Test
    fun overviewPreviewAndHistoryStayInOneAccount() {
        show()
        compose.onAllNodesWithText("350 GMD").assertCountEquals(2)
        compose.onNodeWithText("Wallet").assertDoesNotExist()
        compose.onNodeWithText("Account Portals & Modes").assertDoesNotExist()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose
                .onRoot()
                .captureRoboImage(filePath = "build/outputs/ui/passenger-account-light.png")
        compose.onNodeWithTag("account_all_trips").performClick()
        compose.onNodeWithTag("account_trip_ride1").performScrollTo().performClick()
        compose.onNodeWithText("Ride details").assertExists()
        compose.onNodeWithText("Ride reference").assertExists()
        compose.onNodeWithText("7394").assertDoesNotExist()
        compose.onNodeWithTag("account_back").performClick()
        compose.onNodeWithText("Your trips").assertExists()
    }

    @Test
    fun darkEmptyPreviewDoesNotInventTripsOrWallet() {
        var rides = 0
        show(AccountHistoryState(loaded = true), dark = true, onRide = { rides++ })
        compose.onNodeWithText("0 GMD").assertExists()
        if (System.getProperty("roborazzi.test.record") == "true")
            compose
                .onRoot()
                .captureRoboImage(filePath = "build/outputs/ui/passenger-account-dark.png")
        compose.onNodeWithText("Book a ride").performScrollTo().performClick()
        assertEquals(1, rides)
    }

    @Test
    fun failedHistoryShowsRetryInsteadOfFakeEmptyStats() {
        var retries = 0
        show(
            AccountHistoryState(error = "Your trips couldn’t be refreshed."),
            onRetry = { retries++ },
        )
        compose.onNodeWithText("0 GMD").assertDoesNotExist()
        compose.onNodeWithTag("account_retry_history").performScrollTo().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun filtersOnlyShowMatchingTrips() {
        show(
            AccountHistoryState(
                listOf(trip("done"), trip("cancelled", "CANCELLED", 400)),
                loaded = true,
            ),
            page = "TRIPS",
        )
        compose.onNodeWithTag("account_filter_cancelled").performClick()
        compose.onNodeWithTag("account_trip_done").assertDoesNotExist()
        compose.onNodeWithTag("account_trip_cancelled").assertExists()
    }

    @Test
    fun profileSaveValidatesAndWaitsForConfirmation() {
        var saves = 0
        var confirm: (() -> Unit)? = null
        show(
            page = "EDIT",
            onSave = { name, phone, saved ->
                assertEquals("Awa Jallow", name)
                assertEquals("+2200000000", phone)
                saves++
                confirm = saved
            },
        )
        compose.onNodeWithTag("account_name_input").performTextClearance()
        compose.onNodeWithTag("account_save_profile").performScrollTo().performClick()
        assertEquals(0, saves)
        compose.onNodeWithText("Enter a name between 2 and 80 characters.").assertExists()
        compose.onNodeWithTag("account_name_input").performScrollTo().performTextInput("Awa Jallow")
        compose.onNodeWithTag("account_save_profile").performScrollTo().performClick()
        assertEquals(1, saves)
        compose.onNodeWithText("Personal information").assertExists()
        compose.runOnIdle { confirm!!.invoke() }
        compose.onNodeWithText("Trips, profile and preferences").assertExists()
    }

    @Test
    fun busyProfileCannotSubmitAgain() {
        show(page = "EDIT", busy = true)
        compose.onNodeWithTag("account_save_profile").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun passwordAndThemeActionsRemainAvailable() {
        var passwords = 0
        var selectedTheme: ThemeMode? = null
        show(page = "SECURITY", onPassword = { passwords++ }, onTheme = { selectedTheme = it })
        compose.onNodeWithText("Google").assertExists()
        compose.onNodeWithTag("account_password_setup").performScrollTo().performClick()
        assertEquals(1, passwords)
        compose.onNodeWithTag("account_back").performClick()
        compose.onNodeWithTag("account_appearance").performScrollTo().performClick()
        compose.onNodeWithTag("account_theme_system").assertIsSelected()
        compose.onNodeWithTag("account_theme_dark").performClick()
        assertEquals(ThemeMode.DARK, selectedTheme)
    }

    @Test
    fun savedPlaceRequiresAnActualSelectedLocation() {
        var saved: GLocation? = null
        show(page = "PLACES", onAdd = { location, _ -> saved = location })
        compose.onNodeWithTag("account_add_place").performScrollTo().performClick()
        compose.onNodeWithTag("account_save_place").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("account_place_search").performScrollTo().performTextInput("Arch")
        compose.onNodeWithText("Arch 22, Banjul").performScrollTo().performClick()
        compose.onNodeWithTag("account_save_place").performScrollTo().performClick()
        assertEquals(GAMBIA_LOCATIONS.first { it.name == "Arch 22, Banjul" }, saved)
    }

    @Test
    fun signOutHasOneFunctionalAccountAction() {
        var exits = 0
        show(onSignOut = { exits++ })
        compose
            .onNodeWithTag("passenger_account")
            .performScrollToNode(hasTestTag("account_sign_out"))
        compose.onNodeWithTag("account_sign_out").performClick()
        assertEquals(1, exits)
    }

    @Test
    fun onlyOwnedClosedServerRidesContributeToAccountHistory() {
        fun record(id: String, owner: String, status: String, fare: Int) =
            mapOf<String, Any?>(
                "requestId" to id,
                "passengerId" to owner,
                "status" to status,
                "fareGmd" to fare,
                "createdAt" to 1000L,
                "verificationPin" to "7394",
            )
        val records =
            listOf(
                record("own", "me", "COMPLETED", 350),
                record("cancel", "me", "CANCELLED", 500),
                record("active", "me", "EN_ROUTE", 700),
                record("other", "someone-else", "COMPLETED", 9000),
            )
        val trips = passengerAccountHistory("me", records)
        assertEquals(setOf("own", "cancel"), trips.map { it.id }.toSet())
        assertEquals(350L, AccountHistoryState(trips, loaded = true).recordedFares)
        assertTrue(trips.all { it.verificationPin.isEmpty() })
        assertTrue(passengerAccountHistory("", records).isEmpty())
    }

    @Test
    fun legacyActivityLinksResolveIntoUnifiedAccount() {
        assertEquals("TRIPS", accountPageForLegacyRoute("TRIP_LOG"))
        assertEquals("OVERVIEW", accountPageForLegacyRoute("PROFILE"))
        assertEquals("HELP", accountPageForLegacyRoute("INBOX"))
        assertNotNull(validatePassengerAccountProfile("", "+2200000000"))
        assertNotNull(validatePassengerAccountProfile("Awa", "7712345"))
        assertNull(validatePassengerAccountProfile("Awa", "+220 000 0000"))
    }
}
