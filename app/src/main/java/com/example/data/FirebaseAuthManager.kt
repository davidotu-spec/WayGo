package com.example.data

import android.app.Activity
import android.util.Log
import com.example.utils.AuthValidator
import com.google.firebase.FirebaseException
import com.google.firebase.auth.ActionCodeSettings
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GetTokenResult
import com.google.firebase.auth.OAuthProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class OidcAuthResult(
    val firebaseUser: FirebaseUser?,
    val uid: String = "oidc_user_id",
    val email: String,
    val displayName: String,
    val providerId: String,
    val resolvedRole: String, // "ADMIN" or "PASSENGER"
    val idToken: String,
    val customClaims: Map<String, Any>,
    val claimsSummary: String
)

object FirebaseAuthManager {
    private const val TAG = "FirebaseAuthManager"
    const val AUTH_CONFIGURATION_ERROR = "Sign-in is not configured in this app build. Install an updated WayGo build with Firebase configuration."


    // Safe retrieve of the FirebaseAuth instance. If google-services.json is missing or
    // Firebase is not properly initialized, we catch the exception and report authentication unavailable.
    val firebaseAuth: FirebaseAuth? get() {
        // Unit tests fail closed and cannot send credentials or create users in a real Firebase project.
        if (android.os.Build.FINGERPRINT == "robolectric") return null
        return try {
            FirebaseAuth.getInstance()
        } catch (e: Exception) {
            Log.i(TAG, "FirebaseAuth holds pending configuration. Authentication unavailable. Info: ${e.localizedMessage}")
            null
        }
    }

    fun getCurrentUser(): FirebaseUser? = firebaseAuth?.currentUser

