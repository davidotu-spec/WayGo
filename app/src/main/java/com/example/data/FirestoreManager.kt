package com.example.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore

object FirestoreManager {
    private const val TAG = "FirestoreManager"

    const val DEFAULT_DATABASE_NAME = "(default)"
    const val TARGET_DATABASE_ID = "(default)"
    val firestore: FirebaseFirestore? by lazy {
        if (android.os.Build.FINGERPRINT == "robolectric") return@lazy null
        try {
            FirebaseFirestore.getInstance(com.example.BuildConfig.FIRESTORE_DATABASE_ID).apply {
                firestoreSettings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
                    .setPersistenceEnabled(false).build()
            }
        } catch (e: Exception) { null }
    }
    @Deprecated("One explicitly configured database is used; no cross-database mirroring")
    val legacyAiStudioFirestore: FirebaseFirestore? = null

    /**
     * Health check verifying real-time sync with Firebase and https://waygowebadminportal.com/.
     */
    fun checkWebAdminPortalSyncStatus(onResult: (Boolean, String) -> Unit) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onResult(false, "Sign in to check server connectivity."); return }
        RemotePolling.once({ onResult(false, "Unable to reach the authenticated backend.") }) {
            SecureBackend.call("listRides"); onResult(true, "Authenticated backend is reachable.")
        }
    }

    /**
     * Stores or updates passenger or driver profile information in the 'users' collection in Firestore.
     */
    fun saveUserProfileToFirestore(
        profile: UserProfileEntity,
        role: String = "PASSENGER",
        onComplete: (Boolean) -> Unit = {}
    ) {
        saveUserProfileToFirestore(
            userId = profile.id,
            displayName = profile.name,
            phoneNumber = profile.phone,
            email = profile.email,
            photoUri = profile.photoUri,
            role = role,
            onComplete = onComplete
        )
    }

    /**
     * Stores or updates passenger or driver profile information in the 'users' collection in Firestore.
     */
    fun saveUserProfileToFirestore(
        userId: String,
        displayName: String,
        phoneNumber: String,
        email: String,
        photoUri: String? = null,
        role: String = "PASSENGER",
        onComplete: (Boolean) -> Unit = {}
    ) {
        val cleanUid = FirebaseAuthManager.getCurrentUser()?.uid
        if (cleanUid == null) { onComplete(false); return }
        val userData = hashMapOf<String, Any?>(
            "uid" to cleanUid,
            "displayName" to displayName,
            "name" to displayName,
            "phoneNumber" to phoneNumber,
            "phone" to phoneNumber,
            "email" to email,
            "photoUri" to photoUri,
            "photoUrl" to photoUri,
            "updatedAt" to System.currentTimeMillis()
        )

        val db = firestore
        if (db == null) {
            Log.w(TAG, "Simulating Local Firestore Save for user profile in 'users' collection: $cleanUid ($displayName)")
            onComplete(false)
            return
        }

        try {
            Log.d(TAG, "Writing profile to Firestore 'users' collection for UID: $cleanUid")
            db.collection("users")
                .document(cleanUid)
                .set(userData, com.google.firebase.firestore.SetOptions.merge())
                .addOnSuccessListener {
                    Log.i(TAG, "Firestore 'users' document written successfully for: $cleanUid")
                    onComplete(true)
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Firestore write to 'users' collection unavailable (${e.localizedMessage}). Proceeding with local offline profile.")
                    onComplete(false)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Firestore saveUserProfile exception: ${e.localizedMessage}. Proceeding with local offline profile.")
            onComplete(false)
        }
    }

    /**
     * Deletes user profile document from the 'users' collection in Firestore.
     */
    fun deleteUserProfileFromFirestore(
        userId: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val cleanUid = userId.ifBlank { FirebaseAuthManager.getCurrentUser()?.uid ?: "current_passenger" }
        val db = firestore
        if (db == null) {
            Log.w(TAG, "Simulating local delete for user profile in Firestore: $cleanUid")
            onComplete(false)
            return
        }

        try {
            Log.d(TAG, "Deleting profile document from Firestore 'users' collection for UID: $cleanUid")
            db.collection("users")
                .document(cleanUid)
                .delete()
                .addOnSuccessListener {
                    Log.i(TAG, "Firestore 'users' document deleted successfully for: $cleanUid")
                    onComplete(true)
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Firestore delete from 'users' collection failed: ${e.localizedMessage}")
                    onComplete(false)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Firestore deleteUserProfile exception: ${e.localizedMessage}")
            onComplete(false)
        }
    }

    /**
     * Fetches user profile from Firestore 'users' collection.
     */
    fun fetchUserProfileFromFirestore(
        userId: String,
        onComplete: (UserProfileEntity?) -> Unit
    ) {
        val cleanUid = userId.ifBlank { FirebaseAuthManager.getCurrentUser()?.uid ?: "current_passenger" }
        val db = firestore
        if (db == null) {
            onComplete(null)
            return
        }

        try {
            db.collection("users")
                .document(cleanUid)
                .get()
                .addOnSuccessListener { doc ->
                    if (doc != null && doc.exists()) {
                        val name = doc.getString("displayName") ?: doc.getString("name") ?: "Passenger"
                        val phone = doc.getString("phoneNumber") ?: doc.getString("phone") ?: ""
                        val email = doc.getString("email") ?: ""
                        val photoUri = doc.getString("photoUri") ?: doc.getString("photoUrl")
                        val profile = UserProfileEntity(
                            id = "current_passenger",
                            name = name,
                            phone = phone,
                            email = email,
                            photoUri = photoUri
                        )
                        onComplete(profile)
                    } else {
                        onComplete(null)
                    }
                }
                .addOnFailureListener {
                    onComplete(null)
                }
        } catch (e: Exception) {
            onComplete(null)
        }
    }

    /**
     * Stashes driver application onboarding details to the Firebase Firestore 'driver_onboardings' collection.
     */
    fun saveDriverOnboarding(
        driverId: String,
        name: String,
        phone: String,
        vehicleType: String,
        vehiclePlate: String,
        driverLicense: String,
        verificationInfo: String,
        documentUri: String? = null,
        onComplete: (Boolean) -> Unit
    ) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(false); return }
        RemotePolling.once({ onComplete(false) }) {
            SecureBackend.call("submitOnboarding", mapOf("name" to name,"phone" to phone,"vehicleType" to vehicleType,"vehiclePlate" to vehiclePlate,"driverLicense" to driverLicense))
            onComplete(true)
        }
    }

    /**
     * Stashes completed trip details to the Firebase Firestore 'trips_history' collection.
     */
    fun saveTripToFirestore(
        trip: TripEntity,
        onComplete: (Boolean) -> Unit
    ) {
        // Histories and settlement are created only by server lifecycle transitions.
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(false); return }
        RemotePolling.once({ onComplete(false) }) {
            val remote = SecureBackend.call("getRide", mapOf("requestId" to trip.id))
            onComplete(remote["status"] == trip.status)
        }
    }

    /**
     * Stashes passenger driver rating feedback directly to the Firebase Firestore 'trip_ratings' collection.
     */
    fun saveTripRatingToFirestore(
        tripId: String,
        driverId: String,
        driverName: String,
        passengerName: String,
        stars: Int,
        reviewComment: String,
        reviewTags: String,
        tipGmd: Int,
        onComplete: (Boolean) -> Unit
    ) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(false); return }
        RemotePolling.once({ onComplete(false) }) {
            SecureBackend.call("rateRide", mapOf("requestId" to tripId,"stars" to stars,"comment" to reviewComment)); onComplete(true)
        }
    }

    /**
     * Fetches trip history from the Firebase Firestore 'trips_history' collection.
     */
    fun fetchTripHistoryFromFirestore(
        onComplete: (List<TripEntity>) -> Unit
    ) {
        if (FirebaseAuthManager.getCurrentUser() == null) { onComplete(emptyList()); return }
        RemotePolling.once({ onComplete(emptyList()) }) {
            val passenger = SecureBackend.call("listRides").maps("rides")
            val driver = SecureBackend.call("listRides", mapOf("asDriver" to true)).maps("rides")
            onComplete((passenger + driver).distinctBy { it["requestId"] }.filter { it["status"] in listOf("COMPLETED","CANCELLED") }
                .map { it.ride().trip().copy(rating = it.number("rating").toInt(), commissionGmd = it.number("commissionGmd").toInt(), reviewComment = it.string("reviewComment")) })
        }
    }

    /**
     * Sends a chat message to Firestore under a trip-specific chat sub-collection.
     */
    fun sendChatMessage(msg: ChatMessage,onComplete:(Boolean)->Unit) {
        if(FirebaseAuthManager.getCurrentUser()==null){onComplete(false);return}
        RemotePolling.once({onComplete(false)}) {
            SecureBackend.call("sendMessage",mapOf("requestId" to msg.tripId,"messageId" to msg.id,"message" to msg.message))
            onComplete(true)
        }
    }

    /**
     * Listens real-time to messages for a specific ride/trip.
     */
    fun listenToChatMessages(
        tripId: String,
        onUpdate: (List<ChatMessage>) -> Unit
    ): com.google.firebase.firestore.ListenerRegistration? {
        val db = firestore ?: return null

        return try {
            db.collection("trip_chats")
                .document(tripId)
                .collection("messages")
                .orderBy("timestamp")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        Log.e(TAG, "Listen failed for chat: $tripId", error)
                        return@addSnapshotListener
                    }

                    if (snapshot != null) {
                        val messages = mutableListOf<ChatMessage>()
                        for (doc in snapshot.documents) {
                            try {
                                val id = doc.getString("id") ?: doc.id
                                val tId = doc.getString("tripId") ?: tripId
                                val sId = doc.getString("senderId") ?: ""
                                val sName = doc.getString("senderName") ?: ""
                                val sRole = doc.getString("senderRole") ?: ""
                                val msgTxt = doc.getString("message") ?: ""
                                val ts = doc.getLong("timestamp") ?: System.currentTimeMillis()

                                messages.add(
                                    ChatMessage(
                                        id = id,
                                        tripId = tId,
                                        senderId = sId,
                                        senderName = sName,
                                        senderRole = sRole,
                                        message = msgTxt,
                                        timestamp = ts
                                    )
                                )
                            } catch (e: Exception) {
                                Log.e(TAG, "Error parsing chat message doc: ${e.localizedMessage}")
                            }
                        }
                        onUpdate(messages)
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error registration for chat: ${e.localizedMessage}")
            null
        }
    }
}

/**
 * Data representation for Passenger-Driver real-time coordinate chat messages.
 */
data class ChatMessage(
    val id: String = "",
    val tripId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderRole: String = "", // "PASSENGER" or "DRIVER"
    val message: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

