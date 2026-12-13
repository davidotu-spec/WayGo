package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
class IdentityCacheIsolationTest {
    @Test fun accountCachesAreDifferentAndUnseeded()= runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        val alice=WayGoDatabase.getDatabase(context,scope,"cache-alice")
        val bob=WayGoDatabase.getDatabase(context,scope,"cache-bob")
        assertNotSame(alice,bob)
        assertNull(alice.dao().getUserProfile())
        assertTrue(bob.dao().getAllDrivers().isEmpty())
        alice.dao().insertOrUpdateProfile(UserProfileEntity(name="Alice",phone="private"))
        assertNull("Bob must not see Alice's profile",bob.dao().getUserProfile())
        withContext(Dispatchers.IO){WayGoDatabase.clearIdentity(context,"cache-alice")}
        assertNull(alice.dao().getUserProfile())
        scope.cancel()
    }
    @Test fun cacheNamesDoNotExposeIdentities() {
        val key=SessionIdentity.cacheKey("alice@example.com")
        assertEquals(64,key.length)
        assertFalse(key.contains("alice"))
        assertNotEquals(key,SessionIdentity.cacheKey("bob@example.com"))
    }
    @Test fun unavailableServicesNeverReportFinancialOrOperationalSuccess() {
        var result:Boolean?=null
        FirestoreManager.saveDriverOnboarding("driver","Name","","CAR","PLATE","LICENSE","",onComplete={result=it})
        assertEquals(false,result)
        FirestoreManager.saveTripRatingToFirestore("trip","driver","Driver","Passenger",5,"","",0){result=it}
        assertEquals(false,result)
        assertNull(FirebaseAuthManager.getCurrentUser())
    }
}
