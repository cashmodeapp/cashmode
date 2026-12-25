package com.invisia.financeiro.engine

import org.junit.Assert.*
import org.junit.Test

/** A calculadora: cada linha soma na de antes, e a última dá o que a tela Hoje mostra, no centavo. */
class TapeTest {
    private val books = 20_000

    /** Refaz a conta só com o que a fita mostra, como faria quem confere com papel. */
    private fun recount(t: Tape, o: Overview, why: String) {
        var shown = 0L
        t.steps.forEachIndexed { i, s ->
            when (s.kind) {
                TapeKind.FREE -> { assertEquals(why, 0, i); assertEquals(why, s.amount, s.parts.sumOf { it.amount }); shown = s.amount }
                TapeKind.LINE, TapeKind.TODAY -> shown += s.amount
                TapeKind.MISSING -> { assertTrue(why, shown < 0); assertEquals(why, shown, s.amount) }
                TapeKind.DIVIDE -> { assertTrue(why, s.amount > 0); shown = Math.floorDiv(shown, s.amount) }
                TapeKind.DAY -> { if (t.below || t.rule == PlanRule.SHORT) { assertTrue(why, shown < 0); shown = 0 }; assertEquals(why, shown, s.amount); assertEquals(why, o.dayBudget, shown) }
                TapeKind.LEFT -> assertEquals(why, shown, s.amount)
            }
            assertEquals("$why, linha $i ${s.kind}", shown, s.total)
        }
        assertEquals(why, o.remainingToday, shown)
        assertEquals(why, 1, t.steps.count { it.kind == TapeKind.DAY })
        if (t.steps.any { it.kind == TapeKind.DIVIDE }) assertTrue(why, t.leftover in 0 until t.days)
    }

    private fun check(e: Engine, o: Overview, why: String, rests: MutableMap<BasisLine, Int>, lines: MutableMap<BasisLine, Int>) {
        val t = o.tape(); recount(t, o, why)
        t.steps.flatMap { it.parts }.forEach { p ->
            val items = e.items(p, o)
            lines.merge(p.line, 1, Int::plus)
            if (p.line == BasisLine.ALLOWANCE) assertTrue(why, items.isEmpty()) else assertEquals("$why ${p.line}", p.amount, items.sumOf { it.amount })
            if (items.any { it.entry == null && it.occurrence == null && it.planned == null && it.accountId == null && it.cardId == null }) rests.merge(p.line, 1, Int::plus)
        }
        if (o.weighedToday != 0L) assertEquals(why, -o.weighedToday, e.todayItems(o).sumOf { it.amount })
    }

    @Test fun `em livros sorteados, a fita fecha no centavo em toda regra e cada linha e a soma do que ela abre`() {
        val seen = mutableMapOf<PlanRule, Int>(); val rests = mutableMapOf<BasisLine, Int>(); val lines = mutableMapOf<BasisLine, Int>()
        repeat(books) { seed ->
            val e = randomEngine(seed); val o = e.overview()
            seen.merge(o.plan!!.basis.rule, 1, Int::plus)
            check(e, o, "semente $seed, ${o.plan!!.basis}", rests, lines)
        }
        println("fita: $books livros, $seen; linhas $lines; sem origem $rests")
        PlanRule.entries.forEach { assertTrue("$it só apareceu ${seen[it] ?: 0} vezes", (seen[it] ?: 0) >= 20) }
        BasisLine.entries.forEach { assertTrue("$it nunca apareceu", (lines[it] ?: 0) > 0) }
        // Toda linha sabe dizer de onde veio.
        assertEquals(emptyMap<BasisLine, Int>(), rests)
    }

    @Test fun `com me organizar desligado, a fita tambem fecha`() {
        val rests = mutableMapOf<BasisLine, Int>(); val lines = mutableMapOf<BasisLine, Int>()
        repeat(books) { seed ->
            val r = randomEngine(seed); val s = r.book.settings
            val e = Engine(r.book.copy(settings = s.copy(organize = false, level = seed % 2 == 0, cut = DayCut.entries[seed % DayCut.entries.size])), r.today)
            check(e, e.overview(), "semente $seed", rests, lines)
        }
        println("fita sem organizar: $books livros; linhas $lines; sem origem $rests")
        assertEquals(emptyMap<BasisLine, Int>(), rests)
    }

    @Test fun `exemplo do Filtro, linha por linha`() {
        val o = BookBuilder().apply {
            organize = true; val c = account(2_670_00, opened = "12-22"); plan(PlannedKind.INCOME, 3_200_00, "2027-01-05", c, repeat = Repeat.MONTHLY); plan(PlannedKind.EXPENSE, 44_90, "2027-01-28", c, repeat = Repeat.MONTHLY); spend(80_90, "12-22", c)
        }.at("12-22").overview()
        assertEquals(
            listOf(TapeKind.FREE to 2_670_00L, TapeKind.LINE to 5_870_00L, TapeKind.LINE to 5_825_10L, TapeKind.DIVIDE to 129_44L, TapeKind.DAY to 129_44L, TapeKind.TODAY to 48_54L, TapeKind.LEFT to 48_54L),
            o.tape().steps.map { it.kind to it.total },
        )
    }
}
