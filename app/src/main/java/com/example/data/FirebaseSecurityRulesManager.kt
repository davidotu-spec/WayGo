package com.example.data

import android.util.Log

/**
 * Data model describing security policies and permissions for a specific Firestore collection in WayGo.
 */
data class CollectionSecurityRule(
    val collectionName: String,
    val description: String,
    val readAccess: String,
    val writeAccess: String,
    val requiredFields: List<String>,
    val allowedRoles: List<String>,
    val isSyncEnabled: Boolean = true,
    val status: String = "REQUIRES_DEPLOYMENT_VERIFICATION"
)

/**
 * Audit result from testing security rule assertions against a collection.
 */
data class SecurityAuditResult(
    val collectionName: String,
    val testName: String,
    val passed: Boolean,
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * FirebaseSecurityRulesManager oversees client-side security rule verification,
 * maintains the canonical Firestore security rules configuration, and exposes
 * diagnostic telemetry for the WayGo administration and developer consoles.
 */
object FirebaseSecurityRulesManager {
    private const val TAG = "FirebaseSecurityRules"

    const val RULES_VERSION = "2.4.0 (WayGo 2026 Production)"
    const val RULES_SYNC_DATE = "August 2026"

    /**
     * Canonical list of Firestore Collections and their enforced security policies.
     */
    val collectionRules: List<CollectionSecurityRule> = listOf(
        CollectionSecurityRule(
            collectionName = "ride_requests",
            description = "Primary Cloud Firestore collection storing passenger ride requests, including pickup location, destination, passenger user ID, vehicle type choice, and ride status.",
            readAccess = "Authenticated Users (Drivers filter vicinity; Passengers stream active ride)",
            writeAccess = "Passenger (create/cancel), Assigned Driver (status/accept), Admin (full override)",
            requiredFields = listOf("requestId", "passengerId", "pickupLocation", "destination", "vehicleType", "status"),
            allowedRoles = listOf("PASSENGER", "DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "rides",
            description = "Web Admin Portal (https://waygowebadminportal.com/) operational fleet, live dispatches, and mirrored ride requests ledger.",
            readAccess = "Authenticated Users & Web Administrators",
            writeAccess = "Passenger, Assigned Driver, or Web Administrator",
            requiredFields = listOf("requestId", "passengerId", "pickupName", "dropoffName", "vehicleType", "status"),
            allowedRoles = listOf("PASSENGER", "DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "active_ride_requests",
            description = "Real-time dispatch, active lifecycle state, and geo-matching for ride bookings across Gambia.",
            readAccess = "Authenticated Users (Drivers filter vicinity; Passengers stream active ride)",
            writeAccess = "Passenger (create/cancel), Assigned Driver (status/accept), Admin (full override)",
            requiredFields = listOf("requestId", "passengerId", "pickupLat", "pickupLng", "dropoffLat", "dropoffLng", "fareGmd", "status"),
            allowedRoles = listOf("PASSENGER", "DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "driver_locations",
            description = "High-frequency live telemetry and GPS coordinates for active partner drivers in Banjul/Kanifing.",
            readAccess = "Authenticated Users (Live map clustering and dispatch search)",
            writeAccess = "Authenticated Driver matching driverId or Administrator",
            requiredFields = listOf("driverId", "latitude", "longitude", "isOnline", "vehicleType"),
            allowedRoles = listOf("DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "driver_onboardings",
            description = "Driver verification applications, license uploads, and partner onboarding dossiers.",
            readAccess = "Owner Driver or Administrator",
            writeAccess = "Owner Driver (apply with status PENDING), Administrator (Approve/Reject/Verify)",
            requiredFields = listOf("id", "name", "phone", "vehicleType", "vehiclePlate", "approvalStatus"),
            allowedRoles = listOf("DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "trips_history",
            description = "Permanent ledger of completed, cancelled, and billed ride transactions.",
            readAccess = "Trip Passenger, Assigned Driver, or Administrator",
            writeAccess = "Trip Participants (on completion) and Administrator; Passenger can update rating/review",
            requiredFields = listOf("id", "passengerName", "driverId", "fareGmd", "status", "timestamp"),
            allowedRoles = listOf("PASSENGER", "DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "trip_ratings",
            description = "Star ratings, driver compliments, safety feedback, and passenger reviews.",
            readAccess = "Authenticated Users & Administrators",
            writeAccess = "Verified Passenger of completed trip; Admin edit/delete only",
            requiredFields = listOf("id", "tripId", "driverId", "rating", "timestamp"),
            allowedRoles = listOf("PASSENGER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "trip_chats/{tripId}/messages",
            description = "In-ride encrypted direct communication between passenger and matched driver.",
            readAccess = "Trip Participants (Passenger, Driver) or Admin Support",
            writeAccess = "Authenticated Message Sender (size <= 1000 characters)",
            requiredFields = listOf("id", "tripId", "senderId", "senderRole", "message", "timestamp"),
            allowedRoles = listOf("PASSENGER", "DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "users",
            description = "Secure profile metadata, contact information, and account settings.",
            readAccess = "User Owner (UID/Email match) or Administrator",
            writeAccess = "User Owner or Administrator",
            requiredFields = listOf("id", "email", "name", "role"),
            allowedRoles = listOf("PASSENGER", "DRIVER", "ADMIN")
        ),
        CollectionSecurityRule(
            collectionName = "audit_logs",
            description = "Security, compliance, and dispute resolution audit trail.",
            readAccess = "Administrator only",
            writeAccess = "Administrator only",
            requiredFields = listOf("id", "actorId", "action", "timestamp"),
            allowedRoles = listOf("ADMIN")
        )
    )

    /**
     * Validates an active ride request payload prior to Firestore submission.
     */
    fun validateRideRequestWrite(request: ActiveRideRequest): Pair<Boolean, String> {
        if (request.requestId.isBlank()) return false to "Security Rule Violation: 'requestId' cannot be empty"
        if (request.passengerId.isBlank()) return false to "Security Rule Violation: 'passengerId' cannot be empty"
        if (request.pickupLat !in -90.0..90.0 || request.pickupLng !in -180.0..180.0) {
            return false to "Security Rule Violation: Invalid pickup coordinates/latitude (${request.pickupLat}, ${request.pickupLng})"
        }
        if (request.dropoffLat !in -90.0..90.0 || request.dropoffLng !in -180.0..180.0) {
            return false to "Security Rule Violation: Invalid dropoff coordinates (${request.dropoffLat}, ${request.dropoffLng})"
        }
        if (request.fareGmd <= 0) return false to "Security Rule Violation: 'fareGmd' must be positive integer"
        return true to "Validation passed: Compliant with Firestore Security Rules"
    }

    /**
     * Validates a driver location update payload prior to Firestore submission.
     */
    fun validateDriverLocationWrite(location: DriverLocationData): Pair<Boolean, String> {
        if (location.driverId.isBlank()) return false to "Security Rule Violation: 'driverId' cannot be empty"
        if (location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0) {
            return false to "Security Rule Violation: Invalid GPS coordinates (${location.latitude}, ${location.longitude})"
        }
        return true to "Validation passed: Compliant with Driver Telematics Security Rules"
    }

    /**
     * Executes an automated security rules audit suite across all WayGo collection schemas.
     */
    fun runSecurityAuditSuite(): List<SecurityAuditResult> {
        return listOf(SecurityAuditResult(
            collectionName = "all",
            testName = "Deployed policy verification",
            passed = false,
            details = "Not tested by this client. Run npm run test:security for repository rules and verify deployment separately."
        ))
    }

    /**
     * Complete raw Firestore Security Rules content for inspection in app.
     */
    fun getRawSecurityRulesDefinition(): String =
        "See firestore.rules in the repository. This client cannot inspect deployed rules. Run npm run test:security to test the repository policy."
}
