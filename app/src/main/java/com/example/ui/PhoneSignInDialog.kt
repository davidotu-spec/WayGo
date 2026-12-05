package com.example.ui

import android.app.Activity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.example.data.FirebaseAuthManager

@Composable
fun PhoneSignInDialog(activity: Activity?,onDismiss:()->Unit,onSuccess:()->Unit) {
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest={if(!busy)onDismiss()},title={Text("Verify your phone")},text={Column {
        if(verificationId==null) OutlinedTextField(phone,{phone=it},label={Text("Phone number with country code")})
        else OutlinedTextField(code,{code=it.filter(Char::isDigit).take(6)},label={Text("Six-digit SMS code")})
        Text("Standard SMS rates may apply. Your number is used for Firebase authentication.")
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
    }},confirmButton={TextButton(enabled=!busy,onClick={
        val screen=activity
        if(screen==null){error="An active screen is required."}
        else if(verificationId==null) {
            busy=true
            FirebaseAuthManager.verifyPhoneNumber(screen,phone,{verificationId=it;busy=false},{busy=false;onSuccess()},{error=it;busy=false})
        } else {
            busy=true
            FirebaseAuthManager.signInWithCode(verificationId!!,code,{busy=false;onSuccess()},{error=it;busy=false})
        }
    }){Text(if(busy)"Please wait…" else if(verificationId==null)"Send SMS" else "Verify")}},dismissButton={TextButton(onClick=onDismiss,enabled=!busy){Text("Cancel")}})
}
