package com.invisia.financeiro.engine

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

/** Cada teste é uma demanda de docs/DEMANDAS.md, com os números que provaram o erro. */
class DemandsTest {
    private val b = BookBuilder()
    private fun base(): Account = b.account(1_000_00).also { b.plan(PlannedKind.INCOME, 3_000_00, "2027-01-05", it, repeat = Repeat.MONTHLY) }

    @Test fun `D1 mesada pequena nao encerra o ciclo`() {
        val c = base(); b.plan(PlannedKind.INCOME, 100_00, "12-22", c, repeat = Repeat.MONTHLY)
        val r = b.at("12-18").overview(); assertEquals(d("2027-01-05"), r.cutoff); assertEquals(61_11, r.dayBudget)
    }

    @Test fun `D2 receita com outro valor e conta mais cara ainda sao reconhecidas`() {
        val c = b.account(0); val s = b.plan(PlannedKind.INCOME, 3_000_00, "12-20", c); val luz = b.plan(PlannedKind.EXPENSE, 150_00, "12-19", c)
        b.planned[1] = luz.copy(name = "Luz", categoryId = 7)
        val e = b.at("12-18")
        fun typed(k: EntryKind, v: Cents, text: String = "", cat: Long? = null) = Entry(0, k, v, d("12-18"), c.id, description = text, categoryId = cat)
        assertEquals(s.id, e.likelyPlanned(typed(EntryKind.INCOME, 3_500_00))?.planned?.id); assertNull(e.likelyPlanned(typed(EntryKind.INCOME, 20_00)))
        assertEquals(luz.id, e.likelyPlanned(typed(EntryKind.EXPENSE, 500_00, "conta de luz"))?.planned?.id)
        assertEquals(luz.id, e.likelyPlanned(typed(EntryKind.EXPENSE, 210_00, cat = 7))?.planned?.id); assertNull(e.likelyPlanned(typed(EntryKind.EXPENSE, 210_00)))
    }

    @Test fun `D3 conferir considera o previsto que ja saiu`() {
        val c = base(); b.plan(PlannedKind.EXPENSE, 150_00, "12-15", c); val e = b.at("12-18")
        val paid = e.pendingOn(Source(accountId = c.id)).map { e.realize(it) }
        assertEquals(1, paid.size); assertEquals(d("12-15"), paid[0].date)
        assertNull(e.with(paid).reconcileAccount(c.id, 850_00)); assertEquals(47_22, e.with(paid).overview().dayBudget)
    }

    @Test fun `D4 mostra o depois e nao chama credito de gasto do dia`() {
        val c = base(); val k = b.card(3, 10, c)
        assertEquals(96_77, b.at("12-18").overview().after!!.perDay)
        b.buy(500_00, "12-18", k); val r = b.at("12-18").overview()
        assertEquals(80_64, r.after!!.perDay); assertEquals(d("2027-01-05"), r.after!!.from); assertEquals(55_55, r.remainingToday); assertEquals(500_00, r.laterToday)
        assertEquals("Hoje foram R$ 500,00 no crédito, que pesam depois.", b.at("12-18").dailyDigest()!!.text)
        b.entries.clear(); b.buy(10_000_00, "12-18", k, n = 10); assertEquals(64_51, b.at("12-18").overview().after!!.perDay)
    }

    @Test fun `D13 conta grande logo apos a entrada aparece antes`() {
        val c = b.account(1_000_00); b.plan(PlannedKind.INCOME, 1_500_00, "2027-01-05", c, repeat = Repeat.MONTHLY); b.plan(PlannedKind.EXPENSE, 2_000_00, "2027-01-06", c)
        assertEquals(500_00, b.at("12-18").overview().after!!.missing); assertEquals(0, b.at("12-18").overview().after!!.perDay)
    }

    @Test fun `D7 devolucao grande se espalha pelos dias e nao negativa o ritmo`() {
        val c = base(); b.entry(EntryKind.ACCOUNT_REFUND, 600_00, "12-18") { copy(accountId = c.id) }
        val r = b.at("12-18").overview(); assertEquals(88_88, r.remainingToday); assertEquals(0, r.spentToday)
        assertEquals(0, b.at("12-19").overview().pace)
    }

    @Test fun `D8 agendado nao estoura o dia em que cai`() {
        val c = base(); val x = b.at("12-18").prepare(Entry(0, EntryKind.EXPENSE, 200_00, d("12-20"), c.id))
        assertTrue(x.outsideDay); b.entries += x.copy(id = 77)
        assertEquals(50_00, b.at("12-20").overview().remainingToday)
        assertFalse(b.at("12-18").prepare(x.copy(date = d("12-18"), outsideDay = false)).outsideDay)
    }

