package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.engine.money
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A primeira vez: quem vê, onde continua, e trocar os bancos sem duplicar. */
class PrimeiraVezTest {
    private val today = LocalDate.of(2027, 1, 12)
    private val banks = listOf(Institution(1, "Nubank"), Institution(2, "Santander"))
    private fun account(id: Long, bank: Long?, name: String, kind: AccountKind = AccountKind.EVERYDAY) = Account(id, bank, name, kind, 1000_00, today)
    private val nubank = account(1, 1, "Nubank")
    private val santander = account(2, 2, "Santander")
    private val card = Card(1, 1, "Nubank", 0, 3, 10, 1, addedOn = today)
    private val salary = Planned(1, PlannedKind.INCOME, "Salário", 3200_00, today.plusDays(20), Repeat.MONTHLY, accountId = 1)
    private val netflix = Planned(2, PlannedKind.EXPENSE, "Netflix", 44_90, today.plusDays(5), Repeat.MONTHLY, cardId = 1)
    private val book = Book(accounts = listOf(nubank, santander), cards = listOf(card), planned = listOf(salary, netflix), institutions = banks)
    private fun Book.apply(c: Change) = copy(
        accounts = accounts.map { a -> c.accounts.firstOrNull { it.id == a.id } ?: a }, cards = cards.map { a -> c.cards.firstOrNull { it.id == a.id } ?: a }, planned = planned.map { a -> c.planned.firstOrNull { it.id == a.id } ?: a },
    )

    @Test fun quem_ja_usa_nunca_ve() {
        assertNull(triageOf(mapOf("passo" to "4"), Book()))
        assertNull(triageOf(emptyMap(), book))
        assertNull(triageOf(mapOf("tutorial" to "visto"), book))
        // Todas as contas tiradas do app não fazem dele um app novo.
        assertNull(triageOf(emptyMap(), book.copy(accounts = book.accounts.map { it.copy(archived = true) })))
        // Terminou: a nota de onde parou não traz as perguntas de volta.
        assertNull(triageOf(mapOf("passo" to "4", "triagem" to Triage(Topic.CARDS).text), book))
        assertEquals(Triage(), triageOf(emptyMap(), Book()))
    }

    @Test fun comeco_antigo_parado_no_meio() {
        assertEquals(listOf(Topic.MONEY, Topic.MONEY, Topic.INCOME, Topic.CARDS), (0..3).map { triageOf(mapOf("passo" to "$it"), book)!!.at })
    }

    @Test fun a_nota_volta_igual() {
        for (t in listOf(Triage(), Triage(Topic.CARDS, true, true, listOf("Banco do Brasil", "Meu, banco; 2")), Triage(Topic.CHECK))) assertEquals(t, Triage.of(t.text))
        assertNull(Triage.of("")); assertNull(Triage.of("OUTRA,1,1"))
    }

    @Test fun interrompida_so_pede_o_que_falta() {
        val t = Triage(Topic.MONEY, asking = true, queue = listOf("Nubank", "Santander", CASH_NAME))
        assertEquals(t.queue, t.pending(Book()))
        assertEquals(listOf("Santander", CASH_NAME), t.pending(book.copy(accounts = listOf(nubank))))
        assertEquals(emptyList<String>(), t.pending(book.copy(accounts = book.accounts + account(3, null, "Dinheiro", AccountKind.CASH))))
        // Uma reserva do mesmo banco não responde pela conta.
        assertEquals(listOf("Santander"), t.copy(queue = listOf("Santander")).pending(book.copy(accounts = listOf(santander.copy(kind = AccountKind.RESERVE)))))
    }

    @Test fun ida_e_volta() {
        assertEquals(Topic.entries.toList(), generateSequence(Triage()) { if (it.at == Topic.CHECK) null else it.next() }.map { it.at }.toList())
        assertNull(Triage().back()); assertEquals(Triage(), Triage(Topic.INCOME).back()); assertFalse(Triage(Topic.MONEY, asking = true).back()!!.asking)
        assertEquals(Triage(Topic.CHECK), Triage(Topic.FIXED, review = true).next()); assertEquals(Triage(Topic.CHECK), Triage(Topic.MONEY, review = true).back())
    }

