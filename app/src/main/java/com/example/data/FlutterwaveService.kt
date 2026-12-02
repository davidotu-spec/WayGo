package com.example.data

object FlutterwaveManager {
    /** Payment initiation and verification require a trusted backend; no merchant secrets in APKs. */
    suspend fun initiatePayment(
        amountGmd: Double, passengerEmail: String, passengerName: String,
        passengerPhone: String, tripTxRef: String
    ): String? = null

    suspend fun verifyPayment(transactionId: Long): FlutterwaveVerifyData? = null
}
