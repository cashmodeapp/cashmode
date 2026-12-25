package com.invisia.financeiro.engine

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

/** Regras pedidas por quem desenhou a experiência (docs/EXPERIENCIA.md, seção 7). */
class ExperienceRulesTest {
    private val b = BookBuilder()
    private val dez = YearMonth.of(2026, 12)

    @Test fun `7_1 parcelamento que ja existia nao vira gasto de hoje nem ritmo`() {
        val c = b.account(1_000_00); val k = b.card(27, 5, c); b.plan(PlannedKind.INCOME, 1_00, "2027-01-10", c)
        b.entry(EntryKind.CARD_PURCHASE, 300_00, "12-18") { copy(cardId = k.id, installments = 3, outsideDay = true) }
        val r = b.at("12-18").overview()
        assertEquals(0, r.spentToday); assertEquals(r.dayBudget, r.remainingToday); assertEquals(900_00, r.free)
        assertEquals(0, b.at("12-19").overview().pace)
    }

    @Test fun `7_2 sem receita certa o dinheiro dura 30 dias, inclusive no fim do mes`() {
        b.account(300_00)
        val r = b.at("12-31").overview()
        assertEquals(30, r.daysLeft); assertEquals(10_00, r.dayBudget); assertTrue(r.needsIncome)
        assertEquals(b.at("2027-01-01").overview().dayBudget, r.tomorrow)
    }

    @Test fun `7_2 ou ate a data escolhida, e depois dela volta aos 30 dias`() {
        b.account(300_00); b.spreadUntil = "12-28"
        assertEquals(10, b.at("12-18").overview().daysLeft); assertEquals(30, b.at("12-28").overview().daysLeft)
    }

