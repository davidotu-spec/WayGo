package com.example.ui

import android.app.Activity
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.utils.AuthValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * UI State representing the authentication flow and status for both Passenger and Driver roles.
 */
sealed class AuthUiState {
    object Idle : AuthUiState()
    object Loading : AuthUiState()
    data class Authenticated(val role: String, val email: String?, val displayName: String?) : AuthUiState()
    data class Error(val message: String) : AuthUiState()
}

/**
 * AuthenticationViewModel centralizes authentication logic using Firebase Auth,
 * supporting passenger and driver sign-in, registration, email verification,
 * Google ID token authentication, and role selection.
 */
class AuthenticationViewModel(
    private val repository: WayGoRepository,
    private val sharedPrefs: SharedPreferences? = null
) : ViewModel() {

    private val tag = "AuthenticationVM"

    // Role state: "PASSENGER" or "DRIVER"
    private val _selectedRole = MutableStateFlow("PASSENGER")
    val selectedRole: StateFlow<String> = _selectedRole.asStateFlow()

    // Overall auth UI state
    private val _authState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val authState: StateFlow<AuthUiState> = _authState.asStateFlow()

    // Passenger Auth state
    private val _isPassengerLoggedIn = MutableStateFlow(false)
    val isPassengerLoggedIn: StateFlow<Boolean> = _isPassengerLoggedIn.asStateFlow()

    private val _isPassengerAuthenticating = MutableStateFlow(false)
    val isPassengerAuthenticating: StateFlow<Boolean> = _isPassengerAuthenticating.asStateFlow()

    private val _passengerAuthError = MutableStateFlow("")
    val passengerAuthError: StateFlow<String> = _passengerAuthError.asStateFlow()

    // Driver Auth state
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

    private val _activeDriverId = MutableStateFlow(FirebaseAuthManager.getCurrentUser()?.uid.orEmpty())
    val activeDriverId: StateFlow<String> = _activeDriverId.asStateFlow()

    // Account verification dialog state
    private val _isVerificationPending = MutableStateFlow(false)
    val isVerificationPending: StateFlow<Boolean> = _isVerificationPending.asStateFlow()

    private val _pendingVerificationEmail = MutableStateFlow("")
    val pendingVerificationEmail: StateFlow<String> = _pendingVerificationEmail.asStateFlow()

    private val _pendingVerificationRole = MutableStateFlow("PASSENGER")
    val pendingVerificationRole: StateFlow<String> = _pendingVerificationRole.asStateFlow()

    private val _verificationCode = MutableStateFlow("")
    val verificationCode: StateFlow<String> = _verificationCode.asStateFlow()

    private val _verificationMessage = MutableStateFlow("")
    val verificationMessage: StateFlow<String> = _verificationMessage.asStateFlow()

    // Profile completion prompt
    private val _pendingProfileCompletion = MutableStateFlow<PendingProfileCompletion?>(null)
    val pendingProfileCompletion: StateFlow<PendingProfileCompletion?> = _pendingProfileCompletion.asStateFlow()

    init {
        checkCurrentUserSession()
    }

    private var sessionGeneration = 0

    private fun clearPortalSession() {
        _isPassengerLoggedIn.value = false
        _isDriverLoggedIn.value = false
        _activeDriverId.value = ""
    }

    private fun checkCurrentUserSession(
        expectedRole: String? = null,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val generation = ++sessionGeneration
        clearPortalSession()
        val user = FirebaseAuthManager.getCurrentUser()
        if (user == null) {
            _isPassengerAuthenticating.value = false
            _isDriverAuthenticating.value = false
            return
        }
        if (!user.isEmailVerified && user.phoneNumber.isNullOrBlank()) {
            _pendingVerificationEmail.value = user.email.orEmpty()
            _pendingVerificationRole.value = expectedRole ?: _selectedRole.value
            _isVerificationPending.value = true
            _verificationMessage.value = "Open the Firebase verification link in your email, then continue."
            _isPassengerAuthenticating.value = false
            _isDriverAuthenticating.value = false
            _authState.value = AuthUiState.Idle
            return
        }
        viewModelScope.launch {
            try {
                val session = SecureBackend.call("session", expectedRole?.let { mapOf("portal" to it) } ?: emptyMap())
                if (generation != sessionGeneration) return@launch
                val role = verifiedPortalRole(session, user.uid, FirebaseAuthManager.getCurrentUser()?.uid, expectedRole)
                _selectedRole.value = role
                _activeDriverId.value = if (role == "DRIVER") user.uid else ""
                _isDriverLoggedIn.value = role == "DRIVER"
                _isPassengerLoggedIn.value = role == "PASSENGER"
                _authState.value = AuthUiState.Authenticated(role, user.email, user.displayName)
                onSuccess()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != sessionGeneration) return@launch
                clearPortalSession()
                val message = if (e is IllegalStateException) e.message ?: "Unable to load your verified account."
                    else "Unable to load your verified account. Check your connection and try again."
                if (expectedRole == "DRIVER") _driverAuthError.value = message else _passengerAuthError.value = message
                _authState.value = AuthUiState.Error(message)
                onError(message)
            } finally {
                _isPassengerAuthenticating.value = false
                _isDriverAuthenticating.value = false
            }
        }
    }

    fun setSelectedRole(role: String) {
        _selectedRole.value = role
        sharedPrefs?.edit()?.putString("active_user_role", role)?.apply()
    }

    fun setDriverEmail(email: String) {
        _driverEmail.value = email
    }

    fun setDriverPassword(pass: String) {
        _driverPassword.value = pass
    }

    fun clearErrors() {
        _passengerAuthError.value = ""
        _driverAuthError.value = ""
    }

    // ==========================================
    // PASSENGER AUTHENTICATION FLOWS
    // ==========================================

    fun loginPassengerWithEmail(email: String, pass: String) {
        if (_isPassengerAuthenticating.value) return
        clearPortalSession()
        _passengerAuthError.value = ""
        _isPassengerAuthenticating.value = true
        _authState.value = AuthUiState.Loading
        FirebaseAuthManager.signInWithEmail(email, pass,
            onSuccess = { checkCurrentUserSession("PASSENGER") },
            onError = {
                _isPassengerAuthenticating.value = false
                _passengerAuthError.value = it
                _authState.value = AuthUiState.Error(it)
            })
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
            _passengerAuthError.value = err
            onError(err)
            return
        }
        val cleanEmail = signUpCheck.normalizedValue ?: AuthValidator.normalizeEmail(email)
        val cleanPass = pass

        clearPortalSession()
        _passengerAuthError.value = ""
        _isPassengerAuthenticating.value = true
        _authState.value = AuthUiState.Loading

        viewModelScope.launch {
            FirebaseAuthManager.createUserWithEmail(
                email = cleanEmail,
                pass = cleanPass,
                onSuccess = {
                    _isPassengerAuthenticating.value = false
                    _passengerAuthError.value = ""
                    val currentUid = FirebaseAuthManager.getCurrentUser()?.uid ?: "user_${System.currentTimeMillis()}"
                    viewModelScope.launch {
                        val currentProf = repository.userProfileFlow.firstOrNull()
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
                        triggerProfileCompletionPrompt(
                            uid = currentUid,
                            email = cleanEmail,
                            initialName = finalName,
                            initialPhone = finalPhone,
                            role = "PASSENGER"
                        )
                        triggerAccountVerification(cleanEmail, "PASSENGER", onComplete = onSuccess)
                    }
                },
                onError = { errorMsg ->
                    _isPassengerAuthenticating.value = false
                    _passengerAuthError.value = errorMsg
                    _authState.value = AuthUiState.Error(errorMsg)
                    onError(errorMsg)
                }
            )
        }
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
        _isPassengerAuthenticating.value = true
        _passengerAuthError.value = ""
        checkCurrentUserSession("PASSENGER", onSuccess, onError)
    }

    // ==========================================
    // DRIVER AUTHENTICATION FLOWS
    // ==========================================

    fun loginDriverWithEmail(
        email: String = _driverEmail.value,
        pass: String = _driverPassword.value,
        onSuccess: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (_isDriverAuthenticating.value) return
        clearPortalSession()
        _driverAuthError.value = ""
        _isDriverAuthenticating.value = true
        _authState.value = AuthUiState.Loading
        FirebaseAuthManager.signInWithEmail(email, pass,
            onSuccess = {
                _driverPassword.value = ""
                checkCurrentUserSession("DRIVER", onSuccess, onError)
            },
            onError = {
                _isDriverAuthenticating.value = false
                _driverPassword.value = ""
                _driverAuthError.value = it
                _authState.value = AuthUiState.Error(it)
                onError(it)
            })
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
        if (!isRegisterMode) {
            _isDriverAuthenticating.value = true
            _driverAuthError.value = ""
            checkCurrentUserSession("DRIVER", onSuccess, onError)
            return
        }
        _isDriverAuthenticating.value = true
        FirestoreManager.saveDriverOnboarding(user.uid, user.displayName.orEmpty(),
            user.phoneNumber ?: pass, vehicleType, vehiclePlate, licenseNum, "", onComplete = { ok ->
                _isDriverAuthenticating.value = false
                val message = if (ok) "Application submitted. Wait for driver approval before signing into Driver Fleet."
                    else "Unable to submit the driver application. Check the details and connection, then try again."
                _driverAuthError.value = message
                onError(message)
            })
    }

    // ==========================================
    // LOGOUT & SESSION MANAGEMENT
    // ==========================================

    fun logoutPassenger() {
        sessionGeneration++
        clearPortalSession()
        FirebaseAuthManager.signOut()
        _isPassengerLoggedIn.value = false
        _passengerAuthError.value = ""
        _authState.value = AuthUiState.Idle
    }

    fun logoutDriver() {
        sessionGeneration++
        clearPortalSession()
        FirebaseAuthManager.signOut()
        _isDriverLoggedIn.value = false
        _driverAuthError.value = ""
        _driverPassword.value = ""
        _authState.value = AuthUiState.Idle
    }

    fun logoutAll() {
        sessionGeneration++
        clearPortalSession()
        FirebaseAuthManager.signOut()
        _isPassengerLoggedIn.value = false
        _isDriverLoggedIn.value = false
        _passengerAuthError.value = ""
        _driverAuthError.value = ""
        _authState.value = AuthUiState.Idle
    }

    // ==========================================
    // ACCOUNT VERIFICATION & PROFILE COMPLETION
    // ==========================================

    fun triggerAccountVerification(email: String, role: String, onComplete: () -> Unit = {}) {
        val cleanEmail = email.trim()
        val code = ""
        _verificationCode.value = code
        _pendingVerificationEmail.value = cleanEmail
        _pendingVerificationRole.value = role
        _verificationMessage.value = "Open the Firebase verification link in your email, then return and continue."
        _isVerificationPending.value = true

        viewModelScope.launch(Dispatchers.IO) {
            EmailVerificationService.sendVerificationEmail(
                recipientEmail = cleanEmail,
                verificationCode = code,
                userName = "WayGo User",
                role = role
            )
        }
        onComplete()
    }

    fun confirmAccountVerification(inputCode: String): Boolean {
        val user = FirebaseAuthManager.getCurrentUser()
        val isCodeValid = user != null && user.isEmailVerified &&
            user.email.equals(_pendingVerificationEmail.value, ignoreCase = true)

        if (isCodeValid) {
            val role = _pendingVerificationRole.value
            _isVerificationPending.value = false
            checkCurrentUserSession(role)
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
            EmailVerificationService.sendVerificationEmail(
                recipientEmail = targetEmail,
                verificationCode = newCode,
                userName = "WayGo User",
                role = _pendingVerificationRole.value
            )
        }
    }

    fun cancelAccountVerification() {
        _isVerificationPending.value = false
    }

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
        val role = pending?.role ?: _selectedRole.value

        _pendingProfileCompletion.value = null

        viewModelScope.launch {
            FirestoreManager.saveUserProfileToFirestore(
                userId = uid,
                displayName = displayName,
                phoneNumber = phoneNumber,
                email = email,
                role = role
            ) { _ -> }

            if (role == "DRIVER") {
                val driverId = _activeDriverId.value
                val existing = repository.allDriversFlow.firstOrNull()?.find { it.id == driverId }
                if (existing != null) {
                    repository.saveDriver(existing.copy(name = displayName, phone = phoneNumber))
                }
            } else {
                val currentProf = repository.userProfileFlow.firstOrNull()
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
            onComplete()
        }
    }
}

class AuthenticationViewModelFactory(
    private val repository: WayGoRepository,
    private val sharedPreferences: SharedPreferences? = null
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AuthenticationViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return AuthenticationViewModel(repository, sharedPreferences) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
