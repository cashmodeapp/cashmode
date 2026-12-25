package com.invisia.financeiro.engine

import org.junit.Assert.*
import org.junit.Test

/** Renda que cai antes do dia: o app pergunta, para não contar o mesmo dinheiro duas vezes (decisão de 24/12/2026). */
class EarlyIncomeTest {
    private val b = BookBuilder()
    private val c = b.account(2_670_00)
    private val salary = b.plan(PlannedKind.INCOME, 3_200_00, "2027-01-05", c, repeat = Repeat.MONTHLY)
    private fun got(value: Cents, day: String = "12-22", planned: Long? = null, account: Account = c) =
        Entry(0, EntryKind.INCOME, value, d(day), account.id, plannedId = planned)

    @Test fun `salario duas semanas antes e reconhecido e conta uma vez so`() {
        val e = b.at("12-22")
        val asked = e.question(got(3_200_00))
        assertTrue(asked is Question.IsPlanned)
        assertEquals(d("2027-01-05"), (asked as Question.IsPlanned).occurrence.originalDate)
        val yes = e.with(e.answer(got(3_200_00), asked, true)).overview()
        val no = e.with(e.answer(got(3_200_00), asked, false)).overview()
        assertEquals(d("2027-02-05"), yes.cutoff)
        assertEquals("ligado, o dinheiro novo só estica até o salário seguinte", (2_670_00L + 3_200_00) / 45, yes.dayBudget)
        assertTrue("${no.dayBudget} > ${yes.dayBudget}", no.dayBudget > yes.dayBudget)
    }

    @Test fun `vale um mes inteiro de antecedencia, sempre na data mais proxima`() {
        assertEquals(d("2027-01-05"), b.at("12-06").likelyPlanned(got(3_200_00, "12-06"))?.originalDate)
        assertEquals(d("2027-01-05"), b.at("12-29").likelyPlanned(got(3_200_00, "12-29"))?.originalDate)
    }

    @Test fun `previsto perto ganha do que esta longe`() {
        val near = b.plan(PlannedKind.INCOME, 1_000_00, "12-24", c)
        assertEquals(near.id, b.at("12-22").likelyPlanned(got(3_200_00))?.planned?.id)
    }

    @Test fun `dinheiro pequeno e gasto adiantado nao perguntam`() {
        b.plan(PlannedKind.EXPENSE, 900_00, "2027-01-10", c, repeat = Repeat.MONTHLY)
        val e = b.at("12-22")
        assertNull(e.likelyPlanned(got(200_00)))
        assertNull(e.likelyPlanned(Entry(0, EntryKind.EXPENSE, 900_00, d("12-22"), c.id)))
    }

    @Test fun `renda anual do ano que vem nao pergunta`() {
        val lone = BookBuilder(); val a = lone.account(100_00)
        lone.plan(PlannedKind.INCOME, 3_200_00, "2027-11-30", a, repeat = Repeat.YEARLY)
        assertNull(lone.at("12-22").likelyPlanned(got(3_200_00, account = a)))
    }

    @Test fun `quem ja ligou o adiantado nao e perguntado de novo`() {
        val e = b.at("12-22"); val first = got(3_200_00)
        val linked = e.answer(first, e.question(first)!!, true).single()
        assertEquals(salary.id, linked.plannedId)
        assertNull(e.question(linked))
    }
}
