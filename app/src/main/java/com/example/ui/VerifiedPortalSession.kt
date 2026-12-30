package com.example.ui

/** Server session identity and role must agree before any local portal is unlocked. */
internal fun verifiedPortalRole(session: Map<String, Any?>, expectedUid: String, currentUid: String?, portal: String? = null, allowAdmin: Boolean = false): String {
    check(expectedUid.isNotBlank() && currentUid == expectedUid && session["uid"] == expectedUid) { "The account changed. Please sign in again." }
    val role = session["role"] as? String
    check(role in if (allowAdmin) listOf("PASSENGER", "DRIVER", "ADMIN") else listOf("PASSENGER", "DRIVER")) { "Use the administrator portal for this account." }
    check(portal == null || portal == role) {
        if (portal == "DRIVER") "A verified, approved driver account is required." else "This account belongs to another portal. Select the matching account portal."
    }
    if (role == "DRIVER") {
        val driver = session["driver"] as? Map<*, *>
        check(driver?.get("approvalStatus") == "APPROVED") { "Driver approval is required before signing into Driver Fleet." }
    }
    return role!!
}