    @Test fun `D9 gasto do dia da conferencia pode ja estar no saldo`() {
        val c = base(); b.accounts[0] = c.copy(checkedOn = d("12-18")); val e = b.at("12-18")
        val x = Entry(0, EntryKind.EXPENSE, 30_00, d("12-18"), c.id)
        assertNull(e.question(x)); assertTrue(e.mayBeInBalance(x))
        b.entries += e.alreadyInBalance(x).mapIndexed { i, it -> it.copy(id = 70L + i) }
        assertEquals(55_55, b.at("12-18").overview().remainingToday); assertEquals(1_000_00, b.at("12-18").balance(c.id))
    }

    @Test fun `D10 corrigir a conta de um gasto antigo pode manter o saldo conferido`() {
        val a = b.account(1_000_00); val o = b.account(500_00); val x = b.spend(30_00, "12-05", a); b.accounts[0] = a.copy(checkedOn = d("12-12"))
        b.entries += b.at("12-12").reconcileAccount(a.id, 1_000_00)!!.copy(id = 80)
        val fix = b.at("12-18").keepBalances(x, x.copy(accountId = o.id)); assertEquals(listOf(-30_00L to a.id), fix.map { it.amount to it.accountId })
        assertEquals(listOf(-30_00L), b.at("12-18").keepBalances(x, null).map { it.amount })
        assertTrue(b.at("12-18").keepBalances(x, x.copy(description = "oi")).isEmpty())
    }

    @Test fun `D14 previsto de entrada com categoria de gasto vira devolucao`() {
        val c = b.account(0); b.categories += Category(1, "Comer"); b.categories += Category(2, "Salário", income = true)
        b.plan(PlannedKind.INCOME, 50_00, "12-20", c); b.planned[0] = b.planned[0].copy(categoryId = 1); val e = b.at("12-18")
        val x = e.realize(e.occurrences(d("12-31")).single()); assertEquals(EntryKind.ACCOUNT_REFUND, x.kind); assertEquals(d("12-18"), x.date)
        assertNotNull(e.likelyPlanned(Entry(0, EntryKind.ACCOUNT_REFUND, 50_00, d("12-18"), c.id)))
        b.planned[0] = b.planned[0].copy(categoryId = 2); assertEquals(EntryKind.INCOME, b.at("12-18").realize(b.at("12-18").occurrences(d("12-31")).single()).kind)
    }

    @Test fun `D24 par que se anula nao aparece como ajuste do mes`() {
        val c = b.account(0); b.entry(EntryKind.ADJUSTMENT, 30_00, "12-10") { copy(accountId = c.id, groupId = 5) }
        assertEquals(0, b.at("12-18").month(YearMonth.of(2026, 12)).adjustments)
    }

    @Test fun `D29 devolucao sugere a categoria do maior gasto recente`() {
        val c = b.account(0)
        b.entry(EntryKind.EXPENSE, 9_00, "12-18") { copy(accountId = c.id, categoryId = 1) }; b.entry(EntryKind.EXPENSE, 120_00, "12-17") { copy(accountId = c.id, categoryId = 2) }
        b.entry(EntryKind.EXPENSE, 900_00, "12-10") { copy(accountId = c.id, categoryId = 3) }
        assertEquals(2L, b.at("12-18").suggestRefundCategory())
    }

    @Test fun `decimo terceiro anual nao estica o ciclo do salario`() {
        val c = base(); b.plan(PlannedKind.INCOME, 8_000_00, "2027-11-30", c, repeat = Repeat.YEARLY)
        assertEquals(d("2027-01-05"), b.at("12-18").overview().cutoff)
    }

    @Test fun `devolucao nao engole o salario e renda ligada a devolucao prevista vira devolucao`() {
        val c = b.account(0); b.categories += Category(1, "Comer"); b.plan(PlannedKind.INCOME, 3_000_00, "12-20", c); val e = b.at("12-18")
        assertNull(e.likelyPlanned(Entry(0, EntryKind.ACCOUNT_REFUND, 800_00, d("12-18"), c.id)))
        b.plan(PlannedKind.INCOME, 50_00, "12-19", c); b.planned[1] = b.planned[1].copy(categoryId = 1)
        val x = Entry(0, EntryKind.INCOME, 50_00, d("12-18"), c.id); val f = b.at("12-18")
        assertEquals(EntryKind.ACCOUNT_REFUND, f.answer(x, f.question(x)!!, true).single().kind)
    }

    @Test fun `aviso do dia nao inventa numero sem o saldo`() {
        val c = b.account(0); b.accounts[0] = c.copy(balancePending = true)
        assertEquals("Falta seu saldo", b.at("12-18").dailyDigest()!!.title)
    }
}
