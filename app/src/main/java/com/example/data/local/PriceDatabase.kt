package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.PriceEntry
import com.example.data.model.Store
import kotlinx.coroutines.flow.Flow

@Dao
interface StoreDao {
    @Query("SELECT * FROM stores ORDER BY name COLLATE NOCASE ASC")
    fun observeAllStores(): Flow<List<Store>>

    @Query("SELECT * FROM stores ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllStoresOnce(): List<Store>

    @Query("SELECT * FROM stores WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): Store?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(store: Store)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(stores: List<Store>)

    @Query("DELETE FROM stores WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PriceDao {
    @Query("SELECT * FROM price_entries ORDER BY createdAtMillis DESC")
    fun observeAllEntries(): Flow<List<PriceEntry>>

    @Query("SELECT * FROM price_entries ORDER BY createdAtMillis DESC")
    suspend fun getAllEntriesOnce(): List<PriceEntry>

    @Query("SELECT * FROM price_entries WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): PriceEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PriceEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<PriceEntry>)

    @Query("DELETE FROM price_entries WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [Store::class, PriceEntry::class],
    version = 1,
    exportSchema = false
)
abstract class PriceDatabase : RoomDatabase() {
    abstract fun storeDao(): StoreDao
    abstract fun priceDao(): PriceDao

    companion object {
        @Volatile
        private var INSTANCE: PriceDatabase? = null

        fun getInstance(context: Context): PriceDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PriceDatabase::class.java,
                    "cennik_prices.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
