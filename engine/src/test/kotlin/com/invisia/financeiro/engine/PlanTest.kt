package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.*
import org.junit.Test

/** Seção 10 de docs/EXPERIENCIA.md. Os valores dos exemplos estão calculados lá. */
class PlanTest {
    /** A pessoa dos quatro exemplos: salário de 3.000 no dia 5, aluguel no dia 10, internet no dia 20. */
    private class Person(balance: Cents, card: Cents, opened: String = "12-18") {
        val b = BookBuilder().apply { organize = true }
        val c = b.account(balance, opened = opened)
        val k = b.card(3, 10, c)
        val salary = b.plan(PlannedKind.INCOME, 3_000_00, "2027-01-05", c, repeat = Repeat.MONTHLY)
        init {
            b.plan(PlannedKind.EXPENSE, 900_00, "2027-01-10", c, repeat = Repeat.MONTHLY)
            b.plan(PlannedKind.EXPENSE, 90_00, "12-20", c, repeat = Repeat.MONTHLY)
            if (card > 0) b.entry(EntryKind.CARD_OPENING, card, opened) { copy(cardId = k.id) }
        }
        fun plan(day: String = "12-18") = b.at(day).overview().plan!!
    }

    @Test fun `exemplo 1, com folga o proximo salario fica inteiro`() {
        val p = Person(1_800_00, 630_00); val o = p.b.at("12-18").overview(); val plan = o.plan!!
        assertEquals(1_710_00, plan.cash); assertEquals(630_00, plan.purchases); assertEquals(1_080_00, plan.slack); assertEquals(0, plan.allowance)
        assertEquals(60_00, o.dayBudget); assertEquals(60_00, o.remainingToday); assertEquals(18, o.daysLeft); assertEquals(d("2027-01-05"), o.cutoff)
        assertEquals(0, plan.next!!.purchases); assertEquals(990_00, plan.next!!.fixed); assertEquals(3_000_00, plan.next!!.income)
        assertEquals(Stage.RESERVE, plan.stage); assertEquals(PlanReason.MONEY, plan.reason)
    }

    @Test fun `exemplo 2, quem depende do salario diminui um passo e nao zera`() {
        val p = Person(990_00, 1_200_00); val o = p.b.at("12-18").overview(); val plan = o.plan!!
        assertEquals(-300_00, plan.slack); assertEquals(1_350_38, plan.allowance); assertEquals(58_35, o.dayBudget)
        assertEquals(300_00, plan.next!!.purchases); assertEquals(10, plan.next!!.purchasesShare); assertEquals(33, plan.next!!.fixedShare)
        assertEquals(Stage.DEPEND_LESS, plan.stage); assertEquals(PlanReason.STEP, plan.reason); assertEquals(50_00L, plan.cashToday)
    }

    @Test fun `exemplo 3, se falta para as contas o dia e zero e o app diz quanto`() {
        val o = Person(60_00, 0).b.at("12-18").overview()
        assertEquals(0, o.dayBudget); assertEquals(30_00L, o.plan!!.short?.missing); assertEquals(Stage.CLOSE_MONTH, o.plan!!.stage); assertEquals(0, o.plan!!.allowance)
    }

    @Test fun `exemplo 4, guardar vem antes do dia`() {
        val p = Person(630_00, 0, opened = "12-18"); p.b.entry(EntryKind.CARD_OPENING, 630_00, "12-18") { copy(cardId = p.k.id) }
        val safe = p.b.account(0, AccountKind.RESERVE); p.b.plan(PlannedKind.TRANSFER, 200_00, "2027-01-05", p.c, to = safe, repeat = Repeat.MONTHLY)
        // A internet de dezembro já passou.
        p.b.planned.replaceAll { if (it.amount == 90_00L) it.copy(date = d("2027-01-20")) else it }
        val o = p.b.at("2027-01-05").overview()
        assertEquals(1_810_00, o.plan!!.cash); assertEquals(58_38, o.dayBudget); assertEquals(200_00, o.plan!!.next!!.saving)
    }

    /** Conta 500, fatura de 1.800 no dia 10, aluguel de 800 no dia 8, salário de 2.500 no dia 5. Em 25/dez. */
    private fun tight() = BookBuilder().apply {
        organize = true
        val c = account(500_00, opened = "12-25"); val k = card(3, 10, c)
        plan(PlannedKind.INCOME, 2_500_00, "2027-01-05", c, repeat = Repeat.MONTHLY); plan(PlannedKind.EXPENSE, 800_00, "2027-01-08", c, repeat = Repeat.MONTHLY)
        entry(EntryKind.CARD_OPENING, 1_800_00, "12-25") { copy(cardId = k.id) }
    }

