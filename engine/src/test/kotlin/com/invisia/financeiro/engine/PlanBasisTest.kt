package com.invisia.financeiro.engine

import org.junit.Assert.*
import org.junit.Test

/** A explicação do valor do dia (`Plan.basis`) fecha no centavo com o valor, em toda regra. */
class PlanBasisTest {
    private val books = 20_000

    private fun BookBuilder.salary(to: Account, amount: Cents = 3_000_00, date: String = "2027-01-05") = plan(PlannedKind.INCOME, amount, date, to, repeat = Repeat.MONTHLY)
    private fun organized(block: BookBuilder.() -> Unit) = BookBuilder().apply { organize = true; block() }.at("12-18").overview()
    private fun PlanBasis.amount(line: BasisLine) = parts.filter { it.line == line }.sumOf { it.amount }

    @Test fun `em livros sorteados, as partes de cada regra dao o valor do dia no centavo`() {
        val seen = mutableMapOf<PlanRule, Int>()
        repeat(books) { seed ->
            val e = randomEngine(seed); val o = e.overview(); val p = o.plan!!; val b = p.basis; val why = "semente $seed, $b"
            seen.merge(b.rule, 1, Int::plus)
            assertEquals(why, p.reason, b.rule.reason)
            assertEquals(why, p.dayBudget, b.perDay)
            assertEquals(why, o.dayBudget, b.perDay)
            assertEquals(why, b.parts.sumOf { it.amount }, b.total)
            assertEquals(why, b.parts.size, b.parts.distinctBy { it.line }.size)
            assertTrue(why, b.parts.all { it.amount != 0L || it.line == BasisLine.BALANCE })
            assertTrue(why, b.until >= e.today)
            // O saldo da explicação é o que a pessoa vê nas contas agora.
            if (b.rule != PlanRule.STEP_INCOME) assertEquals(why, e.book.accounts.filter { it.countsAsFree }.sumOf { e.balance(it.id) }, b.amount(BasisLine.BALANCE))
            if (b.rule == PlanRule.SHORT) {
                assertEquals(why, 0, p.dayBudget); assertEquals(why, 0, b.days); assertEquals(why, -p.short!!.missing, b.total); assertEquals(why, p.short!!.date, b.tight)
                assertTrue(why, b.tight!! <= b.until)
            } else {
                assertTrue(why, b.days > 0)
                if (b.total >= 0) assertEquals(why, b.total, b.perDay * b.days + b.leftover) else assertEquals(why, 0, p.dayBudget)
                assertTrue(why, b.leftover in 0 until b.days)
                if (b.rule != PlanRule.STEP_INCOME) assertEquals(why, e.today.plusDays(b.days - 1L), b.until)
            }
            // Do valor do dia ao que ainda dá: a mesma conta que a tela mostra.
            assertEquals(why, o.remainingToday, b.perDay - o.weighedToday)
        }
        // Regra que o sorteio não alcança não foi provada.
        PlanRule.entries.forEach { assertTrue("$it só apareceu ${seen[it] ?: 0} vezes: $seen", (seen[it] ?: 0) >= 20) }
    }

    @Test fun `dinheiro com folga, 1080 dividido por 18`() {
        val b = organized { val c = account(1_800_00, opened = "12-18"); val k = card(3, 10, c); salary(c); plan(PlannedKind.EXPENSE, 900_00, "2027-01-10", c, repeat = Repeat.MONTHLY); plan(PlannedKind.EXPENSE, 90_00, "12-20", c, repeat = Repeat.MONTHLY); entry(EntryKind.CARD_OPENING, 630_00, "12-18") { copy(cardId = k.id) } }.plan!!.basis
        assertEquals(PlanRule.MONEY, b.rule); assertEquals(1_080_00, b.total); assertEquals(18, b.days); assertEquals(60_00, b.perDay); assertEquals(d("2027-01-04"), b.until)
        assertEquals(listOf(BasisLine.BALANCE to 1_800_00L, BasisLine.FIXED to -90_00L, BasisLine.PURCHASES to -630_00L), b.parts.map { it.line to it.amount })
        assertEquals("Já comprado no cartão", b.parts.last().label)
    }

