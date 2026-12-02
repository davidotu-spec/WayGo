package com.example.data

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class EmailDispatchStatus(val isSuccess: Boolean, val recipientEmail: String, val provider: String, val message: String)

object EmailVerificationService {
    // Verification links are issued and validated by Firebase, never by local codes.
    suspend fun sendVerificationEmail(
        recipientEmail: String, verificationCode: String, userName: String = "WayGo User", role: String = "Passenger"
    ): EmailDispatchStatus {
        val user = FirebaseAuthManager.getCurrentUser()
        if (user == null || !user.email.equals(recipientEmail.trim(), ignoreCase = true)) {
            return EmailDispatchStatus(false, recipientEmail, "Firebase", "Sign in before requesting email verification.")
        }
        return suspendCancellableCoroutine { continuation ->
            user.sendEmailVerification().addOnCompleteListener { task ->
                if (continuation.isActive) continuation.resume(EmailDispatchStatus(
                    task.isSuccessful, recipientEmail, "Firebase",
                    if (task.isSuccessful) "Open the Firebase verification link in your email, then return and continue."
                    else "Unable to send verification email. Please try again."
                ))
            }
        }
    }
}