    @Test fun `7_3 devolucao volta para a conta e abate o gasto`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        b.entry(EntryKind.EXPENSE, 40_00, "12-18") { copy(accountId = c.id, categoryId = 1) }
        b.entry(EntryKind.ACCOUNT_REFUND, 35_00, "12-18") { copy(accountId = c.id, categoryId = 1) }
        val e = b.at("12-18"); val m = e.month(dez)
        assertEquals(135_00, e.balance(c.id)); assertEquals(5_00, m.spent); assertEquals(0, m.income)
        assertEquals(5_00L, m.byCategory[1]); assertEquals(5_00, e.overview().spentToday); assertEquals(5_00, e.overview().remainingToday)
    }

    @Test fun `7_5 receita adiantada por cima do limite da busca aparece`() {
        val c = b.account(0); val p = b.plan(PlannedKind.INCOME, 100_00, "2027-01-05", c, repeat = Repeat.MONTHLY)
        b.overrides += PlannedOverride(p.id, d("2027-01-05"), newDate = d("12-30"))
        assertEquals(listOf(d("12-30")), b.at("12-18").occurrences(d("12-31")).map { it.date })
    }

    @Test fun `7_6 a conta mostrada fecha mesmo quando o aperto vem antes do corte`() {
        val c = b.account(20_00); b.plan(PlannedKind.INCOME, 1_000_00, "12-11", c)
        b.plan(PlannedKind.INCOME, 1_800_00, "12-31", c, repeat = Repeat.MONTHLY); b.spend(1_50, "12-01", c)
        val r = b.at("12-01").overview()
        assertEquals(d("12-10"), r.basis.date); assertEquals(10, r.basis.days); assertEquals(20_00, r.basis.parts.total)
        assertEquals(r.dayBudget, r.basis.parts.total / r.basis.days); assertEquals(r.remainingToday, r.dayBudget - r.weighedToday)
    }

    @Test fun `7_7 atalho sem descricao na terceira vez, sem arquivados`() {
        val c = b.account(0); val old = b.account(0)
        fun doce(a: Account, day: Int) = b.entry(EntryKind.EXPENSE, 2_50, "12-0$day") { copy(accountId = a.id, categoryId = 2) }
        doce(c, 1); doce(c, 2); assertTrue(b.at("12-18").shortcuts().isEmpty())
        doce(c, 3); assertEquals(2_50, b.at("12-18").shortcuts().single().amount)
        repeat(3) { doce(old, 4 + it) }; b.accounts[1] = old.copy(archived = true)
        assertEquals(c.id, b.at("12-18").shortcuts().single().accountId); assertEquals(c.id, b.at("12-18").lastSource()?.accountId)
        b.categories += Category(2, "Doce", archived = true); assertNull(b.at("12-18").suggestCategory(2_50))
    }

    @Test fun `7_7 pagar conta fixa nao troca a origem padrao`() {
        val c = b.account(0); val o = b.account(0); b.spend(1_00, "12-01", c)
        b.entry(EntryKind.EXPENSE, 900_00, "12-02") { copy(accountId = o.id, plannedId = 99, plannedDate = date) }
        assertEquals(c.id, b.at("12-18").lastSource()?.accountId)
    }

    @Test fun `7_8 arquivar conta de uso nao transforma transferencia antiga em guardado`() {
        val c = b.account(100_00); val o = b.account(0); b.move(50_00, "12-05", c, o); b.accounts[1] = o.copy(archived = true)
        assertEquals(0, b.at("12-18").month(dez).saved)
    }

    @Test fun `separa o guardado do que so esta fora do dia`() {
        b.account(100_00); b.account(500_00, AccountKind.RESERVE); b.account(80_00, AccountKind.EVERYDAY, free = false)
        val r = b.at("12-18").overview(); assertEquals(500_00, r.guarded); assertEquals(80_00, r.outOfDay)
    }

    @Test fun `informar o saldo corrige o ponto de partida sem criar ajuste`() {
        val c = b.account(0); b.accounts[0] = c.copy(balancePending = true); b.spend(10_00, "12-10", c)
        assertTrue(b.at("12-18").overview().balancePending.isNotEmpty())
        b.accounts[0] = b.at("12-18").informBalance(c.id, 90_00)
        assertEquals(90_00, b.at("12-18").balance(c.id)); assertTrue(b.at("12-18").overview().balancePending.isEmpty())
    }

    @Test fun `resto da fatura atrasada passa para a aberta sem mudar o total devido`() {
        val c = b.account(0); val k = b.card(27, 5, c); b.buy(300_00, "12-10", k); b.pay(100_00, "2027-01-05", k, "2026-12", c)
        val before = b.at("2027-01-06"); assertEquals(StatementStatus.OVERDUE, before.statement(k.id, dez).status)
        b.entries += before.rollOver(k.id, dez).map { it.copy(id = 900 + it.amount) }
        val after = b.at("2027-01-06")
        assertEquals(StatementStatus.PAID, after.statement(k.id, dez).status); assertEquals(200_00, after.statement(k.id, YearMonth.of(2027, 1)).outstanding)
    }

    @Test fun `reconhece o previsto e a fatura por tras do que foi digitado`() {
        val c = b.account(0); val k = b.card(10, 20, c); b.buy(321_00, "12-05", k)
        val p = b.plan(PlannedKind.INCOME, 1_000_00, "12-20", c); val e = b.at("12-18")
        fun typed(kind: EntryKind, v: Cents, text: String = "") = Entry(0, kind, v, d("12-18"), c.id, description = text)
        assertEquals(p.id, e.likelyPlanned(typed(EntryKind.INCOME, 1_050_00))?.planned?.id)
        assertNull(e.likelyPlanned(typed(EntryKind.INCOME, 200_00)))
        assertEquals(k.id, e.likelyStatement(typed(EntryKind.EXPENSE, 321_00))?.cardId)
        assertEquals(k.id, e.likelyStatement(typed(EntryKind.EXPENSE, 100_00, "Fatura do mês"))?.cardId)
        assertNull(e.likelyStatement(typed(EntryKind.EXPENSE, 100_00)))
    }
}