    @Test fun `a previsao segue o valor do dia, e o teto continua teto`() {
        val b = tight(); val plan = b.at("12-25").overview().plan!!
        // O valor do dia: (-1.300 + 2.500 - 800) / 11. O teto do plano é maior, e não é ele que a pessoa vai gastar.
        assertEquals(36_36, plan.dayBudget); assertEquals(11, plan.daysLeft); assertEquals(1_300_00, plan.next!!.purchases); assertEquals(PlanRule.STEP_NEXT, plan.basis.rule)
        assertEquals(1_300_00 + 36_36 * 11, plan.forecast); assertEquals(1_699_96, plan.forecast)
        assertTrue(plan.forecast < plan.allowance)
        // Gastar dentro do valor do dia não muda aonde se chega: o que saiu de hoje já estava na conta.
        b.spend(20_00, "12-25", b.accounts.first())
        val after = b.at("12-25").overview().plan!!
        assertEquals(36_36, after.dayBudget); assertEquals(16_36, after.remaining); assertEquals(1_699_96, after.forecast)
    }

    @Test fun `a previsao e zero para quem nao usa o proximo salario, e nao passa do teto`() {
        val calm = Person(1_800_00, 630_00).plan()
        assertEquals(0, calm.allowance); assertEquals(0, calm.forecast)
        // Quando o que decide o dia é o próprio teto, a previsão é ele, menos os centavos da divisão.
        val step = Person(990_00, 1_200_00).plan()
        assertEquals(PlanRule.STEP_LIMIT, step.basis.rule); assertEquals(1_350_38, step.allowance)
        assertEquals(300_00 + 58_35 * 18, step.forecast); assertTrue(step.allowance - step.forecast in 0 until 18)
        var seen = 0; var over = 0
        for (seed in 1..3_000) {
            val plan = randomEngine(seed).plan() ?: continue
            if (plan.allowance <= 0 || plan.cash < 0) continue
            seen++; if (plan.remaining < 0) over++
            // Quem já passou do teto fica onde está: o valor do dia é zero e a previsão é o que já foi comprado.
            assertTrue("livro $seed: previsão ${plan.forecast} acima do teto ${plan.allowance}, regra ${plan.basis.rule}", plan.forecast <= maxOf(plan.allowance, plan.purchases - plan.cash))
            // Onde Meu plano mostra a frase, a previsão nunca passa do teto que a mesma tela promete.
            plan.next?.let { if (plan.short == null && it.purchases < plan.allowance) assertTrue("livro $seed", plan.forecast <= plan.allowance) }
        }
        assertTrue("$seen, $over", seen > 100 && over > 20)
    }

    @Test fun `passar do valor do dia nao infla a previsao, porque os outros dias diminuem`() {
        val p = Person(990_00, 1_200_00); p.b.buy(250_00, "12-18", p.k)
        val today = p.plan(); val tomorrow = p.plan("12-19")
        assertTrue(today.remaining < 0)
        assertTrue("${today.forecast} e ${today.allowance}", today.forecast <= today.allowance)
        // Amanhã, sem gastar mais nada, a previsão é a mesma, a menos dos centavos da divisão.
        assertTrue("${today.forecast} e ${tomorrow.forecast}", kotlin.math.abs(today.forecast - tomorrow.forecast) < 19)
        // Quem gastou de uma vez mais do que o mês inteiro permitia fica onde já chegou.
        val q = Person(990_00, 1_200_00); q.b.buy(3_000_00, "12-18", q.k); val far = q.plan()
        assertEquals(far.purchases - maxOf(0, far.cash), far.forecast)
    }

    @Test fun `compra no credito pesa hoje como a do debito`() {
        val p = Person(1_800_00, 630_00); p.b.buy(25_00, "12-18", p.k); p.b.spend(10_00, "12-18", p.c)
        val o = p.b.at("12-18").overview()
        assertEquals(60_00, o.dayBudget); assertEquals(25_00, o.remainingToday); assertEquals(35_00, o.weighedToday); assertEquals(0, o.laterToday)
        assertEquals(1_045_00, o.plan!!.slack)
    }