    @Test fun trocar_os_bancos() {
        val e = Engine(book, today)
        assertNull(e.moneyPicked(setOf("Nubank", "santander")))
        val gone = book.apply(e.moneyPicked(setOf("Santander"))!!)
        assertEquals(listOf(2L), gone.accounts.filter { !it.archived }.map { it.id })
        // Quem usava a conta que saiu passa para a que ficou.
        assertEquals(2L, gone.cards.single().payFromAccountId); assertEquals(2L, gone.planned.first { it.id == 1L }.accountId)
        val back = gone.apply(Engine(gone, today).moneyPicked(setOf("Nubank", "Santander"))!!)
        assertEquals(book.accounts, back.accounts)
        // Banco novo não entra aqui: é o painel que pergunta e grava.
        assertNull(e.moneyPicked(setOf("Nubank", "Santander", "Inter")))
    }

    @Test fun trocar_os_cartoes() {
        val e = Engine(book, today)
        assertNull(e.cardsPicked(setOf("Nubank")))
        val gone = book.apply(e.cardsPicked(emptySet())!!)
        assertTrue(gone.cards.single().archived)
        gone.planned.first { it.id == 2L }.let { assertFalse(it.archived); assertNull(it.cardId); assertEquals(1L, it.accountId) }
        assertEquals(book.cards, gone.apply(Engine(gone, today).cardsPicked(setOf("Nubank"))!!).cards)
    }

    @Test fun so_o_salario_e_salario() {
        val kinds = listOf(Category(1, "Salário", "", 0, true), Category(2, "Outras entradas", "", 0, true))
        val e = Engine(book.copy(categories = kinds), today)
        assertEquals(1L, e.fixedIncome(SALARY, 100, today).categoryId); assertEquals(2L, e.fixedIncome("Pensão", 100, today).categoryId); assertEquals("Outra renda", e.fixedIncome(" ", 100, today).name)
    }

    @Test fun pulada_falta_contar_ate_ser_respondida() {
        fun missing(notes: Map<String, String>, b: Book = book) = setupItems(Engine(b, today), notes, Actions.None, Nav()).map { it.key }
        assertTrue("assinaturas" !in missing(emptyMap(), book.copy(planned = emptyList())))
        val skipped = mapOf("pulou-fixos" to "1", "pulou-assinaturas" to "1", "nao-guardado" to "1")
        assertEquals(listOf("fixos"), missing(skipped)); assertEquals(listOf("fixos", "assinaturas"), missing(skipped, book.copy(planned = listOf(salary))))
        assertEquals(listOf("assinaturas"), missing(skipped + ("nao-fixos" to "1"), book.copy(planned = listOf(salary))))
        // Nota apagada é nota vazia.
        assertEquals(listOf("fixos", "assinaturas"), missing(skipped + ("nao-fixos" to ""), book.copy(planned = listOf(salary))))
    }

    @Test fun o_alto_diz_o_que_o_motor_diz() {
        val e = Engine(book, today)
        assertNull(liveOf(Engine(Book(), today)))
        assertEquals(money(e.overview().remainingToday), liveOf(e)!!.value)
        liveOf(Engine(book.copy(accounts = listOf(nubank.copy(balancePending = true))), today))!!.let { assertNull(it.value); assertEquals("Falta o saldo de Nubank", it.label) }
        liveOf(Engine(book.copy(accounts = listOf(nubank.copy(openingBalance = 0)), planned = listOf(netflix.copy(cardId = null, amount = 900_00))), today))!!.let { assertTrue(it.toString(), it.value!!.startsWith("Faltam")); assertFalse(it.lit) }
        assertNotNull(e)
    }

    @Test fun nas_perguntas_so_o_desfazer_se_cala() {
        assertFalse(saysInTriage(listOf("Desfazer"))); assertTrue(saysInTriage(emptyList()))
        assertTrue(saysInTriage(listOf("Já estava no saldo", "Desfazer"))); assertTrue("arquivo que não abriu", saysInTriage(listOf("Salvar o arquivo")))
    }
}
