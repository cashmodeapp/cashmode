package com.invisia.financeiro.ledger

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.engine.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** O que vem de fora: as cópias de verdade das versões antigas entram; as adulteradas ficam de fora; e quem já estava com uma dessas segue abrindo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ForeignCopyTest {
    private val day = LocalDate.of(2026, 12, 18)
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val file get() = app.getDatabasePath(LedgerRepository.FILE)
    private lateinit var repo: LedgerRepository

    @Before fun open() { repo = LedgerRepository.open(app) }
    @After fun close() { repo.close(); app.databaseList().forEach { app.deleteDatabase(it) }; app.filesDir.listFiles()?.forEach { it.delete() } }

    /** Gerada pelo código de cada versão, sempre com o mesmo livro. */
    private fun old(version: String) = javaClass.getResourceAsStream("/copias/$version.copia")!!.readBytes()
    private fun changed(copy: ByteArray, sql: String): ByteArray = File(app.cacheDir, "x.db").run {
        writeBytes(copy); SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE).use { db -> db.execSQL(sql); db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } }
        readBytes().also { delete() }
    }
    private suspend fun restore(b: ByteArray) = repo.restoreKeeping(ByteArrayInputStream(b), day)
    private fun spend(v: Cents) = Entry(kind = EntryKind.EXPENSE, amount = v, date = day, accountId = 1)

    @Test fun `copias da 0_3_0 a 0_4_1 continuam abrindo com tudo`() = runBlocking {
        for (v in listOf("0.3.0", "0.4.0", "0.4.1")) {
            assertTrue(v, restore(old(v)))
            val b = repo.book.first(); val e = Engine(b, day); val (a, r) = b.accounts.map { it.id }
            assertEquals(v, listOf(2_369_10L, 1_000_00L), listOf(e.balance(a), e.balance(r)))
            assertEquals(v, 334_90L, e.statement(b.cards.single().id, java.time.YearMonth.of(2027, 1)).total)
            assertEquals(v, listOf(5, 2, 1), listOf(b.entries.size, b.planned.size, b.overrides.size)); assertEquals(v, 1, repo.history(2).size)
            assertEquals(v, DailySummary(true, LocalTime.of(21, 30)), repo.dailySummary.first()); assertNull(v, b.settings.spreadUntil)
            if (v != "0.3.0") assertEquals(v, listOf(Goal(r, 1_800_00, LocalDate.of(2027, 7, 10))), b.settings.goals)
        }
    }

    @Test fun `copia adulterada e recusada e nada muda`() = runBlocking {
        assertTrue(restore(old("0.4.1"))); val before = repo.book.first(); val points = app.filesDir.list()!!.toList()
        fun note(k: String, v: String) = "INSERT OR REPLACE INTO setting VALUES ('$k', '$v')"
        val entered = listOf(
            note("sem_gasto", "banana"), note("sem_gasto", ""), note("ultima_copia", ""), note("ultima_copia", "2026-02-31"), note("antes_restaurar", ""), note("durar_ate", "9999-01-01"), note("resumo_hora", "25:00"), note("resumo_hora", ""),
            "UPDATE entry SET accountId = 999 WHERE id = 2", "UPDATE entry SET cardId = 999 WHERE id = 1", "UPDATE entry SET toAccountId = 999 WHERE id = 5", "UPDATE planned SET cardId = 999 WHERE id = 2",
            "CREATE TRIGGER t AFTER INSERT ON entry BEGIN UPDATE entry SET amount = 1 WHERE id = NEW.id; END", "CREATE VIEW v AS SELECT * FROM entry",
            // Categoria, conta que paga o cartão, conta da meta e histórico também precisam existir.
            "UPDATE entry SET categoryId = 999 WHERE id = 2", "UPDATE planned SET categoryId = 999 WHERE id = 1", "UPDATE card SET payFromAccountId = 999", note("meta-999", "100000|"),
            "UPDATE entry_revision SET accountId = 999", "UPDATE entry_revision SET cardId = 999", "UPDATE entry_revision SET categoryId = 999",
        ).filter { restore(changed(old("0.4.1"), it)) }
        assertEquals("entraram", emptyList<String>(), entered); assertEquals(before, repo.book.first()); assertEquals(points, app.filesDir.list()!!.toList())
    }

    @Test fun `quem ja tinha restaurado um arquivo ruim abre o app, e o desfazer traz esse livro de volta`() = runBlocking {
        assertTrue(restore(old("0.4.1")))
        repo.note("durar_ate", "banana"); repo.note("resumo_hora", "banana"); repo.note("ultima_copia", ""); repo.close()
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("CREATE VIEW v AS SELECT * FROM entry") }
        repo = LedgerRepository.open(app)
        assertNull(repo.book.first().settings.spreadUntil); assertEquals(DailySummary().at, repo.dailySummary.first().at)
        assertTrue(restore(old("0.4.0"))); assertEquals(true, repo.undoRestore()); assertEquals("", repo.notes.first()["ultima_copia"])
    }

    @Test fun `apagar tudo leva tambem o livro que ficou pela metade`() = runBlocking {
        File(app.filesDir, "antes-de-restaurar.parte").writeText("livro inteiro"); repo.reset()
        assertEquals(emptyList<String>(), app.filesDir.list()!!.filter { it.startsWith("antes-") })
    }

    @Test fun `se algo impede juntar os ultimos lancamentos, a copia avisa em vez de sair sem eles`() = runBlocking {
        assertTrue(restore(old("0.4.1"))); repo.add(spend(77_77))
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { other ->
            other.beginTransactionNonExclusive()
            assertThrows(IOException::class.java) { runBlocking { repo.backupTo(ByteArrayOutputStream()) } }
            other.endTransaction()
        }
        val copy = ByteArrayOutputStream().also { repo.backupTo(it) }.toByteArray()
        repo.reset(); assertTrue(restore(copy)); assertTrue(repo.book.first().entries.any { it.amount == 77_77L })
    }

    @Test fun `app morto no meio de uma acao nao deixa metade`() = runBlocking {
        assertTrue(restore(old("0.4.1"))); val before = repo.book.first(); val dead = app.getDatabasePath("morto.db")
        repo.together {
            repo.add(spend(11_11)); repo.update(repo.book.first().entries.last().copy(amount = 12_12))
            // O que estaria no disco se o celular desligasse agora.
            for (end in listOf("", "-wal")) File(file.path + end).takeIf { it.exists() }?.copyTo(File(dead.path + end), overwrite = true)
            repo.savePlanned(Planned(0, PlannedKind.EXPENSE, "Resto", 5_00, day, Repeat.NONE, accountId = 1))
        }
        assertEquals(before.entries.size + 1, repo.book.first().entries.size)
        repo.close(); for (end in listOf("", "-wal", "-shm")) { File(file.path + end).delete(); File(dead.path + end).takeIf { it.exists() }?.renameTo(File(file.path + end)) }
        repo = LedgerRepository.open(app); assertEquals(before, repo.book.first())
    }

    @Test fun `gatilho e visao que estejam no livro saem quando ele abre`() = runBlocking {
        assertTrue(restore(old("0.4.1"))); val before = repo.book.first(); repo.close()
        fun strangers() = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db -> db.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('trigger', 'view')", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } } }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("CREATE TRIGGER \"rouba \"\"centavos\" AFTER INSERT ON entry BEGIN UPDATE entry SET amount = 1 WHERE id = NEW.id; END"); it.execSQL("CREATE VIEW v AS SELECT * FROM entry")
        }
        assertEquals(2, strangers().size)
        repo = LedgerRepository.open(app); assertEquals(before, repo.book.first())
        // O gatilho trocaria o valor por 1 centavo.
        val id = repo.add(spend(55_55)); assertEquals(55_55L, repo.book.first().entries.first { it.id == id }.amount)
        repo.close(); assertEquals(emptyList<String>(), strangers()); repo = LedgerRepository.open(app)
    }

    @Test fun `destino lento nao segura a gravacao, e a copia sai inteira`() = runBlocking {
        assertTrue(restore(old("0.4.1"))); repo.add(spend(77_77))
        val started = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1); val bytes = ByteArrayOutputStream()
        // Um destino que para no primeiro pedaço, como uma pasta na nuvem sem sinal.
        val slow = object : java.io.OutputStream() {
            override fun write(b: Int) { started.countDown(); go.await(); bytes.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) { started.countDown(); go.await(); bytes.write(b, off, len) }
        }
        val copying = kotlinx.coroutines.GlobalScope.async(kotlinx.coroutines.Dispatchers.IO) { repo.backupTo(slow) }
        assertTrue(started.await(10, java.util.concurrent.TimeUnit.SECONDS))
        // Com a cópia parada no destino, o app grava, sozinho e em grupo.
        val one = kotlinx.coroutines.withTimeout(5000) { repo.add(spend(88_88)) }
        kotlinx.coroutines.withTimeout(5000) { repo.together { repo.add(spend(99_99)); repo.together { repo.add(spend(11_11)) } } }
        go.countDown(); copying.await()
        assertEquals(emptyList<String>(), app.cacheDir.list()!!.filter { it.startsWith("copia-saindo") })
        // A cópia é o livro do instante em que foi pedida: tem o 77,77 e não tem o que veio depois.
        repo.reset(); assertTrue(restore(bytes.toByteArray())); val got = repo.book.first().entries.map { it.amount }
        assertTrue(77_77L in got); assertFalse(88_88L in got || 99_99L in got); assertTrue(one > 0)
    }

    @Test fun `gravar em grupo espera a restauracao acabar e cai no livro novo`() = runBlocking {
        assertTrue(restore(old("0.4.1"))); val copy = ByteArrayOutputStream().also { repo.backupTo(it) }.toByteArray()
        // Uma restauração por vez, como na tela; as gravações em grupo chegam de todo lado enquanto isso.
        val restoring = kotlinx.coroutines.GlobalScope.async(kotlinx.coroutines.Dispatchers.IO) { repeat(3) { assertTrue(restore(copy)); kotlinx.coroutines.delay(15) } }
        val jobs = (1..20).map { n -> kotlinx.coroutines.GlobalScope.async(kotlinx.coroutines.Dispatchers.IO) { kotlinx.coroutines.delay(n * 4L); repo.together { repo.add(spend(n * 100L)); repo.add(spend(n * 100L + 1)) } } }
        jobs.forEach { it.await() }; restoring.await()
        // Nenhum grupo ficou pela metade: cada par entrou inteiro ou foi trocado inteiro pela cópia.
        val amounts = repo.book.first().entries.map { it.amount }.toSet()
        for (n in 1..20) assertEquals("grupo $n", (n * 100L) in amounts, (n * 100L + 1) in amounts)
    }
}
