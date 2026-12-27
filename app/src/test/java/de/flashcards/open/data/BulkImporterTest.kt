package de.flashcards.open.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.flashcards.open.data.db.AppDatabase
import de.flashcards.open.data.io.BulkEntry
import de.flashcards.open.data.io.BulkImporter
import de.flashcards.open.data.repo.FlashcardRepository
import de.flashcards.open.data.repo.MediaRepository
import de.flashcards.open.data.repo.SettingsRepository
import de.flashcards.open.domain.scheduler.Sm2Scheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A bulk import must never lose cards by accident. */
@RunWith(AndroidJUnit4::class)
class BulkImporterTest {
    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var importer: BulkImporter

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        importer = BulkImporter(FlashcardRepository(db, SettingsRepository(ctx), Sm2Scheduler, scope), MediaRepository(ctx.filesDir, db, scope))
    }

    @After fun tearDown() { scope.cancel(); db.close() }

    private fun csv(path: String, vararg cards: String) =
        BulkEntry(path.split('/')) { ("front;back\n" + cards.joinToString("\n") { "$it;x" }).byteInputStream() }

    private fun import(vararg e: BulkEntry) = runBlocking { importer.run("Root", e.toList()) {} }

    @Test fun `same file name in two subfolders gives two decks`() {
        val files = arrayOf(csv("Bio/week1/cards.csv", "a", "b"), csv("Bio/week2/cards.csv", "c"), csv("Art/x.csv", "d"))
        val first = import(*files)
        assertEquals(3, first.decksCreated); assertEquals(4, first.cardsAdded); assertEquals(0, first.cardsRemoved)
        val again = import(*files)
        assertEquals(0, again.decksCreated); assertEquals(0, again.cardsAdded); assertEquals(0, again.cardsRemoved)
    }

    @Test fun `an empty file does not wipe the deck`() {
        import(csv("Bio/cards.csv", "a", "b"), csv("Art/x.csv", "d"))
        val r = import(csv("Bio/cards.csv"), csv("Art/x.csv", "d"))
        assertEquals(0, r.cardsRemoved); assertEquals(1, r.errors.size)
    }
}
