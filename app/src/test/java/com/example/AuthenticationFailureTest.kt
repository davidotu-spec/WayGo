package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthenticationFailureTest {
    private lateinit var database: WayGoDatabase
    private lateinit var model: AuthenticationViewModel
    @Before fun setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WayGoDatabase::class.java).allowMainThreadQueries().build()
        model = AuthenticationViewModel(WayGoRepository(database.dao()))
    }
    @After fun close() { database.close() }
    @Test fun passengerCanRetryRepeatedConfigurationFailures() {
        repeat(2) {
            model.loginPassengerWithEmail("passenger@example.test", "test-password")
            assertFalse(model.isPassengerAuthenticating.value)
            assertFalse(model.isPassengerLoggedIn.value)
            assertEquals(FirebaseAuthManager.AUTH_CONFIGURATION_ERROR, model.passengerAuthError.value)
            assertTrue(model.authState.value is AuthUiState.Error)
        }
    }
    @Test fun driverCanRetryRepeatedConfigurationFailures() {
        var errors = 0
        repeat(2) {
            model.loginDriverWithEmail("driver@example.test", "test-password", onError = { errors++ })
            assertFalse(model.isDriverAuthenticating.value)
            assertFalse(model.isDriverLoggedIn.value)
            assertEquals(FirebaseAuthManager.AUTH_CONFIGURATION_ERROR, model.driverAuthError.value)
        }
        assertEquals(2, errors)
    }
    @Test fun googleFailsBeforeOpeningCredentialPickerWhenFirebaseIsMissing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        try { GoogleIdentity.signIn(context); fail("Missing configuration must not authenticate") }
        catch (error: IllegalStateException) { assertEquals(FirebaseAuthManager.AUTH_CONFIGURATION_ERROR, error.message) }
        assertNull(FirebaseAuthManager.getCurrentUser())
    }
    @Test fun typedCodesCannotBypassFirebaseEmailVerification() {
        listOf("123456", "849201", "000000", "777777").forEach {
            assertFalse(model.confirmAccountVerification(it))
        }
        assertFalse(model.isPassengerLoggedIn.value)
        assertFalse(model.isDriverLoggedIn.value)
    }

    @Test fun accountChangesRequireTheCurrentFirebaseIdentity() = runBlocking {
        val repository = WayGoRepository(database.dao())
        repository.saveUserProfile(UserProfileEntity(name = "Stored owner", phone = ""))
        val viewModel = WayGoViewModel(repository)
        assertFalse(viewModel.savePassengerAccountContact("another-user", "Changed name", "+2200000000"))
        assertFalse(viewModel.savePassengerAccountPlace("another-user", GAMBIA_LOCATIONS.first(), "Home"))
        assertFalse(viewModel.removePassengerAccountPlace("another-user", 1))
        assertEquals("Stored owner", database.dao().getUserProfile()?.name)
    }

}
