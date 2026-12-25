package com.invisia.financeiro.export

import com.invisia.financeiro.engine.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringWriter
import java.time.LocalDate
import java.time.YearMonth
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dados inventados. */
class SpreadsheetTest {
    private fun d(day: Int, month: Int = 12) = LocalDate.of(2026, month, day)
    private val book = Book(
        accounts = listOf(Account(1, null, "Conta Teste", AccountKind.EVERYDAY, 1_000_00, d(1, 11)), Account(2, null, "Reserva", AccountKind.RESERVE, 0, d(1, 11))),
        cards = listOf(Card(3, null, "Visa Teste", 5_000_00, 27, 5, 1)),
        categories = listOf(Category(4, "Lanche", budget = 50_00), Category(5, "Casa"), Category(6, "Salário", income = true)),
        planned = listOf(
            Planned(7, PlannedKind.EXPENSE, "Internet", 80_00, d(10), Repeat.MONTHLY, accountId = 1, categoryId = 5),
            Planned(8, PlannedKind.EXPENSE, "Luz", 90_00, d(20), Repeat.MONTHLY, accountId = 1, categoryId = 5),
        ),
        entries = listOf(
            Entry(10, EntryKind.EXPENSE, 6_97, d(2), accountId = 1, categoryId = 4, description = "Padaria & <Cia>"),
            Entry(11, EntryKind.EXPENSE, 80_00, d(10), accountId = 1, categoryId = 5, description = "Internet", plannedId = 7, plannedDate = d(10)),
            Entry(12, EntryKind.CARD_PURCHASE, 100_00, d(12), cardId = 3, categoryId = 4, description = "Tênis", installments = 3),
            Entry(13, EntryKind.INCOME, 2_000_00, d(1), accountId = 1, categoryId = 6, description = "=SOMA(A1)"),
            Entry(14, EntryKind.TRANSFER, 300_00, d(3), accountId = 1, toAccountId = 2),
            Entry(15, EntryKind.EXPENSE, 999_00, d(4), accountId = 1, deleted = true),
            Entry(16, EntryKind.CARD_REFUND, 5_00, d(13), cardId = 3, categoryId = 4, description = "Estorno"),
        ),
    )
    private val engine = Engine(book, d(18))

    private fun files(bytes: ByteArray): Map<String, String> = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
    }
    private fun year() = ByteArrayOutputStream().also { Spreadsheet.writeYear(engine, 2026, it) }.toByteArray()

    @Test fun `o ano tem panorama contas e doze meses, tudo xml valido`() {
        val bytes = year(); System.getProperty("planilha.saida")?.let { File(it).writeBytes(bytes) }
        val f = files(bytes)
        assertEquals(14, f.keys.count { it.startsWith("xl/worksheets/sheet") })
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        f.values.forEach { parser.parse(it.byteInputStream()) }
        assertTrue(f.getValue("xl/workbook.xml").contains("Panorama 2026"))
    }

    @Test fun `o mes separa fixos, gastos, cartao, entradas e categorias`() {
        val m = MonthData.of(engine, YearMonth.of(2026, 12))
        assertEquals(listOf("Internet" to true, "Luz" to false), m.fixed.map { it.name to it.paid })
        assertEquals(listOf(6_97L), m.debit.map { it.amount })
        assertEquals(listOf(33_34L to "1/3", -5_00L to ""), m.credit.map { it.amount to it.installment }); assertTrue(m.credit.all { it.statement != null })
        assertEquals(2_000_00, m.incomes.single().amount)
        val lanche = m.categories.single { it.name == "Lanche" }
        assertEquals(35_31, lanche.spent); assertEquals(50_00L, lanche.budget)
        assertEquals(300_00, m.saved); assertEquals(6_97 + 80_00 + 33_34 - 5_00L, m.spent)
    }

    @Test fun `o mes atual lista a fatura aberta que so vence depois, o passado nao`() {
        fun sheet(m: Int) = files(ByteArrayOutputStream().also { Spreadsheet.writeMonth(engine, YearMonth.of(2026, m), it) }.toByteArray()).getValue("xl/worksheets/sheet2.xml")
        assertTrue(sheet(12).contains("28.34")); assertTrue(!sheet(11).contains("28.34"))
    }

    @Test fun `parcela aparece no mes seguinte`() {
        val jan = MonthData.of(engine, YearMonth.of(2027, 1))
        assertEquals("2/3", jan.credit.single().installment)
    }

    @Test fun `csv do mes traz uma linha por movimento e numero limpo`() {
        val out = StringWriter(); Spreadsheet.writeMonthCsv(engine, YearMonth.of(2026, 12), out)
        val lines = out.toString().removePrefix("\uFEFF").trim().split("\r\n")
        assertTrue(lines.any { it.contains("Padaria & <Cia>;Lanche;6,97;") })
        assertTrue(lines.any { it.contains(";-5,00;") }); assertTrue(lines.any { it.contains("'=SOMA(A1)") })
        assertTrue(lines.any { it.startsWith("Transferência;") }); assertTrue(lines.none { it.contains("999,00") })
    }
}
