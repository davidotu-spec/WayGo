package com.example.data

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Real-time event model representing a ride request status change.
 */
data class RideStatusEvent(
    val requestId: String,
    val status: String,
    val previousStatus: String? = null,
    val driverId: String? = null,
    val driverName: String? = null,
    val driverPhone: String? = null,
    val vehiclePlate: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    val request: ActiveRideRequest
)

/**
 * Real-time event model representing a live driver GPS telemetry update.
 */
data class DriverLocationEvent(
    val driverId: String,
    val latitude: Double,
    val longitude: Double,
    val bearing: Float = 0f,
    val speedMps: Float = 0f,
    val isOnline: Boolean = true,
    val isAvailable: Boolean = true,
    val timestamp: Long = System.currentTimeMillis(),
    val data: DriverLocationData
)

/** Authenticated polling of server-authorized, sanitized data. No simulated fleet fallback. */
class FirestoreRealtimeTrackingService(
    private val firestoreInstance: FirebaseFirestore? = null,
    private val forceOfflineMode: Boolean = false
) {
    companion object {
        const val COLLECTION_RIDE_REQUESTS = "active_ride_requests"
        const val COLLECTION_DRIVER_LOCATIONS = "driver_locations"
        private val sharedService by lazy { FirestoreRealtimeTrackingService() }
        fun getInstance() = sharedService
    }
    private val activeRideListeners = ConcurrentHashMap<String, ListenerRegistration>()
    private val activeDriverListeners = ConcurrentHashMap<String, ListenerRegistration>()
    private fun available() = !forceOfflineMode && FirebaseAuthManager.getCurrentUser() != null
    fun listenToRideRequestStatus(requestId: String, onUpdate: (ActiveRideRequest?) -> Unit, onError: ((Exception) -> Unit)? = null): ListenerRegistration? {
        stopListeningToRideRequest(requestId)
        if (!available() || requestId.isBlank()) { onUpdate(null); return null }
        val reg = RemotePolling.listen({ onUpdate(null); onError?.invoke(it) }) {
            onUpdate(SecureBackend.call("getRide", mapOf("requestId" to requestId)).ride())
        }
        if (reg != null) activeRideListeners[requestId] = reg
        return reg
    }
    fun rideRequestStatusFlow(requestId: String): Flow<ActiveRideRequest?> = callbackFlow {
        val reg = listenToRideRequestStatus(requestId, { trySend(it) }, { close(it) })
        awaitClose { reg?.remove() }
    }
    private fun ridesFlow(asDriver: Boolean = false): Flow<List<ActiveRideRequest>> = callbackFlow {
        if (!available()) { trySend(emptyList()); close(); return@callbackFlow }
        val reg = RemotePolling.listen({ close(it) }) { trySend(SecureBackend.call("listRides",mapOf("asDriver" to asDriver)).maps("rides").map { it.ride() }) }
        awaitClose { reg?.remove() }
    }
    fun passengerActiveRidesFlow(passengerId: String): Flow<List<ActiveRideRequest>> = ridesFlow()
    fun driverAssignedRideFlow(driverId: String): Flow<ActiveRideRequest?> = ridesFlow(true).map { it.firstOrNull { r -> r.status in listOf("ACCEPTED","ARRIVED","EN_ROUTE") } }
    fun allActiveRideRequestsFlow(): Flow<List<ActiveRideRequest>> = ridesFlow()
    fun stopListeningToRideRequest(requestId: String) { activeRideListeners.remove(requestId)?.remove() }
    fun listenToDriverLocation(driverId: String, onLocationUpdate: (DriverLocationData?) -> Unit, onError: ((Exception) -> Unit)? = null): ListenerRegistration? {
        stopTrackingDriver(driverId)
        if (!available() || driverId.isBlank()) { onLocationUpdate(null); return null }
        val reg = RemotePolling.listen({ onLocationUpdate(null); onError?.invoke(it) }) {
            @Suppress("UNCHECKED_CAST")
            val location = SecureBackend.call("driverLocation",mapOf("driverId" to driverId))["location"] as? Map<String, Any?>
            onLocationUpdate(location?.location())
        }
        if (reg != null) activeDriverListeners[driverId] = reg
        return reg
    }
    fun driverLocationFlow(driverId: String): Flow<DriverLocationData?> = callbackFlow {
        val reg = listenToDriverLocation(driverId,{ trySend(it) }, { close(it) }); awaitClose { reg?.remove() }
    }
    fun nearbyDriversFlow(pickupLat: Double, pickupLng: Double, radiusKm: Double = 10.0, vehicleTypeFilter: String? = null): Flow<List<DriverLocationData>> = callbackFlow {
        if (!available()) { trySend(emptyList()); close(); return@callbackFlow }
        val reg = RemotePolling.listen({ close(it) }) {
            trySend(SecureBackend.call("nearbyDrivers",mapOf("latitude" to pickupLat,"longitude" to pickupLng,"vehicleType" to vehicleTypeFilter)).maps("drivers").map { it.location() })
        }; awaitClose { reg?.remove() }
    }
    fun allOnlineDriversFlow(): Flow<List<DriverLocationData>> = callbackFlow {
        if (!available()) { trySend(emptyList()); close(); return@callbackFlow }
        val reg = RemotePolling.listen({ close(it) }) { trySend(SecureBackend.call("allOnlineDrivers").maps("drivers").map { it.location() }) }
        awaitClose { reg?.remove() }
    }
    fun stopTrackingDriver(driverId: String) { activeDriverListeners.remove(driverId)?.remove() }
    fun publishDriverLocation(driverId: String, driverName: String, driverPhone: String, vehicleType: String, vehiclePlate: String,
        latitude: Double, longitude: Double, bearing: Float = 0f, speedMps: Float = 0f, isOnline: Boolean = true, isAvailable: Boolean = true,
        onComplete: (Boolean) -> Unit = {}) {
        if (!available()) { onComplete(false); return }
        RemotePolling.once({ onComplete(false) }) {
            SecureBackend.call("updateLocation",mapOf("latitude" to latitude,"longitude" to longitude,"bearing" to bearing,"speedMps" to speedMps,"isOnline" to isOnline))
            onComplete(true)
        }
    }
    fun updateRideRequestStatus(requestId: String, newStatus: String, driverId: String? = null, driverName: String? = null,
        driverPhone: String? = null, vehiclePlate: String? = null, onComplete: (Boolean) -> Unit = {}) =
        FirestoreRideService.updateRideRequestStatus(requestId,newStatus,driverId,driverName,driverPhone,vehiclePlate,onComplete)
    fun removeAllListeners() { activeRideListeners.values.forEach { it.remove() }; activeDriverListeners.values.forEach { it.remove() }; activeRideListeners.clear();activeDriverListeners.clear() }
    fun getActiveRideListenersCount() = activeRideListeners.size
    fun getActiveDriverListenersCount() = activeDriverListeners.size
}
/**
 * Extension function to safely convert a Firestore DocumentSnapshot into an ActiveRideRequest.
 */
