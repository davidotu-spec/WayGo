package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.EmailAuthErrors
import com.example.ui.ForgotPasswordDialog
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
class PasswordRecoveryUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun passwordSetupAcknowledgementIsPrivateAndUsesEnteredAddress() {
        var requested = ""
        compose.setContent { MyApplicationTheme {
            ForgotPasswordDialog("owner@example.test", onDismiss = {}, requestPasswordReset = { email, success, _ -> requested = email; success() })
        } }
        compose.onNodeWithText("Set or reset your password").assertExists()
        compose.onNodeWithTag("send_reset_email_button").performScrollTo().performClick()
        compose.onNodeWithText("Check your email").assertExists()
        compose.onNodeWithText("If this email can be used for account recovery, you’ll receive a secure link to set or reset your password. Check your inbox and spam folder.").assertExists()
        assertEquals("owner@example.test", requested)
        compose.onNodeWithTag("done_reset_button").assertIsEnabled()
    }
    @Test fun failedRecoveryCanBeRetriedWithoutStuckSpinner() {
        var requests = 0
        compose.setContent { MyApplicationTheme {
            ForgotPasswordDialog("owner@example.test", onDismiss = {}, requestPasswordReset = { _, success, failure ->
                requests++
                if (requests == 1) failure(EmailAuthErrors.NETWORK) else success()
            })
        } }
        compose.onNodeWithTag("send_reset_email_button").performScrollTo().performClick()
        compose.onNodeWithText(EmailAuthErrors.NETWORK).assertExists()
        compose.onNodeWithTag("send_reset_email_button").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithText("Check your email").assertExists()
        assertEquals(2, requests)
    }
}
