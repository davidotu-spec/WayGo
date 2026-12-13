package com.example.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object GoogleIdentity {
    suspend fun signIn(context: Context): Pair<String, String> {
        val resource = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        check(resource != 0) { "Google sign-in is not configured for this Firebase project." }
        val clientId = context.getString(resource)
        val option = GetSignInWithGoogleOption.Builder(clientId).build()
        val response = CredentialManager.create(context).getCredential(context,
            GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = response.credential
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            "Google did not return a valid identity credential."
        }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        return suspendCancellableCoroutine { continuation ->
            FirebaseAuthManager.signInWithGoogleIdToken(token,
                onSuccess = { email, name, _ -> if (continuation.isActive) continuation.resume(email to name) },
                onError = { error -> if (continuation.isActive) continuation.resumeWithException(IllegalStateException(error)) })
        }
    }
}
