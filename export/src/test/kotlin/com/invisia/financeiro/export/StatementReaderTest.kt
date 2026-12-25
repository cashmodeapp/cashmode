package com.invisia.financeiro.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** O extrato vem de fora: o leitor tem de entender os bancos, recusar o resto com uma frase e nunca derrubar o app. */
class StatementReaderTest {
    private val today = LocalDate.of(2026, 12, 24)
    private fun read(text: String, latin: Boolean = false) = StatementReader.read(if (latin) text.toByteArray(Charsets.ISO_8859_1) else text.toByteArray(Charsets.UTF_8), today)

    private val ofx = """
        OFXHEADER:100
        DATA:OFXSGML
        ENCODING:USASCII
        CHARSET:1252
        <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><CURDEF>BRL
        <BANKTRANLIST>
        <STMTTRN>
        <TRNTYPE>DEBIT
        <DTPOSTED>20261219100000[-03:BRT]
        <TRNAMT>-184.50
        <FITID>202612190001
        <MEMO>Supermercado Bom Preço
        </STMTTRN>
        <STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20261218<TRNAMT>80.00<FITID>2<MEMO>Pix recebido, Carla</STMTTRN>
        <STMTTRN><TRNTYPE>DEBIT</TRNTYPE><DTPOSTED>20261218</DTPOSTED><TRNAMT>-37,90</TRNAMT><NAME>Farmácia Central</NAME><MEMO>Compra &amp; débito</MEMO></STMTTRN>
        </BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
    """.trimIndent()

    @Test fun `ofx com etiqueta solta, fechada e tudo na mesma linha`() {
        val file = read(ofx)
        assertNull(file.error); assertEquals("OFX", file.format); assertEquals(3, file.lines.size)
        assertEquals(StatementLine(LocalDate.of(2026, 12, 19), -18450, "Supermercado Bom Preço"), file.lines[0])
        assertEquals(listOf(8000L, -3790L), file.lines.drop(1).map { it.amount })
        assertEquals("Compra & débito Farmácia Central", file.lines[2].text)
    }

