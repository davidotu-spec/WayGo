package com.example.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlin.math.*

/**
 * Data representation for real-time Driver Locations in Firestore.
 */
data class DriverLocationData(
    val driverId: String = "",
    val driverName: String = "",
    val driverPhone: String = "",
    val vehicleType: String = "CAR",
    val vehiclePlate: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val bearing: Float = 0f,
    val speedMps: Float = 0f,
    val isOnline: Boolean = true,
    val isAvailable: Boolean = true,
    val rating: Double = 4.9,
    val lastUpdated: Long = System.currentTimeMillis(),
    val geohash: String = GeoUtils.encodeGeohash(latitude, longitude),
    val distanceFromPickupKm: Double = 0.0
)

/**
 * GeoUtils provides helper functions for Haversine distance calculations,
 * bounding box queries, and Geohash encoding to enable GeoQuery capabilities in Firestore.
 */
object GeoUtils {
    private const val EARTH_RADIUS_KM = 6371.0
    private const val BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"

    /**
     * Calculates the Haversine distance in kilometers between two GPS coordinates.
     */
    fun haversineDistanceKm(
        lat1: Double, lng1: Double,
        lat2: Double, lng2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_KM * c
    }

    /**
     * Computes bounding box latitude and longitude ranges for a given center coordinate and radius in kilometers.
     */
    fun getBoundingBox(lat: Double, lng: Double, radiusKm: Double): Pair<Pair<Double, Double>, Pair<Double, Double>> {
        val latChange = radiusKm / EARTH_RADIUS_KM * (180.0 / Math.PI)
        val lngChange = radiusKm / (EARTH_RADIUS_KM * cos(Math.toRadians(lat))) * (180.0 / Math.PI)

        val minLat = lat - latChange
        val maxLat = lat + latChange
        val minLng = lng - lngChange
        val maxLng = lng + lngChange

        return Pair(Pair(minLat, maxLat), Pair(minLng, maxLng))
    }

    /**
     * Encodes a latitude and longitude into a standard 8-character Geohash string.
     */
    fun encodeGeohash(lat: Double, lng: Double, precision: Int = 7): String {
        var latMin = -90.0
        var latMax = 90.0
        var lngMin = -180.0
        var lngMax = 180.0

        val geohash = StringBuilder()
        var isEven = true
        var bit = 0
        var ch = 0

        while (geohash.length < precision) {
            if (isEven) {
                val mid = (lngMin + lngMax) / 2.0
                if (lng >= mid) {
                    ch = ch or (1 shl (4 - bit))
                    lngMin = mid
                } else {
                    lngMax = mid
                }
            } else {
                val mid = (latMin + latMax) / 2.0
                if (lat >= mid) {
                    ch = ch or (1 shl (4 - bit))
                    latMin = mid
                } else {
                    latMax = mid
                }
            }

            isEven = !isEven
            if (bit < 4) {
                bit++
            } else {
                geohash.append(BASE32[ch])
                bit = 0
                ch = 0
            }
        }
        return geohash.toString()
    }
}

/**
 * Service managing Firestore operations for active ride requests and GeoQuery driver matching.
 */
object FirestoreRideService {
    const val COLLECTION_RIDE_REQUESTS = "ride_requests"
    const val COLLECTION_ACTIVE_RIDE_REQUESTS = "active_ride_requests"
    const val COLLECTION_RIDES = "rides"
    val db: FirebaseFirestore? get() = FirestoreManager.firestore
    val realtimeService get() = FirestoreRealtimeTrackingService.getInstance()

    fun createRideRequest(request: ActiveRideRequest, onComplete: (Boolean, String?) -> Unit) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(false, null); return }
        RemotePolling.once({ onComplete(false, null) }) {
            val data = SecureBackend.ride(request)
            onComplete(true, data["requestId"] as? String)
        }
    }
    fun saveRideRequestToFirestore(request: ActiveRideRequest, onComplete: (Boolean, String?) -> Unit) = createRideRequest(request, onComplete)
    fun getRideRequestById(requestId: String, onResult: (ActiveRideRequest?) -> Unit) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onResult(null); return }
        RemotePolling.once({ onResult(null) }) { onResult(SecureBackend.call("getRide", mapOf("requestId" to requestId)).ride()) }
    }
    fun queryRideRequestsByStatus(status: String, onResult: (List<ActiveRideRequest>) -> Unit) {
        RemotePolling.once({ onResult(emptyList()) }) { onResult(SecureBackend.call("listRides", mapOf("status" to status)).maps("rides").map { it.ride() }) }
    }
    fun queryRideRequestsByStatus(status: RideStatus, onResult: (List<ActiveRideRequest>) -> Unit) = queryRideRequestsByStatus(status.value, onResult)
    fun queryRideRequestsForPassenger(passengerId: String, onResult: (List<ActiveRideRequest>) -> Unit) {
        RemotePolling.once({ onResult(emptyList()) }) { onResult(SecureBackend.call("listRides").maps("rides").map { it.ride() }) }
    }
    fun updateRideRequestStatus(requestId: String, status: String, driverId: String? = null, driverName: String? = null,
        driverPhone: String? = null, vehiclePlate: String? = null, onComplete: (Boolean) -> Unit = {}) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(false); return }
        RemotePolling.once({ onComplete(false) }) {
            SecureBackend.call(if (status == "ACCEPTED") "acceptRide" else "transitionRide", mapOf("requestId" to requestId, "status" to status))
            onComplete(true)
        }
    }
    fun updateDriverLocation(driverId: String, driverName: String, driverPhone: String, vehicleType: String, vehiclePlate: String,
        latitude: Double, longitude: Double, isOnline: Boolean = true, isAvailable: Boolean = true, rating: Double = 4.9, onComplete: (Boolean) -> Unit = {}) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(false); return }
        RemotePolling.once({ onComplete(false) }) {
            SecureBackend.call("updateLocation", mapOf("latitude" to latitude,"longitude" to longitude,"isOnline" to isOnline)); onComplete(true)
        }
    }
    fun queryNearbyDrivers(pickupLat: Double, pickupLng: Double, radiusKm: Double = 10.0, vehicleTypeFilter: String? = null, onComplete: (List<DriverLocationData>) -> Unit) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(emptyList()); return }
        RemotePolling.once({ onComplete(emptyList()) }) {
            val result = SecureBackend.call("nearbyDrivers", mapOf("latitude" to pickupLat,"longitude" to pickupLng,"vehicleType" to vehicleTypeFilter))
            onComplete(result.maps("drivers").map { it.location() })
        }
    }
    fun listenToDriverLocation(driverId: String, onLocationUpdate: (DriverLocationData?) -> Unit): ListenerRegistration? = realtimeService.listenToDriverLocation(driverId, onLocationUpdate)
    fun listenToRideRequest(requestId: String, onUpdate: (ActiveRideRequest?) -> Unit): ListenerRegistration? =
        RemotePolling.listen({ onUpdate(null) }) { onUpdate(SecureBackend.call("getRide", mapOf("requestId" to requestId)).ride()) }
    fun listenForNearbyRideRequests(driverLat: Double, driverLng: Double, vehicleTypeFilter: String? = null, radiusKm: Double = 15.0,
        onRequestsChanged: (List<ActiveRideRequest>) -> Unit): ListenerRegistration? =
        RemotePolling.listen({ onRequestsChanged(emptyList()) }) { onRequestsChanged(SecureBackend.call("availableRides").maps("rides").map { it.ride() }) }
}
