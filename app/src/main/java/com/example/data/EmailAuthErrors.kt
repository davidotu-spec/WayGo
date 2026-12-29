package com.example.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException

/** Public recovery guidance. Never expose SDK response bodies, tokens, or account lookup results. */
object EmailAuthErrors {
    const val CREDENTIALS = "Email or password is incorrect. If you registered with Google, use Google or set a password using Set or reset password."
    const val NETWORK = "Couldn’t connect to sign-in. Check your internet connection and try again."
    const val THROTTLED = "Too many attempts. Wait a few minutes, then try again or reset your password."
    const val CONFIGURATION = "Email sign-in is unavailable in this app build. Install the latest WayGo update or contact support."
    const val UNKNOWN = "Email sign-in couldn’t complete. Try again. If it continues, contact support."

    fun code(error: Exception): String = when (error) {
        is FirebaseAuthException -> error.errorCode.replace(Regex("[^A-Z0-9_]"), "").take(64)
        is FirebaseNetworkException -> "ERROR_NETWORK_REQUEST_FAILED"
        is FirebaseTooManyRequestsException -> "ERROR_TOO_MANY_REQUESTS"
        else -> "ERROR_UNKNOWN"
    }

    fun signIn(error: Exception): String = when (code(error)) {
        "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" -> CREDENTIALS
        "ERROR_NETWORK_REQUEST_FAILED", "ERROR_TIMEOUT" -> NETWORK
        "ERROR_TOO_MANY_REQUESTS" -> THROTTLED
        "ERROR_USER_DISABLED" -> "This account is disabled. Contact WayGo support."
        "ERROR_INVALID_EMAIL" -> "Check the email address and try again."
        "ERROR_OPERATION_NOT_ALLOWED", "ERROR_PASSWORD_LOGIN_DISABLED", "ERROR_INVALID_API_KEY", "ERROR_APP_NOT_AUTHORIZED", "ERROR_API_NOT_AVAILABLE", "ERROR_API_KEY_SERVICE_BLOCKED" -> CONFIGURATION
        else -> UNKNOWN
    }

    /** Reset acknowledgements must not disclose whether an email address is registered. */
    fun passwordReset(error: Exception): String? = when (code(error)) {
        "ERROR_USER_NOT_FOUND" -> null
        "ERROR_NETWORK_REQUEST_FAILED", "ERROR_TIMEOUT" -> NETWORK
        "ERROR_TOO_MANY_REQUESTS" -> THROTTLED
        "ERROR_INVALID_EMAIL" -> "Check the email address and try again."
        "ERROR_OPERATION_NOT_ALLOWED", "ERROR_PASSWORD_LOGIN_DISABLED", "ERROR_INVALID_API_KEY", "ERROR_APP_NOT_AUTHORIZED" -> CONFIGURATION
        else -> "The password setup request couldn’t complete. Try again later."
    }
}
