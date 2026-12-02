package com.example.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*

@Composable
fun AccountVerificationDialog(
    userEmail: String, userRole: String, generatedCode: String = "",
    verificationMessage: String, isDark: Boolean = false,
    onVerifyCode: (String) -> Boolean, onResendEmail: () -> Unit, onDismiss: () -> Unit
) {
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Open the Firebase verification link sent to $userEmail, then select Continue.") }
    val user = com.example.data.FirebaseAuthManager.getCurrentUser()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verify your email") },
        text = { Text(message) },
        confirmButton = {
            TextButton(enabled = !checking, onClick = {
                if (user == null) {
                    message = "Please sign in before verifying your email."
                } else {
                    checking = true
                    user.reload().addOnCompleteListener { task ->
                        checking = false
                        if (!task.isSuccessful || !onVerifyCode("")) {
                            message = "Email is not yet verified. Open the verification link in your inbox and try again."
                        }
                    }
                }
            }) { Text(if (checking) "Checking…" else "Continue") }
        },
        dismissButton = {
            TextButton(onClick = {
                onResendEmail()
                message = "Verification email requested. Check your inbox and spam folder."
            }) { Text("Resend email") }
        }
    )
}