    @Test fun `parcela longa pesa a primeira agora e aperta o mes tipico depois`() {
        val p = Person(1_800_00, 630_00); p.b.buy(600_00, "12-18", p.k, n = 10)
        val o = p.b.at("12-18").overview(); assertEquals(0, o.remainingToday); assertEquals(540_00, o.laterToday)
        assertEquals(2_010_00, o.plan!!.typical.left); assertEquals(1_950_00, p.plan("2027-01-06").typical.left)
    }

    @Test fun `modo desligado deixa tudo como era`() {
        val p = Person(1_800_00, 630_00); val on = p.b.at("12-18").book
        val off = Engine(on.copy(settings = on.settings.copy(organize = false)), d("12-18")).overview()
        assertNull(off.plan); assertEquals(95_00, off.dayBudget)
    }

    @Test fun `sem nada no cartao o app nao empurra ninguem para o credito`() {
        val plan = Person(290_00, 0).plan()
        assertEquals(0, plan.allowance); assertEquals(200_00 / 18, plan.dayBudget)
    }

    @Test fun `sem entrada certa o dinheiro dura 30 dias e o cartao ja pesa`() {
        val b = BookBuilder().apply { organize = true }; val c = b.account(900_00); val k = b.card(3, 10, c); b.buy(300_00, "12-10", k)
        b.plan(PlannedKind.INCOME, 5_000_00, "12-28", c, certain = false)
        val o = b.at("12-18").overview()
        assertNull(o.plan!!.next); assertEquals(20_00, o.dayBudget); assertEquals(30, o.daysLeft); assertTrue(o.needsIncome); assertEquals(0, o.plan!!.allowance)
    }

    @Test fun `duas rendas, o mes vai do maior salario ao proximo e a outra entra na conta`() {
        val b = BookBuilder().apply { organize = true }; val c = b.account(100_00, opened = "12-05")
        b.plan(PlannedKind.INCOME, 2_000_00, "2027-01-05", c, repeat = Repeat.MONTHLY); b.plan(PlannedKind.INCOME, 1_500_00, "12-20", c, repeat = Repeat.MONTHLY)
        val o = b.at("12-18").overview()
        assertEquals(d("2027-01-05"), o.cutoff); assertEquals(1_600_00, o.plan!!.cash); assertEquals(3_500_00, o.plan!!.next!!.income)
        // Sem cartão, até o dia 19 só existem R$ 100 de verdade.
        assertEquals(50_00, o.dayBudget)
    }

    @Test fun `salario semanal fecha o mes pelo calendario`() {
        val b = BookBuilder().apply { organize = true }; val c = b.account(140_00, opened = "12-01")
        b.plan(PlannedKind.INCOME, 500_00, "12-04", c, repeat = Repeat.WEEKLY)
        val o = b.at("12-19").overview()
        assertEquals(d("2027-01-01"), o.cutoff); assertEquals(640_00, o.plan!!.cash); assertEquals(2_000_00, o.plan!!.typical.income)
        assertEquals(23_33, o.dayBudget) // 140 até o dia 24
    }

    @Test fun `salario hoje abre o mes, e amanha ainda e o mes antigo`() {
        val p = Person(990_00, 1_200_00)
        assertEquals(1, p.plan("2027-01-04").daysLeft)
        val today = p.b.at("2027-01-05"); assertEquals(31, today.overview().daysLeft); assertEquals(d("2027-02-05"), today.overview().cutoff)
        val eve = p.b.at("2027-01-04").overview()
        p.b.entry(EntryKind.INCOME, 3_000_00, "2027-01-05") { copy(accountId = p.c.id, plannedId = p.salary.id, plannedDate = date) }
        assertEquals(p.b.at("2027-01-05").overview().dayBudget, eve.tomorrow)
    }

    @Test fun `salario adiantado abre o mes novo no dia em que caiu`() {
        val p = Person(990_00, 1_200_00); p.b.entry(EntryKind.INCOME, 3_000_00, "12-30") { copy(accountId = p.c.id, plannedId = p.salary.id, plannedDate = d("2027-01-05")) }
        val plan = p.plan("12-30"); assertEquals(d("12-30"), plan.start); assertEquals(d("2027-02-05"), plan.payday)
    }

