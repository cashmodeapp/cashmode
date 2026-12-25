package com.invisia.financeiro.engine

import org.junit.Assert.*
import org.junit.Test

/** Conta fixa paga bem antes do vencimento e digitada como gasto: o app pergunta, para não descontar duas vezes (decisão de 24/12/2026). */
class EarlyBillTest {
    private val b = BookBuilder().apply { level = true } // como o app vem
    private val c = b.account(3_400_00)
    private val home = 7L
    private val rent: Planned

    init {
        b.plan(PlannedKind.INCOME, 3_200_00, "2027-01-05", c, repeat = Repeat.MONTHLY)
        val p = b.plan(PlannedKind.EXPENSE, 900_00, "2027-01-10", c, repeat = Repeat.MONTHLY)
        rent = p.copy(name = "Aluguel", categoryId = home)
        b.planned[b.planned.indexOfFirst { it.id == p.id }] = rent
    }

    private fun spent(value: Cents, text: String = "", cat: Long? = null, kind: EntryKind = EntryKind.EXPENSE) =
        Entry(0, kind, value, d("12-22"), c.id, description = text, categoryId = cat)

    @Test fun `aluguel digitado 19 dias antes e reconhecido e desconta uma vez so`() {
        val e = b.at("12-22"); val typed = spent(900_00, "aluguel", home)
        val asked = e.question(typed)
        assertTrue(asked is Question.IsPlanned)
        assertEquals(d("2027-01-10"), (asked as Question.IsPlanned).occurrence.originalDate)
        val yes = e.with(e.answer(typed, asked, true)); val no = e.with(e.answer(typed, asked, false))
        assertTrue(yes.occurrences(d("2027-01-31")).none { it.planned.id == rent.id })
        assertEquals(1, no.occurrences(d("2027-01-31")).count { it.planned.id == rent.id })
        val paid = e.with(listOf(e.realize(e.occurrences(d("2027-01-31")).first { it.planned.id == rent.id }).copy(date = d("12-22"))))
        assertEquals("a resposta sim dá o mesmo que tocar em Paguei", paid.overview().let { it.dayBudget to it.tomorrow }, yes.overview().let { it.dayBudget to it.tomorrow })
        assertEquals(129_54, yes.overview().tomorrow); assertEquals(109_09, no.overview().tomorrow)
        assertEquals(yes.balance(c.id), no.balance(c.id))
    }

    @Test fun `sem o nome, vale a mesma categoria com valor parecido`() {
        val e = b.at("12-22")
        assertEquals(rent.id, e.likelyPlanned(spent(920_00, cat = home))?.planned?.id)
    }

    @Test fun `gasto comum nao vira pergunta`() {
        val e = b.at("12-22")
        assertNull("mesma categoria, valor bem diferente", e.likelyPlanned(spent(118_30, cat = home)))
        assertNull("valor igual, outra categoria", e.likelyPlanned(spent(900_00, cat = 3)))
        assertNull("valor igual, sem categoria nem nome", e.likelyPlanned(spent(900_00)))
        assertNull("Aluguelzinho não é Aluguel", e.likelyPlanned(spent(50_00, "Aluguelzinho", 3)))
    }

    @Test fun `depois de ligado nao pergunta de novo`() {
        val e = b.at("12-22"); val typed = spent(900_00, "aluguel", home)
        assertNull(e.question(e.answer(typed, e.question(typed)!!, true).single()))
    }
}
