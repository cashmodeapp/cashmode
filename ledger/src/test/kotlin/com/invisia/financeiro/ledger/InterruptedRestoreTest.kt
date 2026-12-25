package com.invisia.financeiro.ledger

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.engine.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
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

/** Restaurar nunca pode custar o que já estava no app. Cada teste interrompe a troca em um ponto. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class InterruptedRestoreTest {
    private val day = LocalDate.of(2026, 12, 18)
    private val base get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val folder get() = base.getDatabasePath(LedgerRepository.FILE).parentFile!!
    private var blockAt = -1

    /** Bloqueia a gravação na pasta quando o app pergunta pelo caminho do banco pela [blockAt]-ésima vez. */
    private inner class Phone(base: Context) : ContextWrapper(base) {
        var asked = 0
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String): File {
            if (blockAt >= 0 && asked++ == blockAt) folder.setWritable(false)
            return super.getDatabasePath(name)
        }
    }
    private lateinit var repo: LedgerRepository
    private lateinit var copy: ByteArray

    @Before fun fill() = runBlocking {
        repo = LedgerRepository.open(Phone(base))
        val a = repo.saveAccount(Account(0, null, "Conta", AccountKind.EVERYDAY, 100_00, day))
        repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day, accountId = a))
        copy = ByteArrayOutputStream().also { repo.backupTo(it) }.toByteArray()
        repo.add(Entry(kind = EntryKind.EXPENSE, amount = 25_00, date = day, accountId = a))
        Unit
    }
    @After fun clean() { folder.setWritable(true); repo.close(); folder.listFiles()?.forEach { it.delete() } }

    private suspend fun intact(r: LedgerRepository) = assertEquals(listOf(10_00L, 25_00L), r.book.first().entries.map { it.amount }.sorted())
    private fun leftovers() = folder.list()!!.filter { it.startsWith("livro-") }

    @Test fun `sem espaco enquanto recebe a copia, o livro continua e o app segue gravando`() = runBlocking {
        val half = object : InputStream() {
            var n = 0
            override fun read(): Int = if (n < 5000) copy[n++].toInt() and 0xff else throw IOException("sem espaço")
        }
        assertThrows(IOException::class.java) { runBlocking { repo.restoreFrom(half) } }
        intact(repo); assertEquals(emptyList<String>(), leftovers())
        repo.add(Entry(kind = EntryKind.EXPENSE, amount = 1_00, date = day, accountId = repo.book.first().accounts.first().id))
        assertEquals(3, repo.book.first().entries.size)
    }

    @Test fun `pasta que para de aceitar gravacao no meio da troca nao leva o livro`() = runBlocking {
        for (step in 0..6) {
            (repo.close()); repo = LedgerRepository.open(Phone(base)); intact(repo)
            val phone = Phone(base); repo.close(); repo = LedgerRepository.open(phone); repo.book.first()
            phone.asked = 0; blockAt = step
            val result = runCatching { repo.restoreFrom(ByteArrayInputStream(copy)) }
            blockAt = -1; folder.setWritable(true)
            repo.close(); repo = LedgerRepository.open(Phone(base))
            if (result.getOrNull() == true) {
                assertEquals("passo $step", 1, repo.book.first().entries.size)
                repo.add(Entry(kind = EntryKind.EXPENSE, amount = 25_00, date = day, accountId = repo.book.first().accounts.first().id))
            } else intact(repo)
        }
    }

    @Test fun `app morto entre as duas trocas de nome abre com o livro de antes`() = runBlocking {
        repo.close()
        assertTrue(File(folder, LedgerRepository.FILE).renameTo(File(folder, "livro-anterior.db")))
        repo = LedgerRepository.open(Phone(base))
        intact(repo)
    }

    @Test fun `restaurar certo troca tudo e nao deixa sobra`() = runBlocking {
        assertTrue(repo.restoreFrom(ByteArrayInputStream(copy)))
        assertEquals(listOf(10_00L), repo.book.first().entries.map { it.amount })
        assertEquals(emptyList<String>(), leftovers())
    }
}