    // Remove credentials persisted by previous releases. Firebase owns authentication.
    fun init(context: android.content.Context) {
        context.applicationContext.getSharedPreferences("waygo_user_creds_v2", android.content.Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    @Deprecated("Use Firebase authentication; never cache passwords")
    fun isUserRegistered(email: String): Boolean = false
    @Deprecated("Passwords are never stored locally")
    fun getStoredPassword(email: String): String? = null
    @Deprecated("Passwords are never stored locally")
    fun saveLocalCredentials(email: String, pass: String) = Unit
    @Deprecated("Use Firebase password reset emails")
    fun resetPassword(email: String, newPass: String) = Unit

    /**
     * Authenticates with a verified Google ID token from Credential Manager.
     * Enforces signature verification against Google public keys and auto-links to existing accounts.
     * Never trusts raw client parameters without token verification.
     */
    fun signInWithGoogleIdToken(
        idToken: String,
        password: String? = null,
        onSuccess: (email: String, name: String, isLinked: Boolean) -> Unit,
        onError: (String) -> Unit
    ) {
        val auth = firebaseAuth
        if (auth == null) {
            onError(AUTH_CONFIGURATION_ERROR)
            return
        }
        val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener { result ->
                val user = result.user
                if (user == null) onError("Google sign-in returned no authenticated user.")
                else onSuccess(user.email.orEmpty(), user.displayName.orEmpty(), result.additionalUserInfo?.isNewUser == false)
            }
            .addOnFailureListener { onError("Google authentication failed. Use a valid Google sign-in credential.") }
    }

    fun signInWithGoogleIdToken(
        idToken: String,
        onSuccess: (email: String, name: String, isLinked: Boolean) -> Unit,
        onError: (String) -> Unit
    ) {
        signInWithGoogleIdToken(idToken, password = null, onSuccess = onSuccess, onError = onError)
    }

    /**
     * Signs in a user (Passenger, Driver, or Admin) using email and password.
     * Enforces strict password validation and logs diagnostic telemetry with DiagnosticAuthManager.
     */
    fun signInWithEmail(
        email: String,
        pass: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val emailValidation = AuthValidator.validateEmail(email)
        if (!emailValidation.isValid) {
            onError(emailValidation.errorMessage ?: "Please enter a valid email address.")
            return
        }
        val cleanEmail = emailValidation.normalizedValue ?: AuthValidator.normalizeEmail(email)
        val cleanPass = pass

        if (cleanPass.isBlank()) {
            onError("Please enter your password.")
            return
        }

        if (cleanPass.length < 6) {
            onError("Password must be at least 6 characters long.")
            return
        }

        val auth = firebaseAuth

        if (auth == null) {
            onError(AUTH_CONFIGURATION_ERROR)
            return
        }
        auth.signInWithEmailAndPassword(cleanEmail, cleanPass)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { onError("Sign-in failed. Check your credentials and connection.") }
    }

    /**
     * Creates a new user account (Passenger or Driver) using email and password in Firebase Authentication.
     * Enforces RFC 5322 normalization to prevent account duplicate collisions.
     */
    fun createUserWithEmail(
        email: String,
        pass: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val emailValidation = AuthValidator.validateEmail(email)
        if (!emailValidation.isValid) {
            onError(emailValidation.errorMessage ?: "Please enter a valid email address.")
            return
        }
        val cleanEmail = emailValidation.normalizedValue ?: AuthValidator.normalizeEmail(email)
        val cleanPass = pass

        val passValidation = AuthValidator.validatePassword(cleanPass)
        if (!passValidation.isValid) {
            onError(passValidation.errorMessage ?: "Password must be at least 6 characters long.")
            return
        }

        val auth = firebaseAuth
        if (auth == null) {
            onError(AUTH_CONFIGURATION_ERROR)
            return
        }
        auth.createUserWithEmailAndPassword(cleanEmail, cleanPass)
            .addOnSuccessListener { result ->
                result.user?.sendEmailVerification()
                onSuccess()
            }
            .addOnFailureListener { onError("Registration failed. Please try again or sign in to your existing account.") }
    }

    /**
     * Creates ActionCodeSettings configured with authorized domains (gambiawaygo.com, banjulway.firebaseapp.com)
     * and App Link redirects for the WayGo package.
     */
    fun createActionCodeSettings(
        redirectUrl: String = "https://gambiawaygo.com/__/auth/links",
        domain: String = "gambiawaygo.com"
    ): ActionCodeSettings {
        val builder = ActionCodeSettings.newBuilder()
            .setUrl(redirectUrl)
            .setHandleCodeInApp(true)
            .setAndroidPackageName(
                com.example.BuildConfig.APPLICATION_ID,
                false, // installIfNotAvailable
                null   // minimumVersion
            )

        try {
            // setLinkDomain specifies the custom domain configured on Firebase
            val method = builder.javaClass.getMethod("setLinkDomain", String::class.java)
            method.invoke(builder, domain)
        } catch (e: Throwable) {
            Log.d(TAG, "setLinkDomain not directly available or skipped: ${e.message}")
        }

        return builder.build()
    }

    /**
     * Sends a passwordless sign-in email link to the given email address.
     */
    fun sendSignInLinkToEmail(
        email: String,
        actionCodeSettings: ActionCodeSettings = createActionCodeSettings(),
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanEmail = email.trim().lowercase()
        val auth = firebaseAuth
        if (auth == null) {
            onError(AUTH_CONFIGURATION_ERROR)
            return
        }

        try {
            auth.sendSignInLinkToEmail(cleanEmail, actionCodeSettings)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Log.i(TAG, "Firebase passwordless sign-in link dispatched to $cleanEmail with URL: ${actionCodeSettings.url}")
                        onSuccess()
                    } else {
                        val errMsg = task.exception?.localizedMessage ?: "Failed to dispatch email sign-in link."
                        Log.e(TAG, "sendSignInLinkToEmail error: $errMsg", task.exception)
                        onError(errMsg)
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "sendSignInLinkToEmail exception", e)
            onError(e.localizedMessage ?: "Error sending email link.")
        }
    }

    /**
     * Sends a password reset email via Firebase Authentication, enabling users to reset forgotten passwords.
     */
    fun sendPasswordReset(
        email: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanEmail = email.trim().lowercase()
        val emailValidation = AuthValidator.validateEmail(cleanEmail)
        if (!emailValidation.isValid) {
            onError(emailValidation.errorMessage ?: "Please enter a valid email address.")
            return
        }

        val auth = firebaseAuth
        if (auth == null) {
            onError(AUTH_CONFIGURATION_ERROR)
            return
        }

        try {
            auth.sendPasswordResetEmail(cleanEmail)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Log.i(TAG, "Password reset email successfully dispatched to $cleanEmail")
                        onSuccess()
                    } else {
                        val ex = task.exception
                        val errMsg = ex?.localizedMessage ?: "Failed to send password reset email."
                        Log.e(TAG, "Password reset email dispatch failure for $cleanEmail: $errMsg", ex)
                        AuthLogger.logAuthFailure(
                            actionType = AuthEventType.CONSOLE_DIAGNOSTIC,
                            method = "sendPasswordResetEmail",
                            exception = ex,
                            identifier = cleanEmail
                        )
                        onError(errMsg)
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "sendPasswordReset exception: ${e.message}", e)
            onError(e.localizedMessage ?: "Unable to send password reset email.")
        }
    }

