package com.example.data

object StripeManager {
    /** Checkout sessions must be created by an authenticated backend using a server-calculated fare. */
    suspend fun initiateStripePayment(
        amountGmd: Double, passengerEmail: String, passengerName: String,
        passengerPhone: String, tripTxRef: String
    ): String? = null
}
