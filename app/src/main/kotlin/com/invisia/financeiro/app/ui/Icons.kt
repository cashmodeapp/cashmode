package com.invisia.financeiro.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Ícones de traço, no mesmo peso, desenhados aqui para não carregar a biblioteca inteira. */
object LedgerIcons {

    private fun line(name: String, block: PathBuilder.() -> Unit) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .path(
            stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block,
        ).build()

    val Backspace = line("Backspace") {
        moveTo(8f, 5.5f); lineTo(19f, 5.5f); quadTo(20.5f, 5.5f, 20.5f, 7f); lineTo(20.5f, 17f); quadTo(20.5f, 18.5f, 19f, 18.5f); lineTo(8f, 18.5f)
        lineTo(3f, 12f); close(); moveTo(11f, 9.5f); lineTo(16f, 14.5f); moveTo(16f, 9.5f); lineTo(11f, 14.5f)
    }
    /** O desenho vem de [Glyphs]: traço, traço grosso e cheio. */
    private fun svg(name: String, d: String): ImageVector {
        val (thin, bold, fill) = (d.split('|') + listOf("", "")).take(3)
        return ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            if (thin.isNotEmpty()) addPath(androidx.compose.ui.graphics.vector.addPathNodes(thin), stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            if (bold.isNotEmpty()) addPath(androidx.compose.ui.graphics.vector.addPathNodes(bold), stroke = SolidColor(Color.Black), strokeLineWidth = 3f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            if (fill.isNotEmpty()) addPath(androidx.compose.ui.graphics.vector.addPathNodes(fill), fill = SolidColor(Color.Black))
        }.build()
    }
    val Menu = svg("Menu", Glyphs.MENU); val Home = svg("Home", Glyphs.HOME); val Wallet = svg("Wallet", Glyphs.WALLET); val Repeat = svg("Repeat", Glyphs.REPEAT); val Month = svg("Month", Glyphs.BARS); val Gear = svg("Gear", Glyphs.GEAR)
    val Eye = svg("Eye", Glyphs.EYE); val EyeShut = svg("EyeShut", Glyphs.EYE_SHUT); val Card = svg("Card", Glyphs.CARD); val Gauge = svg("Gauge", Glyphs.GAUGE); val Arrow = svg("Arrow", Glyphs.ARROW); val Tag = svg("Tag", Glyphs.TAG)
    val Lock = svg("Lock", Glyphs.LOCK); val Bell = svg("Bell", Glyphs.BELL); val Clock = svg("Clock", Glyphs.CLOCK); val Save = svg("Save", Glyphs.SAVE); val Bring = svg("Bring", Glyphs.BRING); val Table = svg("Table", Glyphs.TABLE)
    val Box = svg("Box", Glyphs.BOX); val Trash = svg("Trash", Glyphs.TRASH); val Person = svg("Person", Glyphs.PERSON); val Shield = svg("Shield", Glyphs.SHIELD); val Bank = svg("Bank", Glyphs.BANK); val Coin = svg("Coin", Glyphs.COIN)
    val Down = svg("Down", Glyphs.DOWN)
    val Contrast = svg("Contrast", Glyphs.CONTRAST); val Help = svg("Help", Glyphs.HELP); val Info = svg("Info", Glyphs.INFO); val File = svg("File", Glyphs.FILE); val Code = svg("Code", Glyphs.CODE); val Chevron = svg("Chevron", Glyphs.CHEVRON); val Finger = svg("Finger", Glyphs.FINGER)

    val Plus = line("Plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Back = line("Back") { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) }
    val Close = line("Close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val Next = line("Next") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val Previous = line("Previous") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val Today = line("Today") {
        // O C com o ponto da marca, em traço.
        moveTo(16.5f, 6.5f); arcTo(7.5f, 7.5f, 0f, true, false, 16.5f, 17.5f); moveTo(17.5f, 11.5f); lineTo(18f, 12f); lineTo(17.5f, 12.5f); lineTo(17f, 12f); close()
    }
    val Calendar = line("Calendar") {
        moveTo(6f, 5.5f); lineTo(18f, 5.5f); quadTo(20f, 5.5f, 20f, 7.5f); lineTo(20f, 18f); quadTo(20f, 20f, 18f, 20f); lineTo(6f, 20f)
        quadTo(4f, 20f, 4f, 18f); lineTo(4f, 7.5f); quadTo(4f, 5.5f, 6f, 5.5f); close()
        moveTo(4f, 10f); lineTo(20f, 10f); moveTo(8.5f, 3.5f); lineTo(8.5f, 7f); moveTo(15.5f, 3.5f); lineTo(15.5f, 7f)
    }
    val Bars = line("Bars") { moveTo(5f, 19.5f); lineTo(5f, 12f); moveTo(12f, 19.5f); lineTo(12f, 5f); moveTo(19f, 19.5f); lineTo(19f, 9f) }
    val Settings = line("Settings") {
        moveTo(4f, 7f); lineTo(13f, 7f); moveTo(18f, 7f); lineTo(20f, 7f); moveTo(15.5f, 4.5f); lineTo(15.5f, 9.5f)
        moveTo(4f, 17f); lineTo(6f, 17f); moveTo(11f, 17f); lineTo(20f, 17f); moveTo(8.5f, 14.5f); lineTo(8.5f, 19.5f)
    }
    val Search = line("Search") {
        moveTo(10.5f, 4f); quadTo(17f, 4f, 17f, 10.5f); quadTo(17f, 17f, 10.5f, 17f); quadTo(4f, 17f, 4f, 10.5f); quadTo(4f, 4f, 10.5f, 4f); close()
        moveTo(15.5f, 15.5f); lineTo(20f, 20f)
    }
}
