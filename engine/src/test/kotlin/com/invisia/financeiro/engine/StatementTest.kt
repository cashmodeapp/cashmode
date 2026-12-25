package com.invisia.financeiro.engine

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class StatementTest {
    private val b = BookBuilder()
    private val conta = b.account(1_000_00)

    private fun totals(e: Engine, card: Card) = e.statements(card.id).filter { it.total != 0L }.map { it.month.toString() to it.total }

    @Test fun `compra antes do fechamento entra na fatura do mes e no dia do fechamento vai para a seguinte`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.buy(10_00, "12-26", c); b.buy(20_00, "12-27", c)
        assertEquals(listOf("2026-12" to 10_00L, "2027-01" to 20_00L), totals(b.at("12-28"), c))
        val dez = b.at("12-28").statement(c.id, YearMonth.of(2026, 12))
        assertEquals(d("12-27"), dez.closing); assertEquals(d("2027-01-05"), dez.due)
    }

    @Test fun `vencimento depois do fechamento fica no mesmo mes`() {
        val c = b.card(closing = 3, due = 10, payFrom = conta)
        assertEquals(d("12-10"), b.at("12-01").statement(c.id, YearMonth.of(2026, 12)).due)
    }

    @Test fun `fechamento dia 31 se ajusta ao mes curto`() {
        val c = b.card(closing = 31, due = 8, payFrom = conta)
        assertEquals(d("2027-02-28"), b.at("12-01").statement(c.id, YearMonth.of(2027, 2)).closing)
    }

    @Test fun `parcelas caem em faturas seguidas e a primeira leva os centavos que sobram`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.buy(100_00, "12-10", c, n = 3)
        assertEquals(listOf("2026-12" to 33_34L, "2027-01" to 33_33L, "2027-02" to 33_33L), totals(b.at("12-18"), c))
    }

    @Test fun `parcelamento ja em andamento lanca so o que falta`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.buy(80_00, "12-10", c, n = 8, from = 5)
        val parts = b.at("12-18").installmentsOf(c.id)
        assertEquals(listOf(5, 6, 7, 8), parts.map { it.number }); assertEquals(listOf(20_00L, 20_00L, 20_00L, 20_00L), parts.map { it.amount })
    }

    @Test fun `pagar a fatura quita e nao vira gasto de novo`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.buy(300_00, "12-10", c); b.pay(300_00, "12-28", c, "2026-12", conta)
        val e = b.at("12-29")
        assertEquals(700_00, e.balance(conta.id))
        assertEquals(StatementStatus.PAID, e.statement(c.id, YearMonth.of(2026, 12)).status)
        assertEquals(300_00, e.month(YearMonth.of(2026, 12)).spent)
    }

    @Test fun `pagamento parcial e antecipado abate`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.buy(300_00, "12-10", c); b.pay(100_00, "12-15", c, "2026-12", conta)
        val s = b.at("12-18").statement(c.id, YearMonth.of(2026, 12))
        assertEquals(200_00, s.outstanding); assertEquals(StatementStatus.OPEN, s.status)
        assertEquals(StatementStatus.CLOSED, b.at("12-27").statement(c.id, s.month).status)
        assertEquals(StatementStatus.OVERDUE, b.at("2027-01-06").statement(c.id, s.month).status)
    }

    @Test fun `credito de pagamento a mais e de estorno passa para a fatura seguinte`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.buy(100_00, "12-10", c); b.pay(130_00, "12-28", c, "2026-12", conta); b.buy(50_00, "12-29", c)
        b.entry(EntryKind.CARD_REFUND, 5_00, "12-30") { copy(cardId = c.id) }
        assertEquals(15_00, b.at("12-30").statement(c.id, YearMonth.of(2027, 1)).outstanding)
    }

    @Test fun `fatura que ja existia entra na conta mas nao nos gastos`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.entry(EntryKind.CARD_OPENING, 462_34, "12-18") { copy(cardId = c.id) }
        val e = b.at("12-18")
        assertEquals(462_34, e.statement(c.id, YearMonth.of(2026, 12)).total)
        assertEquals(0, e.month(YearMonth.of(2026, 12)).spent)
    }

    @Test fun `conferir a fatura com o banco grava a diferenca`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta); b.buy(100_00, "12-10", c)
        b.entries += b.at("12-18").reconcileStatement(c.id, 118_50)!!
        assertEquals(118_50, b.at("12-18").statement(c.id, YearMonth.of(2026, 12)).outstanding)
    }

    @Test fun `compra pode ser empurrada para a fatura seguinte`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta)
        b.entry(EntryKind.CARD_PURCHASE, 10_00, "12-26") { copy(cardId = c.id, statementShift = 1) }
        assertEquals(listOf("2027-01" to 10_00L), totals(b.at("12-28"), c))
    }

    @Test fun `limite disponivel desconta todas as parcelas em aberto`() {
        val c = b.card(closing = 27, due = 5, payFrom = conta, limit = 1_000_00)
        b.buy(300_00, "12-10", c, n = 3); b.pay(100_00, "12-28", c, "2026-12", conta)
        assertEquals(800_00, b.at("12-28").availableLimit(c.id))
    }
}
