package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object SessionIdentity {
    private var guestKey = "guest_" + java.util.UUID.randomUUID().toString()
    private val _uid = MutableStateFlow<String?>(null)
    val uid = _uid.asStateFlow()
    fun update(uid: String?) {
        if (_uid.value != uid) {
            DriverFusedLocationTracker.stopTracking()
            FirestoreRealtimeTrackingService.getInstance().removeAllListeners()
            if(uid==null) guestKey="guest_" + java.util.UUID.randomUUID().toString()
            _uid.value = uid
        }
    }
    fun cacheKey(uid: String?): String = uid?.let {
        java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray(Charsets.UTF_8)).joinToString("") { byte -> "%02x".format(byte) }
    } ?: guestKey
}