fun DocumentSnapshot.toActiveRideRequest(): ActiveRideRequest? {
    return ActiveRideRequest.fromFirestore(this)
}

/**
 * Extension function to safely convert a Firestore DocumentSnapshot into DriverLocationData.
 */
fun DocumentSnapshot.toDriverLocationData(): DriverLocationData? {
    if (!exists()) return null
    return try {
        val lat = getDouble("latitude") ?: return null
        val lng = getDouble("longitude") ?: return null
        DriverLocationData(
            driverId = getString("driverId") ?: id,
            driverName = getString("driverName") ?: "WayGo Fleet Driver",
            driverPhone = getString("driverPhone") ?: "+220 7000000",
            vehicleType = getString("vehicleType") ?: "CAR",
            vehiclePlate = getString("vehiclePlate") ?: "BJL 1234 A",
            latitude = lat,
            longitude = lng,
            bearing = getDouble("bearing")?.toFloat() ?: 0f,
            speedMps = getDouble("speedMps")?.toFloat() ?: 0f,
            isOnline = getBoolean("isOnline") ?: true,
            isAvailable = getBoolean("isAvailable") ?: true,
            rating = getDouble("rating") ?: 4.9,
            lastUpdated = getLong("lastUpdated") ?: System.currentTimeMillis(),
            geohash = getString("geohash") ?: GeoUtils.encodeGeohash(lat, lng),
            distanceFromPickupKm = getDouble("distanceFromPickupKm") ?: 0.0
        )
    } catch (e: Exception) {
        Log.e("toDriverLocationData", "Error parsing DriverLocationData from document $id: ${e.localizedMessage}")
        null
    }
}