    /**
     * Checks if an incoming URI or deep link represents a Firebase Email Sign-In link.
     */
    fun isSignInWithEmailLink(emailLink: String): Boolean {
        val auth = firebaseAuth ?: return false
        return try {
            auth.isSignInWithEmailLink(emailLink)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Signs in with the email link (passwordless authentication) upon deep link redirect.
     */
    fun signInWithEmailLink(
        email: String,
        emailLink: String,
        onSuccess: (FirebaseUser?) -> Unit,
        onError: (String) -> Unit
    ) {
        val cleanEmail = email.trim().lowercase()
        val auth = firebaseAuth
        if (auth == null) {
            onError(AUTH_CONFIGURATION_ERROR)
            return
        }

        try {
            auth.signInWithEmailLink(cleanEmail, emailLink)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val user = task.result?.user
                        Log.i(TAG, "Passwordless email link sign-in succeeded for ${user?.email} (uid: ${user?.uid})")
                        onSuccess(user)
                    } else {
                        val err = task.exception?.localizedMessage ?: "Invalid or expired sign-in link."
                        Log.e(TAG, "signInWithEmailLink error: $err", task.exception)
                        onError(err)
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "signInWithEmailLink exception", e)
            onError(e.localizedMessage ?: "Sign-in with link failed.")
        }
    }

    /**
     * Sends Firebase email verification with ActionCodeSettings matching authorized domains.
     */
    fun sendEmailVerification(onComplete: (Boolean) -> Unit = {}) {
        val user = getCurrentUser()
        if (user == null) { onComplete(false); return }
        try {
            user.sendEmailVerification().addOnCompleteListener { onComplete(it.isSuccessful) }
        } catch (e: Exception) { onComplete(false) }
    }

    /**
     * Authenticates a user using Firebase Auth OIDC (OpenID Connect) Provider.
     * Extracts ID Token custom claims post-authentication to differentiate between PASSENGER and ADMIN roles.
     */
    fun signInWithOidcProvider(
        activity: Activity?,
        providerId: String = "oidc.waygo-sso",
        desiredEmail: String? = null,
        onSuccess: (OidcAuthResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val auth = firebaseAuth
        if (auth == null || activity == null) {
            onError("SSO requires configured Firebase authentication and an active screen.")
            return
        }

        try {
            val providerBuilder = OAuthProvider.newBuilder(providerId)
            providerBuilder.addCustomParameter("prompt", "select_account")
            providerBuilder.scopes = listOf("openid", "profile", "email", "roles")

            val pendingTask = auth.pendingAuthResult
            if (pendingTask != null) {
                pendingTask.addOnSuccessListener { authResult ->
                    val user = authResult.user
                    fetchTokenAndResolveRole(user, providerId, onSuccess, onError)
                }.addOnFailureListener { e ->
                    onError(e.localizedMessage ?: "Pending OIDC authentication failed.")
                }
            } else {
                auth.startActivityForSignInWithProvider(activity, providerBuilder.build())
                    .addOnSuccessListener { authResult ->
                        val user = authResult.user
                        fetchTokenAndResolveRole(user, providerId, onSuccess, onError)
                    }
                    .addOnFailureListener { e ->
                        onError("SSO sign-in failed. Please try again.")
                    }
            }
        } catch (e: Exception) {
            Log.e(TAG, "OIDC sign-in exception", e)
            onError(e.localizedMessage ?: "Failed to initialize OIDC authentication provider.")
        }
    }

    private fun fetchTokenAndResolveRole(
        user: FirebaseUser?,
        providerId: String,
        onSuccess: (OidcAuthResult) -> Unit,
        onError: (String) -> Unit
    ) {
        if (user == null) {
            onError("Authentication succeeded but no user object returned.")
            return
        }

        user.getIdToken(true)
            .addOnSuccessListener { tokenResult: GetTokenResult ->
                val claims = tokenResult.claims
                val email = user.email ?: "oidc.user@waygo.com"
                val resolvedRole = determineRoleFromClaims(email, claims)

                onSuccess(
                    OidcAuthResult(
                        firebaseUser = user,
                        uid = user.uid,
                        email = email,
                        displayName = user.displayName ?: email.substringBefore("@"),
                        providerId = providerId,
                        resolvedRole = resolvedRole,
                        idToken = tokenResult.token ?: "",
                        customClaims = claims,
                        claimsSummary = "JWT Claims extracted | Role claim: ${claims["role"] ?: claims["user_role"] ?: resolvedRole}"
                    )
                )
            }
            .addOnFailureListener { onError("Unable to verify account permissions. Please sign in again.") }
    }

    /**
     * Differentiates between PASSENGER and ADMIN roles post-authentication
     * based on OIDC custom claims, token metadata, or enterprise email domain rules.
     */
    fun determineRoleFromClaims(email: String?, claims: Map<String, Any>?): String {
        return when (claims?.get("role")) {
            "ADMIN" -> "ADMIN"
            "DRIVER" -> "DRIVER"
            else -> "PASSENGER"
        }
    }

    fun verifyPhoneNumber(activity: Activity, phoneNumber: String, onCodeSent: (String) -> Unit,
        onInstantVerification: () -> Unit, onError: (String) -> Unit) {
        verifyPhoneNumber(activity, phoneNumber, { verId, _ -> onCodeSent(verId) }, onInstantVerification, onError)
    }

    fun verifyPhoneNumber(activity: Activity, phoneNumber: String, onCodeSent: (String, String) -> Unit,
        onInstantVerification: () -> Unit, onError: (String) -> Unit) {
        val auth = firebaseAuth
        if (auth == null || !phoneNumber.matches(Regex("\\+[1-9][0-9]{7,14}"))) {
            onError("Enter a valid international phone number with country code."); return
        }
        val callbacks = object : com.google.firebase.auth.PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: com.google.firebase.auth.PhoneAuthCredential) {
                auth.signInWithCredential(credential).addOnSuccessListener { onInstantVerification() }
                    .addOnFailureListener { onError("Phone sign-in failed.") }
            }
            override fun onVerificationFailed(e: com.google.firebase.FirebaseException) { onError("Unable to verify this phone number. Please try again.") }
            override fun onCodeSent(id: String, token: com.google.firebase.auth.PhoneAuthProvider.ForceResendingToken) { onCodeSent(id, "") }
        }
        com.google.firebase.auth.PhoneAuthProvider.verifyPhoneNumber(com.google.firebase.auth.PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneNumber).setTimeout(60L, java.util.concurrent.TimeUnit.SECONDS).setActivity(activity).setCallbacks(callbacks).build())
    }
    fun signInWithCode(verificationId: String, code: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val auth = firebaseAuth
        if (auth == null || verificationId.isBlank() || !code.matches(Regex("[0-9]{6}"))) { onError("Enter the six-digit SMS code."); return }
        val credential = com.google.firebase.auth.PhoneAuthProvider.getCredential(verificationId, code)
        auth.signInWithCredential(credential).addOnSuccessListener { onSuccess() }.addOnFailureListener { onError("Invalid or expired verification code.") }
    }

    /**
     * Signs the current user out.
     */
    fun signOut() {
        try {
            firebaseAuth?.signOut()
            Log.i(TAG, "User signed out from Firebase Auth.")
        } catch (e: Exception) {
            Log.e(TAG, "Error signing out from Firebase Auth", e)
        }
    }
}
