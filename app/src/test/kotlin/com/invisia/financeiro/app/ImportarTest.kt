package com.invisia.financeiro.app

import com.invisia.financeiro.app.ui.*
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.export.StatementLine
import com.invisia.financeiro.export.StatementReader
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Importar extrato: o que vem marcado, o que entra, e o saldo que a pessoa informou continua valendo. */
class ImportarTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val dec = { d: Int -> LocalDate.of(2026, 12, d) }
    private val account = Account(1, null, "Nubank", AccountKind.EVERYDAY, 3_400_00, dec(15))
    private val book = Book(
        accounts = listOf(account, Account(2, null, "Santander", AccountKind.EVERYDAY, 500_00, dec(15))),
        cards = listOf(Card(1, null, "Nubank", 0, 26, 3, 1)),
        categories = listOf(Category(1, "Mercado", ""), Category(2, "Salário", "", income = true), Category(3, "Casa", "")),
        planned = listOf(Planned(1, PlannedKind.INCOME, "Salário", 3_200_00, LocalDate.of(2027, 1, 5), Repeat.MONTHLY, accountId = 1, categoryId = 2)),
        entries = listOf(
            Entry(1, EntryKind.EXPENSE, 37_90, dec(18), 1, description = "farmácia", categoryId = 1),
            Entry(2, EntryKind.TRANSFER, 100_00, dec(19), 1, toAccountId = 2),
            Entry(3, EntryKind.EXPENSE, 14_50, dec(16), 2, description = "na outra conta"),
            Entry(4, EntryKind.EXPENSE, 9_00, dec(17), 1, description = "apagado", deleted = true),
        ),
        settings = Settings(level = true),
    )
    private val engine = Engine(book, today)
    private fun line(day: Int, cents: Long, text: String = "x") = StatementLine(dec(day), cents, text)

    @Test fun repetido_vem_desmarcado_e_cada_lancamento_casa_com_uma_linha_so() {
        val rows = importRows(engine, account, listOf(line(18, -37_90, "FARMACIA CENTRAL"), line(18, -37_90, "FARMACIA DE NOVO"), line(19, -100_00, "TED"), line(16, -14_50), line(17, -9_00), line(19, -184_50)))
        // a farmácia casa uma vez; a transferência para a outra conta é a saída de 100; o da outra conta e o apagado não contam
        assertEquals(listOf(true, false, true, false, false, false), rows.map { it.twin })
        assertEquals(listOf(false, true, false, true, true, true), rows.map { it.picked })
        // o acerto "já estava no saldo" de um lançamento trazido não casa com linha nenhuma
        val again = engine.with(importGroups(engine, importRows(engine, account, listOf(line(15, -60_00, "do dia do saldo")))).flatten())
        assertEquals(listOf(true, false), importRows(again, account, listOf(line(15, -60_00), line(15, 60_00))).map { it.twin })
        // visto da outra conta, a mesma transferência é entrada
        assertEquals(listOf(true, true), importRows(engine, book.accounts[1], listOf(line(19, 100_00), line(16, -14_50))).map { it.twin })
    }

    @Test fun vira_gasto_ou_renda_da_conta_escolhida_sem_categoria() {
        val rows = importRows(engine, account, listOf(line(20, -184_50, "Supermercado"), line(20, 80_00, "Pix recebido")))
        assertEquals(listOf(EntryKind.EXPENSE, EntryKind.INCOME), rows.map { it.entry.kind }); assertEquals(listOf(184_50L, 80_00L), rows.map { it.entry.amount })
        assertTrue(rows.all { it.entry.accountId == 1L && it.entry.categoryId == null && it.entry.cardId == null && it.entry.problem() == null })
        assertEquals("Supermercado", rows[0].entry.description)
    }

    @Test fun o_que_o_app_ja_espera_vem_desmarcado_para_nao_contar_duas_vezes() {
        // o salário de 5/jan que caiu antes: o app perguntaria; no extrato, vem desmarcado
        val rows = importRows(engine, account, listOf(line(21, 3_200_00, "SALARIO EMPRESA"), line(21, -20_00, "Lanche")))
        assertEquals(listOf(true, false), rows.map { it.ask }); assertEquals(listOf(false, true), rows.map { it.picked })
    }

    @Test fun so_muda_o_saldo_o_que_veio_depois_do_dia_em_que_ele_foi_informado() {
        val before = engine.balance(1)
        fun after(vararg lines: StatementLine) = engine.with(importGroups(engine, importRows(engine, account, lines.toList())).flatten()).balance(1)
        assertEquals(dec(15), countsAfter(account))
        assertEquals("antes do saldo informado", before, after(line(10, -50_00), line(1, 900_00)))
        assertEquals("no dia do saldo informado", before, after(line(15, -50_00)))
        assertEquals("depois", before - 50_00 + 80_00, after(line(16, -50_00), line(20, 80_00)))
        // conta conferida depois: o que é de antes da conferência, e do dia dela, não mexe
        val checked = account.copy(checkedOn = dec(20))
        val e2 = Engine(book.copy(accounts = listOf(checked, book.accounts[1])), today)
        fun after2(vararg lines: StatementLine) = e2.with(importGroups(e2, importRows(e2, checked, lines.toList())).flatten()).balance(1)
        assertEquals(dec(20), countsAfter(checked))
        assertEquals(e2.balance(1), after2(line(16, -50_00), line(19, -1_00), line(20, -7_00), line(14, -3_00)))
        assertEquals(e2.balance(1) - 50_00, after2(line(21, -50_00)))
        // todo grupo é gravável
        assertTrue(importGroups(e2, importRows(e2, checked, listOf(line(16, -50_00), line(20, -7_00), line(21, -1_00), line(1, 5_00)))).all { g -> g.isNotEmpty() && g.all { it.problem() == null } })
    }

    @Test fun o_de_hoje_pesa_no_dia_e_o_antigo_nao() {
        val day = engine.overview()
        val old = engine.with(importGroups(engine, importRows(engine, account, listOf(line(16, -50_00)))).flatten()).overview()
        assertEquals(day.weighedToday, old.weighedToday)
        val now = engine.with(importGroups(engine, importRows(engine, account, listOf(line(22, -50_00)))).flatten()).overview()
        assertEquals(day.weighedToday + 50_00, now.weighedToday)
    }

    @Test fun tres_mil_linhas_nao_travam() {
        val text = "Data;Descrição;Valor\n" + (1..StatementReader.MAX_LINES).joinToString("\n") { "${1 + it % 22}/12/2026;Compra $it;-${1 + it % 90},${10 + it % 89}" }
        val start = System.nanoTime()
        val file = StatementReader.read(text.toByteArray(), today)
        val rows = importRows(engine, account, file.lines)
        val groups = importGroups(engine, rows.filter { it.picked })
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(StatementReader.MAX_LINES, rows.size); assertFalse(groups.isEmpty())
        println("importar ${rows.size} linhas: $ms ms")
        assertTrue("demorou $ms ms", ms < 8000)
    }

    @Test fun quem_ja_entrou_nao_e_perguntado_de_novo_a_nao_ser_pela_trava() {
        val back = object : Door { override val returning = true }
        val lock = object : Door { override val returning = true; override val hasLock = true; override val canLock = true }
        val locked = object : Door { override val returning = true; override val hasLock = true; override val canLock = true; override val lockOn = true }
        val in6 = mapOf("entrou" to "1")
        assertFalse(meets(in6, back)); assertTrue(meets(in6, lock)); assertFalse(meets(in6, locked)); assertFalse(meets(in6 + ("apresentado" to "1"), lock))
        // quem vem da 0.5.0 sem ter respondido continua sendo perguntado, uma vez
        assertTrue(meets(emptyMap(), back))
    }

    @Test fun boas_vindas_so_para_quem_nunca_abriu() {
        val empty = Book()
        assertTrue(greets(Triage(), emptyMap(), empty)); assertFalse(greets(Triage(), mapOf("entrou" to "1"), empty))
        // quem atualiza com dados, ou parou no meio das perguntas, não vê as boas-vindas
        assertFalse(greets(Triage(), emptyMap(), book)); assertFalse(greets(Triage(), mapOf("passo" to "2"), empty)); assertFalse(greets(Triage(), mapOf("triagem" to "x"), empty)); assertFalse(greets(Triage(Topic.CARDS), emptyMap(), empty))
    }
}