    @Test fun `saldo negativo e conta fixa maior que a renda sao ditos com clareza`() {
        val p = Person(-200_00, 0); assertEquals(290_00L, p.plan().short?.missing); assertEquals(0, p.plan().dayBudget)
        p.b.plan(PlannedKind.EXPENSE, 2_500_00, "2027-01-12", p.c, repeat = Repeat.MONTHLY)
        val plan = p.plan(); assertEquals(-490_00, plan.typical.left); assertEquals(490_00L, plan.fixedOver); assertEquals(Stage.CLOSE_MONTH, plan.stage); assertEquals(0, plan.allowance)
    }

    @Test fun `sobra grande nao e liberada toda na vespera do salario`() {
        val o = Person(3_000_00, 0, opened = "12-01").b.at("2027-01-04").overview()
        assertTrue("${o.dayBudget}", o.dayBudget < 200_00); assertEquals(PlanReason.SPREAD, o.plan!!.reason)
    }

    @Test fun `fora do comum nao zera o dia de quem depende`() {
        val p = Person(990_00, 1_200_00); val before = p.plan().dayBudget
        p.b.entry(EntryKind.CARD_PURCHASE, 500_00, "12-18") { copy(cardId = p.k.id, outsideDay = true) }
        assertEquals(before, p.plan().dayBudget); assertEquals(1_850_38, p.plan().allowance)
    }

    @Test fun `dinheiro extra diminui a dependencia antes de virar gasto`() {
        val p = Person(990_00, 1_200_00); p.b.receive(400_00, "12-18", p.c)
        assertEquals(950_38, p.plan().allowance); assertEquals(58_35, p.plan().dayBudget)
    }

    @Test fun `saldo acertado para menos conta como gasto do mes`() {
        val p = Person(990_00, 1_200_00); p.b.entry(EntryKind.ADJUSTMENT, -100_00, "12-19") { copy(accountId = p.c.id) }
        assertEquals(1_350_38, p.plan("12-20").allowance)
    }

    @Test fun `compra que vence antes do salario usa o dinheiro da conta`() {
        val b = BookBuilder().apply { organize = true }; val c = b.account(310_00, opened = "12-05"); val k = b.card(10, 20, c)
        b.plan(PlannedKind.INCOME, 3_000_00, "2027-01-05", c, repeat = Repeat.MONTHLY); b.entry(EntryKind.CARD_OPENING, 250_00, "12-05") { copy(cardId = k.id) }
        // 60 livres para os 4 dias até o cartão fechar; depois, o limite do mês.
        assertEquals(15_00, b.at("12-06").overview().dayBudget)
    }

    @Test fun `limite livre do cartao segura o valor do dia`() {
        val p = Person(990_00, 1_200_00); p.b.cards[0] = p.k.copy(limit = 1_290_00)
        assertEquals((900_00 + 90_00) / 18L, p.plan().dayBudget)
    }

    @Test fun `assinatura no cartao e conta fixa, nao consumo`() {
        val p = Person(1_800_00, 630_00); val s = p.b.plan(PlannedKind.EXPENSE, 40_00, "12-15", card = p.k, repeat = Repeat.MONTHLY)
        assertEquals(1_030_00, p.plan().next!!.fixed); assertEquals(630_00, p.plan().purchases)
        p.b.entry(EntryKind.CARD_PURCHASE, 40_00, "12-18") { copy(cardId = p.k.id, plannedId = s.id, plannedDate = d("12-15")) }
        assertEquals(1_030_00, p.plan().next!!.fixed); assertEquals(630_00, p.plan().purchases)
    }

    @Test fun `reserva, sugestao e metas`() {
        val p = Person(1_800_00, 630_00); val plan = p.plan()
        assertEquals(990_00, plan.reserveTarget); assertEquals(500_00, plan.reserveFirst); assertEquals(200_00, plan.suggestedSaving)
        val trip = p.b.account(300_00, AccountKind.LOCKED); p.b.goals += Goal(trip.id, 1_500_00, d("2027-04-30"))
        val g = p.plan().goals.single()
        assertEquals(1_200_00, g.missing); assertEquals(4, g.paydays); assertEquals(300_00L, g.perMonth); assertEquals(0, g.planned); assertEquals(20, g.percent)
        p.b.plan(PlannedKind.TRANSFER, 300_00, "2027-01-05", p.c, to = trip, repeat = Repeat.MONTHLY)
        assertEquals(300_00, p.plan().goals.single().planned); assertEquals(0, p.plan().suggestedSaving)
        p.b.account(990_00, AccountKind.RESERVE); assertEquals(Stage.GOALS, p.plan().stage)
    }

