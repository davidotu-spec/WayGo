package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.data.SecureBackend
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VerifiedRidePayment(rideId: String, provider: String) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var status by remember(rideId) { mutableStateOf("Checking payment status…") }
    var paid by remember(rideId) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(rideId) {
        while (!paid) {
            try {
                val result=SecureBackend.call("paymentStatus",mapOf("requestId" to rideId))
                paid=result["paymentStatus"]=="paid"
                status=if(paid) "Payment verified by the server." else "Payment due: ${result["fareGmd"]} GMD"
            } catch(e:Exception) { status="Unable to verify payment. Please check your connection." }
            delay(5000)
        }
    }
    Column {
        Text(status)
        if (!paid) Button(enabled=!loading,onClick={
            loading=true
            scope.launch {
                try {
                    val response=SecureBackend.call("beginCheckout",mapOf("requestId" to rideId,"provider" to provider))
                    val uri=Uri.parse(response["url"] as? String ?: error("Invalid checkout URL"))
                    check(uri.scheme=="https" && uri.host in setOf("checkout.stripe.com","checkout.flutterwave.com")) { "Unrecognized payment provider." }
                    context.startActivity(Intent(Intent.ACTION_VIEW,uri))
                    status="Return here after checkout. Payment is confirmed only after server verification."
                } catch(e:Exception) { status="Unable to start checkout. Please try again or contact support." }
                finally { loading=false }
            }
        }) { Text(if(loading) "Opening checkout…" else "Pay with $provider") }
    }
}
