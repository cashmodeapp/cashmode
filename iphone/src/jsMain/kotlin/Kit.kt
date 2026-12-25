package com.invisia.financeiro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.Step
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.web.El
import com.invisia.financeiro.web.Look
import com.invisia.financeiro.web.calm
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement

/* As peças das telas, com os mesmos nomes e parâmetros do Kit.kt do Android. A aparência está em site/app.css. */

internal object Math { fun abs(n: Long) = kotlin.math.abs(n) }
internal object System { fun nanoTime() = (kotlin.js.Date.now() * 1_000_000).toLong() }

class LedgerColors {
    val money = Color.theme("var(--money)"); val alert = Color.theme("var(--alert)")
}
object Ledger { val colors = LedgerColors() }
internal val INK = Color(0xFF0D0D0D); internal val PAPER = Color(0xFFFFFFFF); internal val YELLOW = Color(0xFFFFC400)

object Motion {
    val Rise = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val Glide = androidx.compose.animation.core.CubicBezierEasing(0.4f, 0.08f, 0.15f, 1f)
}
@Composable fun motionOn() = !calm

val GUTTER = 20.dp
@Composable fun VSpace(height: Dp) = El("i", Look("vao", "height:${height.value}px"))
@Composable fun HSpace(width: Dp) = El("i", Look("vao", "width:${width.value}px"))

/** Valor em reais que encolhe para caber: um número cortado é um número errado. */
@Composable
fun Money(cents: Cents, style: TextStyle, modifier: Modifier = Modifier, color: Color = Ledger.colors.money, prefix: String = "", shown: Boolean = false) {
    // Escondido, todo valor é igual: sem sinal e sem cor que conte se ele é bom ou ruim. [shown]: o que a pessoa está digitando aparece.
    val blind = Eye.shut && !shown
    val look = modifier.look("${style.css} cabe", "color:${(if (blind) Ledger.colors.money else color).css}").let { if (blind && "aria-label" !in it.attrs) it.copy(attrs = it.attrs + mapOf("role" to "img", "aria-label" to HIDDEN)) else it }
    El("div", look, text = (if (shown) prefix + typedMoney(cents) else if (blind) money(cents) else prefix + money(cents)).glued(), click = modifier.click, setup = modifier::setup, change = { el -> modifier.change(el); fit(el) })
}

/** A largura só vale com a letra certa: se o corte largo ainda está chegando do aparelho, mede de novo quando ele chegar. */
internal fun fit(el: HTMLElement) {
    measure(el)
    val fonts = kotlinx.browser.document.asDynamic().fonts
    window.requestAnimationFrame { if (fonts?.status == "loading") fonts.ready.then { measure(el) } }
}

private fun measure(el: HTMLElement) {
    window.requestAnimationFrame {
        el.style.fontSize = ""
        val room = el.clientWidth; val need = el.scrollWidth
        if (room in 1 until need) el.style.fontSize = "${window.getComputedStyle(el).fontSize.removeSuffix("px").toDouble() * room / need * 0.98}px"
    }
}

@Composable
fun Block(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(18.dp), alert: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().paint().add(Step.Cls(if (alert) "bloco alerta" else "bloco")).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(padding), content = content)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) = Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
    El("h3", Modifier.weight(1f).look("titleMedium"), text = text)
    action?.let { TextAction(it, onClick = onAction) }
}

