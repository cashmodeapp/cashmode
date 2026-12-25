package com.invisia.financeiro.export

import com.invisia.financeiro.engine.Cents
import java.time.LocalDate

/** Uma linha do extrato do banco. Positivo entrou, negativo saiu. */
data class StatementLine(val date: LocalDate, val amount: Cents, val text: String)

/** O que deu para ler de um arquivo. Com [error], nada foi lido e a frase diz por quê, em português. [skipped]: linhas que o leitor não entendeu e deixou de fora. */
class StatementFile(val lines: List<StatementLine> = emptyList(), val error: String? = null, val skipped: Int = 0, val format: String = "")

/**
 * Lê o extrato que a pessoa baixou do banco, em OFX ou CSV.
 * O arquivo vem de fora e não é confiável: tem limite de tamanho e de linhas, só aceita data e valor possíveis,
 * nunca lança erro para quem chamou e nunca devolve texto com caractere de controle.
 */
object StatementReader {
    const val MAX_BYTES = 2 * 1024 * 1024
    const val MAX_LINES = 3_000
    /** Colunas lidas de cada linha de um CSV. Extrato de banco tem dez, vinte; o resto de uma linha com milhares só gastaria tempo. */
    const val MAX_COLUMNS = 100
    /** Maior valor de um lançamento: cem milhões de reais. */
    const val MAX_AMOUNT: Cents = 100_000_000_00L
    private const val MAX_TEXT = 80
    private const val TOO_BIG = "O arquivo é grande demais (mais de 2 MB). No banco, baixe um período menor."
    private const val NOT_STATEMENT = "Este arquivo não parece um extrato em OFX ou CSV. Nada foi mudado."
    private const val TOO_MANY = "O extrato tem mais de 3.000 lançamentos. No banco, baixe um período menor."

    fun read(bytes: ByteArray, today: LocalDate): StatementFile = try {
        when {
            bytes.size > MAX_BYTES -> StatementFile(error = TOO_BIG)
            bytes.isEmpty() -> StatementFile(error = "O arquivo está vazio. Nada foi mudado.")
            // Planilha do Excel, PDF, foto, cópia do app: têm byte zero ou começam com a marca deles.
            bytes.take(4096).any { it.toInt() == 0 } || startsWith(bytes, "%PDF") || startsWith(bytes, "PK") -> StatementFile(error = NOT_STATEMENT)
            else -> parse(decode(bytes), today)
        }
    } catch (e: Throwable) {
        StatementFile(error = "Não consegui ler este arquivo. Nada foi mudado.")
    }

    private fun startsWith(bytes: ByteArray, mark: String) = bytes.size >= mark.length && mark.indices.all { bytes[it].toInt() == mark[it].code }

