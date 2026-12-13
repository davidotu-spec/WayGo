package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope

/** Per-identity caches. No demo profiles, balances, drivers or rides are seeded. */
@Database(entities=[UserProfileEntity::class,DriverEntity::class,TripEntity::class,SupportMessageEntity::class,
    ScheduledRideEntity::class,SavedPlaceEntity::class,VehicleMileageEntity::class,PastRideHistoryEntity::class],version=10,exportSchema=false)
abstract class WayGoDatabase : RoomDatabase() {
    abstract fun dao(): WayGoDao
    companion object {
        private val instances=mutableMapOf<String,WayGoDatabase>()
        @Synchronized
        fun getDatabase(context:Context,scope:CoroutineScope,uid:String?=FirebaseAuthManager.getCurrentUser()?.uid):WayGoDatabase {
            val key=SessionIdentity.cacheKey(uid)
            return instances.getOrPut(key) { Room.databaseBuilder(context.applicationContext,WayGoDatabase::class.java,"waygo_$key")
                .fallbackToDestructiveMigration().build() }
        }
        @Synchronized
        fun clearIdentity(context:Context,uid:String?) { instances[SessionIdentity.cacheKey(uid)]?.clearAllTables() }
    }
}
