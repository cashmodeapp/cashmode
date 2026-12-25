package com.invisia.financeiro.ledger

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.engine.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class RestoreUndoTest {
    private val day = LocalDate.of(2026, 12, 18)
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var repo: LedgerRepository
    private lateinit var copy: ByteArray

    @Before fun open() = runBlocking {
        repo = LedgerRepository.open(context)
        repo.saveAccount(Account(0, null, "Conta", AccountKind.EVERYDAY, 100_00, day)); repo.saveCard(Card(0, null, "Cartão", 500_00, 27, 5, 1))
        copy = ByteArrayOutputStream().also { repo.backupTo(it) }.toByteArray(); spend(11_11)
    }
    @After fun close() { repo.close(); context.databaseList().forEach { context.deleteDatabase(it) }; context.filesDir.listFiles()?.forEach { it.delete() } }

    private suspend fun spend(v: Cents) { repo.add(Entry(kind = EntryKind.EXPENSE, amount = v, date = day, accountId = 1)) }
    private suspend fun amounts() = repo.book.first().entries.map { it.amount }
    private suspend fun restore(b: ByteArray = copy) = repo.restoreKeeping(ByteArrayInputStream(b), day)
    private fun points() = context.filesDir.list()!!.filter { it.startsWith("antes-") }

    @Test fun `desfazer a segunda restauracao devolve o que foi lancado entre as duas`() = runBlocking {
        assertTrue(restore()); spend(33_33); assertTrue(restore()); assertEquals(emptyList<Long>(), amounts())
        assertEquals(true, repo.undoRestore()); assertEquals(listOf(33_33L), amounts())
        assertEquals("2026-12-18", repo.notes.first()["antes_restaurar"]) // ainda há uma antes desta
        assertEquals(true, repo.undoRestore()); assertEquals(listOf(11_11L), amounts()); assertNull(repo.notes.first()["antes_restaurar"])
        assertNull(repo.undoRestore()); assertEquals(emptyList<String>(), points())
    }

    @Test fun `quem vem da versao antiga ainda volta ao livro que ela guardou`() = runBlocking {
        repo.backupTo(File(context.filesDir, "antes-de-restaurar.db").outputStream()); assertTrue(repo.restoreFrom(ByteArrayInputStream(copy)))
        assertEquals(true, repo.undoRestore()); assertEquals(listOf(11_11L), amounts())
    }

    @Test fun `guarda so as cinco ultimas e apagar tudo leva todas`() = runBlocking {
        repeat(8) { assertTrue(restore()); spend(it + 1L) }; assertEquals(5, points().size)
        assertEquals(true, repo.undoRestore()); assertEquals(listOf(7L), amounts()); repo.reset(); assertEquals(emptyList<String>(), points())
    }

    @Test fun `copia com valor impossivel e recusada e nada muda`() = runBlocking {
        for (sql in listOf("UPDATE card SET closingDay = 0", "INSERT OR REPLACE INTO setting VALUES ('durar_ate', 'banana')", "INSERT OR REPLACE INTO setting VALUES ('resumo_hora', '99')", "UPDATE account SET kind = 'NADA'", "UPDATE account SET openedOn = 99999999999")) {
            val f = File(context.cacheDir, "ruim.db").apply { writeBytes(copy) }
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL(sql); it.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { c -> c.moveToFirst() } }
            assertFalse(sql, restore(f.readBytes())); assertEquals(sql, listOf(11_11L), amounts()); assertEquals(sql, emptyList<String>(), points())
        }
        assertEquals(emptyList<String>(), context.databaseList().filter { it.startsWith("livro-") })
    }

    @Test fun `livro estranho que ja era da pessoa volta com o desfazer`() = runBlocking {
        repo.add(Entry(kind = EntryKind.CARD_PURCHASE, amount = 5_00, date = LocalDate.of(1700, 1, 1), cardId = 1, statementShift = -6000))
        assertTrue(restore()); assertEquals(true, repo.undoRestore()); assertEquals(listOf(11_11L, 5_00L), amounts())
    }
}
