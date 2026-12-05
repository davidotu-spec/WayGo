package com.example.data

import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.*

internal object RemotePolling {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    fun listen(onError: (Exception) -> Unit = {}, block: suspend () -> Unit): ListenerRegistration? {
        val uid = FirebaseAuthManager.getCurrentUser()?.uid ?: return null
        val job = scope.launch {
            while (isActive && FirebaseAuthManager.getCurrentUser()?.uid == uid) {
                try { block() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { onError(e) }
                delay(5000)
            }
        }
        return ListenerRegistration { job.cancel() }
    }
    fun once(onError: (Exception) -> Unit = {}, block: suspend () -> Unit) {
        val uid = FirebaseAuthManager.getCurrentUser()?.uid
        if(uid==null) { onError(IllegalStateException("Sign in to continue."));return }
        scope.launch { try {
            check(FirebaseAuthManager.getCurrentUser()?.uid==uid) { "The account changed." }
            block() } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(e) } }
    }
}
