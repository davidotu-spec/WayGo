package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun GoogleAccountAuthDialog(
    userRole: String = "PASSENGER", isDark: Boolean = false, onDismiss: () -> Unit,
    onAuthenticate: (email: String, name: String, pass: String, vehicleType: String, vehiclePlate: String,
                     licenseNum: String, isRegister: Boolean, onError: (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var applyAsNewDriver by remember { mutableStateOf(false) }
    var vehicle by remember { mutableStateOf("CAR") }
    var contactPhone by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var license by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("Continue with Google") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Choose your Google account to sign in securely.")
            if (userRole == "DRIVER") {
                Row {
                    Checkbox(checked = applyAsNewDriver, onCheckedChange = { applyAsNewDriver = it })
                    Text("Apply as a new driver", modifier = Modifier.padding(top = 12.dp))
                }
            }
            if (userRole == "DRIVER" && applyAsNewDriver) {
                OutlinedTextField(vehicle, { vehicle = it.uppercase() }, label = { Text("Vehicle type: CAR, TAXI, VAN or TRICYCLE") })
                OutlinedTextField(contactPhone, { contactPhone = it }, label = { Text("Contact phone with country code") })
                OutlinedTextField(plate, { plate = it }, label = { Text("Vehicle plate") })
                OutlinedTextField(license, { license = it }, label = { Text("Driver license") })
                Text("New drivers must be approved before accepting rides.")
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { TextButton(enabled = !loading, onClick = {
            if (userRole == "DRIVER" && applyAsNewDriver && (plate.isBlank() || license.isBlank() || contactPhone.isBlank())) {
                error = "Enter the vehicle and license details first."
            } else {
                loading = true
                scope.launch {
                    try {
                        val (email, name) = com.example.data.GoogleIdentity.signIn(context)
                        onAuthenticate(email, name, contactPhone, vehicle, plate, license, applyAsNewDriver) { message -> error = message; loading = false }
                    } catch (e: kotlinx.coroutines.CancellationException) { loading = false; throw e }
                    catch (e: Exception) { error = e.localizedMessage ?: "Google sign-in failed."; loading = false }
                }
            }
        }) { Text(if (loading) "Signing in…" else "Sign in with Google") } },
        dismissButton = { TextButton(enabled = !loading, onClick = onDismiss) { Text("Cancel") } })
}
