package com.invisia.financeiro.app

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.Change
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.LedgerRepository
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Cada ação da tela, e o Desfazer dela, com a gravação falhando na segunda metade: o livro fica como estava, inteiro. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TudoOuNadaTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val day = LocalDate.now()
    private lateinit var repo: LedgerRepository
    private lateinit var model: LedgerViewModel
    private val screen = CoroutineScope(Dispatchers.Unconfined)
    private var a = 0L; private var card = 0L; private var spent = 0L; private var salary = Planned(0, PlannedKind.INCOME, "Salário", 3_000_00, day.plusDays(9), Repeat.MONTHLY)

    @Before fun open() {
        runBlocking {
            repo = LedgerRepository.get(app)
            a = repo.saveAccount(Account(0, null, "Conta", AccountKind.EVERYDAY, 1_000_00, day)); card = repo.saveCard(Card(0, null, "Cartão", 500_00, 27, 5, a))
            spent = repo.add(spend(50_00)); salary = salary.copy(accountId = a).let { it.copy(id = repo.savePlanned(it)) }
        }
        model = LedgerViewModel(app); screen.launch { model.engine.collect {} }; waitFor("abrir") { model.engine.value?.book?.planned?.size == 1 }
    }
    @After fun close() {
        screen.cancel(); repo.close(); app.databaseList().forEach { app.deleteDatabase(it) }
        LedgerRepository::class.java.getDeclaredField("shared").apply { isAccessible = true }.set(null, null)
    }

    private fun spend(v: Cents) = Entry(kind = EntryKind.EXPENSE, amount = v, date = day, accountId = a, categoryId = 1)
    private fun waitFor(what: String, done: () -> Boolean) { repeat(400) { shadowOf(Looper.getMainLooper()).idle(); if (done()) return; Thread.sleep(10) }; fail("não aconteceu: $what") }
    private fun book() = runBlocking { repo.book.first() }
    private fun sql(s: String) = SQLiteDatabase.openDatabase(app.getDatabasePath(LedgerRepository.FILE).path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL(s) }
    private fun act(run: () -> Unit) { val before = model.notice.value?.id; run(); waitFor("a faixa") { model.notice.value?.id != before } }
    private fun failing(at: String, run: () -> Unit) {
        val before = book()
        sql("CREATE TRIGGER falha BEFORE INSERT ON $at BEGIN SELECT RAISE(ABORT, 'sem espaço'); END")
        act(run); assertEquals("Não consegui gravar. Tente de novo.", model.notice.value!!.text); sql("DROP TRIGGER falha")
        assertEquals("ficou metade", before, book())
    }

    /** [half] é onde a ação falha, já com uma parte gravada; [back], onde falha o Desfazer. */
    private fun whole(half: String, back: String, seen: (Book) -> Any = { b -> listOf(b.entries.filter { !it.deleted }, b.accounts.filter { !it.archived }, b.planned.filter { !it.archived }, b.overrides.filter { it.amount != null }) }, run: () -> Unit) {
        val before = book(); failing(half, run)
        act(run); val done = book(); assertNotEquals("não gravou", before, done); waitFor("a tela") { model.engine.value?.book == done }
        val undo = model.notice.value!!.actions.first { it.label == "Desfazer" }
        failing(back) { model.run(undo) }
        model.run(undo); waitFor("desfazer") { seen(book()) == seen(before) }
    }

    @Test fun lancar_com_resto() = whole("planned", "planned") { model.add(listOf(spend(10_00)), Planned(0, PlannedKind.EXPENSE, "Resto", 5_00, day.plusDays(3), Repeat.NONE, accountId = a)) }
    @Test fun lancar_varios() = "entry WHEN NEW.amount = 222".let { whole(it, it) { model.addQuietly(listOf(spend(111), spend(222)), "Pronto.") } }
    @Test fun corrigir() = "entry WHEN NEW.amount = 333".let { whole(it, it) { model.update(spend(60_00).copy(id = spent), listOf(spend(333))) } }
    @Test fun excluir() = "entry WHEN NEW.amount = 444".let { whole(it, it) { model.delete(book().entries.first { it.id == spent }, listOf(spend(444))) } }
    @Test fun cadastrar() = whole("entry WHEN NEW.amount = 555", "account") {
        model.change("Pronto.", Change(accounts = listOf(Account(0, null, "Outra", AccountKind.EVERYDAY, 5_00, day)), planned = listOf(salary.copy(name = "Pensão")), add = listOf(spend(555).copy(accountId = 0)), bank = "Banco"))
    }
    @Test fun trocar_previsto() = whole("planned", "planned_override") { model.replacePlanned(salary, salary.copy(amount = 1_00), listOf(PlannedOverride(salary.id, salary.date, 2_00))) }
    @Test fun trazer_de_volta() { runBlocking { repo.delete(spent) }; failing("entry WHEN NEW.amount = 666") { model.restore(spent, listOf(spend(666))) } }
    @Test fun conta_e_banco() = failing("account") { model.saveAccount(Account(0, null, "Outra", AccountKind.EVERYDAY, 0, day), "Banco") {} }
    @Test fun cartao_e_fatura() = failing("entry") { model.saveCard(Card(0, null, "Outro", 0, 27, 5, a), "Banco", listOf(Entry(kind = EntryKind.CARD_OPENING, amount = 9_00, date = day, cardId = 0, statement = java.time.YearMonth.from(day)))) {} }
    @Test fun resumo_do_dia() {
        val before = runBlocking { repo.notes.first() }
        failing("setting WHEN NEW.name = 'resumo_valores'") { model.setDaily(com.invisia.financeiro.ledger.DailySummary(true, showValues = true)) }
        assertEquals(before, runBlocking { repo.notes.first() })
    }
}