    @Test fun `codificação antiga dos bancos (Latin-1) não vira letra estranha`() {
        val file = read(ofx, latin = true)
        assertEquals("Supermercado Bom Preço", file.lines[0].text)
        val csv = read("Data;Histórico;Valor\n22/12/2026;Pão de Açúcar;-45,10\n", latin = true)
        assertEquals("Pão de Açúcar", csv.lines.single().text); assertEquals(-4510L, csv.lines.single().amount)
        // UTF-8 com a marca no começo, como o Excel salva.
        val marked = StatementReader.read(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Data,Valor,Descrição\n2026-12-22,-12.34,Café ☕ já\n".toByteArray(), today)
        assertEquals("Café ☕ já", marked.lines.single().text)
    }

    @Test fun `ofx com débito sem sinal e ponto que é sempre centavo`() {
        val file = read("<OFX><STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261220<TRNAMT>1.234<MEMO>a</STMTTRN><STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20261220<TRNAMT>1234.5<MEMO>b</STMTTRN></OFX>")
        assertEquals(listOf(-123L, 123450L), file.lines.map { it.amount })
    }

    @Test fun `vírgula e ponto decimal, milhar, parênteses, D e C, R$`() {
        fun a(text: String) = StatementReader.amount(text)
        assertEquals(-123456L, a("-1.234,56")); assertEquals(123456L, a("1234.56")); assertEquals(123456L, a("R$ 1.234,56")); assertEquals(123456L, a("1,234.56"))
        assertEquals(-4500L, a("(45,00)")); assertEquals(-4500L, a("45,00 D")); assertEquals(4500L, a("45,00 C")); assertEquals(-4500L, a("45,00-")); assertEquals(-4500L, a("\u221245,00"))
        assertEquals(123400L, a("1.234")); assertEquals(1250L, a("12.5")); assertEquals(1250L, a("12,5")); assertEquals(100000000L, a("1.000.000")); assertEquals(5L, a("0,05")); assertEquals(700L, a("+7"))
        listOf("", "abc", "12a", "--", "1e9", "0x10", "9".repeat(30), "1,2,3,4", "NaN", "Infinity", "=1+1").forEach { assertNull(it, a(it)) }
    }

    @Test fun `datas possíveis, e só elas`() {
        fun d(text: String) = StatementReader.date(text)
        val day = LocalDate.of(2026, 12, 5)
        listOf("05/12/2026", "5/12/26", "05-12-2026", "05.12.2026", "2026-12-05", "2026-12-05T10:00:00", "05/12/2026 10:33", "20261205", "20261205120000").forEach { assertEquals(it, day, d(it)) }
        listOf("31/02/2026", "00/00/0000", "32/01/2026", "05/13/2026", "2026-02-30", "99999999", "hoje", "", "05/12", "12345678901", "05/12/20261").forEach { assertNull(it, d(it)) }
        assertEquals(LocalDate.of(2024, 2, 29), d("29/02/2024")); assertNull(d("29/02/2026"))
        assertEquals(day, StatementReader.ofxDate("20261205100000[-03:BRT]")); assertNull(StatementReader.ofxDate("20261305"))
    }

    @Test fun `csv de vários bancos - cabeçalho, linhas antes dele, entrada e saída separadas, sem cabeçalho`() {
        // vírgula, data ISO, ponto decimal
        val nu = read("Data,Valor,Identificador,Descrição\n22/12/2026,-45.10,abc-1,Compra no débito - Padaria\n21/12/2026,1500.00,abc-2,Transferência recebida\n")
        assertEquals(listOf(-4510L, 150000L), nu.lines.map { it.amount }); assertEquals("Compra no débito - Padaria", nu.lines[0].text)
        // ponto e vírgula, linhas de apresentação antes do cabeçalho, coluna de saldo que não é valor
        val inter = read(" Extrato Conta Corrente \nConta ;123\nPeríodo ;01/12/2026 a 22/12/2026\n\nData Lançamento;Histórico;Descrição;Valor;Saldo\n22/12/2026;Pix enviado;Maria;-1.250,00;3.400,00\n20/12/2026;Pix recebido;João;80,00;4.650,00\n")
        assertEquals(listOf(-125000L, 8000L), inter.lines.map { it.amount }); assertEquals("Pix enviado Maria", inter.lines[0].text)
        // entrada e saída em colunas separadas, com zero na que não vale; aspas com o separador dentro
        val c6 = read("Data Lançamento,Data Contábil,Título,Descrição,Entrada(R$),Saída(R$),Saldo do Dia(R$)\n22/12/2026,22/12/2026,\"Mercado, feira\",Débito,\"0,00\",\"184,50\",\"900,00\"\n21/12/2026,21/12/2026,Pix,\"de \"\"Lia\"\"\",\"80,00\",\"0,00\",\"1.084,50\"\n")
        assertEquals(listOf(-18450L, 8000L), c6.lines.map { it.amount }); assertEquals("Mercado, feira Débito", c6.lines[0].text); assertEquals("Pix de \"Lia\"", c6.lines[1].text)
        // linhas de saldo do próprio banco ficam de fora, sem contar como erro
        val bb = read("\"Data\",\"Dependencia Origem\",\"Histórico\",\"Data do Balancete\",\"Número do documento\",\"Valor\",\n\"00/00/0000\",\"\",\"Saldo Anterior\",\"\",\"0\",\"1000.00\",\n\"22/12/2026\",\"0000-0\",\"Pagto conta luz\",\"\",\"123\",\"-150.25\",\n\"22/12/2026\",\"\",\"S A L D O\",\"\",\"0\",\"849.75\",\n")
        assertEquals(listOf(-15025L), bb.lines.map { it.amount }); assertEquals(0, bb.skipped)
        // sem cabeçalho: acha a data, o valor e o texto pelo jeito das colunas
        val bare = read("22/12/2026;PIX TRANSF MARIA;-50,00\n21/12/2026;SALARIO;3.200,00\n20/12/2026;TARIFA;-12,90\n")
        assertEquals(listOf(-5000L, 320000L, -1290L), bare.lines.map { it.amount }); assertEquals("SALARIO", bare.lines[1].text); assertEquals("CSV", bare.format)
        // separado por tabulação
        val tab = read("Data\tDescrição\tValor\n22/12/2026\tCafé\t-7,50\n")
        assertEquals(-750L, tab.lines.single().amount)
    }

    @Test fun `linha estragada fica de fora e é contada, o resto entra`() {
        val file = read("Data;Descrição;Valor\n22/12/2026;Certo;-10,00\n31/02/2026;Dia que não existe;-10,00\n22/12/2026;Sem valor;abc\n22/12/2026;Zero;0,00\n22/12/1999;Velho demais;-10,00\n22/12/2031;Longe demais;-10,00\n22/12/2026;Grande demais;-999.999.999.999,00\n;;\n21/12/2026;Certo também;5,00\n")
        assertNull(file.error); assertEquals(listOf("Certo", "Certo também"), file.lines.map { it.text }); assertEquals(6, file.skipped)
    }

    @Test fun `arquivo que não é extrato é recusado com frase, sem erro`() {
        val refused = listOf(
            ByteArray(0), "   \n\n".toByteArray(), "só um texto qualquer, sem nada".toByteArray(), "{\"contas\":[]}".toByteArray(), "%PDF-1.7 ...".toByteArray(), "PK\u0003\u0004planilha".toByteArray(),
            byteArrayOf(0x53, 0x51, 0x4C, 0x69, 0x74, 0x65, 0x20, 0x66, 0x6F, 0x72, 0x6D, 0x61, 0x74, 0x20, 0x33, 0x00), ByteArray(5000) { (it * 31).toByte() },
            "<OFX><STMTTRN><DTPOSTED>xx<TRNAMT>yy</OFX>".toByteArray(), "<OFX></OFX>".toByteArray(), "Data;Valor\n".toByteArray(), "a;b;c\n1;2;3\n".toByteArray(), "<html><body>Sessão expirada</body></html>".toByteArray(),
            "\"\"\"\"\"\";;;;\n".repeat(50).toByteArray(), "<STMTTRN>".repeat(10).toByteArray(), ",".repeat(100_000).toByteArray(),
        )
        refused.forEachIndexed { i, bytes ->
            val file = StatementReader.read(bytes, today)
            assertNotNull("caso $i devia ser recusado", file.error); assertTrue(file.lines.isEmpty()); assertTrue("caso $i: ${file.error}", file.error!!.endsWith(".") && file.error!!.length < 120)
        }
    }

    @Test fun `limite de tamanho e de linhas`() {
        assertTrue(StatementReader.read(ByteArray(StatementReader.MAX_BYTES + 1) { 'a'.code.toByte() }, today).error!!.contains("grande demais"))
        val many = "Data;Descrição;Valor\n" + (1..StatementReader.MAX_LINES + 1).joinToString("\n") { "22/12/2026;Linha $it;-1,00" }
        assertTrue(read(many).error!!.contains("3.000"))
        val edge = "Data;Descrição;Valor\n" + (1..StatementReader.MAX_LINES).joinToString("\n") { "22/12/2026;Linha $it;-1,00" }
        assertEquals(StatementReader.MAX_LINES, read(edge).lines.size)
        val ofxMany = "<OFX>" + "<STMTTRN><DTPOSTED>20261222<TRNAMT>-1.00<MEMO>x</STMTTRN>".repeat(StatementReader.MAX_LINES + 5) + "</OFX>"
        assertTrue(read(ofxMany).error!!.contains("3.000"))
        // Uma linha só, enorme, sem quebra: não trava nem estoura.
        val start = System.nanoTime()
        assertNotNull(StatementReader.read(ByteArray(StatementReader.MAX_BYTES) { ';'.code.toByte() }, today).error)
        assertNotNull(StatementReader.read(("<STMTTRN><MEMO>" + "x".repeat(1_900_000)).toByteArray(), today).error)
        assertNotNull(StatementReader.read(("\"" + "a;".repeat(900_000)).toByteArray(), today))
        assertTrue("demorou ${(System.nanoTime() - start) / 1_000_000} ms", System.nanoTime() - start < 5_000_000_000)
    }

    @Test fun `texto de fora chega limpo e curto`() {
        val file = read("Data;Descrição;Valor\n22/12/2026;  Loja\u0007 \u202Edo   Zé\u0009fim ${"x".repeat(300)};-10,00\n22/12/2026;;-5,00\n")
        val text = file.lines[0].text
        assertTrue(text.length <= 80); assertTrue(text.none { it.code < 0x20 || it.code in 0x7F..0x9F }); assertTrue(text.startsWith("Loja")); assertTrue("  " !in text)
        assertEquals("Sem descrição", file.lines[1].text)
        assertEquals("a b", StatementReader.clean("\u0000a\r\n\tb\u2028"))
        // Byte zero no meio é arquivo que não é texto: recusado inteiro.
        assertNotNull(read("Data;Descrição;Valor\n22/12/2026;Loja\u0000;-10,00\n").error)
    }

    @Test fun `letra que cresce em maiúscula não desloca as etiquetas do ofx`() {
        // "ß" vira "SS" em maiúscula: procurar na cópia em maiúsculas e cortar no original lia +50,00 no lugar de -50,00.
        val one = read("<OFX><STMTTRN><DTPOSTED>20261220<MEMO>Straße<TRNAMT>-50.00</STMTTRN></OFX>")
        assertEquals(listOf(-50_00L), one.lines.map { it.amount }); assertEquals("Straße", one.lines.single().text)
        // Com a letra na primeira linha, as cinco seguintes eram perdidas.
        val six = read("<OFX>" + (1..6).joinToString("") { "<STMTTRN><DTPOSTED>202612${10 + it}<TRNAMT>-${it}0.00<MEMO>${if (it == 1) "Straße ßß" else "Loja $it"}</STMTTRN>" } + "</OFX>")
        assertEquals(6, six.lines.size); assertEquals(0, six.skipped)
        assertEquals((1..6).map { -it * 10_00L }.toSet(), six.lines.map { it.amount }.toSet())
        // Etiqueta em minúscula continua valendo.
        assertEquals(listOf(-7_00L), read("<ofx><stmttrn><dtposted>20261220<trnamt>-7.00<memo>ﬁm</stmttrn></ofx>").lines.map { it.amount })
    }

    @Test fun `caractere que inverte a leitura não chega à tela`() {
        val marks = (0x202A..0x202E).map { it.toChar() } + (0x2066..0x2069).map { it.toChar() } + listOf('\u200E', '\u200F', '\u061C')
        val dirty = "Loja" + marks.joinToString("") + "\u202Efdp.exe"
        val text = StatementReader.clean(dirty)
        assertTrue(text, text.none { it in marks }); assertEquals("Loja fdp.exe", text)
        assertEquals("Mercado", read("Data;Valor;Descrição\n20/12/2026;-10,00;Mer\u202Ecado\n").lines.single().text.replace(" ", ""))
    }

    @Test fun `csv com colunas demais lê só as cem primeiras, e rápido`() {
        // 1 MB com 200 mil colunas "memo": antes levava segundos, na linha da tela.
        val head = "Data;Valor;" + List(200_000) { "memo" }.joinToString(";")
        val body = (1..2_990).joinToString("\n") { "20/12/2026;-${it},00;Loja $it" + ";x".repeat(40) }
        val start = System.nanoTime()
        val file = read(head + "\n" + body + "\n")
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(2_990, file.lines.size); assertTrue("levou $ms ms", ms < 1_500)
        assertEquals(StatementReader.MAX_COLUMNS, StatementReader.cells(List(500) { "a" }.joinToString(";"), ';').size)
        // Coluna de valor além da centésima não existe para o leitor: o arquivo é recusado com frase, sem erro.
        val far = read("Data;" + List(120) { "x" }.joinToString(";") + ";Valor\n20/12/2026;" + List(120) { "x" }.joinToString(";") + ";-10,00\n")
        assertTrue(far.error != null && far.lines.isEmpty())
    }

    @Test fun `lixo aleatório nunca derruba o leitor`() {
        val random = java.util.Random(7)
        val seeds = listOf(ofx, "Data;Histórico;Valor\n22/12/2026;Pão;-45,10\n21/12/2026;Pix;80,00\n", "22/12/2026,\"a,b\",-1.00\n")
        repeat(4000) { n ->
            val base = seeds[n % seeds.size].toByteArray(Charsets.ISO_8859_1)
            val bytes = when (n % 4) {
                0 -> ByteArray(random.nextInt(400)) { random.nextInt(256).toByte() }
                1 -> base.copyOf(random.nextInt(base.size + 1))
                2 -> base.clone().also { b -> repeat(1 + random.nextInt(8)) { b[random.nextInt(b.size)] = random.nextInt(256).toByte() } }
                else -> base + ByteArray(random.nextInt(60)) { random.nextInt(256).toByte() } + base
            }
            val file = StatementReader.read(bytes, today)
            assertTrue((file.error == null) != file.lines.isEmpty())
            file.lines.forEach { l -> assertTrue(l.amount != 0L && l.amount in -StatementReader.MAX_AMOUNT..StatementReader.MAX_AMOUNT); assertTrue(l.date >= today.minusYears(10) && l.date <= today.plusYears(1)); assertTrue(l.text.length <= 80) }
        }
    }
}
