package com.invisia.financeiro.ledger

import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.engine.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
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
class LedgerRepositoryTest {
    private val day = LocalDate.of(2026, 12, 18)
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private lateinit var repo: LedgerRepository

    @Before fun open() { repo = LedgerRepository.open(context) }
    @After fun close() { repo.close(); context.deleteDatabase(LedgerRepository.FILE) }

    private suspend fun account(balance: Cents = 100_00): Long {
        val bank = repo.saveInstitution(Institution(0, "Banco Teste"))
        return repo.saveAccount(Account(0, bank, "Conta", AccountKind.EVERYDAY, balance, day))
    }

    @Test fun `tudo volta do banco igual ao que entrou`() = runBlocking {
        val a = account(); val b = repo.saveAccount(Account(0, null, "Reserva", AccountKind.RESERVE, 5, day, countsAsFree = true))
        val c = repo.saveCard(Card(0, null, "Visa", 500_00, 27, 5, a))
        val p = repo.savePlanned(Planned(0, PlannedKind.TRANSFER, "Guardar", 20_00, day, Repeat.MONTHLY, day.plusYears(1), false, a, null, b, null))
        val change = PlannedOverride(p, day, 30_00, day.plusDays(2), false); repo.saveOverride(change)
        val entry = Entry(0, EntryKind.CARD_PURCHASE, 90_00, day, null, c, null, 1, "Tênis", 5, 3, YearMonth.of(2027, 1), 1, p, day, true, null)
        val id = repo.add(entry)
        val book = repo.book.first()
        assertEquals(entry.copy(id = id), book.entries.single())
        assertEquals(change, book.overrides.single())
        assertEquals(Planned(p, PlannedKind.TRANSFER, "Guardar", 20_00, day, Repeat.MONTHLY, day.plusYears(1), false, a, null, b, null), book.planned.single())
        assertEquals(Card(c, null, "Visa", 500_00, 27, 5, a), book.cards.single())
        assertTrue(book.accounts.single { it.id == b }.countsAsFree)
    }

    @Test fun `banco novo ja vem com categorias`() = runBlocking {
        val names = repo.book.first().categories.map { it.name }
        assertTrue(names.containsAll(listOf("iFood", "Alimentação", "Compras gerais", "Mercado", "Salário")))
    }

