package com.invisia.financeiro.engine

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class QuestionsTest {
    private val b = BookBuilder()
    private fun typed(kind: EntryKind, v: Cents, day: String, block: Entry.() -> Entry = { this }) = Entry(0, kind, v, d(day)).block()

    @Test fun `gasto esquecido antes de conferir o saldo nao desconta de novo`() {
        val c = b.account(100_00); b.accounts[0] = c.copy(checkedOn = d("12-17"))
        val e = b.at("12-18"); val gasto = typed(EntryKind.EXPENSE, 30_00, "12-15") { copy(accountId = c.id) }
        val q = e.question(gasto); assertEquals(Question.AlreadyInBalance(d("12-17")), q)
        b.entries += e.answer(gasto, q!!, yes = true).mapIndexed { i, it -> it.copy(id = 50L + i) }
        assertEquals(100_00, b.at("12-18").balance(c.id)); assertEquals(30_00, b.at("12-18").month(YearMonth.of(2026, 12)).spent)
        assertEquals(listOf(gasto), e.answer(gasto, q, yes = false))
    }

    @Test fun `transferencia esquecida acerta as duas contas conferidas`() {
        val c = b.account(100_00); val o = b.account(0); b.accounts.replaceAll { it.copy(checkedOn = d("12-17")) }
        val t = typed(EntryKind.TRANSFER, 30_00, "12-15") { copy(accountId = c.id, toAccountId = o.id) }; val e = b.at("12-18")
        b.entries += e.answer(t, e.question(t)!!, true).mapIndexed { i, it -> it.copy(id = 50L + i) }
        assertEquals(100_00, b.at("12-18").balance(c.id)); assertEquals(0, b.at("12-18").balance(o.id))
    }

    @Test fun `gasto do mesmo dia da conferencia ou de antes do comeco nao pergunta`() {
        val c = b.account(100_00, opened = "12-10"); b.accounts[0] = c.copy(checkedOn = d("12-17"))
        assertNull(b.at("12-18").question(typed(EntryKind.EXPENSE, 1_00, "12-17") { copy(accountId = c.id) }))
        assertNull(b.at("12-18").question(typed(EntryKind.EXPENSE, 1_00, "12-09") { copy(accountId = c.id) }))
    }

    @Test fun `compra anterior ao cadastro do cartao ja estava na fatura informada`() {
        val c = b.account(0); val k = b.card(27, 5, c); b.cards[0] = k.copy(addedOn = d("12-18"))
        fun abre(v: Cents, m: Int, y: Int) = b.entry(EntryKind.CARD_OPENING, v, "12-18") { copy(cardId = k.id, statement = YearMonth.of(y, m)) }
        abre(500_00, 12, 2026); abre(200_00, 1, 2027)
        val buy = typed(EntryKind.CARD_PURCHASE, 90_00, "12-12") { copy(cardId = k.id, installments = 3) }; val e = b.at("12-18")
        b.entries += e.answer(buy, e.question(buy)!!, true).mapIndexed { i, it -> it.copy(id = 50L + i) }
        val after = b.at("12-18")
        assertEquals(listOf(500_00L, 200_00L, 30_00L), listOf(12 to 2026, 1 to 2027, 2 to 2027).map { (m, y) -> after.statement(k.id, YearMonth.of(y, m)).outstanding })
    }

    @Test fun `liga ao previsto e transforma em pagamento de fatura`() {
        val c = b.account(1_000_00); val k = b.card(10, 20, c); b.buy(321_00, "12-05", k); val p = b.plan(PlannedKind.INCOME, 1_000_00, "12-20", c)
        val e = b.at("12-18")
        val pix = typed(EntryKind.INCOME, 1_000_00, "12-18") { copy(accountId = c.id) }
        val linked = e.answer(pix, e.question(pix)!!, true).single()
        assertEquals(p.id, linked.plannedId); assertEquals(d("12-20"), linked.plannedDate); assertNull(e.question(linked))
        val paid = typed(EntryKind.EXPENSE, 321_00, "12-18") { copy(accountId = c.id, categoryId = 4) }
        val pay = e.answer(paid, e.question(paid)!!, true).single()
        assertEquals(EntryKind.STATEMENT_PAYMENT, pay.kind); assertEquals(YearMonth.of(2026, 12), pay.statement); assertNull(pay.categoryId); assertNull(pay.problem())
    }

    @Test fun `recusar uma pergunta deixa passar para a proxima`() {
        val c = b.account(100_00); b.accounts[0] = c.copy(checkedOn = d("12-17")); b.plan(PlannedKind.EXPENSE, 30_00, "12-16", c)
        val x = typed(EntryKind.EXPENSE, 30_00, "12-15") { copy(accountId = c.id) }; val first = b.at("12-18").question(x)!!
        assertTrue(first is Question.IsPlanned); assertTrue(b.at("12-18").question(x, listOf(first)) is Question.AlreadyInBalance)
    }

    @Test fun `a faixa conta o efeito do que foi salvo`() {
        val c = b.account(140_00); val k = b.card(27, 5, c); b.plan(PlannedKind.INCOME, 5_000_00, "2027-01-01", c, repeat = Repeat.MONTHLY)
        val e = b.at("12-18")
        fun say(x: Entry) = e.savedMessage(listOf(x))
        assertEquals("Salvo. Hoje ainda dá R$ 4,00.", say(typed(EntryKind.EXPENSE, 6_00, "12-18") { copy(accountId = c.id) }))
        assertEquals("Salvo. Passou R$ 5,00 do valor de hoje.", say(typed(EntryKind.EXPENSE, 15_00, "12-18") { copy(accountId = c.id) }))
        assertEquals("Salvo na fatura que vence 5/jan. Hoje não muda. A partir de 1/jan, R$ 160,32 por dia.", say(typed(EntryKind.CARD_PURCHASE, 30_00, "12-18") { copy(cardId = k.id) }))
        assertEquals("Salvo. O valor do dia vai de R$ 10,00 para R$ 11,00.", say(typed(EntryKind.INCOME, 14_00, "12-18") { copy(accountId = c.id) }))
        assertEquals("Agendado para 20/dez.", say(typed(EntryKind.EXPENSE, 1_00, "12-20") { copy(accountId = c.id) }))
    }
}
