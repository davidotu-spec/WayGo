package com.example.data


/**
 * Result of Google ID Token Verification.
 */
sealed class GoogleTokenVerificationResult {
    data class Success(
        val subject: String,
        val email: String,
        val emailVerified: Boolean,
        val name: String,
        val pictureUrl: String?,
        val audience: String,
        val issuer: String,
        val expirationTimeSeconds: Long,
        val isLinkedToExistingAccount: Boolean
    ) : GoogleTokenVerificationResult()

    data class Failure(
        val reason: String,
        val errorCode: String = "INVALID_GOOGLE_TOKEN"
    ) : GoogleTokenVerificationResult()
}

// Compatibility shim: all authentication must be performed through Firebase.
object GoogleTokenVerifier {
    // JWT decoding cannot establish authenticity. Firebase verifies Google credentials on its server.
    fun verifyGoogleIdToken(idToken: String, expectedAudience: String = ""): GoogleTokenVerificationResult =
        GoogleTokenVerificationResult.Failure("Use FirebaseAuthManager.signInWithGoogleIdToken", "SERVER_VERIFICATION_REQUIRED")

    @Deprecated("Obtain a real Google credential using Credential Manager")
    fun createSimulatedGoogleIdToken(email: String, name: String): String = ""
}
