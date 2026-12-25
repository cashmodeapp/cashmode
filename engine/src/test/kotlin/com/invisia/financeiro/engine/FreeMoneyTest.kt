package com.invisia.financeiro.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeMoneyTest {
    private val b = BookBuilder()

    @Test fun `divide o saldo pelos dias ate a proxima receita certa`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 5_000_00, "2027-01-01", c)
        val r = b.at("12-18").overview()
        assertEquals(14, r.daysLeft); assertEquals(140_00, r.free); assertEquals(10_00, r.dayBudget)
        assertEquals(d("2027-01-01"), r.cutoff)
    }

    @Test fun `reserva, travado e receita incerta ficam fora`() {
        val c = b.account(140_00); b.account(9_000_00, AccountKind.RESERVE); b.account(8_000_00, AccountKind.LOCKED)
        b.account(14_00, AccountKind.CASH); b.account(28_00, AccountKind.POCKET)
        b.plan(PlannedKind.INCOME, 700_00, "12-20", c, certain = false); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        val r = b.at("12-18").overview()
        assertEquals(182_00, r.free); assertEquals(17_000_00, r.setAside); assertEquals(13_00, r.dayBudget)
    }

    @Test fun `conta fixa antes da receita sai do livre e paga deixa de ser prevista`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        val net = b.plan(PlannedKind.EXPENSE, 70_00, "12-20", c, repeat = Repeat.MONTHLY)
        assertEquals(70_00, b.at("12-18").overview().free)
        b.entry(EntryKind.EXPENSE, 72_00, "12-19") { copy(accountId = c.id, plannedId = net.id, plannedDate = d("12-20")) }
        assertEquals(68_00, b.at("12-19").overview().free)
    }

    @Test fun `segura hoje o que a proxima receita nao cobre da fatura`() {
        // 1.000 hoje, +1.800 dia 01, fatura de 2.500 dia 05: só 300 podem ser gastos.
        val c = b.account(1_000_00); val k = b.card(27, 5, c)
        b.buy(2_500_00, "12-10", k); b.plan(PlannedKind.INCOME, 1_800_00, "2027-01-01", c)
        val r = b.at("12-18").overview()
        assertEquals(300_00, r.free); assertEquals(d("2027-01-05"), r.tightest)
        assertEquals(300_00 / 14, r.dayBudget)
        assertEquals(300_00, r.leftover)
        assertEquals(1_000_00, r.parts.balance); assertEquals(1_800_00, r.parts.income); assertEquals(2_500_00, r.parts.statements)
    }

    @Test fun `receita grande nao libera gastar antes de cair`() {
        val c = b.account(100_00); b.plan(PlannedKind.INCOME, 5_000_00, "12-28", c)
        val r = b.at("12-18").overview()
        assertEquals(100_00, r.free); assertEquals(10_00, r.dayBudget)
    }

    @Test fun `gasto de hoje desconta do numero de hoje sem mudar a meta do dia`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        b.spend(4_00, "12-18", c)
        val r = b.at("12-18").overview()
        assertEquals(10_00, r.dayBudget); assertEquals(4_00, r.spentToday); assertEquals(6_00, r.remainingToday)
        assertEquals(136_00 / 13, r.tomorrow)
    }

    @Test fun `estourar hoje derruba o numero de amanha`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c); b.spend(75_00, "12-18", c)
        val r = b.at("12-18").overview()
        assertEquals(-65_00, r.remainingToday); assertEquals(5_00, r.tomorrow)
    }

    @Test fun `credito pesa igual ao debito e parcelado so pesa a parcela`() {
        val c = b.account(140_00); val k = b.card(27, 5, c); b.plan(PlannedKind.INCOME, 1_00, "2027-01-10", c)
        b.buy(30_00, "12-18", k, n = 3)
        val r = b.at("12-18").overview()
        assertEquals(130_00, r.free); assertEquals(30_00, r.spentToday)
        assertEquals(140_00 / 23 - 10_00, r.remainingToday)
    }

    @Test fun `pagar conta fixa e fatura nao gasta o numero do dia`() {
        val c = b.account(500_00); val k = b.card(10, 20, c); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        val net = b.plan(PlannedKind.EXPENSE, 80_00, "12-18", c); b.buy(140_00, "12-05", k)
        val before = b.at("12-18").overview()
        b.entry(EntryKind.EXPENSE, 80_00, "12-18") { copy(accountId = c.id, plannedId = net.id, plannedDate = d("12-18")) }
        b.pay(140_00, "12-18", k, "2026-12", c)
        val after = b.at("12-18").overview()
        assertEquals(280_00, before.free); assertEquals(280_00, after.free)
        assertEquals(before.remainingToday, after.remainingToday); assertEquals(0, after.spentToday)
    }

    @Test fun `resgate previsto da reserva soma e guardar diminui`() {
        val c = b.account(100_00); val res = b.account(1_000_00, AccountKind.LOCKED)
        b.plan(PlannedKind.TRANSFER, 50_00, "12-20", c, to = res); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        assertEquals(50_00, b.at("12-18").overview().free)
        b.planned.removeAt(0); b.plan(PlannedKind.TRANSFER, 300_00, "12-20", res, to = c)
        assertEquals(400_00, b.at("12-18").overview().free)
        assertEquals(400_00 / 14, b.at("12-18").overview().dayBudget)
    }

    @Test fun `fixo no cartao pesa na fatura e nao no dia da cobranca`() {
        val c = b.account(100_00); val k = b.card(27, 5, c)
        b.plan(PlannedKind.EXPENSE, 30_00, "12-20", card = k, repeat = Repeat.MONTHLY); b.plan(PlannedKind.INCOME, 1_00, "2027-01-10", c)
        val r = b.at("12-18").overview()
        assertEquals(70_00, r.free); assertEquals(30_00, r.parts.statements)
    }

    @Test fun `avisa quando falta dinheiro e o numero do dia fica zero`() {
        val c = b.account(100_00); b.plan(PlannedKind.EXPENSE, 180_00, "12-22", c); b.plan(PlannedKind.INCOME, 900_00, "2027-01-01", c)
        val r = b.at("12-18").overview()
        assertEquals(0, r.dayBudget); assertEquals(-80_00, r.free); assertEquals(Shortfall(d("12-22"), 80_00), r.shortfall)
    }

    @Test fun `receita atrasada sai da conta e fixo atrasado continua devendo`() {
        val c = b.account(100_00)
        b.plan(PlannedKind.INCOME, 900_00, "12-15", c); b.plan(PlannedKind.EXPENSE, 20_00, "12-16", c); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c)
        val r = b.at("12-18").overview()
        assertEquals(80_00, r.free); assertEquals(2, r.late.size)
    }

    @Test fun `receita prevista para hoje ja conta`() {
        val c = b.account(0); b.plan(PlannedKind.INCOME, 310_00, "2027-01-01", c, repeat = Repeat.MONTHLY)
        val r = b.at("2027-01-01").overview()
        assertEquals(31, r.daysLeft); assertEquals(10_00, r.dayBudget)
    }

    @Test fun `corte pelo fechamento da fatura e pelo fim do mes`() {
        val c = b.account(140_00); b.card(25, 5, c); b.plan(PlannedKind.INCOME, 1_00, "2027-01-10", c)
        b.cut = DayCut.STATEMENT_CLOSING
        assertEquals(7, b.at("12-18").overview().daysLeft); assertEquals(20_00, b.at("12-18").overview().dayBudget)
        b.cut = DayCut.MONTH_END
        assertEquals(14, b.at("12-18").overview().daysLeft)
    }

    @Test fun `sem receita prevista usa 30 dias e avisa`() {
        b.account(140_00); val r = b.at("12-18").overview()
        assertTrue(r.needsIncome); assertEquals(30, r.daysLeft); assertEquals(140_00 / 30, r.dayBudget); assertNull(r.shortfall)
    }

    @Test fun `cartao pago por conta fora do livre nao pesa`() {
        val c = b.account(100_00); val inv = b.account(5_000_00, AccountKind.LOCKED); val k = b.card(27, 5, inv)
        b.buy(90_00, "12-10", k); b.plan(PlannedKind.INCOME, 1_00, "2027-01-10", c)
        assertEquals(100_00, b.at("12-18").overview().free)
    }

    @Test fun `previsto pode mudar so num mes ou ser pulado`() {
        val c = b.account(0); val salario = b.plan(PlannedKind.INCOME, 1_800_00, "2027-01-01", c, repeat = Repeat.MONTHLY)
        b.overrides += PlannedOverride(salario.id, d("2027-02-01"), amount = 7_800_00)
        b.overrides += PlannedOverride(salario.id, d("2027-03-01"), skipped = true)
        val o = b.at("2027-01-01").occurrences(d("2027-04-01"))
        assertEquals(listOf(1_800_00L, 7_800_00L, 1_800_00L), o.map { it.amount })
        assertEquals(d("2027-04-01"), o.last().date)
    }

    @Test fun `ritmo projeta a sobra no corte`() {
        val c = b.account(1_000_00); b.plan(PlannedKind.INCOME, 1_00, "12-28", c)
        (11..17).forEach { b.spend(10_00, "12-$it", c) }
        val r = b.at("12-18").overview()
        assertEquals(10_00, r.pace); assertEquals(930_00 - 100_00, r.projectedAtCutoff)
    }

    @Test fun `sobra otimista soma a receita incerta`() {
        val c = b.account(100_00); b.plan(PlannedKind.INCOME, 1_00, "12-28", c); b.plan(PlannedKind.INCOME, 250_00, "12-22", c, certain = false)
        val r = b.at("12-18").overview()
        assertEquals(250_00, r.leftoverOptimistic - r.leftover)
    }

    @Test fun `receita no meio do ciclo nao libera gastar antes dela`() {
        // 20 hoje e +1.000 em 10 dias; ciclo de 30. A média seria 34 por dia, mas só há 2 por dia até lá.
        val c = b.account(20_00); b.plan(PlannedKind.INCOME, 1_000_00, "12-11", c)
        b.plan(PlannedKind.INCOME, 1_800_00, "12-31", c, repeat = Repeat.MONTHLY)
        val r = b.at("12-01").overview()
        assertEquals(30, r.daysLeft); assertEquals(1_020_00, r.free); assertEquals(2_00, r.dayBudget); assertEquals(d("12-10"), r.tightest)
    }
}
