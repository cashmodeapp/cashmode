package com.invisia.financeiro.export

import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvWriterTest {

    private fun line(vararg cells: String?): String =
        StringWriter().also { CsvWriter(it).row(cells.toList()) }.toString()

    @Test fun `comeca com BOM e termina com CRLF`() = assertEquals("\uFEFFa;b\r\n", line("a", "b"))

    @Test fun `nulo vira celula vazia`() = assertEquals("\uFEFFa;;c\r\n", line("a", null, "c"))

    @Test fun `protege separador, aspas e quebra de linha`() =
        assertEquals("\uFEFF\"a;b\";\"diz \"\"oi\"\"\";\"1\n2\"\r\n", line("a;b", "diz \"oi\"", "1\n2"))

    @Test fun `neutraliza formula`() = assertEquals("\uFEFF'=1+1;'-R$ 10,00\r\n", line("=1+1", "-R$ 10,00"))

    @Test fun `numero negativo continua numero`() = assertEquals("\uFEFF-5,00;-12\r\n", line("-5,00", "-12"))

    @Test fun `mantem acento e emoji`() = assertEquals("\uFEFFcafé ☕\r\n", line("café ☕"))
}
