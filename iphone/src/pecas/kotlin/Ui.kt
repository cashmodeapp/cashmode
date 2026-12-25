@file:Suppress("PackageDirectoryMismatch", "UNUSED_PARAMETER")

package androidx.compose.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.invisia.financeiro.web.Look
import org.w3c.dom.HTMLElement

/** Um passo da lista de modificadores. A ordem importa: espaço antes do fundo é margem, depois é recheio. */
internal sealed interface Step {
    class Pad(val l: Float, val t: Float, val r: Float, val b: Float) : Step
    class Css(val text: String, val paints: Boolean = false) : Step
    /** A altura da hora e da bateria, ou da barra de gestos do iPhone. */
    class Safe(val top: Boolean) : Step
    class Cls(val name: String) : Step
    class Attr(val name: String, val value: String) : Step
    class Click(val run: () -> Unit) : Step
    class Setup(val run: (HTMLElement) -> Unit) : Step
    class Change(val run: (HTMLElement) -> Unit) : Step
}

open class Modifier internal constructor(internal val steps: List<Step>) {
    internal fun add(vararg s: Step) = Modifier(steps + s)
    /** Daqui para dentro a peça tem cor própria: o espaço pedido antes fica do lado de fora dela. */
    internal fun paint() = add(Step.Css("", true))
    fun then(other: Modifier) = Modifier(steps + other.steps)
    internal val click get() = steps.filterIsInstance<Step.Click>().lastOrNull()?.run
    internal fun setup(el: HTMLElement) = steps.forEach { if (it is Step.Setup) it.run(el) }
    internal val changes get() = steps.filterIsInstance<Step.Change>()
    internal fun change(el: HTMLElement) = changes.forEach { it.run(el) }

    internal fun look(classes: String = "", style: String = ""): Look {
        val outer = FloatArray(4); val inner = FloatArray(4)
        var painted = steps.none { it is Step.Css && it.paints || it is Step.Click }
        val css = StringBuilder(style); if (style.isNotEmpty() && !style.endsWith(';')) css.append(';')
         val cls = StringBuilder(classes); val attrs = mutableMapOf<String, String>()
        steps.forEach { s ->
            when (s) {
                is Step.Pad -> (if (painted) inner else outer).let { it[0] += s.l; it[1] += s.t; it[2] += s.r; it[3] += s.b }
                is Step.Css -> { if (s.text.isNotEmpty()) css.append(s.text).append(';'); if (s.paints) painted = true }
                is Step.Cls -> cls.append(' ').append(s.name)
                is Step.Attr -> attrs[s.name] = s.value
                is Step.Click -> { painted = true; cls.append(" tap"); if ("role" !in attrs) attrs["role"] = "button"; attrs["tabindex"] = "0" }
                else -> Unit
            }
        }
        fun FloatArray.css() = "${this[1]}px ${this[2]}px ${this[3]}px ${this[0]}px"
        val top = steps.any { it is Step.Safe && it.top }; val bottom = steps.any { it is Step.Safe && !it.top }
        if (top || bottom) css.append("padding:calc(${inner[1]}px${if (top) " + var(--alto)" else ""}) ${inner[2]}px calc(${inner[3]}px${if (bottom) " + var(--baixo)" else ""}) ${inner[0]}px;")
        else if (inner.any { it != 0f }) css.append("padding:${inner.css()};")
        if (outer.any { it != 0f }) css.append("margin:${outer.css()};")
        return Look(cls.toString().trim(), css.toString(), attrs)
    }

    companion object : Modifier(emptyList())
}

/** Posição de um filho. [x] e [y] usam os nomes do CSS; nulo não mexe naquele eixo. */
open class Alignment(internal val x: String?, internal val y: String?) {
    class Horizontal(x: String) : Alignment(x, null)
    class Vertical(y: String) : Alignment(null, y)
    companion object {
        val Start = Horizontal("flex-start"); val CenterHorizontally = Horizontal("center"); val End = Horizontal("flex-end")
        val Top = Vertical("flex-start"); val CenterVertically = Vertical("center"); val Bottom = Vertical("flex-end")
        val TopStart = Alignment("start", "start"); val TopEnd = Alignment("end", "start"); val Center = Alignment("center", "center"); val BottomCenter = Alignment("center", "end"); val CenterEnd = Alignment("end", "center")
    }
}
