package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.app.ui.money
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Casos de uso que já deram errado, com os números em que erraram, no que a tela decide: perguntas, frases e somas. */
class RodadaSeisTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val jan = { d: Int -> LocalDate.of(2027, 1, d) }
    private val cats = listOf(Category(1, "Mercado", "", budget = 800_00), Category(2, "Salário", "", income = true), Category(3, "Casa", ""), Category(4, "Outra renda", "", income = true))
    private val base = Book(
        accounts = listOf(Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, today)),
        cards = listOf(Card(1, null, "Nubank", 0, 26, 3, 1)),
        categories = cats,
        planned = listOf(
            Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, jan(5), Repeat.MONTHLY, accountId = 1, categoryId = 2),
            Planned(2, PlannedKind.EXPENSE, "Aluguel", 900_00, jan(10), Repeat.MONTHLY, accountId = 1, categoryId = 3),
        ),
        settings = Settings(level = true),
    )
    private fun engine(book: Book = base) = Engine(book, today)

    // ------------------------------------------------------------ conta fixa paga antes do dia
    @Test fun aluguel_pago_antes_vira_pergunta_e_fecha_com_os_numeros_certos() {
        val e = engine()
        val typed = Entry(0, EntryKind.EXPENSE, 900_00, today, 1, description = "aluguel", categoryId = 3)
        val q = e.question(typed)
        assertTrue(q is Question.IsPlanned)
        val yes = e.with(e.answer(typed, q!!, true)).overview().tomorrow
        val no = e.with(e.answer(typed, q, false)).overview().tomorrow
        assertEquals(129_54, yes); assertEquals(109_09, no)
        // "Paguei", em Contas fixas, dá o mesmo que responder sim.
        val paid = e.with(listOf(e.realize(e.bills().first { it.first.id == 2L }.second))).overview().tomorrow
        assertEquals(yes, paid)
    }

    @Test fun a_pergunta_usa_o_nome_e_a_data_sem_errar_o_artigo() {
        assertEquals("É o aluguel de 10/jan?", named("Aluguel", "10/jan", ""))
        assertEquals("É a luz de 10/jan?", named("Luz", "10/jan", ""))
        assertEquals("É Netflix, de 28/dez?", named("Netflix", "28/dez", ""))
        assertEquals("É o salário de 5/jan que adiantou?", named("Salário", "5/jan", " que adiantou"))
        assertEquals("É Bico do sábado, de 5/jan, que adiantou?", named("Bico do sábado", "5/jan", " que adiantou"))
    }

    // ------------------------------------------------------------ salário que adiantou
    @Test fun salario_adiantado_explica_por_que_o_valor_do_dia_mudou() {
        val e = engine()
        val typed = Entry(0, EntryKind.INCOME, 3_200_00, today, 1, categoryId = 2)
        val q = e.question(typed)
        assertTrue("o motor reconhece a renda até 45 dias antes", q is Question.IsPlanned)
        val linked = e.answer(typed, q!!, true)
        val words = savedWords(e, linked.map(e::prepare))
        assertTrue(words, Regex("Agora o dinheiro precisa durar até \\d+/\\w{3}\\.").containsMatchIn(words))
        val other = savedWords(e, e.answer(typed, q, false).map(e::prepare))
        assertFalse(other, other.contains("precisa durar"))
    }

    // ------------------------------------------------------------ a conta do dia fecha com compra em 10x
    @Test fun a_conta_do_dia_fecha_com_1200_em_10x() {
        val buy = Entry(1, EntryKind.CARD_PURCHASE, 1_200_00, today, null, cardId = 1, installments = 10, categoryId = 1)
        for (organize in listOf(false, true)) {
            val o = engine(base.copy(entries = listOf(buy), settings = Settings(level = true, organize = organize))).overview()
            val tape = o.tape()
            // Cada linha leva o visor ao total que ela mesma diz; a soma das linhas antes da divisão é o que se divide.
            var sum = 0L
            tape.steps.filter { it.kind == TapeKind.FREE || it.kind == TapeKind.LINE }.forEach { sum += it.amount; assertEquals("visor depois de ${it.kind}", sum, it.total) }
            tape.steps.filter { it.kind == TapeKind.FREE }.forEach { assertEquals("as partes do livre", it.amount, it.parts.sumOf { p -> p.amount }) }
            val divide = tape.steps.firstOrNull { it.kind == TapeKind.DIVIDE }
            if (divide != null) assertEquals("soma = valor do dia x dias + centavos que sobram", sum, o.dayBudget * tape.days + tape.leftover)
            assertEquals(o.dayBudget, tape.steps.first { it.kind == TapeKind.DAY }.amount)
            tape.steps.firstOrNull { it.kind == TapeKind.LEFT }?.let { assertEquals(o.dayBudget - o.weighedToday, it.amount); assertEquals(o.remainingToday, it.amount) }
            println("N2 organize=$organize: dia ${money(o.dayBudget)} em ${tape.days} dias; pesou hoje ${money(o.weighedToday)}; sobra ${money(o.remainingToday)}; linhas " + tape.steps.joinToString { "${it.kind} ${it.amount}" })
            // A linha mostra uma parcela de 120,00 e diz quanto o dia perdeu de verdade.
            val row = LinePages(engine(base.copy(entries = listOf(buy), settings = Settings(level = true, organize = organize))), o).rows.first { it.title == "Mercado" }
            assertTrue(row.meta, row.meta.orEmpty().replace('\u00a0', ' ').endsWith("1 de 10 · hoje conta R$ 240,00"))
            println("N2 organize=$organize: " + engine(base.copy(settings = Settings(level = true, organize = organize))).savedMessage(listOf(buy.copy(id = 0))))
        }
    }

    // ------------------------------------------------------------ gasto de antes do saldo informado
    @Test fun gasto_de_antes_do_saldo_diz_que_ja_estava_nele() {
        // Antes do dia do saldo: o motor nem pergunta, o saldo não muda, e a faixa diz por quê.
        val first = engine()
        val before = Entry(0, EntryKind.EXPENSE, 40_00, today.minusDays(2), 1, categoryId = 1)
        assertNull(first.question(before))
        assertEquals(first.balance(1), first.with(listOf(before)).balance(1))
        assertEquals(first.overview().dayBudget, first.with(listOf(before)).overview().dayBudget)
        assertTrue(savedWords(first, listOf(before)).contains("Já estava no saldo que você informou."))
        assertFalse(savedWords(first, listOf(before.copy(date = today))).contains("Já estava"))
        // Saldo conferido depois da data: o motor pergunta, e o sim entra com o acerto.
        val e = engine(base.copy(accounts = base.accounts.map { it.copy(openedOn = today.minusDays(10), checkedOn = today) }))
        val old = before
        val q = e.question(old)
        assertTrue(q is Question.AlreadyInBalance)
        val inside = e.answer(old, q!!, true)
        assertEquals("o saldo informado não muda", e.balance(1), e.with(inside).balance(1))
        assertTrue(savedWords(e, inside.map(e::prepare)).contains("Já estava no saldo que você informou."))
        assertFalse(savedWords(e, e.answer(old, q, false).map(e::prepare)).contains("Já estava"))
    }

    // ------------------------------------------------------------ limite que avisa
    @Test fun passar_do_limite_da_categoria_avisa_na_hora() {
        val e = engine(base.copy(entries = listOf(Entry(1, EntryKind.EXPENSE, 790_00, today, 1, categoryId = 1))))
        val under = listOf(e.prepare(Entry(0, EntryKind.EXPENSE, 5_00, today, 1, categoryId = 1)))
        assertNull(limitWords(e.with(under), under.first()))
        val over = listOf(e.prepare(Entry(0, EntryKind.EXPENSE, 22_00, today, 1, categoryId = 1)))
        assertEquals("Mercado passou R$ 12,00 do limite de R$ 800,00 no mês.", limitWords(e.with(over), over.first())?.replace('\u00a0', ' '))
        assertTrue(savedWords(e, over).replace('\u00a0', ' ').endsWith("Mercado passou R$ 12,00 do limite de R$ 800,00 no mês."))
        assertNull("sem limite, sem aviso", limitWords(e.with(over), over.first().copy(categoryId = 3)))
    }

    // ------------------------------------------------------------ a linha mostra a categoria de quem escreveu uma descrição
    @Test fun a_linha_mostra_a_categoria_quando_ha_descricao() {
        val e = engine(base.copy(entries = listOf(Entry(1, EntryKind.EXPENSE, 18_00, today, 1, categoryId = 1, description = "feira"), Entry(2, EntryKind.EXPENSE, 9_00, today, 1, categoryId = 1))))
        val rows = LinePages(e, e.overview()).rows
        assertTrue(rows.first { it.title == "feira" }.meta.orEmpty().startsWith("Mercado"))
        assertFalse(rows.first { it.title == "Mercado" }.meta.orEmpty().contains("Mercado"))
    }

    // ------------------------------------------------------------ Renda
    @Test fun a_renda_principal_e_o_salario_e_sem_renda_a_tela_sabe() {
        assertEquals("Salário", base.incomes.mainIncome()?.name)
        val two = base.copy(planned = base.planned + Planned(3, PlannedKind.INCOME, "Pensão", 5_000_00, jan(12), Repeat.MONTHLY, accountId = 1))
        assertEquals("quem se chama salário vem antes da maior", "Salário", two.incomes.mainIncome()?.name)
        assertEquals("Pensão", two.copy(planned = two.planned.filter { it.id != 1L }).incomes.mainIncome()?.name)
        assertNull(base.copy(planned = emptyList()).incomes.mainIncome())
        assertNotNull(engine().bills().firstOrNull { it.first.name == "Aluguel" })
    }
}
