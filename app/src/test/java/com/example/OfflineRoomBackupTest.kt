package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LocalBackupCodec
import com.example.data.local.PriceDatabase
import com.example.data.model.CaptureSource
import com.example.data.model.PriceEntry
import com.example.data.repository.PriceRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineRoomBackupTest {

    private lateinit var db: PriceDatabase
    private lateinit var repository: PriceRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PriceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = PriceRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `saves batch, registers store, exports and re-imports json without duplicates`() = runBlocking {
        val entry1 = PriceEntry(
            productName = "Сыр Российский 200 г",
            storeName = "Магнит",
            price = 189.0,
            unitAmount = 200.0,
            unitLabel = "г",
            sourceType = CaptureSource.CAMERA.wireValue
        )
        val saveResult = repository.saveScannedBatch(
            entries = listOf(entry1),
            storeName = "Магнит",
            storeBranch = "ул. Мира, 4",
            storeNote = "",
            existingStores = emptyList()
        )
        assertTrue(saveResult.isSuccess)
        assertEquals(1, saveResult.getOrThrow())

        val stores = repository.observeStores().first()
        val entries = repository.observePriceEntries().first()
        assertEquals(1, stores.size)
        assertEquals("Магнит", stores.first().name)
        assertEquals(1, entries.size)

        val json = repository.exportBackupJson().getOrThrow()
        val csv = repository.exportBackupCsv().getOrThrow()
        assertTrue(csv.contains("Сыр Российский 200 г"))

        // Re-importing the exact same backup must deduplicate by ID
        val duplicateImport = repository.importBackupJson(json).getOrThrow()
        assertEquals(0, duplicateImport.storesAdded)
        assertEquals(0, duplicateImport.entriesAdded)

        // Parsing into a fresh backup checks structural validity
        val parsed = LocalBackupCodec.parseBackupJson(json)
        assertEquals(1, parsed.stores.size)
        assertEquals(1, parsed.entries.size)
    }
}
