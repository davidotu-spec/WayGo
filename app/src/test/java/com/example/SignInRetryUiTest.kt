package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.FirebaseAuthManager
import com.example.ui.ModernSignInProvidersCard
import com.example.ui.theme.MyApplicationTheme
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
class SignInRetryUiTest {
    @get:Rule val compose = createComposeRule()
    private fun retryFor(role: String) {
        var attempts = 0
        var receivedPassword = ""
        compose.setContent {
            var error by remember { mutableStateOf("") }
            MyApplicationTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    ModernSignInProvidersCard(role, role, {}, onGoogleAuthClick = {},
                        onEmailLoginSubmit = { _, password ->
                            attempts++; receivedPassword = password
                            error = FirebaseAuthManager.AUTH_CONFIGURATION_ERROR
                        }, authError = error)
                }
            }
        }
        compose.onNodeWithTag("email_google_password_guidance").assertExists()
        compose.onNodeWithTag("email_input_field").performScrollTo().performTextInput("test@example.test")
        compose.onNodeWithTag("password_input_field").performScrollTo().performTextInput(" test-password ")
        repeat(2) { compose.onNodeWithTag("email_submit_btn").performScrollTo().assertIsEnabled().performClick(); compose.waitForIdle() }
        assertEquals(2, attempts)
        assertEquals(" test-password ", receivedPassword)
        compose.onNodeWithTag("email_submit_btn").assertIsEnabled()
        compose.onNodeWithText("Signing In...").assertDoesNotExist()
    }
    @Test fun passengerSynchronousFailureDoesNotLeaveSpinnerStuck() { retryFor("PASSENGER") }
    @Test fun driverSynchronousFailureDoesNotLeaveSpinnerStuck() { retryFor("DRIVER") }
}