@Composable
fun Line(title: String, modifier: Modifier = Modifier, subtitle: String? = null, leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null) =
    Row(modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.heightIn(min = 56.dp).padding(vertical = 8.dp).add(Step.Cls("linha")), verticalAlignment = Alignment.CenterVertically) {
        leading?.let { it(); HSpace(12.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            subtitle?.let { Text(it.glued(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing?.let { HSpace(10.dp); it() }
    }

/** O nome de um grupo de linhas, com uma explicação curta embaixo se precisar. */
@Composable
fun GroupLabel(text: String, note: String? = null) = El("div", Look("rotulo")) {
    El("h3", Look("titleSmall"), text = text)
    note?.let { Text(it.glued(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Cartão de linhas [Go], com um fio entre uma e outra. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().add(Step.Cls("grupo bloco")), content = content)

/** Linha que leva a outro lugar: quadrado com duas letras ou ícone, nome, valor e a seta. */
@Composable
fun Go(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, tile: String? = null, icon: Glyph? = null, value: String? = null,
    chevron: Boolean = true, action: String? = null, onAction: () -> Unit = {}, spoken: String? = null, lead: (@Composable () -> Unit)? = null, onClick: (() -> Unit)?,
) = Line(
    title, modifier.add(Step.Cls("vai")).let { m -> if (spoken != null) m.semantics { contentDescription = listOfNotNull(spoken, subtitle, value?.let { if (MASK in it) HIDDEN else it }).joinToString(", ") } else m }, subtitle,
    leading = lead ?: if (tile != null) ({ BankTile(tile, 42.dp, 2, plain = true) }) else if (icon != null) ({ Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface) }) else null,
    onClick = onClick,
) {
    value?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1) }
    if (action != null) TextAction(action, onClick = onAction)
    else if (chevron && onClick != null) Icon(LedgerIcons.Chevron, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A inicial da pessoa num círculo aceso: é o rosto do perfil. */
@Composable fun Avatar(letter: String) = El("span", Look("avatar titleMedium"), text = letter)

/** A bolinha de escolher um entre vários. Quem lê por voz ouve pela linha, não por ela. */
@Composable fun Radio(on: Boolean) = El("span", Look("bolinha" + if (on) " on" else ""))

/** O cartão do alto de Contas: um valor grande com o ponto aceso e, embaixo, o que pesa e o que está guardado. Largura cheia sempre: a que acompanha o número dá pista do valor com o olho fechado. */
@Composable
fun Summary(label: String, value: Cents?, missing: String = "", parts: List<Pair<String, String>> = emptyList()) = El("div", Look("resumo bloco fw")) {
    El("small", Look("bodyMedium"), text = label)
    if (value == null) El("div", Look("displaySmall"), text = missing) else Money(value, MaterialTheme.typography.displayMedium)
    if (parts.isNotEmpty()) El("div", Look("partes")) { parts.forEach { (name, text) -> El("span") { El("small", Look("bodySmall"), text = name); Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1) } } }
}

/** O alto de uma tela de dentro: "‹ Voltar" na altura do menu e, embaixo, o nome da tela. */
@Composable
internal fun TopBar(title: String, onBack: () -> Unit, eye: Boolean = true, trailing: @Composable () -> Unit = {}) = El("header", Look("topo fw")) {
    BackLink(onBack)
    El("div", Look("titulo")) { El("h1", Look("headlineLarge"), text = title); trailing(); if (eye) EyeButton() }
}
@Composable internal fun BackLink(onBack: () -> Unit) = El("button", Look("volta titleMedium", "", BUTTON), text = "‹ Voltar", click = onBack)

@Composable fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))

/** Inicial em quadrado neutro. Sem a cor nem a marca de ninguém. Com [letters] 2, para listas em que muitas começam igual. [done]: já é da pessoa. */
@Composable
fun BankTile(name: String, size: Dp = 40.dp, letters: Int = 1, done: Boolean = false, plain: Boolean = false) = El("span", Look("azulejo inicial" + (if (letters > 1) " duas" else "") + (if (plain) " lisa" else "") + if (done) " feita" else "", "width:${size.value}px;height:${size.value}px", mapOf("aria-hidden" to "true")), text = if (done) "✓" else initials(name, letters))

@Composable
fun Tag(text: String, container: Color = MaterialTheme.colorScheme.surfaceContainerHighest, content: Color = MaterialTheme.colorScheme.onSurfaceVariant) = El("span", Look("selo labelMedium", "background:${container.css};color:${content.css}"), text = text)

// -------------------------------------------------------------------- botões

private var lastPress = -1000.0

/** O segundo toque de um toque duplo não grava de novo nem acerta o botão que subiu para o lugar. */
private fun once(run: () -> Unit) {
    val now = window.performance.now()
    if (now - lastPress < 450) return
    lastPress = now
    run()
}

private val BUTTON = mapOf("type" to "button")
@Composable
internal fun Press(text: String, modifier: Modifier, classes: String, style: String = "", attrs: Map<String, String> = BUTTON, onClick: () -> Unit) =
    El("button", modifier.paint().look(classes, style).let { it.copy(attrs = it.attrs + attrs) }, text = text, click = onClick, setup = modifier::setup)

@Composable fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Press(text, modifier.fillMaxWidth(), "botao forte titleSmall") { once(onClick) }
@Composable fun SoftButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Press(text, modifier, "botao suave titleSmall") { once(onClick) }
@Composable
internal fun ButtonShape(text: String, container: Color, content: Color, modifier: Modifier, height: Dp, onClick: () -> Unit) = Press(text, modifier, "botao titleSmall", "background:${container.css};color:${content.css};min-height:${height.value}px;") { once(onClick) }
@Composable fun TextAction(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) = Press(text, modifier, "toque labelLarge", "color:${color.css};", onClick = onClick)

/** O desenho vem de [Glyphs]: traço; depois de "|", traço grosso; depois de outro "|", cheio. */
class Glyph(path: String) {
    private val parts = (path.split('|') + listOf("", "")).take(3)
    internal val svg = "<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\">" +
        (if (parts[0].isNotEmpty()) "<path d=\"${parts[0]}\"/>" else "") + (if (parts[1].isNotEmpty()) "<path stroke-width=\"3\" d=\"${parts[1]}\"/>" else "") + (if (parts[2].isNotEmpty()) "<path fill=\"currentColor\" stroke=\"none\" d=\"${parts[2]}\"/>" else "") + "</svg>"
}
object LedgerIcons {
    val Menu = Glyph(Glyphs.MENU); val Home = Glyph(Glyphs.HOME); val Wallet = Glyph(Glyphs.WALLET); val Repeat = Glyph(Glyphs.REPEAT); val Month = Glyph(Glyphs.BARS); val Gear = Glyph(Glyphs.GEAR)
    val Eye = Glyph(Glyphs.EYE); val EyeShut = Glyph(Glyphs.EYE_SHUT); val Card = Glyph(Glyphs.CARD); val Gauge = Glyph(Glyphs.GAUGE); val Arrow = Glyph(Glyphs.ARROW); val Tag = Glyph(Glyphs.TAG)
    val Lock = Glyph(Glyphs.LOCK); val Bell = Glyph(Glyphs.BELL); val Clock = Glyph(Glyphs.CLOCK); val Save = Glyph(Glyphs.SAVE); val Bring = Glyph(Glyphs.BRING); val Table = Glyph(Glyphs.TABLE)
    val Box = Glyph(Glyphs.BOX); val Trash = Glyph(Glyphs.TRASH); val Person = Glyph(Glyphs.PERSON); val Shield = Glyph(Glyphs.SHIELD); val Bank = Glyph(Glyphs.BANK); val Coin = Glyph(Glyphs.COIN)
    val Down = Glyph(Glyphs.DOWN)
    val Contrast = Glyph(Glyphs.CONTRAST); val Help = Glyph(Glyphs.HELP); val Info = Glyph(Glyphs.INFO); val File = Glyph(Glyphs.FILE); val Code = Glyph(Glyphs.CODE); val Chevron = Glyph(Glyphs.CHEVRON); val Finger = Glyph(Glyphs.FINGER)
    val Backspace = Glyph("M8 5.5H19Q20.5 5.5 20.5 7V17Q20.5 18.5 19 18.5H8L3 12ZM11 9.5L16 14.5M16 9.5L11 14.5")
    val Plus = Glyph("M12 5V19M5 12H19")
    val Back = Glyph("M19 12H5M11 6L5 12L11 18")
    val Close = Glyph("M6 6L18 18M18 6L6 18")
    val Next = Glyph("M9 5L16 12L9 19")
    val Previous = Glyph("M15 5L8 12L15 19")
    val Today = Glyph("M16.5 6.5A7.5 7.5 0 1 0 16.5 17.5M17.5 11.5L18 12L17.5 12.5L17 12Z")
    val Calendar = Glyph("M6 5.5H18Q20 5.5 20 7.5V18Q20 20 18 20H6Q4 20 4 18V7.5Q4 5.5 6 5.5ZM4 10H20M8.5 3.5V7M15.5 3.5V7")
    val Bars = Glyph("M5 19.5V12M12 19.5V5M19 19.5V9")
    val Settings = Glyph("M4 7H13M18 7H20M15.5 4.5V9.5M4 17H6M11 17H20M8.5 14.5V19.5")
}

@Composable
fun IconAction(icon: Glyph, label: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onBackground, onClick: () -> Unit) =
    El("button", modifier.paint().look("so-icone", "color:${tint.css};").let { it.copy(attrs = mapOf("type" to "button", "aria-label" to label)) }, click = onClick, change = { if (it.asDynamic().__icone != icon.svg) { it.asDynamic().__icone = icon.svg; it.innerHTML = icon.svg } })

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Press(text, modifier, "ficha labelLarge" + if (selected) " on" else "", attrs = mapOf("type" to "button", "aria-pressed" to "$selected"), onClick = onClick)

/** O iPhone não passa a letra do aparelho para a página: aqui ela tem um tamanho só. */
internal fun bigLetters() = false
/** No iPhone, quem aperta o Lançar na tela baixa é o app.css. */
@Composable internal fun snug() = false
@Composable internal fun pinsAnswers() = false

/** Tela estreita demais para duas colunas de nomes compridos (iPhone SE antigo). */
@Composable
internal fun narrow() = kotlinx.browser.window.innerWidth < 340

/** Uma resposta em grade: tocar já responde. [faint]: ainda falta algo antes, e tocar diz o quê. */
@Composable
fun Tile(text: String, modifier: Modifier = Modifier, selected: Boolean = false, faint: Boolean = false, bright: Boolean = false, onClick: () -> Unit) =
    Press(text, modifier, "peca " + (if (text.split(' ').any { it.length > 12 }) "labelMedium" else "labelLarge") + (if (selected) " on" else if (bright) " viva" else "") + if (faint && !bright) " fraca" else "", attrs = BUTTON + if (selected) mapOf("aria-pressed" to "true") else emptyMap()) { once(onClick) }

/** Abas de texto, com um traço embaixo da escolhida. */
@Composable
fun <T> Tabs(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) =
    El("div", modifier.look("guias").let { it.copy(attrs = it.attrs + ("role" to "tablist")) }) {
        options.forEach { (value, label) -> Press(label, Modifier, "titleMedium" + if (value == selected) " on" else "", attrs = mapOf("type" to "button", "role" to "tab", "aria-selected" to "${value == selected}")) { onSelect(value) } }
    }

/** Uma resposta já dada, escrita como ligação: tocar troca. [label] diz, para quem ouve, que resposta é. */
@Composable
fun Pick(label: String, value: String, modifier: Modifier = Modifier, strong: Boolean = true, onClick: () -> Unit) =
    El("button", modifier.look("escolha titleSmall" + if (strong) " firme" else "").let { it.copy(attrs = BUTTON + ("aria-label" to "$label, $value")) }, click = onClick) {
        El("span", text = value.glued()); Icon(LedgerIcons.Down, null, Modifier.size(16.dp), tint = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }

/** Uma escolha já feita, com o nome dela em cima. Tocar troca. [on]: é nela que o teclado escreve. */
@Composable
fun Slot(label: String, value: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) =
    El("button", modifier.paint().look("vaga" + if (on) " on" else "").let { it.copy(attrs = BUTTON + ("aria-label" to "$label, $value")) }, click = onClick) { El("span", Look("labelMedium"), text = label); El("span", Look("titleSmall"), text = value.glued()) }

/** Respostas lado a lado, cada uma com a sua parte da largura. Aqui a letra tem um tamanho só, e elas sempre cabem. */
@Composable
internal fun SlotRow(vararg slots: Pair<Float, @Composable (Modifier) -> Unit>) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { slots.forEach { (share, slot) -> slot(Modifier.weight(share)) } }

/** Fileira que rola de lado, até a borda do painel. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(modifier.add(Step.Cls("fw fileira")), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val at = options.indexOfFirst { it.first == selected }
    El("div", modifier.fillMaxWidth().paint().look("abas", "--n:${options.size};--i:${at.coerceAtLeast(0)};").let { it.copy(attrs = it.attrs + ("role" to "tablist")) }) {
        if (at >= 0) El("i", Look("marcador"))
        options.forEachIndexed { i, (value, label) -> Press(label, Modifier, "labelLarge" + if (i == at) " on" else "", attrs = mapOf("type" to "button", "role" to "tab", "aria-selected" to "${i == at}")) { onSelect(value) } }
    }
}

@Composable
fun SwitchLine(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Line(title, Modifier.add(Step.Attr("role", "switch"), Step.Attr("aria-checked", "$checked")), subtitle = subtitle, onClick = { onChange(!checked) }) { El("span", Look("chave" + if (checked) " on" else "")) }

// -------------------------------------------------------------------- campos

/** Campo de texto. [typed] devolve o que deve ficar escrito depois de cada tecla. */
@Composable
private fun Input(value: String, label: String, modifier: Modifier, number: Boolean, money: Boolean, error: String?, hint: String?, typed: (String) -> String) {
    El("label", modifier.paint().look("campo" + (if (error != null) " erro" else "") + if (money) " reais" else ""), setup = modifier::setup, change = modifier::change) {
        El(
            "input", Look("", "", buildMap {
                put("placeholder", if (money) "R$ 0,00" else " "); put("autocomplete", "off"); put("enterkeyhint", "done"); put("inputmode", if (number) "numeric" else "text"); put("autocapitalize", "sentences")
                if (error != null) put("aria-invalid", "true")
            }),
            setup = { el ->
                val input = el.unsafeCast<HTMLInputElement>()
                el.addEventListener("input", { val next = el.asDynamic().__typed.unsafeCast<(String) -> String>()(input.value); if (input.value != next) input.value = next; if (number) window.setTimeout({ runCatching { input.setSelectionRange(input.value.length, input.value.length) } }, 0) })
                el.addEventListener("keydown", { e -> if (e.asDynamic().key == "Enter") el.blur() })
            },
            change = { el -> el.asDynamic().__typed = typed; val input = el.unsafeCast<HTMLInputElement>(); if (input.value != value) input.value = value },
        )
        El("span", Look("nome"), text = label)
        (error ?: hint)?.let { El("small", text = it) }
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, number: Boolean = false, error: String? = null, hint: String? = null) =
    Input(value, label, modifier.let { m -> if (m.steps.none { it is Step.Css }) m.fillMaxWidth() else m }, number, false, error, hint) { t -> t.take(60).also(onChange).let { if (number) it.filter(Char::isDigit) else it } }

/** Digita-se como no painel, os centavos primeiro. */
@Composable
fun MoneyField(cents: Cents?, onChange: (Cents?) -> Unit, label: String, modifier: Modifier = Modifier, signed: Boolean = false, error: String? = null, hint: String? = null) =
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        // Com o olho fechado, o que já estava guardado continua escondido; o que a pessoa digita agora aparece.
        var touched by remember { mutableStateOf(cents == null || cents == 0L) }
        val text = cents?.let { if (touched) typedMoney(it) else money(it) }.orEmpty()
        var negative by remember { mutableStateOf((cents ?: 0) < 0) }
        // Valor que já veio preenchido: o primeiro número troca, não emenda.
        var replace by remember { mutableStateOf(cents != null && cents != 0L) }
        Input(text, label, Modifier.weight(1f), number = true, money = true, error, hint) { typed ->
            var digits = typed.filter(Char::isDigit).take(12)
            if (replace && typed != text) { val before = text.filter(Char::isDigit); if (digits.length > before.length && digits.startsWith(before)) digits = digits.removePrefix(before); replace = false }
            val next = if (digits.isEmpty()) null else digits.toLong().let { if (signed && negative) -it else it }
            touched = true; onChange(next)
            next?.let(::typedMoney).orEmpty()
        }
        if (signed) {
            HSpace(8.dp)
            Press(if (negative) "−" else "+", Modifier, "botao suave sinal", attrs = mapOf("type" to "button", "aria-label" to if (negative) "Valor negativo. Trocar o sinal" else "Valor positivo. Trocar o sinal")) { negative = !negative; cents?.let { onChange(-it) } }
        }
    }

@Composable fun ErrorText(text: String?) = text?.let { El("div", Look("falha labelLarge", "", mapOf("role" to "alert")), text = it) } ?: Unit
@Composable fun Hint(text: String, modifier: Modifier = Modifier) = Text(text.glued(), modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Empty(text: String, action: String? = null, onAction: () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    action?.let { SoftButton(it, onClick = onAction) }
}

// -------------------------------------------------------------------- teclado

@Composable
fun Keypad(onKey: (String) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) = El("div", modifier.fillMaxWidth().look("teclado")) {
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "00", "0", "⌫").forEach { key ->
        val erase = key == "⌫"
        El(
            "button", Look("tecla headlineSmall" + if (erase) " apaga" else "", "", mapOf("type" to "button", "aria-label" to if (erase) "Apagar" else key)), text = if (erase) null else key,
            setup = { el ->
                if (erase) el.innerHTML = LedgerIcons.Backspace.svg
                val o = el.asDynamic()
                var timer = 0
                // Segurar o apagar limpa tudo; o toque comum que vem depois não conta.
                el.addEventListener("pointerdown", { o.__long = false; if (erase) timer = window.setTimeout({ o.__long = true; o.__clear() }, 450) })
                listOf("pointerup", "pointerleave", "pointercancel").forEach { el.addEventListener(it, { window.clearTimeout(timer) }) }
                el.addEventListener("click", { if (o.__long != true) o.__key() })
            },
            change = { it.asDynamic().__key = { onKey(key) }; it.asDynamic().__clear = onClear },
        )
    }
}

private fun Modifier.replay(name: String, trigger: Any, frames: () -> dynamic, ms: Int) = if (calm) this else add(Step.Change { el ->
    val before = el.asDynamic()[name]
    el.asDynamic()[name] = trigger
    if (before != null && before != trigger) el.asDynamic().animate(frames(), ms)
})

/** Treme quando [trigger] muda para dizer "falta algo aqui". */
@Composable fun Modifier.shake(trigger: Int): Modifier = replay("__treme", trigger, { js("[{transform:'translateX(0)'},{transform:'translateX(-9px)'},{transform:'translateX(8px)'},{transform:'translateX(-5px)'},{transform:'none'}]") }, 320)
/** O valor dá um passo à frente a cada tecla. */
@Composable fun Modifier.pop(value: Cents): Modifier = replay("__salta", value.toString(), { js("[{transform:'scale(1.04)'},{transform:'none'}]") }, 180)
/** Uma linha que chega na sua vez: sobe 8 px e aparece. O lugar dela já existe, e nada pula. */
@Composable fun Modifier.emerge(visible: Boolean): Modifier = add(Step.Css((if (calm) "" else "transition:opacity .24s linear,transform .24s var(--rise);") + if (visible) "" else "opacity:0;transform:translateY(8px)"))
/** O número que estava no meio da tela inicial sobe para o visor. */
@Composable fun Modifier.lands(play: Boolean = true): Modifier = if (play) add(Step.Cls("pousa")) else this
internal fun Modifier.bleed(side: Dp) = add(Step.Css("margin:0 -${side.value}px;max-width:none"))

// -------------------------------------------------------------------- gráficos

@Composable
fun Meter(fraction: Float, over: Boolean, modifier: Modifier = Modifier) = if (Eye.shut) El("div", modifier.paint().look("barra cega").let { it.copy(attrs = it.attrs + ("aria-hidden" to "true")) }) else El("div", modifier.paint().look("barra" + if (over) " passou" else "").let { it.copy(attrs = it.attrs + ("aria-hidden" to "true")) }) { El("i", Look("", "width:${fraction.coerceIn(0f, 1f) * 100}%")) }

/** Gasto somado dia a dia, com o mês anterior apagado ao fundo. */
@Composable
fun SpendLineChart(current: List<Cents>, previous: List<Cents>, days: Int, modifier: Modifier = Modifier) {
    if (Eye.shut) return
    val top = maxOf(current.maxOrNull() ?: 0, previous.maxOrNull() ?: 0, 1).toDouble()
    fun x(i: Int) = 320.0 * i / (days - 1).coerceAtLeast(1)
    fun y(v: Cents) = 8 + 116 * (1 - v / top * 0.94)
    fun path(values: List<Cents>) = values.mapIndexed { i, v -> "${if (i == 0) "M" else "L"}${x(i)} ${y(v)}" }.joinToString("")
    val svg = buildString {
        append("<svg viewBox=\"0 0 320 128\" preserveAspectRatio=\"none\">")
        append("<path class=\"chao\" d=\"M0 124H320\"/>")
        if (previous.size > 1) append("<path class=\"antes\" d=\"${path(previous)}\"/>")
        if (current.size > 1) append("<path class=\"area\" d=\"${path(current)}L${x(current.size - 1)} 124L0 124Z\"/><path class=\"agora\" d=\"${path(current)}\"/>")
        append("</svg>")
        if (current.isNotEmpty()) append("<b style=\"left:${x(current.size - 1) / 3.2}%;top:${y(current.last()) / 1.28}%\"></b>")
    }
    El("div", modifier.look("grafico").let { it.copy(attrs = mapOf("aria-hidden" to "true")) }, change = { if (it.asDynamic().__svg != svg) { it.asDynamic().__svg = svg; it.innerHTML = svg } })
}

@Composable
fun BorderedRow(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(modifier.paint().add(Step.Cls("fw borda")).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically, content = content)