    /** UTF-8 quando o arquivo inteiro é UTF-8 válido; senão, a codificação antiga dos bancos (Latin-1), em que cada byte é uma letra. */
    internal fun decode(bytes: ByteArray): String {
        val start = if (bytes.size >= 3 && bytes[0].toInt() and 0xFF == 0xEF && bytes[1].toInt() and 0xFF == 0xBB && bytes[2].toInt() and 0xFF == 0xBF) 3 else 0
        val out = StringBuilder(bytes.size)
        var i = start
        var valid = true
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            val extra = when { b < 0x80 -> 0; b in 0xC2..0xDF -> 1; b in 0xE0..0xEF -> 2; b in 0xF0..0xF4 -> 3; else -> -1 }
            if (extra < 0 || i + extra >= bytes.size) { valid = false; break }
            var code = when (extra) { 0 -> b; 1 -> b and 0x1F; 2 -> b and 0x0F; else -> b and 0x07 }
            var ok = true
            for (k in 1..extra) { val c = bytes[i + k].toInt() and 0xFF; if (c and 0xC0 != 0x80) { ok = false; break }; code = (code shl 6) or (c and 0x3F) }
            if (!ok) { valid = false; break }
            if (code >= 0x10000) { val v = code - 0x10000; out.append((0xD800 + (v shr 10)).toChar()); out.append((0xDC00 + (v and 0x3FF)).toChar()) } else out.append(code.toChar())
            i += extra + 1
        }
        if (valid) return out.toString()
        val old = StringBuilder(bytes.size)
        for (k in start until bytes.size) old.append((bytes[k].toInt() and 0xFF).toChar())
        return old.toString()
    }

    private fun parse(text: String, today: LocalDate): StatementFile {
        val upper = text.take(20_000).uppercase()
        val ofx = "<OFX" in upper || "<STMTTRN" in upper || "OFXHEADER" in upper
        val raw = if (ofx) ofx(text) else csv(text) ?: return StatementFile(error = NOT_STATEMENT)
        if (raw.size > MAX_LINES) return StatementFile(error = TOO_MANY)
        // Só entra o que é possível: data de verdade, de dez anos para cá e até um ano à frente; valor diferente de zero e abaixo do teto.
        val first = today.minusYears(10)
        val last = today.plusYears(1)
        val good = raw.mapNotNull { (day, value, words) ->
            val date = day?.let { if (ofx) ofxDate(it) else date(it) } ?: return@mapNotNull null
            val amount = value?.let { amount(it, dotIsCents = ofx) } ?: return@mapNotNull null
            if (date < first || date > last || amount == 0L || amount > MAX_AMOUNT || amount < -MAX_AMOUNT) null else StatementLine(date, amount, clean(words))
        }
        if (good.isEmpty()) return StatementFile(error = if (raw.isEmpty()) "Não achei nenhum lançamento neste arquivo. Nada foi mudado." else "Não entendi as datas e os valores deste arquivo. Nada foi mudado.")
        return StatementFile(good.sortedByDescending { it.date }, skipped = raw.size - good.size, format = if (ofx) "OFX" else "CSV")
    }

    /**
     * Sem caractere de controle, sem espaço dobrado, e curto: é texto de fora, e vai parar na tela e na cópia.
     * Também saem as marcas que mudam o sentido da leitura (U+202A a U+202E, U+2066 a U+2069, U+200E, U+200F, U+061C): com elas um nome pode aparecer de trás para a frente.
     */
    fun clean(text: String): String {
        val out = StringBuilder()
        for (c in text) {
            val code = c.code
            val drop = code < 0x20 || code in 0x7F..0x9F || code == 0x2028 || code == 0x2029 || code == 0xFEFF || code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F || code == 0x061C
            out.append(if (drop) ' ' else c)
        }
        return out.toString().replace('\u00a0', ' ').trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ").take(MAX_TEXT).trim()
    }

    private class Raw(val date: String?, val amount: String?, val text: String) { operator fun component1() = date; operator fun component2() = amount; operator fun component3() = text }

    // ------------------------------------------------------------ OFX: etiquetas soltas, uma por linha ou todas na mesma
    private fun ofx(text: String): List<Raw> {
        val list = mutableListOf<Raw>()
        // A procura é no próprio texto, sem diferenciar maiúscula: numa cópia em maiúsculas as posições mudam ("ß" vira "SS") e o corte sai no lugar errado.
        var at = text.indexOf("<STMTTRN>", ignoreCase = true)
        while (at >= 0 && list.size <= MAX_LINES) {
            val next = text.indexOf("<STMTTRN>", at + 9, ignoreCase = true)
            val block = text.substring(at, if (next < 0) text.length else next)
            fun tag(name: String): String? {
                val i = block.indexOf("<$name>", ignoreCase = true)
                if (i < 0) return null
                val from = i + name.length + 2
                var to = from
                while (to < block.length && block[to] != '<' && block[to] != '\n' && block[to] != '\r') to++
                return unescape(block.substring(from, to)).trim().ifEmpty { null }
            }
            var value = tag("TRNAMT")
            // Há banco que manda o débito sem o sinal e diz que é débito no tipo.
            val type = tag("TRNTYPE")?.uppercase()
            if (value != null && !value.trim().startsWith("-") && type in setOf("DEBIT", "PAYMENT", "FEE", "SRVCHG", "ATM", "POS", "CHECK")) value = "-$value"
            list += Raw(tag("DTPOSTED"), value, listOfNotNull(tag("MEMO"), tag("NAME")).distinct().joinToString(" ").ifEmpty { "Sem descrição" })
            at = next
        }
        return list
    }

    private fun unescape(text: String) = text.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")

    // ------------------------------------------------------------ CSV: o separador e as colunas mudam de banco para banco
    private val DATE_WORDS = listOf("data", "date", "dia")
    private val AMOUNT_WORDS = listOf("valor", "amount", "value", "quantia", "montante")
    private val TEXT_WORDS = listOf("descri", "histor", "lancamento", "titulo", "title", "estabelecimento", "memo", "detalhe", "favorecido", "nome")
    private val IN_WORDS = listOf("credito", "entrada")
    private val OUT_WORDS = listOf("debito", "saida")

    private fun plain(text: String) = text.lowercase().map { c -> when (c) { 'á', 'à', 'â', 'ã' -> 'a'; 'é', 'ê' -> 'e'; 'í' -> 'i'; 'ó', 'ô', 'õ' -> 'o'; 'ú', 'ü' -> 'u'; 'ç' -> 'c'; else -> c } }.joinToString("").trim()

    private fun csv(text: String): List<Raw>? {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return null
        if (lines.size > MAX_LINES + 50) return List(MAX_LINES + 1) { Raw(null, null, "") }
        val sample = lines.take(20)
        val separator = listOf(';', '\t', ',', '|').maxByOrNull { s -> sample.sumOf { cells(it, s).size - 1 } } ?: return null
        val rows = lines.map { cells(it, separator) }
        if (rows.none { it.size >= 2 }) return null
        // O cabeçalho é a primeira linha, entre as dez primeiras, que tem nome de coluna de data e de valor.
        val head = rows.take(10).indexOfFirst { r -> val names = r.map(::plain); names.any { n -> DATE_WORDS.any { n.startsWith(it) } } && names.any { n -> (AMOUNT_WORDS + IN_WORDS + OUT_WORDS).any { it in n } } }
        var dateAt = -1; var amountAt = -1; var inAt = -1; var outAt = -1; var textAt = listOf<Int>()
        if (head >= 0) {
            val names = rows[head].map(::plain)
            dateAt = names.indexOfFirst { n -> DATE_WORDS.any { n.startsWith(it) } }
            amountAt = names.indexOfFirst { n -> AMOUNT_WORDS.any { it in n } }
            inAt = names.indexOfFirst { n -> IN_WORDS.any { it in n } && AMOUNT_WORDS.none { it in n } }
            outAt = names.indexOfFirst { n -> OUT_WORDS.any { it in n } && AMOUNT_WORDS.none { it in n } }
            textAt = names.indices.filter { i -> TEXT_WORDS.any { it in names[i] } && i != dateAt && i != amountAt }
        } else {
            // Sem cabeçalho: a coluna que mais parece data, a última que mais parece valor, e o texto mais comprido.
            val body = rows.take(50)
            val width = body.maxOf { it.size }
            fun share(i: Int, test: (String) -> Boolean) = body.count { it.getOrNull(i)?.let(test) == true }
            dateAt = (0 until width).maxByOrNull { share(it) { c -> date(c) != null } }?.takeIf { share(it) { c -> date(c) != null } * 2 >= body.size } ?: return null
            amountAt = (0 until width).filter { it != dateAt }.lastOrNull { share(it) { c -> c.any(Char::isDigit) && date(c) == null && amount(c) != null } * 2 >= body.size } ?: return null
            textAt = (0 until width).filter { it != dateAt && it != amountAt }.sortedByDescending { i -> body.sumOf { it.getOrNull(i)?.count(Char::isLetter) ?: 0 } }.take(1)
        }
        if (dateAt < 0 || amountAt < 0 && inAt < 0 && outAt < 0) return null
        return rows.drop(head + 1).filter { it.size > dateAt && it.any(String::isNotBlank) }.mapNotNull { r ->
            val out = if (outAt >= 0) r.getOrNull(outAt)?.let { amount(it) }?.takeIf { it != 0L } else null
            val value = when {
                amountAt >= 0 && r.getOrNull(amountAt).orEmpty().isNotBlank() -> r[amountAt]
                // Entrada e saída em colunas separadas: vale a que não é zero. A saída entra negativa, venha com sinal ou sem.
                out != null -> r[outAt].trim().let { if (out < 0) it else "-$it" }
                inAt >= 0 -> r.getOrNull(inAt)
                else -> null
            }
            val words = textAt.mapNotNull { r.getOrNull(it)?.trim()?.ifEmpty { null } }.distinct().joinToString(" ")
            // "Saldo anterior", "Saldo do dia", "S A L D O": é o banco contando o saldo, não um lançamento.
            if (plain(words).replace(" ", "").startsWith("saldo")) null else Raw(r[dateAt], value, words.ifEmpty { "Sem descrição" })
        }
    }

    /** As células de uma linha, com aspas e aspas dobradas. Para na coluna [MAX_COLUMNS]: o que vem depois não é lido. */
    internal fun cells(line: String, separator: Char): List<String> {
        val out = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == separator && !quoted -> { out += cell.toString().trim(); cell.clear(); if (out.size == MAX_COLUMNS) return out }
                else -> cell.append(c)
            }
            i++
        }
        out += cell.toString().trim()
        return out
    }

    // ------------------------------------------------------------ data e valor
    private fun days(year: Int, month: Int) = when (month) { 2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
    private fun real(year: Int, month: Int, day: Int): LocalDate? = if (year in 1990..2100 && month in 1..12 && day in 1..days(year, month)) LocalDate.of(year, month, day) else null

    private val GROUPS = Regex("^\\d{1,3}([.,]\\d{3})+$")
    private val ISO = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?!\\d)")
    private val BR = Regex("^(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{4}|\\d{2})(?!\\d)")
    private val GLUED = Regex("^(\\d{4})(\\d{2})(\\d{2})(?:\\d{6})?$")

    /** 31/12/2026, 31/12/26, 31-12-2026, 31.12.2026, 2026-12-31 e 20261231, com ou sem hora depois. */
    internal fun date(text: String): LocalDate? {
        val t = text.trim().trim('"')
        ISO.find(t)?.let { m -> return real(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        BR.find(t)?.let { m -> val y = m.groupValues[3].toInt(); return real(if (y < 100) 2000 + y else y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }
        GLUED.find(t)?.let { m -> return real(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        return null
    }

    /** No OFX a data vem colada, com ou sem hora e fuso: 20261231, 20261231120000[-3:BRT]. */
    internal fun ofxDate(text: String): LocalDate? {
        val t = text.trim()
        if (t.length < 8 || !t.take(8).all(Char::isDigit)) return date(t)
        return real(t.substring(0, 4).toInt(), t.substring(4, 6).toInt(), t.substring(6, 8).toInt())
    }

    /** "-1.234,56", "1234.56", "R$ 1.234,56", "(45,00)", "45,00 D", "1,234.56". Nulo quando não é um valor. */
    internal fun amount(text: String, dotIsCents: Boolean = false): Cents? {
        var t = text.trim().trim('"').replace("R$", "").replace("\u00a0", "").replace(" ", "").replace("\u2212", "-")
        if (t.isEmpty() || t.length > 24) return null
        var negative = false
        if (t.startsWith("(") && t.endsWith(")")) { negative = true; t = t.substring(1, t.length - 1) }
        if (t.endsWith("D", ignoreCase = true)) { negative = true; t = t.dropLast(1) } else if (t.endsWith("C", ignoreCase = true)) t = t.dropLast(1)
        if (t.endsWith("-")) { negative = !negative; t = t.dropLast(1) }
        if (t.startsWith("-")) { negative = !negative; t = t.drop(1) } else if (t.startsWith("+")) t = t.drop(1)
        if (t.isEmpty() || !t.all { it.isDigit() || it == ',' || it == '.' } || t.none(Char::isDigit)) return null
        val comma = t.lastIndexOf(','); val dot = t.lastIndexOf('.')
        // Com os dois, o último é o dos centavos. Com um só: vírgula é centavo; ponto é centavo, a não ser que separe grupos de três (1.234).
        val decimal = when {
            comma >= 0 && dot >= 0 -> maxOf(comma, dot)
            comma >= 0 -> if (t.count { it == ',' } == 1 && t.length - comma - 1 <= 2) comma else -1
            dot >= 0 -> if (t.count { it == '.' } == 1 && (dotIsCents || t.length - dot - 1 != 3)) dot else -1
            else -> -1
        }
        // Antes dos centavos, ou só algarismos, ou grupos de três: "1,2,3,4" não é valor.
        val before = if (decimal >= 0) t.substring(0, decimal) else t
        if (!before.all(Char::isDigit) && !GROUPS.matches(before)) return null
        val whole = before.filter(Char::isDigit)
        val cents = if (decimal >= 0) t.substring(decimal + 1).filter(Char::isDigit) else ""
        if (whole.length > 12 || cents.length > 6) return null
        val value = (whole.ifEmpty { "0" }).toLong() * 100 + cents.padEnd(2, '0').take(2).toLong()
        return if (negative) -value else value
    }
}
