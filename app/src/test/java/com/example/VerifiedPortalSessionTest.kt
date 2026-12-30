package com.example

import com.example.ui.verifiedPortalRole
import org.junit.Assert.*
import org.junit.Test

class VerifiedPortalSessionTest {
    private fun session(role: String, approval: String = "APPROVED") = mapOf<String, Any?>("uid" to "own", "role" to role, "driver" to mapOf("approvalStatus" to approval))
    private fun denied(block: () -> Unit) { try { block(); fail("Unauthorized portal must remain locked") } catch (_: IllegalStateException) {} }
    @Test fun passengerCannotEnterDriverPortal() { denied { verifiedPortalRole(session("PASSENGER"), "own", "own", "DRIVER") } }
    @Test fun driverCannotEnterPassengerPortal() { denied { verifiedPortalRole(session("DRIVER"), "own", "own", "PASSENGER") } }
    @Test fun correctPortalAcceptsOnlyMatchingIdentity() {
        assertEquals("PASSENGER", verifiedPortalRole(session("PASSENGER"), "own", "own", "PASSENGER"))
        assertEquals("DRIVER", verifiedPortalRole(session("DRIVER"), "own", "own", "DRIVER"))
    }
    @Test fun staleIdentityAndMismatchedServerIdentityAreRejected() {
        denied { verifiedPortalRole(session("PASSENGER"), "own", "another", "PASSENGER") }
        denied { verifiedPortalRole(session("PASSENGER") + ("uid" to "another"), "own", "own", "PASSENGER") }
        denied { verifiedPortalRole(session("PASSENGER"), "", null) }
    }
    @Test fun pendingRejectedAndMissingDriverApprovalCannotUnlockFleet() {
        listOf("PENDING", "REJECTED", "").forEach { denied { verifiedPortalRole(session("DRIVER", it), "own", "own", "DRIVER") } }
        denied { verifiedPortalRole(mapOf("uid" to "own", "role" to "DRIVER"), "own", "own", "DRIVER") }
    }
    @Test fun unknownRolesAndAdminCannotUsePassengerOrDriverPortals() {
        listOf("ADMIN", "driver", "", "OWNER").forEach { role -> denied { verifiedPortalRole(session(role), "own", "own") } }
        denied { verifiedPortalRole(session("ADMIN"), "own", "own", "DRIVER", allowAdmin = true) }
        assertEquals("ADMIN", verifiedPortalRole(session("ADMIN"), "own", "own", allowAdmin = true))
    }
}
