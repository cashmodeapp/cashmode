@file:Suppress("PackageDirectoryMismatch")

package androidx.compose.material3

import androidx.compose.foundation.layout.Box2
import androidx.compose.foundation.shape.Shape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.invisia.financeiro.app.ui.Glyph
import com.invisia.financeiro.web.El
import com.invisia.financeiro.web.Look

private fun c(name: String) = Color.theme("var(--$name)")

/** As cores moram em app.css, uma vez para o claro e outra para o escuro. */
class ColorScheme {
    val primary = c("primary"); val onPrimary = c("on-primary"); val primaryContainer = c("primary-box"); val onPrimaryContainer = c("on-primary-box"); val secondary = c("secondary")
    val background = c("back"); val onBackground = c("ink"); val onSurface = c("ink"); val onSurfaceVariant = c("ink-soft")
    val surfaceContainerLow = c("sheet"); val surfaceContainerHigh = c("key"); val surfaceContainerHighest = c("chip")
    val outline = c("line"); val outlineVariant = c("line-soft"); val error = c("error"); val onError = c("on-error")
}

/** Um estilo de letra é uma classe do CSS com o mesmo nome. */
class TextStyle(val css: String)
class Typography {
    val displayLarge = TextStyle("displayLarge"); val displayMedium = TextStyle("displayMedium"); val displaySmall = TextStyle("displaySmall")
    val headlineLarge = TextStyle("headlineLarge"); val headlineMedium = TextStyle("headlineMedium"); val headlineSmall = TextStyle("headlineSmall")
    val titleLarge = TextStyle("titleLarge"); val titleMedium = TextStyle("titleMedium"); val titleSmall = TextStyle("titleSmall")
    val bodyLarge = TextStyle("bodyLarge"); val bodyMedium = TextStyle("bodyMedium"); val bodySmall = TextStyle("bodySmall")
    val labelLarge = TextStyle("labelLarge"); val labelMedium = TextStyle("labelMedium")
}
class Shapes { val small = Shape("12px"); val medium = Shape("18px"); val large = Shape("26px"); val extraLarge = Shape("32px") }

object MaterialTheme { val colorScheme = ColorScheme(); val typography = Typography(); val shapes = Shapes() }

@Composable
fun Text(text: String, modifier: Modifier = Modifier, color: Color? = null, style: TextStyle = MaterialTheme.typography.bodyLarge, maxLines: Int = 0, textAlign: TextAlign? = null) = El(
    if (style.css.startsWith("headline") || style.css == "displaySmall") "h2" else "div",
    modifier.look(style.css + if (maxLines > 0) " corta" else "", (color?.let { "color:${it.css};" } ?: "") + (textAlign?.let { "text-align:${it.css};" } ?: "") + if (maxLines > 0) "-webkit-line-clamp:$maxLines;" else "")
        // Valor escondido: o leitor de tela diz que está escondido, em vez de ler três pontos.
        .let { if ("•••" in text && "aria-label" !in it.attrs) it.copy(attrs = it.attrs + ("aria-label" to text.replace("R$ •••", "valor escondido").replace("R$\u00A0•••", "valor escondido").replace("•••", "valor escondido")) + if (text.trim().removePrefix("R$").trim() == "•••") mapOf("role" to "img") else emptyMap()) else it },
    text = text, click = modifier.click, setup = modifier::setup,
)

@Composable
fun Icon(glyph: Glyph, contentDescription: String?, modifier: Modifier = Modifier, tint: Color) = El("span", modifier.look("icone", "color:${tint.css};"), change = { if (it.asDynamic().__icone != glyph.svg) { it.asDynamic().__icone = glyph.svg; it.innerHTML = glyph.svg } })

@Composable
fun Checkbox(checked: Boolean, onChange: (Boolean) -> Unit) =
    El("button", Look("marca" + if (checked) " on" else "", "", mapOf("role" to "checkbox", "aria-checked" to "$checked", "aria-label" to "Marcar", "type" to "button")), click = { onChange(!checked) })
