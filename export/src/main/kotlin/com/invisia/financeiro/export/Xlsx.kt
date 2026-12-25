package com.invisia.financeiro.export

import java.io.OutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Estilos da planilha, na ordem em que aparecem em styles.xml. */
internal enum class Style { NORMAL, TITLE, HEADER, MONEY, DATE, PERCENT, TOTAL, TOTAL_MONEY, MUTED }

internal class Sheet(val name: String) {
    private val rows = sortedMapOf<Int, MutableMap<Int, String>>()
    val widths = sortedMapOf<Int, Int>()

    private fun put(row: Int, col: Int, xml: String) { rows.getOrPut(row) { sortedMapOf() }[col] = xml }

    fun text(row: Int, col: Int, value: String, style: Style = Style.NORMAL) =
        put(row, col, """<c r="${ref(row, col)}" s="${style.ordinal}" t="inlineStr"><is><t xml:space="preserve">${escape(value)}</t></is></c>""")

    fun money(row: Int, col: Int, cents: Long, style: Style = Style.MONEY, formula: String? = null) =
        number(row, col, decimal(cents), style, formula)

    fun date(row: Int, col: Int, value: LocalDate) = number(row, col, ChronoUnit.DAYS.between(EPOCH, value).toString(), Style.DATE, null)

    fun number(row: Int, col: Int, value: String, style: Style, formula: String?) =
        put(row, col, """<c r="${ref(row, col)}" s="${style.ordinal}">${formula?.let { "<f>${escape(it)}</f>" }.orEmpty()}<v>$value</v></c>""")

    fun xml() = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        append("""<sheetViews><sheetView showGridLines="0" workbookViewId="0"/></sheetViews>""")
        if (widths.isNotEmpty()) append(widths.entries.joinToString("", "<cols>", "</cols>") { (c, w) -> """<col min="$c" max="$c" width="$w" customWidth="1"/>""" })
        append("<sheetData>")
        rows.forEach { (r, cells) -> append("""<row r="$r">"""); cells.values.forEach(::append); append("</row>") }
        append("</sheetData></worksheet>")
    }

    companion object {
        private val EPOCH = LocalDate.of(1899, 12, 30)

        fun column(col: Int): String = generateSequence(col) { (it - 1) / 26 }.takeWhile { it > 0 }.map { 'A' + (it - 1) % 26 }.joinToString("").reversed()
        fun ref(row: Int, col: Int) = column(col) + row
        fun decimal(cents: Long) = (if (cents < 0) "-" else "") + Math.abs(cents) / 100 + "." + (Math.abs(cents) % 100).toString().padStart(2, '0')

        fun escape(value: String) = buildString {
            value.forEach {
                when {
                    it == '&' -> append("&amp;"); it == '<' -> append("&lt;"); it == '>' -> append("&gt;"); it == '"' -> append("&quot;")
                    it < ' ' && it != '\n' && it != '\t' -> Unit // proibido em XML
                    else -> append(it)
                }
            }
        }
    }
}

/** O mínimo de um .xlsx, sem biblioteca: são arquivos XML dentro de um zip. */
internal fun writeXlsx(sheets: List<Sheet>, out: OutputStream) {
    val head = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val pkg = "http://schemas.openxmlformats.org/package/2006"
    val ids = sheets.indices.map { it + 1 }
    ZipOutputStream(out).apply {
        fun file(name: String, body: String) { putNextEntry(ZipEntry(name)); write(body.toByteArray()); closeEntry() }
        file("[Content_Types].xml", head + """<Types xmlns="$pkg/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            ids.joinToString("") { """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } + "</Types>")
        file("_rels/.rels", head + """<Relationships xmlns="$pkg/relationships"><Relationship Id="rId1" Type="$rel/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        file("xl/workbook.xml", head + """<workbook xmlns="$main" xmlns:r="$rel"><sheets>""" +
            sheets.mapIndexed { i, s -> """<sheet name="${Sheet.escape(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") + """</sheets><calcPr fullCalcOnLoad="1"/></workbook>""")
        file("xl/_rels/workbook.xml.rels", head + """<Relationships xmlns="$pkg/relationships">""" +
            ids.joinToString("") { """<Relationship Id="rId$it" Type="$rel/worksheet" Target="worksheets/sheet$it.xml"/>""" } +
            """<Relationship Id="rId${ids.size + 1}" Type="$rel/styles" Target="styles.xml"/></Relationships>""")
        file("xl/styles.xml", head + STYLES.replace("MAIN", main))
        sheets.forEachIndexed { i, s -> file("xl/worksheets/sheet${i + 1}.xml", s.xml()) }
        finish(); flush()
    }
}

private const val STYLES = """<styleSheet xmlns="MAIN"><numFmts count="2"><numFmt numFmtId="164" formatCode="&quot;R$&quot;\ #,##0.00;[Red]\-&quot;R$&quot;\ #,##0.00"/><numFmt numFmtId="165" formatCode="dd/mm/yyyy"/></numFmts>
<fonts count="5"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="15"/><color rgb="FF0E4A36"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font><font><sz val="11"/><color rgb="FF7A867F"/><name val="Calibri"/></font></fonts>
<fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF0F6B4C"/></patternFill></fill><fill><patternFill patternType="solid"><fgColor rgb="FFE3F3EA"/></patternFill></fill></fills>
<borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs>
<cellXfs count="9"><xf/><xf fontId="1" applyFont="1"/><xf fontId="2" fillId="2" applyFont="1" applyFill="1"/><xf numFmtId="164" applyNumberFormat="1"/><xf numFmtId="165" applyNumberFormat="1"/><xf numFmtId="9" applyNumberFormat="1"/><xf fontId="3" fillId="3" applyFont="1" applyFill="1"/><xf numFmtId="164" fontId="3" fillId="3" applyNumberFormat="1" applyFont="1" applyFill="1"/><xf fontId="4" applyFont="1"/></cellXfs></styleSheet>"""