    @Test fun `excluir deixa rastro e da para desfazer`() = runBlocking {
        val a = account(); val id = repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day, accountId = a))
        repo.delete(id); assertTrue(repo.book.first().entries.single().deleted)
        repo.undo(id); assertFalse(repo.book.first().entries.single().deleted)
        assertEquals(2, repo.history(id).size)
    }

    @Test fun `editar guarda a versao anterior e desfazer volta`() = runBlocking {
        val a = account(); val id = repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day, accountId = a))
        val saved = repo.book.first().entries.single()
        repo.update(saved.copy(amount = 12_00)); repo.update(saved.copy(amount = 15_00))
        assertEquals(listOf(12_00L, 10_00L), repo.history(id).map { it.amount })
        repo.undo(id); assertEquals(12_00, repo.book.first().entries.single().amount)
    }

    @Test fun `lancamentos em grupo somem, voltam e mudam juntos`() = runBlocking {
        val a = account(); val other = repo.saveAccount(Account(0, null, "Outra", AccountKind.EVERYDAY, 0, day))
        val (id, pair) = repo.addTogether(listOf(
            Entry(kind = EntryKind.EXPENSE, amount = 30_00, date = day, accountId = a), Entry(kind = EntryKind.ADJUSTMENT, amount = 30_00, date = day, accountId = a),
        ))
        suspend fun now() = repo.book.first().entries
        assertEquals(now()[0].groupId, now()[1].groupId); assertNotNull(now()[0].groupId)
        repo.delete(pair); assertTrue(now().all { it.deleted })
        repo.undo(pair); assertTrue(now().none { it.deleted })
        repo.update(now().single { it.id == id }.copy(amount = 40_00, accountId = other))
        assertEquals(listOf(40_00L to other, 40_00L to other), now().map { it.amount to it.accountId })
        repo.undo(id); assertEquals(listOf(30_00L to a, 30_00L to a), now().map { it.amount to it.accountId })
    }

    @Test fun `gasto ja gravado ganha o par que o anula e os dois saem juntos`() = runBlocking {
        val a = account(); val x = Entry(kind = EntryKind.EXPENSE, amount = 30_00, date = day, accountId = a); val id = repo.add(x)
        repo.expand(id, Engine(repo.book.first(), day).alreadyInBalance(x)); assertEquals(100_00, Engine(repo.book.first(), day).balance(a))
        repo.delete(id); assertTrue(repo.book.first().entries.all { it.deleted })
    }

    @Test fun `acerto novo entra na correcao, sai no desfazer e nao volta sozinho`() = runBlocking {
        val a = account(); val c = repo.saveCard(Card(0, null, "Visa", 0, 3, 10, a)); val feb = YearMonth.of(2027, 2); val mar = feb.plusMonths(1)
        repo.add(Entry(kind = EntryKind.CARD_OPENING, amount = 300_00, date = day, cardId = c, statement = mar))
        val old = Entry(kind = EntryKind.CARD_PURCHASE, amount = 100_00, date = day, cardId = c, installments = 10, firstInstallment = 10, statement = feb, outsideDay = true)
        fun mate(v: Cents) = Entry(kind = EntryKind.ADJUSTMENT, amount = -v, date = day, cardId = c, statement = mar, description = "Já estava na fatura")
        suspend fun totals() = Engine(repo.book.first(), day).let { e -> listOf(feb, mar, mar.plusMonths(1)).map { e.statement(c, it).total } }
        suspend fun live() = repo.book.first().entries.count { !it.deleted }
        val clean = totals(); val id = repo.add(old); assertEquals(listOf(100_00L, 300_00L, 0L), totals())
        repo.update(repo.book.first().entries.single { it.id == id }.copy(amount = 300_00, installments = 12), listOf(mate(100_00)))
        assertEquals(listOf(100_00L, 300_00L, 100_00L), totals()); assertEquals(3, live())
        repo.undo(id); assertEquals(listOf(100_00L, 300_00L, 0L), totals()); assertEquals(2, live())
        repo.delete(id); assertEquals(clean, totals()); assertEquals(1, live()); repo.restore(id); assertEquals("o acerto desfeito não volta", 2, live())
        // De novo, e agora apagar e trazer de volta leva os dois.
        repo.update(repo.book.first().entries.single { it.id == id }.copy(amount = 300_00, installments = 12), listOf(mate(100_00)))
        repo.update(repo.book.first().entries.single { it.id == id }.copy(amount = 360_00)); assertEquals(listOf(120_00L, 300_00L, 120_00L), totals()); repo.undo(id)
        repo.delete(id); assertEquals(clean, totals()); assertEquals(1, live()); repo.undo(id); assertEquals(listOf(100_00L, 300_00L, 100_00L), totals()); repo.delete(id); assertEquals(clean, totals())
        // Gravada de uma vez com o acerto, sai de uma vez.
        val both = repo.addTogether(listOf(old.copy(amount = 300_00, installments = 12), mate(100_00))); assertEquals(listOf(100_00L, 300_00L, 100_00L), totals()); repo.delete(both.first()); assertEquals(clean, totals()); assertEquals(1, live())
    }

    @Test fun `trazer de volta um excluido antigo mesmo depois de outras mudancas`() = runBlocking {
        val a = account(); val id = repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day, accountId = a))
        repo.delete(id); repo.restore(id); assertFalse(repo.book.first().entries.single().deleted)
    }

    @Test fun `D5 corrigir o fechamento chutado mantem o vencimento da fatura`() = runBlocking {
        val a = account(); val c = repo.saveCard(Card(0, null, "Visa", 0, 3, 10, a))
        val jan = YearMonth.of(2027, 1)
        val id = repo.add(Entry(kind = EntryKind.CARD_OPENING, amount = 420_00, date = day, cardId = c, statement = jan))
        suspend fun due() = Engine(repo.book.first(), day).statements(c).single { it.outstanding > 0 }.due
        val before = due(); repo.saveCard(repo.book.first().cards.single().copy(closingDay = 30))
        assertEquals(before, due()); assertEquals(jan.minusMonths(1), repo.book.first().entries.single { it.id == id }.statement)
        repo.saveCard(repo.book.first().cards.single().copy(name = "Outro")); assertEquals(before, due())
    }

    @Test fun `recusa lancamento incompleto`() {
        val error = runCatching { runBlocking { repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day)) } }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun `guarda as configuracoes`() = runBlocking {
        assertEquals(DailySummary(), repo.dailySummary.first())
        repo.setCut(DayCut.MONTH_END); repo.setSpreadUntil(day); repo.setDailySummary(DailySummary(true, LocalTime.of(21, 30), true))
        assertEquals(Settings(DayCut.MONTH_END, 30, day, organize = true), repo.book.first().settings)
        assertEquals(DailySummary(true, LocalTime.of(21, 30), true), repo.dailySummary.first())
    }

    @Test fun `copia de seguranca volta inteira e arquivo errado e recusado`() = runBlocking {
        val a = account(); repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day, accountId = a))
        val before = repo.book.first()
        val file = ByteArrayOutputStream().also { repo.backupTo(it) }.toByteArray()
        repo.add(Entry(kind = EntryKind.EXPENSE, amount = 99_00, date = day, accountId = a))
        assertFalse(repo.restoreFrom(ByteArrayInputStream("não sou um banco".toByteArray())))
        assertEquals(2, repo.book.first().entries.size)
        assertTrue(repo.restoreFrom(ByteArrayInputStream(file)))
        assertEquals(before, repo.book.first())
    }

    @Test fun `apagar tudo deixa o app como novo`() = runBlocking {
        val fresh = repo.book.first()
        val a = account(); val id = repo.add(Entry(kind = EntryKind.EXPENSE, amount = 10_00, date = day, accountId = a)); repo.delete(id)
        repo.note("passo", "4"); repo.setStep(20); repo.setDailySummary(DailySummary(true)); repo.saveGoal(Goal(a, 100_00))
        // O banco da 0.2.0, que ficou sem uso no aparelho, vai junto; o do WorkManager é do Android e fica.
        listOf("antigo.db", "androidx.work.workdb").forEach { context.openOrCreateDatabase(it, 0, null).close() }
        repo.reset()
        assertEquals(fresh, repo.book.first()); assertEquals(emptyMap<String, String>(), repo.notes.first()); assertEquals(DailySummary(), repo.dailySummary.first())
        assertEquals(emptyList<Entry>(), repo.history(id))
        assertFalse("antigo.db" in context.databaseList()); assertTrue("androidx.work.workdb" in context.databaseList())
        context.deleteDatabase("androidx.work.workdb")
        // E continua gravando normalmente.
        repo.add(Entry(kind = EntryKind.EXPENSE, amount = 5_00, date = day, accountId = account())); assertEquals(1, repo.book.first().entries.size)
    }

    @Test fun `copia de um banco com outro formato e recusada em vez de travar o app`() = runBlocking {
        account(); val file = java.io.File.createTempFile("copia", ".db"); file.outputStream().use { repo.backupTo(it) }
        android.database.sqlite.SQLiteDatabase.openDatabase(file.path, null, 0).use { it.execSQL("UPDATE room_master_table SET identity_hash = 'outra'") }
        assertFalse(repo.restoreFrom(file.inputStream())); assertEquals(1, repo.book.first().accounts.size); file.delete(); Unit
    }

    @Test fun `D53 a fatura conferida anda junto quando o fechamento muda`() = runBlocking {
        val a = account(); val jan = YearMonth.of(2027, 1); repo.saveCard(Card(0, null, "Visa", 0, 3, 10, a, checkedOn = day, checkedMonth = jan))
        repo.saveCard(repo.book.first().cards.single().copy(closingDay = 30)); assertEquals(jan.minusMonths(1), repo.book.first().cards.single().checkedMonth)
    }

    @Test fun `modo que organiza vem ligado, e passo e metas ficam guardados sem mudar o banco`() = runBlocking {
        assertEquals(Settings(organize = true), repo.book.first().settings)
        val a = account(); val trip = Goal(a, 1_500_00, day.plusMonths(6)); val free = Goal(a + 1, 300_00)
        repo.setOrganize(false); repo.setStep(20); repo.saveGoal(trip); repo.saveGoal(free)
        assertEquals(Settings(organize = false, stepPercent = 20, goals = listOf(trip, free)), repo.book.first().settings)
        repo.saveGoal(trip.copy(target = 2_000_00)); repo.removeGoal(free.accountId)
        assertEquals(listOf(trip.copy(target = 2_000_00)), repo.book.first().settings.goals)
        assertEquals(1, LedgerDatabase.VERSION)
    }

    /** O que cada fatura e cada conta mostra, sem linha zerada. */
    private suspend fun picture() = Engine(repo.book.first(), day).let { e ->
        e.book.accounts.map { it.name to e.balance(it.id) } + e.book.cards.flatMap { c -> e.statements(c.id).filter { it.total != 0L }.map { "${c.name} ${it.month}" to it.total } }
    }

    @Test fun `corrigir ou apagar compra parcelada nao deixa sobra`() = runBlocking {
        val a = account(); val c = repo.saveCard(Card(0, null, "Visa", 0, 25, 5, a, addedOn = day)); val c2 = repo.saveCard(Card(0, null, "Outro", 0, 25, 5, a, addedOn = day))
        repo.add(Entry(kind = EntryKind.CARD_OPENING, amount = 300_00, date = day, cardId = c, statement = YearMonth.of(2026, 12)))
        repo.add(Entry(kind = EntryKind.CARD_OPENING, amount = 200_00, date = day, cardId = c, statement = YearMonth.of(2027, 1)))
        val before = picture()
        // Sem acerto: corrige para mais e para menos parcelas, troca de cartão, e apaga.
        val plain = repo.add(Entry(kind = EntryKind.CARD_PURCHASE, amount = 90_00, date = day, cardId = c, installments = 3))
        repo.update(repo.book.first().entries.first { it.id == plain }.copy(amount = 100_00, installments = 2)); assertEquals(before.toMap() + mapOf("Visa 2026-12" to 350_00L, "Visa 2027-01" to 250_00L), picture().toMap())
        repo.update(repo.book.first().entries.first { it.id == plain }.copy(cardId = c2, installments = 4)); assertEquals(before + (12..15).map { "Outro ${YearMonth.of(2026, 1).plusMonths(it - 1L)}" to 25_00L }, picture())
        repo.delete(plain); assertEquals(before, picture()); repo.restore(plain); repo.undo(plain); assertEquals(before, picture())

        // Já estava nas duas faturas informadas: só a terceira parcela soma. Dali em diante, nenhuma correção pode deixar resto.
        val e = Engine(repo.book.first(), day); val group = e.answer(Entry(kind = EntryKind.CARD_PURCHASE, amount = 90_00, date = day, cardId = c, installments = 3), Question.AlreadyInStatement(e.openStatement(c)), true)
        assertEquals(3, group.size); val id = repo.addTogether(group).first(); suspend fun now() = repo.book.first().entries.first { it.id == id }
        val third = before + ("Visa 2027-02" to 30_00L); assertEquals(third, picture())
        repo.update(now().copy(amount = 150_00)); assertEquals(before + ("Visa 2027-02" to 50_00L), picture())
        repo.undo(id); assertEquals(third, picture())
        repo.update(now().copy(installments = 1)); assertEquals(before, picture())
        repo.delete(id); assertEquals(before, picture()); repo.restore(id); assertEquals("acerto que já tinha saído não volta", before, picture())
        repo.update(now().copy(amount = 60_00, statementShift = 1)); assertEquals(before, picture())
        repo.update(now().copy(kind = EntryKind.EXPENSE, accountId = a, cardId = null, statementShift = 0)); assertEquals("virou débito e continua neutro", before, picture())
        repo.update(now().copy(kind = EntryKind.CARD_PURCHASE, accountId = null, cardId = c2)); assertEquals(before, picture())
        repo.delete(id); assertEquals(before, picture())
    }
}