    @Test fun `quem depende do salario ve o limite do mes na conta`() {
        val b = organized { val c = account(990_00, opened = "12-18"); val k = card(3, 10, c); salary(c); plan(PlannedKind.EXPENSE, 900_00, "2027-01-10", c, repeat = Repeat.MONTHLY); plan(PlannedKind.EXPENSE, 90_00, "12-20", c, repeat = Repeat.MONTHLY); entry(EntryKind.CARD_OPENING, 1_200_00, "12-18") { copy(cardId = k.id) } }.plan!!.basis
        assertEquals(PlanRule.STEP_LIMIT, b.rule); assertEquals(1_350_38, b.amount(BasisLine.ALLOWANCE)); assertEquals(1_050_38, b.total); assertEquals(58_35, b.perDay); assertEquals(8, b.leftover)
    }

    @Test fun `exemplo do Filtro, dois periodos em 45 dias`() {
        // Hoje é 22/12: 2.670,00 antes dos gastos, 80,90 já gastos, Netflix no dia 28, salário no dia 5.
        val o = BookBuilder().apply {
            organize = true; val c = account(2_670_00, opened = "12-22"); salary(c, 3_200_00); plan(PlannedKind.EXPENSE, 44_90, "2027-01-28", c, repeat = Repeat.MONTHLY); spend(80_90, "12-22", c)
        }.at("12-22").overview(); val b = o.plan!!.basis
        assertEquals(PlanRule.SPREAD, b.rule); assertEquals(5_825_10, b.total); assertEquals(45, b.days); assertEquals(129_44, b.perDay); assertEquals(d("2027-02-04"), b.until); assertEquals(48_54, o.remainingToday)
        assertEquals(2_589_10, b.amount(BasisLine.BALANCE)); assertEquals(80_90, b.amount(BasisLine.SPENT_TODAY)); assertEquals(3_200_00, b.amount(BasisLine.NEXT_INCOME)); assertEquals(-44_90, b.amount(BasisLine.NEXT_FIXED))
    }

    @Test fun `conta apertada antes do salario extra divide so ate o dia apertado`() {
        val b = organized { val c = account(310_00); salary(c); plan(PlannedKind.EXPENSE, 250_00, "12-21", c); plan(PlannedKind.INCOME, 2_000_00, "12-22", c) }.plan!!.basis
        assertEquals(PlanRule.CASH_ACCOUNT, b.rule); assertEquals(60_00, b.total); assertEquals(4, b.days); assertEquals(15_00, b.perDay); assertEquals(d("12-21"), b.until); assertEquals(d("12-21"), b.tight); assertNull(b.cardTurns)
    }

    @Test fun `faltou, a conta mostra quanto e em que dia`() {
        val o = organized { val c = account(60_00); salary(c); plan(PlannedKind.EXPENSE, 90_00, "12-20", c, repeat = Repeat.MONTHLY) }; val b = o.plan!!.basis
        assertEquals(PlanRule.SHORT, b.rule); assertEquals(-30_00, b.total); assertEquals(0, b.perDay); assertEquals(0, b.days); assertEquals(d("12-20"), b.until); assertEquals(d("12-20"), b.tight); assertEquals(0, o.dayBudget)
        assertEquals(listOf(BasisLine.BALANCE to 60_00L, BasisLine.FIXED to -90_00L), b.parts.map { it.line to it.amount })
    }

    @Test fun `gasto de hoje que cria a falta nao muda a regra do dia`() {
        val o = organized { val c = account(500_00); salary(c); plan(PlannedKind.EXPENSE, 90_00, "12-20", c, repeat = Repeat.MONTHLY); spend(450_00, "12-18", c) }
        assertEquals(40_00L, o.plan!!.short!!.missing); assertTrue(o.dayBudget > 0); assertNotEquals(PlanRule.SHORT, o.plan!!.basis.rule); assertEquals(o.dayBudget, o.plan!!.basis.perDay)
    }
}
