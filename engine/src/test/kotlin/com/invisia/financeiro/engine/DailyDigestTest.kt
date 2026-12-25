package com.invisia.financeiro.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyDigestTest {
    private val b = BookBuilder()

    @Test fun `conta o dia e o numero de amanha`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c); b.spend(4_00, "12-18", c)
        val m = b.at("12-18").dailyDigest()!!
        assertEquals("Amanhã você pode gastar R$ 10,46", m.title)
        assertEquals("Hoje foram R$ 4,00, dentro dos R$ 10,00 do dia.", m.text)
    }

    @Test fun `passou do dia`() {
        val c = b.account(140_00); b.plan(PlannedKind.INCOME, 1_00, "2027-01-01", c); b.spend(75_00, "12-18", c)
        assertEquals("Hoje foram R$ 75,00, R$ 65,00 acima do dia.", b.at("12-18").dailyDigest()!!.text)
    }

    @Test fun `dia sem gasto lembra de anotar`() {
        b.account(140_00)
        assertEquals("Nada anotado hoje. Gastou algo? Toque para lançar.", b.at("12-18").dailyDigest()!!.text)
    }

    @Test fun `falta de dinheiro vem antes de tudo`() {
        val c = b.account(100_00); b.plan(PlannedKind.EXPENSE, 180_00, "12-22", c); b.plan(PlannedKind.INCOME, 900_00, "2027-01-01", c)
        val m = b.at("12-18").dailyDigest()!!
        assertTrue(m.title, m.title == "Falta dinheiro a partir de 22/dez: R$ 80,00")
    }

    @Test fun `sem conta nao ha resumo`() = assertEquals(null, b.at("12-18").dailyDigest())
}
