package com.example.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.example.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

@Composable
internal fun PassengerAccountScreen(
    viewModel: WayGoViewModel,
    profile: UserProfileEntity?,
    initialSection: String,
    onSignOut: () -> Unit,
    onRide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val user = FirebaseAuthManager.getCurrentUser()
    val uid = user?.uid.orEmpty()
    val places by viewModel.allSavedPlaces.collectAsState()
    val theme by viewModel.themeMode.collectAsState()
    val scope = rememberCoroutineScope()
    var history by remember(uid) { mutableStateOf(AccountHistoryState()) }
    var refresh by remember(uid) { mutableIntStateOf(0) }
    var busy by remember(uid) { mutableStateOf(false) }
    var message by remember(uid) { mutableStateOf<String?>(null) }
    var showPasswordSetup by remember(uid) { mutableStateOf(false) }
    LaunchedEffect(uid) {
        if (uid.isNotBlank()) {
            try {
                withTimeout(15000) { viewModel.refreshPassengerAccountContact(uid) }
            } catch (e: TimeoutCancellationException) {
                message = "Connect to refresh your contact details."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Your contact details couldn’t refresh. Showing your saved profile."
            }
        }
    }
    LaunchedEffect(uid, refresh) {
        if (uid.isBlank()) {
            history = AccountHistoryState(error = "Sign in again to load your trips.")
            return@LaunchedEffect
        }
        history = history.copy(loading = true, error = null)
        try {
            val records = withTimeout(25000) { SecureBackend.call("listRides").maps("rides") }
            if (FirebaseAuthManager.getCurrentUser()?.uid == uid)
                history = AccountHistoryState(passengerAccountHistory(uid, records), loaded = true)
        } catch (e: TimeoutCancellationException) {
            history =
                history.copy(
                    error =
                        "Your trips couldn’t be refreshed. Check your connection and try again.",
                )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            history =
                history.copy(
                    error =
                        "Your trips couldn’t be refreshed. Check your connection and try again.",
                )
        } finally {
            history = history.copy(loading = false)
        }
    }
    fun updateAccount(action: suspend () -> Boolean, success: String, onSaved: () -> Unit = {}) {
        if (busy || uid.isBlank()) return
        scope.launch {
            busy = true
            message = null
            try {
                if (
                    withTimeout(25000) { action() } &&
                        FirebaseAuthManager.getCurrentUser()?.uid == uid
                ) {
                    message = success
                    onSaved()
                } else
                    message =
                        "We couldn’t confirm your changes. Check your connection and try again."
            } catch (e: TimeoutCancellationException) {
                message = "We couldn’t confirm your changes. Check your connection and try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "We couldn’t confirm your changes. Please try again."
            } finally {
                busy = false
            }
        }
    }
    PassengerAccountContent(
        profile = profile,
        email = user?.email.orEmpty(),
        emailVerified = user?.isEmailVerified == true,
        providers = user?.providerData?.map { it.providerId }.orEmpty(),
        history = history,
        places = if (uid.isNotBlank()) places else emptyList(),
        themeMode = theme,
        busy = busy,
        message = message,
        initialPage = accountPageForLegacyRoute(initialSection),
        onRide = onRide,
        onRefresh = { refresh++ },
        onSaveProfile = { name, phone, onSaved ->
            updateAccount(
                { viewModel.savePassengerAccountContact(uid, name, phone) },
                "Your profile was updated.",
                onSaved,
            )
        },
        onAddPlace = { location, label ->
            updateAccount(
                { viewModel.savePassengerAccountPlace(uid, location, label) },
                "Saved place added on this device.",
            )
        },
        onRemovePlace = { id ->
            updateAccount(
                { viewModel.removePassengerAccountPlace(uid, id) },
                "Saved place removed from this device.",
            )
        },
        onUsePlace = { place ->
            if (!busy) {
                viewModel.selectOneTapDestination(place)
                onRide()
            }
        },
        onTheme = viewModel::setThemeMode,
        onPasswordSetup = { showPasswordSetup = true },
        onPermissions = {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            } catch (e: android.content.ActivityNotFoundException) {
                message = "Open Android Settings to manage WayGo permissions."
            }
        },
        onSignOut = onSignOut,
        modifier = modifier,
    )
    if (showPasswordSetup)
        ForgotPasswordDialog(
            initialEmail = user?.email.orEmpty(),
            isDark = MaterialTheme.colorScheme.surface.luminance() < 0.2f,
            onDismiss = { showPasswordSetup = false },
        )
}
