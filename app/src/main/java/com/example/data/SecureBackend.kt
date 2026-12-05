package com.example.data

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** All financial and ride lifecycle authority resides in authenticated callable functions. */
object SecureBackend {
    suspend fun call(action: String, input: Map<String, Any?> = emptyMap()): Map<String, Any?> {
        val identity = FirebaseAuthManager.getCurrentUser()?.uid ?: error("Sign in to continue.")
        val endpoint = if (action == "beginCheckout") {
            check(input["provider"] == "STRIPE") { "Unsupported payment provider." }
            "waygoStripeCheckout"
        } else "waygoApi"
        return suspendCancellableCoroutine { continuation ->
            FirebaseFunctions.getInstance("us-central1").getHttpsCallable(endpoint)
                .call(mapOf("action" to action, "input" to input))
                .addOnSuccessListener { result ->
                    @Suppress("UNCHECKED_CAST")
                    val data = result.data as? Map<String, Any?>
                    if (continuation.isActive) {
                        if (FirebaseAuthManager.getCurrentUser()?.uid != identity) {
                            continuation.resumeWithException(IllegalStateException("The account changed during this operation."))
                        } else if (data != null) continuation.resume(data)
                        else continuation.resumeWithException(IllegalStateException("Invalid server response."))
                    }
                }
                .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
        }
    }

    private fun rideInput(request: ActiveRideRequest):Map<String,Any?> = mapOf(
        "requestId" to request.requestId,
        "pickupLocation" to mapOf("name" to request.pickupName,"latitude" to request.pickupLat,"longitude" to request.pickupLng),
        "destination" to mapOf("name" to request.dropoffName,"latitude" to request.dropoffLat,"longitude" to request.dropoffLng),
        "vehicleType" to request.vehicleType,"paymentMethod" to request.paymentMethod,"preferences" to request.preferences
    )
    suspend fun quote(request:ActiveRideRequest):Map<String,Any?> = call("quoteRide",rideInput(request))
    suspend fun ride(request:ActiveRideRequest):Map<String,Any?> {
        val quote=quote(request)
        check((quote["fareGmd"] as? Number)?.toInt()==request.fareGmd) { "The fare changed. Review and confirm the server quote again." }
        return call("createRide",rideInput(request)+mapOf("confirmedFareGmd" to request.fareGmd,"pricingVersion" to quote["pricingVersion"]))
    }
}
