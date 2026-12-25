package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.app.ui.money
import com.invisia.financeiro.app.ui.plainMoney
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** O olho fechado não deixa passar valor, nem por sinal, nem por tamanho, nem por frase. */
class OlhoTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val book = Book(
        accounts = listOf(Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, today.minusDays(20))),
        categories = listOf(Category(1, "Mercado", ""), Category(2, "Salário", "", income = true)),
        entries = listOf(Entry(1, EntryKind.EXPENSE, 58_90, today, 1, categoryId = 1, description = "Mercado"), Entry(2, EntryKind.INCOME, 250_00, today.minusDays(1), 1, categoryId = 2, description = "Bico")),
        planned = listOf(Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, LocalDate.of(2027, 1, 5), Repeat.MONTHLY, accountId = 1), Planned(2, PlannedKind.EXPENSE, "Aluguel", 900_00, LocalDate.of(2027, 1, 10), Repeat.MONTHLY, accountId = 1)),
        settings = Settings(organize = true),
    )
    private val engine = Engine(book, today)
    private val digits = Regex("\\d,\\d\\d")

    @After fun abre() { Eye.shut = false }

    @Test fun todo_valor_vira_a_mesma_marca() {
        Eye.shut = true
        assertEquals(money(1), money(-9_999_999_99)); assertEquals(plainMoney(5), plainMoney(123_456_78))
        assertFalse(digits.containsMatchIn(money(12_34)))
        Eye.shut = false
        assertEquals("R$ 12,34", money(12_34)); assertEquals("−R$ 12,34", money(-12_34))
    }

    @Test fun o_aviso_de_falta_perde_o_valor_quando_o_olho_fecha_depois() {
        // O aviso é calculado com o olho aberto e fica guardado enquanto a pessoa preenche.
        val lack = lackOf(engine, Entry(0, EntryKind.EXPENSE, 9_000_00, today, 1, categoryId = 1))!!
        assertTrue(lack.text, digits.containsMatchIn(lack.text))
        Eye.shut = true
        assertFalse(lack.text, digits.containsMatchIn(lack.text)); assertTrue(lack.text, MASK in lack.text)
    }

    @Test fun o_que_a_pessoa_digita_aparece() { Eye.shut = true; assertEquals("R$ 12,34", typedMoney(12_34)) }

    @Test fun a_linha_nao_mostra_valor_nem_sinal() {
        val o = engine.overview(); val abertas = LinePages(engine, o).rows.mapNotNull { it.money }
        assertTrue(abertas.any { it.startsWith("+ ") } && abertas.any { it.startsWith("− ") })
        Eye.shut = true
        val rows = LinePages(engine, o).rows.mapNotNull { it.money }
        assertTrue(rows.isNotEmpty()); assertEquals(setOf(MASK), rows.toSet())
    }

    @Test fun a_inicial_escondida_e_uma_so() {
        Eye.shut = true
        val h = HiddenHead
        assertTrue(h.hidden); assertEquals(Light.OFF, h.light)
        listOf(h.big, h.label, h.phrase, h.spoken).forEach { assertFalse(it, digits.containsMatchIn(it)) }
    }

    @Test fun frase_pronta_com_valor_sai_inteira() {
        assertEquals("Salvo. Hoje ainda dá R$ 33,00.", hush("Salvo. Hoje ainda dá R$ 33,00."))
        Eye.shut = true
        assertEquals("Salvo. O valor do dia foi atualizado.", hush("Salvo. Hoje ainda dá R$ 33,00."))
        assertEquals("Salvo. O valor do dia foi atualizado.", hush("Salvo. Passou R$ 1.234,56 do valor de hoje. Do salário de 5/jan, R$ 300,00 já ficam em compras."))
        assertEquals("Cópia salva.", hush("Cópia salva."))
        assertFalse(digits.containsMatchIn(hush("Netflix salva: R$ 44,90, todo mês. A de hoje cai na fatura de 3/jan.")))
    }

    @Test fun avisos_e_manchete_nao_tem_numero_de_dinheiro() {
        Eye.shut = true
        val o = engine.overview()
        val h = headlineOf(engine, o)
        listOf(h.big, h.label, h.phrase, h.spoken).forEach { assertFalse(it, digits.containsMatchIn(it)) }
        warningsOf(engine, o, emptyMap(), Actions.None, Nav()).forEach { assertFalse(it.text, digits.containsMatchIn(it.text)) }
    }
}