    @Test fun `a faixa diz o que a compra no credito faz com o proximo salario`() {
        val p = Person(990_00, 1_200_00)
        fun said(v: Cents) = p.b.at("12-18").savedMessage(listOf(Entry(0, EntryKind.CARD_PURCHASE, v, d("12-18"), cardId = p.k.id)))
        assertEquals("Salvo. Hoje ainda dá R$ 8,35. Do salário de 5/jan, R$ 350,00 já ficam em compras.", said(50_00))
        assertEquals("Salvo. Passou R$ 41,65 do valor de hoje. Do salário de 5/jan, R$ 400,00 já ficam em compras.", said(100_00))
        val easy = Person(1_800_00, 630_00)
        assertEquals("Salvo. Hoje ainda dá R$ 10,00. O que você tem ainda cobre.", easy.b.at("12-18").savedMessage(listOf(Entry(0, EntryKind.CARD_PURCHASE, 50_00, d("12-18"), cardId = easy.k.id))))
    }

    /** Muitas vidas obedecendo ao app todo dia: débito até onde a conta deixa, ou tudo no crédito. */
    @Test fun `quem obedece nunca fica sem dinheiro e depende cada vez menos`() {
        var lives = 0
        for (debt in listOf(0L, 400_00L, 900_00L, 1_500_00L)) for (closing in listOf(3, 12, 25)) for (due in listOf(1, 8, 20)) for (onCard in listOf(true, false)) for (second in listOf(0L, 700_00L)) {
            if (closing == due) continue
            val b = BookBuilder().apply { organize = true }
            val c = b.account(300_00 + debt / 3, opened = "01-05"); val k = b.card(closing, due, c)
            val income = b.plan(PlannedKind.INCOME, 3_000_00, "01-05", c, repeat = Repeat.MONTHLY)
            if (second > 0) b.plan(PlannedKind.INCOME, second, "01-20", c, repeat = Repeat.MONTHLY)
            b.plan(PlannedKind.EXPENSE, 1_000_00, "01-10", c, repeat = Repeat.MONTHLY); b.plan(PlannedKind.EXPENSE, 200_00, "01-25", c, repeat = Repeat.MONTHLY)
            if (debt > 0) b.entry(EntryKind.CARD_OPENING, debt, "01-05") { copy(cardId = k.id) }
            var day = d("01-05"); val name = "dívida $debt fecha $closing vence $due cartão $onCard segunda $second"
            val eves = mutableListOf<Cents>()
            while (day < d("07-05")) {
                fun now() = b.at(day.toString().let { if (it.startsWith("2026-")) it.drop(5) else it })
                now().occurrences(day).forEach { o -> b.entries += now().realize(o).copy(id = 10_000L + b.entries.size) }
                now().statements(k.id).filter { it.outstanding > 0 && it.due <= day }.forEach { s -> b.pay(s.outstanding, day.toString().drop(5), k, s.month.toString(), c) }
                assertTrue("$name $day: saldo ${now().balance(c.id)}", now().balance(c.id) >= 0)
                val o = now().overview(); val plan = o.plan!!
                assertNull("$name $day: falta", plan.short)
                if (o.dayBudget > 0) {
                    val debit = if (onCard) 0 else minOf(o.dayBudget, plan.cashToday ?: o.dayBudget)
                    if (debit > 0) b.spend(debit, day.toString().drop(5), c)
                    if (o.dayBudget > debit) b.buy(o.dayBudget - debit, day.toString().drop(5), k)
                    assertEquals("$name $day", 0, now().overview().remainingToday)
                }
                if (plan.daysLeft == 1) eves += now().overview().plan!!.next!!.purchases
                day = day.plusDays(1)
            }
            eves.zipWithNext().forEach { (a, z) -> assertTrue("$name: $eves", z < a || z == 0L) }
            lives++
        }
        assertEquals(144, lives)
    }

    @Test fun `o mes a mes sai dos proprios lancamentos`() {
        val s = Scenario(java.io.File("../cenarios/7-vive-no-credito.txt").readText())
        val history = Engine(s.last.book, LocalDate.of(2027, 5, 10)).planHistory()
        assertEquals(listOf(1_126_00L, 942_00L, 758_00L, 574_00L, 390_00L), history.map { it.purchases })
        assertEquals(5, ChronoUnit.MONTHS.between(history.first().payday, LocalDate.of(2027, 6, 5)))
    }
}
