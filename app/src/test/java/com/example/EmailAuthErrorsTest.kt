package com.example

import com.example.data.EmailAuthErrors
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmailAuthErrorsTest {
    @Test fun credentialFailuresHaveTheSameRecoveryGuidance() {
        listOf("ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND").forEach {
            assertEquals(EmailAuthErrors.CREDENTIALS, EmailAuthErrors.signIn(FirebaseAuthException(it, "private SDK details")))
        }
    }
    @Test fun networkFailureDoesNotBlameThePassword() {
        assertEquals(EmailAuthErrors.NETWORK, EmailAuthErrors.signIn(FirebaseNetworkException("private network details")))
        assertNotEquals(EmailAuthErrors.CREDENTIALS, EmailAuthErrors.NETWORK)
    }
    @Test fun throttlingHasWaitAndRecoveryGuidance() {
        assertEquals(EmailAuthErrors.THROTTLED, EmailAuthErrors.signIn(FirebaseTooManyRequestsException("private details")))
    }
    @Test fun disabledAndUnconfiguredAccountsAreNotReportedAsWrongPassword() {
        assertTrue(EmailAuthErrors.signIn(FirebaseAuthException("ERROR_USER_DISABLED", "private")).contains("disabled"))
        assertEquals(EmailAuthErrors.CONFIGURATION, EmailAuthErrors.signIn(FirebaseAuthException("ERROR_OPERATION_NOT_ALLOWED", "private")))
    }
    @Test fun unknownErrorsNeverExposeSdkMessage() {
        assertEquals(EmailAuthErrors.UNKNOWN, EmailAuthErrors.signIn(IllegalStateException("secret response body")))
    }
    @Test fun passwordRecoveryDoesNotDiscloseUnregisteredAddresses() {
        assertNull(EmailAuthErrors.passwordReset(FirebaseAuthException("ERROR_USER_NOT_FOUND", "private address")))
        assertEquals(EmailAuthErrors.NETWORK, EmailAuthErrors.passwordReset(FirebaseNetworkException("private address")))
    }
}
