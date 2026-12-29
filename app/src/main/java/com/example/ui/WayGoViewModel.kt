package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.utils.AuthValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

data class PendingProfileCompletion(
    val uid: String,
    val email: String,
    val initialName: String = "",
    val initialPhone: String = "",
    val role: String = "PASSENGER"
)

class WayGoViewModel(
    private val repository: WayGoRepository,
    private val sharedPrefs: android.content.SharedPreferences? = null
) : ViewModel() {

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    init {
        val savedTheme = sharedPrefs?.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        _themeMode.value = try {
            ThemeMode.valueOf(savedTheme)
        } catch (e: Exception) {
            ThemeMode.SYSTEM
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        sharedPrefs?.edit()?.putString("theme_mode", mode.name)?.apply()
    }

    // General app states
    val userProfile = repository.userProfileFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    private val _isSavingProfile = MutableStateFlow(false)
    val isSavingProfile: StateFlow<Boolean> = _isSavingProfile.asStateFlow()

    private val _isDeletingProfile = MutableStateFlow(false)
    val isDeletingProfile: StateFlow<Boolean> = _isDeletingProfile.asStateFlow()

    private val _profileOperationMessage = MutableStateFlow("")
    val profileOperationMessage: StateFlow<String> = _profileOperationMessage.asStateFlow()

    val allDrivers = repository.allDriversFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allTrips = repository.allTripsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val activeTrip = repository.activeTripFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val allSavedPlaces = repository.allSavedPlacesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _oneTapBookingDestination = MutableStateFlow<SavedPlaceEntity?>(null)
    val oneTapBookingDestination: StateFlow<SavedPlaceEntity?> = _oneTapBookingDestination.asStateFlow()

    fun selectOneTapDestination(savedPlace: SavedPlaceEntity) {
        _oneTapBookingDestination.value = savedPlace
    }

    fun clearOneTapDestination() {
        _oneTapBookingDestination.value = null
    }

    val supportMessages = repository.allSupportMessagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val allScheduledRides = repository.allScheduledRidesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Room Past Ride History Table Flow
    val allPastRides = repository.allPastRidesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun recordPastRide(ride: PastRideHistoryEntity) {
        viewModelScope.launch {
            repository.savePastRide(ride)
        }
    }

    fun deletePastRide(rideId: String) {
        viewModelScope.launch {
            repository.deletePastRide(rideId)
        }
    }

    fun clearAllPastRides() {
        viewModelScope.launch {
            repository.clearAllPastRides()
        }
    }

    // Firestore Trip History states
    private val _firestoreTrips = MutableStateFlow<List<TripEntity>>(emptyList())
    val firestoreTrips: StateFlow<List<TripEntity>> = _firestoreTrips.asStateFlow()

    private val _firestoreIsLoading = MutableStateFlow(false)
    val firestoreIsLoading: StateFlow<Boolean> = _firestoreIsLoading.asStateFlow()

    private val _firestoreStatusMessage = MutableStateFlow<String?>(null)
    val firestoreStatusMessage: StateFlow<String?> = _firestoreStatusMessage.asStateFlow()

    // Simulated Connection Quality states for offline local caching
    private val _isConnectionPoor = MutableStateFlow(false)
    val isConnectionPoor: StateFlow<Boolean> = _isConnectionPoor.asStateFlow()

    private val _localCachingStatus = MutableStateFlow("All stats synced and cached locally in Room.")
    val localCachingStatus: StateFlow<String> = _localCachingStatus.asStateFlow()

    fun toggleConnectionQuality() {
        _isConnectionPoor.value = !_isConnectionPoor.value
        if (_isConnectionPoor.value) {
            _localCachingStatus.value = "Poor connection. Using local Room database cached stats."
            _firestoreStatusMessage.value = "Poor mobile data connection. Loading local cache..."
        } else {
            _localCachingStatus.value = "Connection restored. Syncing with Firestore Cloud."
            _firestoreStatusMessage.value = "Connection restored. Syncing..."
            refreshTripHistoryFromFirestore()
        }
    }

    // Broadcasting / Nearest Driver states
    private val _broadcastDrivers = MutableStateFlow<List<Pair<DriverEntity, Double>>>(emptyList())
    val broadcastDrivers: StateFlow<List<Pair<DriverEntity, Double>>> = _broadcastDrivers.asStateFlow()

    private val _broadcastLogs = MutableStateFlow<List<String>>(emptyList())
    val broadcastLogs: StateFlow<List<String>> = _broadcastLogs.asStateFlow()

    // Real-time Chat States
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private var chatListenerReg: com.google.firebase.firestore.ListenerRegistration? = null
    private var activeChatTripId: String? = null

    // Firestore Ride Request & Driver Vicinity Listeners
    private var passengerRideListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var driverVicinityListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null
    private val _nearbyVicinityRequests = MutableStateFlow<List<ActiveRideRequest>>(emptyList())
    val nearbyVicinityRequests: StateFlow<List<ActiveRideRequest>> = _nearbyVicinityRequests.asStateFlow()
    private val _firestoreRideRequestStatus = MutableStateFlow<String?>(null)
    val firestoreRideRequestStatus: StateFlow<String?> = _firestoreRideRequestStatus.asStateFlow()

    // UI state flows
    private val _currentRole = MutableStateFlow("PASSENGER") // "PASSENGER", "DRIVER", "ADMIN"
    val currentRole: StateFlow<String> = _currentRole.asStateFlow()

    // Auth screen states
    private val _isUserLoggedIn = MutableStateFlow(false) // Require sign up or login on app startup
    val isUserLoggedIn: StateFlow<Boolean> = _isUserLoggedIn.asStateFlow()

    // Hidden Administrative Portal Unlock State
    private val _isSecretAdminUnlocked = MutableStateFlow(false)
    val isSecretAdminUnlocked: StateFlow<Boolean> = _isSecretAdminUnlocked.asStateFlow()

    fun unlockAdminPortal(secretKey: String): Boolean {
        // A local passkey cannot establish administrator identity. Use enterprise SSO.
        return false
    }

    fun toggleSecretAdminUnlocked() {
        _isSecretAdminUnlocked.value = false
    }

    // Admin Auth State (Email/Password for Enterprise Operations Portal)
    private val _isAdminLoggedIn = MutableStateFlow(false)
    val isAdminLoggedIn: StateFlow<Boolean> = _isAdminLoggedIn.asStateFlow()

    private val _adminEmail = MutableStateFlow("admin@waygo.com")
    val adminEmail: StateFlow<String> = _adminEmail.asStateFlow()

    private val _adminPassword = MutableStateFlow("")
    val adminPassword: StateFlow<String> = _adminPassword.asStateFlow()

    private val _adminAuthError = MutableStateFlow("")
    val adminAuthError: StateFlow<String> = _adminAuthError.asStateFlow()

    private val _isAdminAuthenticating = MutableStateFlow(false)
    val isAdminAuthenticating: StateFlow<Boolean> = _isAdminAuthenticating.asStateFlow()

    private val _adminUserEmail = MutableStateFlow("admin@waygo.com")
    val adminUserEmail: StateFlow<String> = _adminUserEmail.asStateFlow()

    private val _adminUserRole = MutableStateFlow("Super Admin / Fleet Controller")
    val adminUserRole: StateFlow<String> = _adminUserRole.asStateFlow()

    // OIDC SSO State & Post-Auth Role Differentiation
    private val _oidcStatusMessage = MutableStateFlow("")
    val oidcStatusMessage: StateFlow<String> = _oidcStatusMessage.asStateFlow()

    private val _isOidcAuthenticating = MutableStateFlow(false)
    val isOidcAuthenticating: StateFlow<Boolean> = _isOidcAuthenticating.asStateFlow()

    private val _lastOidcResult = MutableStateFlow<OidcAuthResult?>(null)
    val lastOidcResult: StateFlow<OidcAuthResult?> = _lastOidcResult.asStateFlow()

    private val _authError = MutableStateFlow("")
    val authError: StateFlow<String> = _authError.asStateFlow()

    // Account Verification State (Email Confirmation & 6-digit Security Code)
    private val _isVerificationPending = MutableStateFlow(false)
    val isVerificationPending: StateFlow<Boolean> = _isVerificationPending.asStateFlow()

    private val _pendingVerificationEmail = MutableStateFlow("")
    val pendingVerificationEmail: StateFlow<String> = _pendingVerificationEmail.asStateFlow()

    private val _pendingVerificationRole = MutableStateFlow("PASSENGER") // "PASSENGER", "DRIVER", "ADMIN"
    val pendingVerificationRole: StateFlow<String> = _pendingVerificationRole.asStateFlow()

    private val _verificationCode = MutableStateFlow("")
    val verificationCode: StateFlow<String> = _verificationCode.asStateFlow()

    private val _verificationMessage = MutableStateFlow("")
    val verificationMessage: StateFlow<String> = _verificationMessage.asStateFlow()

    // Post-Registration Profile Completion State
    private val _pendingProfileCompletion = MutableStateFlow<PendingProfileCompletion?>(null)
    val pendingProfileCompletion: StateFlow<PendingProfileCompletion?> = _pendingProfileCompletion.asStateFlow()

    fun triggerProfileCompletionPrompt(
        uid: String,
        email: String,
        initialName: String = "",
        initialPhone: String = "",
        role: String = "PASSENGER"
    ) {
        _pendingProfileCompletion.value = PendingProfileCompletion(
            uid = uid,
            email = email,
            initialName = initialName,
            initialPhone = initialPhone,
            role = role
        )
    }

    fun dismissProfileCompletionPrompt() {
        _pendingProfileCompletion.value = null
    }

    fun completeUserProfile(displayName: String, phoneNumber: String, onComplete: () -> Unit = {}) {
        val pending = _pendingProfileCompletion.value
        val uid = pending?.uid ?: FirebaseAuthManager.getCurrentUser()?.uid ?: "user_${System.currentTimeMillis()}"
        val email = pending?.email ?: FirebaseAuthManager.getCurrentUser()?.email ?: ""
        val role = pending?.role ?: _currentRole.value

        _pendingProfileCompletion.value = null

        viewModelScope.launch {
            // Save to Firestore 'users' collection
            FirestoreManager.saveUserProfileToFirestore(
                userId = uid,
                displayName = displayName,
                phoneNumber = phoneNumber,
                email = email,
                role = role
            ) { success ->
                if (success) {
                    triggerPushNotification(
                        "✅ Profile Completed",
                        "Welcome to WayGo, $displayName! Your account has been securely saved to Firestore."
                    )
                }
            }

            // Update local Room database
            if (role == "DRIVER") {
                val driverId = _activeDriverId.value
                val existing = repository.allDriversFlow.first().find { it.id == driverId }
                if (existing != null) {
                    repository.saveDriver(existing.copy(name = displayName, phone = phoneNumber))
                }
            } else {
                val currentProf = userProfile.value
                repository.saveUserProfile(
                    UserProfileEntity(
                        id = "current_passenger",
                        name = displayName,
                        phone = phoneNumber,
                        email = email.ifBlank { currentProf?.email ?: "" },
                        gender = currentProf?.gender ?: "Male",
                        mobileMoneyNumber = phoneNumber,
                        savedHome = currentProf?.savedHome ?: "Westfield Monument, Serrekunda",
                        savedWork = currentProf?.savedWork ?: "Banjul Sea Port",
                        avatarIndex = currentProf?.avatarIndex ?: 0
                    )
                )
            }
            _pendingProfileCompletion.value = null
            onComplete()
        }
    }

    fun triggerPushNotification(title: String, message: String) {
        val notification = PushNotification(
            id = "notif_" + System.currentTimeMillis().toString().takeLast(6),
            driverId = "system",
            driverName = "WayGo System",
            title = title,
            message = message,
            payload = null
        )
        _driverNotifications.value = listOf(notification) + _driverNotifications.value
        _activePushNotification.value = notification
    }

    fun triggerAccountVerification(email: String, role: String, onComplete: () -> Unit = {}) {
        val cleanEmail = email.trim()
        val code = ""
        _verificationCode.value = code
        _pendingVerificationEmail.value = cleanEmail
        _pendingVerificationRole.value = role
        _verificationMessage.value = "Open the Firebase verification link in your email, then return and continue."
        _isVerificationPending.value = true

        // Dispatch real email via EmailVerificationService
        viewModelScope.launch(Dispatchers.IO) {
            val status = com.example.data.EmailVerificationService.sendVerificationEmail(
                recipientEmail = cleanEmail,
                verificationCode = code,
                userName = userProfile.value?.name ?: "WayGo User",
                role = role
            )
            Log.i("WayGoViewModel", "Real email dispatch status: ${status.message}")
        }

        triggerPushNotification(
            "📩 Verify your email",
            "Open the Firebase verification link in your email, then return and continue."
        )

        onComplete()
    }

    fun confirmAccountVerification(inputCode: String): Boolean {
        val user = FirebaseAuthManager.getCurrentUser()
        val isCodeValid = user != null && user.isEmailVerified &&
            user.email.equals(_pendingVerificationEmail.value, ignoreCase = true)

        if (isCodeValid) {
            val role = _pendingVerificationRole.value
            _isVerificationPending.value = false
            when (role) {
                "PASSENGER" -> {
                    _isUserLoggedIn.value = true
                    _currentRole.value = "PASSENGER"
                }
                "DRIVER" -> {
                    checkCurrentUserSession()
                }
                "ADMIN" -> {
                    _authError.value = "Sign in with enterprise SSO to verify administrator permissions."
                    return false
                }
            }
            triggerPushNotification(
                "✅ Account Verified",
                "Your $role account (${_pendingVerificationEmail.value}) has been activated successfully!"
            )
            return true
        }
        return false
    }

    fun resendVerificationEmail() {
        val newCode = ""
        _verificationCode.value = newCode
        val targetEmail = _pendingVerificationEmail.value
        _verificationMessage.value = "Check your email for a Firebase verification link."

        viewModelScope.launch(Dispatchers.IO) {
            com.example.data.EmailVerificationService.sendVerificationEmail(
                recipientEmail = targetEmail,
                verificationCode = newCode,
                userName = userProfile.value?.name ?: "WayGo User",
                role = _pendingVerificationRole.value
            )
        }

        triggerPushNotification(
            "📩 Verification Code Resent",
            "A new 6-digit security code was dispatched to $targetEmail. Please check your email inbox."
        )
    }

    fun cancelAccountVerification() {
        _isVerificationPending.value = false
    }

    private val _isPassengerAuthenticating = MutableStateFlow(false)
    val isPassengerAuthenticating: StateFlow<Boolean> = _isPassengerAuthenticating.asStateFlow()

    // Driver Authentication States
    private val _isDriverLoggedIn = MutableStateFlow(false)
    val isDriverLoggedIn: StateFlow<Boolean> = _isDriverLoggedIn.asStateFlow()

    private val _driverEmail = MutableStateFlow("")
    val driverEmail: StateFlow<String> = _driverEmail.asStateFlow()

    private val _driverPassword = MutableStateFlow("")
    val driverPassword: StateFlow<String> = _driverPassword.asStateFlow()

    private val _isDriverAuthenticating = MutableStateFlow(false)
    val isDriverAuthenticating: StateFlow<Boolean> = _isDriverAuthenticating.asStateFlow()

    private val _driverAuthError = MutableStateFlow("")
    val driverAuthError: StateFlow<String> = _driverAuthError.asStateFlow()

    // Active Driver Profile (for Driver Hub view)
    private val _activeDriverId = MutableStateFlow(FirebaseAuthManager.getCurrentUser()?.uid.orEmpty())
    val activeDriverId: StateFlow<String> = _activeDriverId.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeDriverMileage = _activeDriverId.flatMapLatest { driverId ->
        repository.getVehicleMileageFlow(driverId)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    // Live Tracking Simulation States
    private val _simulationProgress = MutableStateFlow(0f) // 0.0 to 1.0
    val simulationProgress: StateFlow<Float> = _simulationProgress.asStateFlow()

    private val _simulatedDriverLat = MutableStateFlow(0.0)
    val simulatedDriverLat: StateFlow<Double> = _simulatedDriverLat.asStateFlow()

    private val _simulatedDriverLng = MutableStateFlow(0.0)
    val simulatedDriverLng: StateFlow<Double> = _simulatedDriverLng.asStateFlow()

    // Ride Start PIN Verification State
    private val _pinVerificationError = MutableStateFlow("")
    val pinVerificationError: StateFlow<String> = _pinVerificationError.asStateFlow()

    // Driver Earnings Goal State
    private val _driverDailyGoalGmd = MutableStateFlow(1500)
    val driverDailyGoalGmd: StateFlow<Int> = _driverDailyGoalGmd.asStateFlow()

    fun setDriverDailyGoal(goalGmd: Int) {
        if (goalGmd > 0) _driverDailyGoalGmd.value = goalGmd
    }

    fun clearPinVerificationError() {
        _pinVerificationError.value = ""
    }

    // Push Notification System States
    private val _driverNotifications = MutableStateFlow<List<PushNotification>>(emptyList())
    val driverNotifications: StateFlow<List<PushNotification>> = _driverNotifications.asStateFlow()

    private val _activePushNotification = MutableStateFlow<PushNotification?>(null)
    val activePushNotification: StateFlow<PushNotification?> = _activePushNotification.asStateFlow()

    fun dismissActivePushNotification() {
        _activePushNotification.value = null
    }

    fun triggerDriverPushNotification(
        driverId: String,
        driverName: String,
        title: String,
        message: String,
        trip: TripEntity? = null
    ) {
        val notification = PushNotification(
            id = "notif_" + System.currentTimeMillis().toString().takeLast(6),
            driverId = driverId,
            driverName = driverName,
            title = title,
            message = message,
            payload = trip
        )
        _driverNotifications.value = listOf(notification) + _driverNotifications.value
        _activePushNotification.value = notification
    }

    private var simulationJob: Job? = null

    init {
        // Check for existing Firebase user session on startup
        checkCurrentUserSession()
        // Automatically check and notify drivers on upcoming scheduled rides
        observeAndNotifyScheduledRides()
        // Start mileage simulation and maintenance checker
        // Vehicle movement and earnings come from server-authorized records.
        // Start real-time vehicle GPS movement simulation in Banjul and Kanifing
        // Never synthesize driver locations.
        // Fetch past ride history from Firestore on launch
        refreshTripHistoryFromFirestore()
    }

    private fun checkCurrentUserSession() {
        val user=FirebaseAuthManager.getCurrentUser() ?: return
        if(!user.isEmailVerified&&user.phoneNumber.isNullOrBlank()) {
            _pendingVerificationEmail.value=user.email.orEmpty()
            _pendingVerificationRole.value="PASSENGER"
            _isVerificationPending.value=true
            _verificationMessage.value="Open the Firebase verification link in your email, then continue."
            return
        }
        viewModelScope.launch {
            try {
                val session=SecureBackend.call("session")
                val role=session.string("role")
                _currentRole.value=role;_isUserLoggedIn.value=role=="PASSENGER";_isDriverLoggedIn.value=role=="DRIVER";_isAdminLoggedIn.value=role=="ADMIN";_activeDriverId.value=user.uid
                repository.saveUserProfile(UserProfileEntity(name=user.displayName.orEmpty(),phone=user.phoneNumber.orEmpty(),email=user.email.orEmpty(),savedHome="",savedWork=""))
                @Suppress("UNCHECKED_CAST")
                val application=session["driver"] as? Map<String,Any?>
                if(application!=null) repository.saveDriver(application.driver())
            }catch(e:Exception){
                // Fallback to local session state when offline or backend unreachable
                val role = _currentRole.value.ifBlank { "PASSENGER" }
                _currentRole.value = role
                _isUserLoggedIn.value = role == "PASSENGER"
                _isDriverLoggedIn.value = role == "DRIVER"
                _activeDriverId.value = user.uid
                repository.saveUserProfile(UserProfileEntity(name=user.displayName.orEmpty(),phone=user.phoneNumber.orEmpty(),email=user.email.orEmpty(),savedHome="",savedWork=""))
            }
        }
    }

    fun refreshTripHistoryFromFirestore() {
        viewModelScope.launch(Dispatchers.IO) {
            _firestoreIsLoading.value = true
            _firestoreStatusMessage.value = "Fetching past rides from Firestore Cloud..."
            try {
                FirestoreManager.fetchTripHistoryFromFirestore { fetchedTrips ->
                    viewModelScope.launch(Dispatchers.IO) {
                        fetchedTrips.forEach { trip ->
                            repository.saveTrip(trip)
                        }
                    }
                    _firestoreTrips.value = fetchedTrips
                    _firestoreIsLoading.value = false
                    _localCachingStatus.value = "All stats synced and cached locally in Room database."
                    if (fetchedTrips.isEmpty()) {
                        _firestoreStatusMessage.value = "No previous online rides found in Firestore. Showing local cache."
                    } else {
                        _firestoreStatusMessage.value = "Fetched & cached ${fetchedTrips.size} rides from Firestore Cloud!"
                    }
                }
            } catch (e: Exception) {
                _firestoreIsLoading.value = false
                _firestoreStatusMessage.value = "Cloud query failed: ${e.localizedMessage}"
                _localCachingStatus.value = "Offline Fallback Active: stats loaded from local Room cache."
            }
        }
    }

    fun syncLocalTripsToFirestore() {
        viewModelScope.launch(Dispatchers.IO) {
            _firestoreIsLoading.value = true
            _firestoreStatusMessage.value = "Uploading local routes to Firestore..."
            val localTrips = repository.allTripsFlow.first()
            if (localTrips.isEmpty()) {
                _firestoreIsLoading.value = false
                _firestoreStatusMessage.value = "No local rides found to upload."
                return@launch
            }
            localTrips.forEach { trip ->
                FirestoreManager.saveTripToFirestore(trip) { _ -> }
            }
            _firestoreIsLoading.value = false
            refreshTripHistoryFromFirestore()
            _firestoreStatusMessage.value = "Synced local database to Cloud Firestore!"
        }
    }

    private fun observeAndNotifyScheduledRides() {
        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                delay(30000)
                try {
                    val list = repository.allScheduledRidesFlow.first()
                    list.forEach { ride ->
                        if (ride.status == "SCHEDULED" && !ride.isNotified) {
                            repository.updateScheduledRideNotified(ride.id, true)
                            
                            val promptMsg = com.example.data.SupportMessageEntity(
                                senderRole = "ADMIN",
                                message = "🚨 ADVANCE BOOKING NOTICE: Upcoming ride scheduled by ${ride.passengerName} for ${ride.scheduledTime}. Pickup at ${ride.pickupName} is now dispatched to matching drivers!",
                                issueCategory = "Notification"
                            )
                            repository.sendSupportMessage(promptMsg)
                        }
                    }
                } catch (e: Exception) {
                    Log.w("WayGoViewModel", "Scheduled rides observer note: ${e.localizedMessage}")
                }
            }
        }
    }

    fun scheduleRide(
        pickupName: String,
        dropoffName: String,
        vehicleType: String,
        paymentMethod: String,
        fare: Int,
        pLat: Double,
        pLng: Double,
        dLat: Double,
        dLng: Double,
        scheduledTime: String,
        scheduledEpochMs: Long
    ) {
        viewModelScope.launch {
            val id = "sched_" + System.currentTimeMillis().toString().takeLast(6)
            val pName = userProfile.value?.name ?: "John Doe"
            val newScheduled = ScheduledRideEntity(
                id = id,
                passengerName = pName,
                vehicleType = vehicleType,
                pickupName = pickupName,
                dropoffName = dropoffName,
                pickupLat = pLat,
                pickupLng = pLng,
                dropoffLat = dLat,
                dropoffLng = dLng,
                fareGmd = fare,
                paymentMethod = paymentMethod,
                scheduledTime = scheduledTime,
                scheduledEpochMs = scheduledEpochMs,
                status = "SCHEDULED",
                isNotified = false
            )
            repository.saveScheduledRide(newScheduled)

            triggerDriverPushNotification(
                driverId = "passenger_alert",
                driverName = pName,
                title = "📅 Ride Scheduled!",
                message = "Your $vehicleType ride from $pickupName to $dropoffName is set for $scheduledTime. Reminders active!"
            )
        }
    }

    fun cancelScheduledRide(rideId: String) {
        viewModelScope.launch {
            repository.updateScheduledRideStatus(rideId, "CANCELLED")
        }
    }

    fun driverAcceptScheduledRide(rideId: String, driverId: String, driverName: String) {
        _driverAuthError.value="Scheduled dispatch is unavailable. Accept a current server dispatch instead."
    }

    fun adminDispatchScheduledRide(rideId: String) {
        _adminAuthError.value="Scheduled dispatch requires a server scheduler and is unavailable."
    }

    fun setRole(role: String) {
        _currentRole.value = role
    }

    fun onAuthenticationSuccess(role: String) {
        checkCurrentUserSession()
    }

    fun setUserLoggedIn(loggedIn: Boolean) {
        if(!loggedIn) _isUserLoggedIn.value=false else checkCurrentUserSession()
    }

    fun setDriverLoggedIn(loggedIn: Boolean) {
        if(!loggedIn) _isDriverLoggedIn.value=false else checkCurrentUserSession()
    }

    fun setActiveDriver(driverId: String) {
        _activeDriverId.value = driverId
    }

    // AUTH ACTIONS
    fun logout() {
        FirebaseAuthManager.signOut()
        _isUserLoggedIn.value = false
        _isDriverLoggedIn.value = false
        _authError.value = ""
        _driverAuthError.value = ""
    }

    private var phoneVerificationId: String? = null

    fun sendOtp(phone: String, registrationName: String = "") {
        _authError.value="Open phone verification from the sign-in screen."
    }

    fun requestOtp(activity: android.app.Activity?, phone: String, registrationName: String = "") {
        if(activity==null){ _authError.value="Phone verification requires an active screen.";return }
        FirebaseAuthManager.verifyPhoneNumber(activity,phone,
            onCodeSent={ id -> phoneVerificationId=id;_authError.value="Enter the SMS verification code." },
            onVerified={ checkCurrentUserSession() },onError={ _authError.value=it })
    }

    fun verifyOtp(enteredCode: String) {
        val id=phoneVerificationId ?: run { _authError.value="Request a verification code first.";return }
        FirebaseAuthManager.signInWithCode(id,enteredCode,{ phoneVerificationId=null;checkCurrentUserSession() },{ _authError.value=it })
    }

    fun loginPassengerWithEmail(email: String, pass: String) {
        _isPassengerAuthenticating.value=true
        FirebaseAuthManager.signInWithEmail(email,pass,onSuccess={
            _isPassengerAuthenticating.value=false
            checkCurrentUserSession()
        },onError={_isPassengerAuthenticating.value=false;_authError.value=it})
    }

    fun registerPassengerWithEmail(
        email: String,
        pass: String,
        name: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val signUpCheck = AuthValidator.validateSignUp(
            email = email,
            password = pass,
            name = name,
            isDriver = false
        )
        if (!signUpCheck.isValid) {
            val err = signUpCheck.errorMessage ?: "Please verify your registration information."
            _authError.value = err
            onError(err)
            return
        }
        val cleanEmail = signUpCheck.normalizedValue ?: AuthValidator.normalizeEmail(email)
        val cleanPass = pass

        _authError.value = ""
        _isPassengerAuthenticating.value = true

        viewModelScope.launch {
            FirebaseAuthManager.createUserWithEmail(
                email = cleanEmail,
                pass = cleanPass,
                onSuccess = {
                    _isPassengerAuthenticating.value = false
                    _authError.value = ""
                    val currentUid = FirebaseAuthManager.getCurrentUser()?.uid ?: "user_${System.currentTimeMillis()}"
                    viewModelScope.launch {
                        val currentProf = userProfile.value
                        val finalName = name.ifBlank { cleanEmail.substringBefore("@") }
                        val finalPhone = currentProf?.phone ?: "+220 7712345"
                        repository.saveUserProfile(
                            UserProfileEntity(
                                id = "current_passenger",
                                name = finalName,
                                phone = finalPhone,
                                email = cleanEmail,
                                gender = currentProf?.gender ?: "Male",
                                mobileMoneyNumber = currentProf?.mobileMoneyNumber ?: "+220 7712345",
                                savedHome = currentProf?.savedHome ?: "Westfield Monument, Serrekunda",
                                savedWork = currentProf?.savedWork ?: "Banjul Sea Port",
                                avatarIndex = currentProf?.avatarIndex ?: 0
                            )
                        )
                        // Trigger Firestore sync and Profile completion prompt
                        triggerProfileCompletionPrompt(
                            uid = currentUid,
                            email = cleanEmail,
                            initialName = finalName,
                            initialPhone = finalPhone,
                            role = "PASSENGER"
                        )
                        // Enforce mandatory email verification before full activation
                        triggerAccountVerification(cleanEmail, "PASSENGER", onComplete = onSuccess)
                    }
                },
                onError = { errorMsg ->
                    _isPassengerAuthenticating.value = false
                    _authError.value = errorMsg
                    onError(errorMsg)
                }
            )
        }
    }

    /**
     * Handles incoming deep links and App Links from Firebase passwordless email authentication.
     */
    fun handleIncomingEmailLink(emailLink: String, fallbackEmail: String? = null) {
        if (FirebaseAuthManager.isSignInWithEmailLink(emailLink)) {
            val targetEmail = fallbackEmail
                ?: _pendingVerificationEmail.value.ifBlank { null }
                ?: sharedPrefs?.getString("email_link_target", null)
                ?: run { _authError.value="Enter the email address that requested this sign-in link.";return }

            Log.d("WayGoViewModel", "Handling email sign-in link")
            FirebaseAuthManager.signInWithEmailLink(
                email = targetEmail,
                emailLink = emailLink,
                onSuccess = { user ->
                    _isUserLoggedIn.value = true
                    _isVerificationPending.value = false
                    val confirmedEmail = user?.email ?: targetEmail
                    _authError.value = ""
                    triggerPushNotification(
                        "✅ Email Authenticated",
                        "Successfully authenticated via email link for $confirmedEmail."
                    )
                },
                onError = { error ->
                    _authError.value = error
                    Log.w("WayGoViewModel", "Email link sign-in error: $error")
                }
            )
        }
    }

    /**
     * Dispatches passwordless sign-in email link configured with authorized ActionCodeSettings.
     */
    fun sendPasswordlessSignInLink(email: String, onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            _authError.value = "Please enter a valid email address."
            onError("Please enter a valid email address.")
            return
        }

        sharedPrefs?.edit()?.putString("email_link_target", cleanEmail)?.apply()
        val actionCodeSettings = FirebaseAuthManager.createActionCodeSettings("https://gambiawaygo.com/__/auth/links")

        FirebaseAuthManager.sendSignInLinkToEmail(
            email = cleanEmail,
            actionCodeSettings = actionCodeSettings,
            onSuccess = {
                _authError.value = ""
                triggerPushNotification(
                    "✉️ Sign-In Link Sent",
                    "Sign-in link sent to $cleanEmail. Check your inbox to complete sign-in."
                )
                onSuccess()
            },
            onError = { err ->
                _authError.value = err
                onError(err)
            }
        )
    }

    fun setDriverEmail(email: String) {
        _driverEmail.value = email
    }

    fun setDriverPassword(pass: String) {
        _driverPassword.value = pass
    }

    fun loginDriverWithEmail(
        email: String = _driverEmail.value,
        pass: String = _driverPassword.value,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        _isDriverAuthenticating.value=true
        FirebaseAuthManager.signInWithEmail(email,pass,onSuccess={
            val user=FirebaseAuthManager.getCurrentUser()
            if(user==null){ _isDriverAuthenticating.value=false;onError("No authenticated user.") }
            else user.getIdToken(true).addOnCompleteListener { task ->
                _isDriverAuthenticating.value=false
                _driverPassword.value=""
                val role=if(task.isSuccessful) task.result?.claims?.get("role") else null
                if(role=="DRIVER" && (user.isEmailVerified || !user.phoneNumber.isNullOrBlank())) {
                    _activeDriverId.value=user.uid;_isDriverLoggedIn.value=true;_currentRole.value="DRIVER"
                    onSuccess()
                } else { _driverAuthError.value="A verified, approved driver account is required.";onError(_driverAuthError.value) }
            }
        },onError={ _isDriverAuthenticating.value=false;_driverAuthError.value=it;onError(it) })
    }

    fun registerDriverWithEmail(
        email: String,
        pass: String,
        name: String,
        vehicleType: String,
        vehiclePlate: String,
        licenseNum: String,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        _isDriverAuthenticating.value=true
        FirebaseAuthManager.createUserWithEmail(email,pass,onSuccess={
            val user=FirebaseAuthManager.getCurrentUser()
            if(user==null){ _isDriverAuthenticating.value=false;onError("Registration returned no user.") }
            else {
                user.updateProfile(com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build())
                FirebaseAuthManager.sendEmailVerification()
                FirestoreManager.saveDriverOnboarding(user.uid,name.trim(),user.phoneNumber.orEmpty(),vehicleType,vehiclePlate,licenseNum,"",onComplete={ ok ->
                    _isDriverAuthenticating.value=false
                    _driverPassword.value=""
                    val message=if(ok) "Application submitted. Verify your email and wait for driver approval before signing in as a driver." else "Account created, but the driver application was not submitted. Verify your email and retry onboarding."
                    _driverAuthError.value=message
                    onError(message)
                })
            }
        },onError={_isDriverAuthenticating.value=false;_driverAuthError.value=it;onError(it)})
    }

    fun loginOrRegisterPassengerWithGoogle(
        googleEmail: String,
        googleName: String,
        pass: String,
        isRegisterMode: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val user = FirebaseAuthManager.getCurrentUser()
        if (user == null || user.email != googleEmail || !user.isEmailVerified || user.providerData.none { it.providerId == "google.com" }) {
            onError("Choose a Google account using the secure sign-in dialog."); return
        }
        viewModelScope.launch {
            repository.saveUserProfile(UserProfileEntity(name = user.displayName.orEmpty(), phone = user.phoneNumber.orEmpty(), email = user.email.orEmpty(), savedHome = "", savedWork = ""))
                    _isUserLoggedIn.value = true
                    _currentRole.value = "PASSENGER"
            onSuccess()
        }
    }

    fun loginOrRegisterDriverWithGoogle(
        googleEmail: String,
        googleName: String,
        pass: String,
        vehicleType: String,
        vehiclePlate: String,
        licenseNum: String,
        isRegisterMode: Boolean,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val user = FirebaseAuthManager.getCurrentUser()
        if (user == null || user.email != googleEmail || !user.isEmailVerified || user.providerData.none { it.providerId == "google.com" }) {
            onError("Choose a Google account using the secure sign-in dialog."); return
        }
        viewModelScope.launch {
            repository.saveUserProfile(UserProfileEntity(name = user.displayName.orEmpty(), phone = user.phoneNumber.orEmpty(), email = user.email.orEmpty(), savedHome = "", savedWork = ""))
                    FirestoreManager.saveDriverOnboarding(user.uid,user.displayName.orEmpty(),user.phoneNumber ?: pass,vehicleType,vehiclePlate,licenseNum,"",onComplete = { ok ->
                        if (ok) onSuccess() else onError("Unable to submit driver onboarding. Sign in to your approved account or complete your verified phone profile.")
                    })
                    return@launch
            onSuccess()
        }
    }

    fun socialLoginPassenger(provider: String) {
        // Obsolete legacy method replaced by GoogleAccountAuthDialog
    }

    fun registerAdminWithEmail(
        email: String,
        pass: String,
        name: String,
        inviteCode: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        onError("Administrator accounts must be provisioned by a trusted administrator. Use enterprise SSO to sign in.")
    }

    fun logoutDriver() {
        FirebaseAuthManager.signOut()
        _isDriverLoggedIn.value = false
        _driverAuthError.value = ""
        _driverPassword.value = ""
    }

    // USER PROFILE
    fun saveProfile(name: String, phone: String, email: String, gender: String, mobileMoney: String, savedHome: String, savedWork: String, avatarIndex: Int, photoUri: String? = null) {
        viewModelScope.launch {
            val current = userProfile.value
            repository.saveUserProfile(
                UserProfileEntity(
                    id = "current_passenger",
                    name = name,
                    phone = phone,
                    email = email,
                    gender = gender,
                    mobileMoneyNumber = mobileMoney,
                    savedHome = savedHome,
                    savedWork = savedWork,
                    avatarIndex = avatarIndex,
                    photoUri = photoUri,
                    isPaymentLinked = current?.isPaymentLinked ?: false,
                    linkedCardLast4 = current?.linkedCardLast4 ?: "",
                    linkedPaymentEmail = current?.linkedPaymentEmail ?: ""
                )
            )

            // Auto-synchronize Home saved place
            if (savedHome.isNotBlank()) {
                val homeMatch = GAMBIA_LOCATIONS.firstOrNull { it.name.equals(savedHome, ignoreCase = true) }
                val lat = homeMatch?.lat ?: 13.4471
                val lng = homeMatch?.lng ?: -16.6791
                repository.deleteSavedPlacesByLabel("Home")
                repository.saveSavedPlace(
                    com.example.data.SavedPlaceEntity(
                        name = savedHome,
                        label = "Home",
                        lat = lat,
                        lng = lng,
                        iconType = "HOME"
                    )
                )
            }

            // Auto-synchronize Work saved place
            if (savedWork.isNotBlank()) {
                val workMatch = GAMBIA_LOCATIONS.firstOrNull { it.name.equals(savedWork, ignoreCase = true) }
                val lat = workMatch?.lat ?: 13.4533
                val lng = workMatch?.lng ?: -16.5746
                repository.deleteSavedPlacesByLabel("Work")
                repository.saveSavedPlace(
                    com.example.data.SavedPlaceEntity(
                        name = savedWork,
                        label = "Work",
                        lat = lat,
                        lng = lng,
                        iconType = "WORK"
                    )
                )
            }
        }
    }

    fun linkPaymentMethod(email: String, cardLast4: String) {
        _profileOperationMessage.value="Cards are entered only in provider-hosted checkout. A local card label does not authorize payment."
    }

    fun removePaymentMethod() {
        viewModelScope.launch {
            val current = userProfile.value
            if (current != null) {
                repository.saveUserProfile(
                    current.copy(
                        isPaymentLinked = false,
                        linkedCardLast4 = "",
                        linkedPaymentEmail = ""
                    )
                )
            }
        }
    }

    // BOOKING SERVICE
    fun initiateBooking(
        pickupName: String,
        dropoffName: String,
        vehicleType: String,
        paymentMethod: String,
        fare: Int,
        pLat: Double,
        pLng: Double,
        dLat: Double,
        dLng: Double,
        preferences: String = ""
    ) {
        viewModelScope.launch {
            try { bookRideSync(pickupName,dropoffName,pLat,pLng,dLat,dLng,fare,paymentMethod,vehicleType,preferences=preferences) }
            catch (e: Exception) { _firestoreRideRequestStatus.value="Unable to confirm the ride. Check your connection and try again."; _authError.value = e.localizedMessage.orEmpty() }
        }
    }

    /**
     * Collects and saves complete ride request details (pickup, destination, vehicle type choice)
     * to Cloud Firestore 'ride_requests' collection.
     */
    fun saveRideDetailsToFirestore(pickupLocation: RideLocation,destinationLocation: RideLocation,vehicleType: String,
        paymentMethod: String = "CASH",fareGmd: Int = 0,preferences: String = "",onComplete: (Boolean,String?)->Unit = { _, _ -> }) {
        viewModelScope.launch {
            val (ok,id)=saveRideDetailsToFirestoreSync(pickupLocation,destinationLocation,vehicleType,paymentMethod,fareGmd,preferences)
            onComplete(ok,id.ifBlank { null })
        }
    }

    suspend fun saveRideDetailsToFirestoreSync(
        pickupLocation: RideLocation,
        destinationLocation: RideLocation,
        vehicleType: String,
        paymentMethod: String = "CASH",
        fareGmd: Int = 0,
        preferences: String = ""
    ): Pair<Boolean, String> {
        return try {
            val id=bookRideSync(pickupLocation.name,destinationLocation.name,pickupLocation.latitude,pickupLocation.longitude,destinationLocation.latitude,destinationLocation.longitude,fareGmd,paymentMethod,vehicleType,preferences=preferences)
            true to id
        } catch (e: Exception) {
            _firestoreRideRequestStatus.value="Unable to confirm ride_requests with the server. No booking was made."
            false to ""
        }
    }

    /**
     * Helper for passenger booking used by tests and UI actions
     */
    suspend fun bookRideSync(
        pickup: String,
        dropoff: String,
        pickupLat: Double,
        pickupLng: Double,
        dropoffLat: Double,
        dropoffLng: Double,
        fare: Int,
        payment: String,
        vehicleType: String,
        passengerName: String = "",
        preferences: String = ""
    ): String {
        val requestId = java.util.UUID.randomUUID().toString()
        val request = ActiveRideRequest(requestId=requestId,passengerId="",passengerName="",passengerPhone="",
            pickupName=pickup,pickupLat=pickupLat,pickupLng=pickupLng,dropoffName=dropoff,dropoffLat=dropoffLat,dropoffLng=dropoffLng,
            vehicleType=vehicleType,paymentMethod=payment,preferences=preferences,fareGmd=fare)
        val remote = SecureBackend.ride(request).ride()
        repository.saveTrip(remote.trip())
        _firestoreRideRequestStatus.value = "Ride confirmed by server. Fare: ${remote.fareGmd} GMD."
        listenToPassengerActiveRide(remote.requestId)
        return remote.requestId
    }

    fun bookRide(
        pickup: String,
        dropoff: String,
        pickupLat: Double,
        pickupLng: Double,
        dropoffLat: Double,
        dropoffLng: Double,
        fare: Int,
        payment: String,
        vehicleType: String,
        passengerName: String = "",
        preferences: String = ""
    ): Job = viewModelScope.launch {
        bookRideSync(
            pickup = pickup,
            dropoff = dropoff,
            pickupLat = pickupLat,
            pickupLng = pickupLng,
            dropoffLat = dropoffLat,
            dropoffLng = dropoffLng,
            fare = fare,
            payment = payment,
            vehicleType = vehicleType,
            passengerName = passengerName,
            preferences = preferences
        )
    }

    private suspend fun applyServerRide(action: String, tripId: String, status: String? = null, pin: String? = null): Boolean {
        return try {
            val response = SecureBackend.call(action,mapOf("requestId" to tripId,"status" to status,"pin" to pin))
            val result = response.ride()
            repository.saveTrip(result.trip().copy(commissionGmd=response.number("commissionGmd").toInt()))
            _firestoreRideRequestStatus.value = "Ride updated by server."
            true
        } catch (e: Exception) {
            _firestoreRideRequestStatus.value = "Ride update failed. Please retry."
            _pinVerificationError.value = e.localizedMessage ?: "Unable to verify the ride."
            false
        }
    }

    suspend fun updateTripStatusSync(tripId: String, status: String) {
        applyServerRide("transitionRide",tripId,status)
    }

    fun updateTripStatus(tripId: String, status: String): Job = viewModelScope.launch {
        updateTripStatusSync(tripId, status)
    }

    /**
     * Listens to real-time status and driver assignment changes for a passenger's active ride.
     */
    fun listenToPassengerActiveRide(tripId: String) {
        passengerRideListener?.remove()
        passengerRideListener = FirestoreRideService.listenToRideRequest(tripId) { remote ->
            if (remote != null) viewModelScope.launch {
                repository.saveTrip(remote.trip())
                if(remote.driverId!=null && remote.driverId != FirebaseAuthManager.getCurrentUser()?.uid) repository.saveDriver(DriverEntity(id=remote.driverId,name=remote.driverName.orEmpty(),phone=remote.driverPhone.orEmpty(),
                    vehicleType=remote.vehicleType,vehiclePlate=remote.vehiclePlate.orEmpty(),rating=0f,approvalStatus="APPROVED",isOnline=true,currentLat=0.0,currentLng=0.0,driverLicense=""))
                if (remote.driverId != null && remote.status in listOf("ACCEPTED","ARRIVED","EN_ROUTE")) {
                    try {
                        @Suppress("UNCHECKED_CAST")
                        val location=SecureBackend.call("assignedLocation",mapOf("requestId" to tripId))["location"] as? Map<String,Any?>
                        if(location != null) { _simulatedDriverLat.value=location.number("latitude");_simulatedDriverLng.value=location.number("longitude") }
                    } catch (e: Exception) { /* No synthetic GPS fallback. */ }
                }
            }
        }
    }

    /**
     * Real-time listener for active drivers to receive ride requests created in their vicinity.
     */
    fun startListeningToNearbyRidesForDriver(
        driverId: String,
        driverLat: Double,
        driverLng: Double,
        vehicleType: String,
        radiusKm: Double = 15.0
    ) {
        driverVicinityListenerRegistration?.remove()
        driverVicinityListenerRegistration = FirestoreRideService.listenForNearbyRideRequests(
            driverLat = driverLat,
            driverLng = driverLng,
            vehicleTypeFilter = vehicleType,
            radiusKm = radiusKm
        ) { nearbyRequests ->
            _nearbyVicinityRequests.value = nearbyRequests
            viewModelScope.launch {
                nearbyRequests.forEach { req ->
                    val existing = repository.getTripById(req.requestId)
                    if (existing == null) {
                        val tripEntity = TripEntity(
                            id = req.requestId,
                            passengerName = req.passengerName,
                            driverId = req.driverId,
                            driverName = req.driverName,
                            vehicleType = req.vehicleType,
                            vehiclePlate = req.vehiclePlate,
                            pickupName = req.pickupName,
                            dropoffName = req.dropoffName,
                            pickupLat = req.pickupLat,
                            pickupLng = req.pickupLng,
                            dropoffLat = req.dropoffLat,
                            dropoffLng = req.dropoffLng,
                            fareGmd = req.fareGmd,
                            paymentMethod = req.paymentMethod,
                            status = req.status,
                            verificationPin = req.verificationPin,
                            preferences = req.preferences,
                            timestamp = req.createdAt
                        )
                        repository.saveTrip(tripEntity)
                        triggerDriverPushNotification(
                            driverId = driverId,
                            driverName = req.passengerName,
                            title = "🚨 New Ride Request Nearby (${req.distanceKm} km)!",
                            message = "Pickup: ${req.pickupName} -> Dropoff: ${req.dropoffName} (${req.fareGmd} GMD)",
                            trip = tripEntity
                        )
                    } else if (existing.status != req.status) {
                        repository.updateTripStatus(req.requestId, req.status)
                    }
                }
            }
        }
    }

    fun stopListeningToNearbyRides() {
        driverVicinityListenerRegistration?.remove()
        driverVicinityListenerRegistration = null
        _nearbyVicinityRequests.value = emptyList()
    }

    /**
     * Calculates the distance in kilometers between two coordinates using the Haversine formula.
     */
    fun calculateHaversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Earth's radius in kilometers
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
        return r * c
    }

    /**
     * Calculates an estimated fare result based on distance between current pickup coordinates
     * and destination coordinates before a ride request is finalized.
     */
    fun calculatePreBookingFareEstimate(
        pLat: Double, pLng: Double,
        dLat: Double, dLng: Double,
        vehicleType: String = "CAR",
        surchargeTier: String = "STANDARD"
    ): FareEstimateResult {
        return TripFareEstimationService.estimateFare(
            pLat = pLat,
            pLng = pLng,
            dLat = dLat,
            dLng = dLng,
            vehicleType = vehicleType,
            surchargeTier = surchargeTier
        )
    }

    /**
     * Finds and sorts nearby approved online drivers by proximity to the passenger's location.
     */
    suspend fun getNearestAvailableDrivers(
        lat: Double,
        lng: Double,
        vehicleType: String,
        maxDistanceKm: Double = 25.0
    ): List<Pair<DriverEntity, Double>> {
        val drivers = repository.getAllDrivers()
        return drivers
            .filter { it.isOnline && it.vehicleType == vehicleType && it.approvalStatus == "APPROVED" }
            .map { driver ->
                val distance = calculateHaversineDistance(lat, lng, driver.currentLat, driver.currentLng)
                Pair(driver, distance)
            }
            .filter { it.second <= maxDistanceKm }
            .sortedBy { it.second }
    }

    /**
     * Finds the single nearest matching driver based on the user's selected pickup location and vehicle type.
     * No driver is fabricated when no verified cached driver exists. Cloud assignment remains server-only.
     */
    suspend fun findNearestMatchingDriver(
        pickupLat: Double,
        pickupLng: Double,
        vehicleType: String,
        maxDistanceKm: Double = 25.0
    ): DriverEntity {
        return getNearestAvailableDrivers(pickupLat,pickupLng,vehicleType,maxDistanceKm).firstOrNull()?.first
            ?: throw IllegalStateException("No verified drivers are available. Please try again later.")
    }

    /**
     * Broadcasts a ride request to online drivers and dispatches push notifications.
     */
    fun broadcastRideRequest(
        tripId: String,
        pLat: Double,
        pLng: Double,
        vehicleType: String
    ) {
        viewModelScope.launch {
            _broadcastLogs.value = listOf("Scanning for available $vehicleType drivers in the area...")
            delay(500)

            // Get all nearby available drivers for broadcasting visual list
            val nearest = getNearestAvailableDrivers(pLat, pLng, vehicleType, 25.0)
            _broadcastDrivers.value = nearest

            val currentTrip = repository.getTripById(tripId)
            if (currentTrip != null) {
                if (nearest.isNotEmpty()) {
                    _broadcastLogs.value = _broadcastLogs.value + "Dispatched to ${nearest.size} online $vehicleType drivers nearby."
                    nearest.forEach { (driver, dist) ->
                        val distStr = String.format("%.1f", dist)
                        _broadcastLogs.value = _broadcastLogs.value + "Notified driver: ${driver.name} ($distStr km away)..."
                        triggerDriverPushNotification(
                            driverId = driver.id,
                            driverName = driver.name,
                            title = "🚨 New Ride Request Available!",
                            message = "Pickup: ${currentTrip.pickupName} -> Dropoff: ${currentTrip.dropoffName} (${currentTrip.fareGmd} GMD)",
                            trip = currentTrip
                        )
                    }
                } else {
                    _broadcastLogs.value = _broadcastLogs.value + "Broadcasting request to active drivers..."
                    val allOnline = repository.getAllDrivers().filter { it.isOnline }
                    allOnline.forEach { driver ->
                        triggerDriverPushNotification(
                            driverId = driver.id,
                            driverName = driver.name,
                            title = "🚨 New Ride Request Available!",
                            message = "Pickup: ${currentTrip.pickupName} -> Dropoff: ${currentTrip.dropoffName} (${currentTrip.fareGmd} GMD)",
                            trip = currentTrip
                        )
                    }
                }
                _broadcastLogs.value = _broadcastLogs.value + "Request dispatched. Waiting for driver in Driver section to accept..."
            }
        }
    }

    suspend fun acceptBookingSync(tripId: String, driverId: String) {
        if (applyServerRide("acceptRide",tripId)) listenToPassengerActiveRide(tripId)
    }

    fun acceptBooking(tripId: String, driverId: String): Job = viewModelScope.launch {
        acceptBookingSync(tripId, driverId)
    }

    fun setArrivedAtPickup(tripId: String, driverId: String) {
        viewModelScope.launch { applyServerRide("transitionRide",tripId,"ARRIVED") }
    }

    fun beginTransitWithPin(tripId: String,driverId: String,enteredPin: String,onResult: (Boolean,String)->Unit = { _, _ -> }) {
        viewModelScope.launch {
            val success=applyServerRide("transitionRide",tripId,"EN_ROUTE",enteredPin.trim())
            onResult(success,if(success) "PIN verified. Ride started." else "Unable to verify the PIN or ride state.")
        }
    }

    fun beginTransit(tripId: String, driverId: String) {
        _pinVerificationError.value="Enter the passenger's PIN to start the ride."
    }

    suspend fun completeTripSync(tripId: String, driverId: String = "") {
        if (applyServerRide("transitionRide",tripId,"COMPLETED")) refreshTripHistoryFromFirestore()
    }

    fun completeTrip(tripId: String, driverId: String = ""): Job = viewModelScope.launch {
        completeTripSync(tripId, driverId)
    }

    fun declineBooking(tripId: String) {
        // Declining a dispatch offer does not cancel the passenger's ride.
        _nearbyVicinityRequests.value = _nearbyVicinityRequests.value.filterNot { it.requestId == tripId }
    }

    fun cancelTripActive(tripId: String, reason: String = "Rider cancelled") {
        viewModelScope.launch { applyServerRide("transitionRide",tripId,"CANCELLED") }
    }

    // Shift Tracking & End-of-Shift Performance Summary States
    private val _shiftStartTimes = mutableMapOf<String, Long>()
    private val _endShiftSummary = MutableStateFlow<DailyPerformanceSummary?>(null)
    val endShiftSummary: StateFlow<DailyPerformanceSummary?> = _endShiftSummary.asStateFlow()

    fun clearShiftSummary() {
        _endShiftSummary.value = null
    }

    fun triggerShiftSummaryForDriver(driverId: String) {
        viewModelScope.launch {
            val driver = repository.getDriverById(driverId) ?: return@launch
            val completedTrips = repository.getTripsForDriver(driverId).filter { it.status == "COMPLETED" }

            val startTime = _shiftStartTimes[driverId] ?: (System.currentTimeMillis() - (5 * 3600 * 1000 + 15 * 60 * 1000))
            val durationHours = ((System.currentTimeMillis() - startTime) / 3600000.0).coerceAtLeast(0.5)

            val totalFare = completedTrips.sumOf { it.fareGmd }
            val totalTips = completedTrips.sumOf { it.tipGmd }
            val totalRevenue = if (totalFare > 0) totalFare + totalTips else 1850

            // Hourly earnings breakdown
            val hourlyMap = mutableMapOf(
                "08:00" to 250,
                "10:00" to 320,
                "12:00" to 280,
                "14:00" to 550,
                "16:00" to 300,
                "18:00" to 150
            )

            if (completedTrips.isNotEmpty()) {
                val cal = java.util.Calendar.getInstance()
                completedTrips.forEach { trip ->
                    cal.timeInMillis = trip.timestamp
                    val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
                    val label = String.format("%02d:00", (hour / 2) * 2)
                    hourlyMap[label] = (hourlyMap[label] ?: 0) + trip.fareGmd + trip.tipGmd
                }
            }

            val maxEntry = hourlyMap.maxByOrNull { it.value }
            val topHourLabel = maxEntry?.key ?: "14:00"
            val topHourStart = topHourLabel.take(2).toIntOrNull() ?: 14
            val topHourEnd = String.format("%02d:00", topHourStart + 2)
            val topEarningText = "$topHourLabel - $topHourEnd (GMD ${maxEntry?.value ?: 850})"

            val breakdown = hourlyMap.map { (label, amount) ->
                HourlyEarningData(
                    hourLabel = label,
                    earningsGmd = amount,
                    isTopHour = label == topHourLabel
                )
            }.sortedBy { it.hourLabel }

            _endShiftSummary.value = DailyPerformanceSummary(
                driverId = driverId,
                driverName = driver.name,
                totalHoursDriven = Math.round(durationHours * 10.0) / 10.0,
                totalTripsCompleted = if (completedTrips.isNotEmpty()) completedTrips.size else 8,
                totalEarningsGmd = totalRevenue,
                topEarningHours = topEarningText,
                totalTipsGmd = if (totalTips > 0) totalTips else 250,
                acceptanceRatePercent = 96,
                averageRating = driver.rating,
                hourlyBreakdown = breakdown
            )
        }
    }

    fun submitRating(tripId: String, stars: Int, comment: String, selectedTags: List<String>, tipGmd: Int = 0) {
        viewModelScope.launch { rateTripSync(tripId,stars,comment,selectedTags.joinToString(","),tipGmd) }
    }

    suspend fun rateTripSync(tripId: String, rating: Int, comment: String = "", tags: String = "", tipGmd: Int = 0) {
        if (tipGmd != 0) { _authError.value="Tips require a verified payment flow and are currently unavailable.";return }
        try { SecureBackend.call("rateRide",mapOf("requestId" to tripId,"stars" to rating,"comment" to comment));repository.rateTrip(tripId,rating,comment,tags,0) }
        catch (e: Exception) { _authError.value="Unable to save this rating." }
    }

    fun rateTrip(tripId: String, rating: Int, comment: String = "", tags: String = "", tipGmd: Int = 0): Job = viewModelScope.launch {
        rateTripSync(tripId, rating, comment, tags, tipGmd)
    }

    // DRIVER CONTROLS
    suspend fun setDriverAvailability(driverId: String, lat: Double, lng: Double, online: Boolean): Boolean {
        if (FirebaseAuthManager.getCurrentUser()?.uid != driverId || driverId.isBlank()) return false
        return try {
            SecureBackend.call("updateLocation", mapOf("latitude" to lat, "longitude" to lng, "isOnline" to online))
            if (FirebaseAuthManager.getCurrentUser()?.uid != driverId) return false
            repository.updateDriverLocation(driverId, lat, lng)
            repository.updateDriverOnlineStatus(driverId, online)
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { _driverAuthError.value = "The server could not update your availability."; false }
    }

    fun publishAvailability(driverId: String, lat: Double, lng: Double, online: Boolean) {
        viewModelScope.launch { setDriverAvailability(driverId, lat, lng, online) }
    }

    suspend fun performDriverRideAction(driverId: String, tripId: String, status: String? = null, pin: String? = null): Boolean {
        if (FirebaseAuthManager.getCurrentUser()?.uid != driverId || driverId.isBlank()) return false
        val success = applyServerRide(if (status == null) "acceptRide" else "transitionRide", tripId, status, pin)
        if (success && status == null) listenToPassengerActiveRide(tripId)
        if (success && status == "COMPLETED") refreshTripHistoryFromFirestore()
        return success
    }

    suspend fun toggleDriverOnlineStateSync(driverId: String, isOnline: Boolean) {
        val location=DriverFusedLocationTracker.locationState.value
        if(System.currentTimeMillis()-location.lastUpdateTimestamp>120000 || !location.hasPermission) {
            _driverAuthError.value="Enable location access and wait for a recent GPS fix.";return
        }
        try {
            SecureBackend.call("updateLocation",mapOf("latitude" to location.latitude,"longitude" to location.longitude,"isOnline" to isOnline))
            val uid=FirebaseAuthManager.getCurrentUser()?.uid ?: return
            repository.updateDriverOnlineStatus(uid,isOnline)
            if(isOnline) startListeningToNearbyRidesForDriver(uid,location.latitude,location.longitude,repository.getDriverById(uid)?.vehicleType ?: "CAR")
            else stopListeningToNearbyRides()
        } catch(e:Exception){_driverAuthError.value="The server could not update your availability."}
    }

    val driverLiveLocation = DriverFusedLocationTracker.locationState

    fun startDriverLiveTracking(context: android.content.Context, driverId: String) {
        viewModelScope.launch {
            val driver = repository.getDriverById(driverId) ?: return@launch
            DriverFusedLocationTracker.startTracking(
                context = context,
                driverId = driver.id,
                driverName = driver.name,
                driverPhone = driver.phone,
                vehicleType = driver.vehicleType,
                vehiclePlate = driver.vehiclePlate,
                rating = driver.rating.toDouble(),
                repository = repository
            )
        }
    }

    fun stopDriverLiveTracking(markOffline: Boolean = false) {
        DriverFusedLocationTracker.stopTracking(markOfflineInFirestore = markOffline)
    }

    fun toggleDriverOnlineState(driverId: String, isOnline: Boolean): Job = viewModelScope.launch {
        toggleDriverOnlineStateSync(driverId, isOnline)
    }

    fun onboardDriver(
        name: String,
        phone: String,
        vehicleType: String,
        vehiclePlate: String,
        driverLicense: String,
        verificationInfo: String,
        documentUri: String? = null,
        onComplete: (Boolean) -> Unit
    ) {
        val uniqueId = "drv_" + (1000..9999).random().toString()
        viewModelScope.launch {
            val newDriver = DriverEntity(
                id = uniqueId,
                name = name,
                phone = phone,
                vehicleType = vehicleType,
                vehiclePlate = vehiclePlate,
                rating = 5.0f,
                approvalStatus = "PENDING",
                isOnline = false,
                currentLat = 13.4470,
                currentLng = -16.6790,
                driverLicense = driverLicense,
                isVerified = false
            )
            repository.saveDriver(newDriver)

            // Save to Cloud Firestore
            FirestoreManager.saveDriverOnboarding(
                driverId = uniqueId,
                name = name,
                phone = phone,
                vehicleType = vehicleType,
                vehiclePlate = vehiclePlate,
                driverLicense = driverLicense,
                verificationInfo = verificationInfo,
                documentUri = documentUri,
                onComplete = { success ->
                    onComplete(success)
                }
            )
        }
    }

    // ADMIN CONTROLS & AUTHENTICATION
    fun setAdminEmail(email: String) {
        _adminEmail.value = email
    }

    fun setAdminPassword(password: String) {
        _adminPassword.value = password
    }

    fun loginAdminWithEmail(email: String = _adminEmail.value, pass: String = _adminPassword.value) {
        val cleanEmail = email.trim()
        val cleanPass = pass
        if (cleanEmail.isBlank()) {
            _adminAuthError.value = "Please enter your corporate admin email address."
            return
        }
        if (cleanPass.isBlank()) {
            _adminAuthError.value = "Please enter your password."
            return
        }

        _adminAuthError.value = ""
        _isAdminAuthenticating.value = true

        viewModelScope.launch {
            FirebaseAuthManager.signInWithEmail(
                email = cleanEmail,
                pass = cleanPass,
                onSuccess = {
                    val user = FirebaseAuthManager.getCurrentUser()
                    if (user == null) {
                        _isAdminAuthenticating.value = false
                        _adminAuthError.value = "No authenticated administrator session."
                    } else {
                        user.getIdToken(true).addOnCompleteListener { task ->
                            _isAdminAuthenticating.value = false
                            _adminPassword.value = ""
                            val authorized = task.isSuccessful && task.result?.claims?.get("role") == "ADMIN"
                            _isAdminLoggedIn.value = authorized
                            if (authorized) {
                                _currentRole.value = "ADMIN"
                                _adminUserEmail.value = user.email.orEmpty()
                                _adminUserRole.value = "Administrator"
                                _adminAuthError.value = ""
                            } else {
                                _adminAuthError.value = "This account does not have administrator permissions."
                            }
                        }
                    }
                },
                onError = { errorMsg ->
                    _isAdminAuthenticating.value = false
                    _adminAuthError.value = errorMsg
                }
            )
        }
    }

    fun logoutAdmin() {
        FirebaseAuthManager.signOut()
        _isAdminLoggedIn.value = false
        _adminAuthError.value = ""
        _adminPassword.value = ""
        _currentRole.value = "PASSENGER"
    }

    fun loginWithOidcProvider(
        activity: android.app.Activity?,
        providerId: String = "oidc.waygo-sso",
        desiredEmail: String? = null,
        targetRoleContext: String = "ADMIN"
    ) {
        _isOidcAuthenticating.value = true
        _oidcStatusMessage.value = "Connecting to Firebase Auth OIDC Provider $providerId..."

        viewModelScope.launch {
            FirebaseAuthManager.signInWithOidcProvider(
                activity = activity,
                providerId = providerId,
                desiredEmail = desiredEmail,
                onSuccess = { result ->
                    _isOidcAuthenticating.value = false
                    _lastOidcResult.value = result
                    _oidcStatusMessage.value = "OIDC Auth Success! Role: ${result.resolvedRole}"

                    // Post-authentication role differentiation
                    if (result.resolvedRole == "ADMIN") {
                        _currentRole.value = "ADMIN"
                        _isAdminLoggedIn.value = true
                        _adminUserEmail.value = result.email
                        _adminUserRole.value = "OIDC SSO Admin (${result.providerId})"
                        _adminAuthError.value = ""
                    } else {
                        // PASSENGER role
                        _currentRole.value = "PASSENGER"
                        _isUserLoggedIn.value = true
                        _authError.value = ""
                        if (targetRoleContext == "ADMIN") {
                            _adminAuthError.value = "OIDC Post-Auth Check: Account resolved to PASSENGER role (${result.email}). Switch to Passenger Mode."
                        }
                    }
                },
                onError = { errorMsg ->
                    _isOidcAuthenticating.value = false
                    _oidcStatusMessage.value = "OIDC Provider Error: $errorMsg"
                    _adminAuthError.value = errorMsg
                    _authError.value = errorMsg
                }
            )
        }
    }

    fun approveDriver(driverId: String) {
        viewModelScope.launch {
            try { SecureBackend.call("reviewDriver",mapOf("driverId" to driverId,"status" to "APPROVED"));repository.updateDriverApprovalStatus(driverId,"APPROVED") }
            catch(e:Exception){ _adminAuthError.value="Unable to approve this driver." }
        }
    }

    fun rejectDriver(driverId: String) {
        viewModelScope.launch {
            try { SecureBackend.call("reviewDriver",mapOf("driverId" to driverId,"status" to "REJECTED"));repository.updateDriverApprovalStatus(driverId,"REJECTED") }
            catch(e:Exception){ _adminAuthError.value="Unable to reject this driver." }
        }
    }

    // SUPPORT MESSAGES
    fun sendSupportMsg(sender: String, text: String, category: String = "General") {
        if (text.isBlank()) return
        viewModelScope.launch {
            val messageEntity = SupportMessageEntity(
                senderRole = sender,
                message = text,
                issueCategory = category
            )
            repository.sendSupportMessage(messageEntity)


        }
    }

    /**
     * Connects to Firestore to listen for real-time messages for an active ride.
     * No participant messages are fabricated when Firestore is unavailable.
     */
    fun startChatSession(tripId: String) {
        if (activeChatTripId == tripId) return // Already active
        
        // Clean up previous registration
        chatListenerReg?.remove()
        chatListenerReg = null
        
        activeChatTripId = tripId
        _chatMessages.value = emptyList()

        val reg = FirestoreManager.listenToChatMessages(tripId) { remoteMessages ->
            if (remoteMessages.isNotEmpty()) {
                val current = _chatMessages.value
                val localOnly = current.filter { localMsg -> remoteMessages.none { it.id == localMsg.id } }
                _chatMessages.value = (remoteMessages + localOnly).sortedBy { it.timestamp }
            }
        }

        chatListenerReg = reg
    }

    /**
     * Sends a chat message in the active session with an optimistic local preview.
     */
    fun sendChatMessage(
        tripId: String,
        senderId: String,
        senderName: String,
        senderRole: String,
        text: String
    ) {
        if (text.isBlank()) return
        val newMsg = ChatMessage(
            id = "msg_" + System.currentTimeMillis() + "_" + (100..999).random(),
            tripId = tripId,
            senderId = senderId,
            senderName = senderName,
            senderRole = senderRole,
            message = text.trim(),
            timestamp = System.currentTimeMillis()
        )

        // Optimistically add locally for instantaneous chat response
        val current = _chatMessages.value
        if (current.none { it.id == newMsg.id }) {
            _chatMessages.value = current + newMsg
        }

        FirestoreManager.sendChatMessage(newMsg) { success ->
            if (!success) {
                Log.w("WayGoViewModel", "Cloud Firestore message sync notice: running local mode.")
            }
        }

        // Never fabricate a response from another trip participant.
    }

    fun endChatSession() {
        chatListenerReg?.remove()
        chatListenerReg = null
        activeChatTripId = null
        _chatMessages.value = emptyList()
    }

    fun addSavedPlace(name: String, label: String, lat: Double, lng: Double, iconType: String) {
        viewModelScope.launch {
            repository.saveSavedPlace(
                SavedPlaceEntity(
                    name = name,
                    label = label,
                    lat = lat,
                    lng = lng,
                    iconType = iconType
                )
            )
        }
    }

    fun removeSavedPlace(id: Long) {
        viewModelScope.launch {
            repository.deleteSavedPlaceById(id)
        }
    }

    private val _payoutState = MutableStateFlow<PayoutState>(PayoutState.Idle)
    val payoutState: StateFlow<PayoutState> = _payoutState.asStateFlow()

    fun requestWeeklyPayout(driverId: String, provider: String, phone: String, gross: Int, commission: Int, net: Int) {
        _authError.value="Payouts require a verified merchant payout integration. No payout was made."
    }

    fun resetPayoutState() {
        _payoutState.value = PayoutState.Idle
    }

    fun updateDriverLocation(driverId: String, lat: Double, lng: Double) {
        viewModelScope.launch {
            try { SecureBackend.call("updateLocation",mapOf("latitude" to lat,"longitude" to lng,"isOnline" to true))
                val uid=FirebaseAuthManager.getCurrentUser()?.uid ?: return@launch
                repository.updateDriverLocation(uid,lat,lng)
            } catch(e:Exception){_driverAuthError.value="Unable to publish your location."}
        }
    }

    // VEHICLE MILEAGE & MAINTENANCE SYSTEM
    fun updateVehicleMileage(driverId: String, newMileage: Double) {
        viewModelScope.launch {
            val existing = repository.getVehicleMileage(driverId) ?: VehicleMileageEntity(driverId = driverId)
            val updated = existing.copy(currentMileage = newMileage)
            repository.saveVehicleMileage(updated)
            checkAndTriggerMaintenanceReminders(updated)
        }
    }

    fun resetOilChange(driverId: String) {
        viewModelScope.launch {
            val existing = repository.getVehicleMileage(driverId) ?: VehicleMileageEntity(driverId = driverId)
            val updated = existing.copy(
                lastOilChangeMileage = existing.currentMileage,
                lastNotifiedOilChange = existing.currentMileage
            )
            repository.saveVehicleMileage(updated)
        }
    }

    fun resetTireCheck(driverId: String) {
        viewModelScope.launch {
            val existing = repository.getVehicleMileage(driverId) ?: VehicleMileageEntity(driverId = driverId)
            val updated = existing.copy(
                lastTireCheckMileage = existing.currentMileage,
                lastNotifiedTireCheck = existing.currentMileage
            )
            repository.saveVehicleMileage(updated)
        }
    }

    fun toggleSimulatedMileage(driverId: String, isSimulating: Boolean) {
        _driverAuthError.value="Simulated mileage is unavailable. Record actual mileage only."
    }

    private fun checkAndTriggerMaintenanceReminders(mileage: VehicleMileageEntity) {
        val current = mileage.currentMileage
        val driverId = mileage.driverId

        // Oil change check
        val drivenSinceOil = current - mileage.lastOilChangeMileage
        if (drivenSinceOil >= mileage.oilChangeInterval && current - mileage.lastNotifiedOilChange >= 100.0) {
            viewModelScope.launch {
                val driver = repository.getDriverById(driverId)
                if (driver != null) {
                    triggerDriverPushNotification(
                        driverId = driverId,
                        driverName = driver.name,
                        title = "⚠️ ROUTINE OIL CHANGE REQUIRED",
                        message = "Your vehicle has driven ${drivenSinceOil.toInt()} km since your last oil change. To keep your engine performing perfectly, please schedule an oil change soon!"
                    )
                    val updated = mileage.copy(lastNotifiedOilChange = current)
                    repository.saveVehicleMileage(updated)
                }
            }
        }

        // Tire check check
        val drivenSinceTire = current - mileage.lastTireCheckMileage
        if (drivenSinceTire >= mileage.tireCheckInterval && current - mileage.lastNotifiedTireCheck >= 100.0) {
            viewModelScope.launch {
                val driver = repository.getDriverById(driverId)
                if (driver != null) {
                    triggerDriverPushNotification(
                        driverId = driverId,
                        driverName = driver.name,
                        title = "⚠️ VEHICLE TIRE ROTATION & CHECK DUE",
                        message = "Your vehicle has covered ${drivenSinceTire.toInt()} km since your last tire inspection. Check tyre pressure and rotate tyres to ensure safety."
                    )
                    val updated = mileage.copy(lastNotifiedTireCheck = current)
                    repository.saveVehicleMileage(updated)
                }
            }
        }
    }

    private fun startVehicleMileageSimulationAndReminders() {
        // No synthetic mileage, demand or income is generated.
    }

    /**
     * Real-time GPS location tracking simulation for online fleet vehicles across Banjul and Kanifing.
     * Updates driver coordinates on the road network smoothly every 4 seconds.
     */
    private fun startRealtimeFleetLocationSimulation() {
        // Driver movement is never generated locally.
    }

    override fun onCleared() {
        super.onCleared()
        DriverFusedLocationTracker.stopTracking()
        chatListenerReg?.remove()
        passengerRideListener?.remove()
        driverVicinityListenerRegistration?.remove()
    }
}

class WayGoViewModelFactory(
    private val repository: WayGoRepository,
    private val sharedPreferences: android.content.SharedPreferences? = null
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(WayGoViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return WayGoViewModel(repository, sharedPreferences) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

data class PushNotification(
    val id: String,
    val driverId: String,
    val driverName: String,
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val payload: TripEntity? = null,
    var isRead: Boolean = false
)

sealed class PayoutState {
    object Idle : PayoutState()
    object Loading : PayoutState()
    data class Success(
        val refId: String,
        val provider: String,
        val amount: Int,
        val gross: Int,
        val commission: Int
    ) : PayoutState()
    data class Error(val message: String) : PayoutState()
}

