package com.invisia.financeiro.app.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisia.financeiro.engine.Cents
import java.util.Locale


@Composable fun VSpace(height: Dp) = Spacer(Modifier.height(height))
@Composable fun HSpace(width: Dp) = Spacer(Modifier.width(width))

/** Valor em reais que encolhe para caber: um número cortado é um número errado. */
@Composable
fun Money(
    cents: Cents, style: TextStyle, modifier: Modifier = Modifier, color: Color = Ledger.colors.money, prefix: String = "",
    /** O valor que a pessoa está digitando: aparece mesmo com o olho fechado. */
    shown: Boolean = false,
) = when {
    shown -> FitText(prefix + typedMoney(cents), style, modifier, color)
    // Escondido, todo valor é igual: sem sinal e sem cor que conte se ele é bom ou ruim.
    Eye.shut -> FitText(money(cents), style, modifier.semantics { contentDescription = HIDDEN }, Ledger.colors.money)
    else -> FitText(prefix + money(cents), style, modifier, color)
}

@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val measurer = rememberTextMeasurer()
    // O menor tamanho é o que se lê na tela, já com a letra do celular: contado antes dela, o texto parava grande demais e saía cortado.
    val floor = 12f / maxOf(1f, androidx.compose.ui.platform.LocalDensity.current.fontScale)
    BoxWithConstraints(modifier) {
        val available = constraints.maxWidth
        val fitted = remember(text, style, available, floor) {
            var size = style.fontSize.value
            var current = style
            while (size > floor && measurer.measure(text, current, softWrap = false, maxLines = 1).size.width > available) {
                size *= 0.93f
                current = style.copy(fontSize = size.sp, lineHeight = (size * 1.12f).sp)
            }
            current
        }
        Text(text, style = fitted, color = color, maxLines = 1, softWrap = false)
    }
}

/** Superfície padrão de bloco. */
@Composable
fun Block(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(18.dp), alert: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    val c = Ledger.colors
    Column(
        modifier.fillMaxWidth().riseIn().clip(shape).background(c.card).then(if (alert) Modifier.border(2.dp, c.alert, shape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(padding),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        action?.let { TextAction(it, onClick = onAction) }
    }
}

/** Uma linha de lista: ícone, textos e o valor à direita. Se uma palavra do nome não couber ao lado do valor, ele desce para baixo dela. */
@Composable
fun Line(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Layout(
        listOf(
            { leading?.let { it() } },
            {
                Column {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    subtitle?.let { Text(it.whole(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            { trailing?.let { Row(verticalAlignment = Alignment.CenterVertically) { it() } } },
        ),
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(vertical = 8.dp),
    ) { (lead, words, end), box ->
        val width = box.maxWidth
        val icon = lead.firstOrNull()?.measure(Constraints(maxWidth = width))
        val start = if (icon == null) 0 else icon.width + 12.dp.roundToPx()
        val value = end.firstOrNull()?.measure(Constraints(maxWidth = (width - start).coerceAtLeast(0)))
        val beside = width - start - if (value == null) 0 else value.width + 10.dp.roundToPx()
        val below = value != null && words.single().minIntrinsicWidth(Constraints.Infinity) > beside
        val text = words.single().measure(Constraints.fixedWidth((if (below) width - start else beside).coerceAtLeast(0)))
        val body = if (below) text.height + 2.dp.roundToPx() + value!!.height else maxOf(text.height, value?.height ?: 0)
        val height = maxOf(box.minHeight, icon?.height ?: 0, body)
        layout(width, height) {
            icon?.placeRelative(0, (height - icon.height) / 2)
            text.placeRelative(start, if (below) (height - body) / 2 else (height - text.height) / 2)
            value?.placeRelative(if (below) start else width - value.width, if (below) (height + body) / 2 - value.height else (height - value.height) / 2)
        }
    }
}

/** O nome de um grupo de linhas, com uma explicação curta embaixo se precisar. */
@Composable
fun GroupLabel(text: String, note: String? = null) = Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 0.dp)) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    note?.let { Text(it.whole(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/** Cartão de linhas [Go], com um fio entre uma e outra. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Box(modifier.fillMaxWidth().riseIn().clip(RoundedCornerShape(16.dp)).background(Ledger.colors.card)) {
    // Cada linha traz o fio no alto; o da primeira fica para fora do cartão.
    Column(Modifier.layout { m, c -> val p = m.measure(c); val cut = 1.dp.roundToPx(); layout(p.width, (p.height - cut).coerceAtLeast(0)) { p.place(0, -cut) } }, content = content)
}

/** Linha que leva a outro lugar: quadrado com duas letras ou ícone, nome, valor e a seta. */
@Composable
fun Go(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, tile: String? = null, icon: ImageVector? = null, value: String? = null,
    chevron: Boolean = true, action: String? = null, onAction: () -> Unit = {}, spoken: String? = null, lead: (@Composable () -> Unit)? = null, onClick: (() -> Unit)?,
) = Column(modifier.fillMaxWidth()) {
    Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    Box(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(start = 14.dp, end = if (action != null) 6.dp else 12.dp)) {
        Line(
            title, Modifier.heightIn(min = 60.dp).then(if (spoken != null) Modifier.semantics { contentDescription = listOfNotNull(spoken, subtitle, value?.let { if (MASK in it) HIDDEN else it }).joinToString(", ") } else Modifier), subtitle = subtitle,
            leading = lead ?: if (tile != null) ({ BankTile(tile, 42.dp, 2, plain = true) }) else if (icon != null) ({ Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface) }) else null,
        ) {
            value?.let { Text(it, Modifier.then(if (MASK in it) Modifier.semantics { contentDescription = HIDDEN } else Modifier), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1) }
            if (action != null) TextAction(action, onClick = onAction)
            else if (chevron && onClick != null) Icon(LedgerIcons.Chevron, null, Modifier.padding(start = 4.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A inicial da pessoa num círculo aceso: é o rosto do perfil. */
@Composable
fun Avatar(letter: String) = Box(Modifier.size(42.dp).clip(CircleShape).background(YELLOW), contentAlignment = Alignment.Center) { Text(letter, style = MaterialTheme.typography.titleMedium, color = INK) }

/** A bolinha de escolher um entre vários. Quem lê por voz ouve pela linha, não por ela. */
@Composable
fun Radio(on: Boolean) = Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) YELLOW else Color.Transparent).border(if (on) 6.dp else 2.dp, MaterialTheme.colorScheme.onSurface, CircleShape))

/** O cartão do alto de Contas: um valor grande com o ponto aceso e, embaixo, o que pesa e o que está guardado. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Summary(label: String, value: Cents?, missing: String = "", parts: List<Pair<String, String>> = emptyList()) {
    val dark = Ledger.colors.card != Color(0xFFF3F3F3)
    val back = if (dark) YELLOW else INK
    val ink = if (dark) INK else PAPER
    val soft = if (dark) Color(0xFF3D2F00) else Color(0xFFB2B2B2)
    Column(Modifier.fillMaxWidth().riseIn().clip(RoundedCornerShape(20.dp)).background(back).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = soft)
            Box(Modifier.size(12.dp).clip(CircleShape).background(if (dark) INK else YELLOW))
        }
        if (value == null) Text(missing, style = MaterialTheme.typography.displaySmall, color = ink)
        else FitText(money(value), MaterialTheme.typography.displayMedium, Modifier.then(if (Eye.shut) Modifier.semantics { contentDescription = HIDDEN } else Modifier), ink)
        if (parts.isNotEmpty()) {
            Box(Modifier.padding(top = 14.dp, bottom = 10.dp).fillMaxWidth().height(1.dp).background(if (dark) Color(0x400D0D0D) else Color(0xFF3A3A3A)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(30.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                parts.forEach { (name, text) ->
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = soft)
                        Text(text, Modifier.then(if (MASK in text) Modifier.semantics { contentDescription = HIDDEN } else Modifier), style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** O alto de uma tela de dentro: "‹ Voltar" na altura do menu e, embaixo, o nome da tela. */
@Composable
internal fun TopBar(title: String, onBack: () -> Unit, eye: Boolean = true, trailing: @Composable () -> Unit = {}) = Column(Modifier.fillMaxWidth()) {
    Box(Modifier.padding(top = 5.dp).heightIn(min = MENU_HIGH), contentAlignment = Alignment.CenterStart) { BackLink(onBack) }
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        trailing()
        if (eye) EyeButton(Modifier.offset(x = 12.dp))
    }
}

@Composable
internal fun BackLink(onBack: () -> Unit) = Box(
    Modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClickLabel = "Voltar", onClick = onBack).heightIn(min = 48.dp).padding(end = 12.dp), contentAlignment = Alignment.CenterStart,
) { Text("‹ Voltar", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground, maxLines = 1) }

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))

/** Inicial em quadrado neutro. Sem a cor nem a marca de ninguém. Com [letters] 2, para listas em que muitas começam igual. [done]: já é da pessoa. */
@Composable
fun BankTile(name: String, size: Dp = 40.dp, letters: Int = 1, done: Boolean = false, plain: Boolean = false) =
    Box(Modifier.size(size).clip(MaterialTheme.shapes.small).background(if (done) YELLOW else if (plain) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Text(
            if (done) "✓" else initials(name, letters), color = if (done) INK else MaterialTheme.colorScheme.onSurface,
            style = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.ExtraBold, fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * if (letters == 1) 0.42f else 0.38f).toSp() }),
        )
    }

@Composable
fun Tag(text: String, container: Color = MaterialTheme.colorScheme.surfaceContainerHighest, content: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(
        text, Modifier.clip(MaterialTheme.shapes.extraSmall).background(container).padding(horizontal = 9.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = content, maxLines = 1,
    )

// -------------------------------------------------------------------- botões

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    ButtonShape(text, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, modifier.fillMaxWidth(), 56.dp, onClick)

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    ButtonShape(text, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, modifier, 48.dp, onClick)

private var lastPress = 0L

/** O segundo toque de um toque duplo não grava de novo nem acerta o botão que subiu para o lugar. */
private fun once(run: () -> Unit) {
    val now = android.os.SystemClock.uptimeMillis()
    if (now - lastPress < 450) return
    lastPress = now
    run()
}

@Composable
internal fun ButtonShape(text: String, container: Color, content: Color, modifier: Modifier, height: Dp, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.sinks(source).clip(MaterialTheme.shapes.medium).background(container).clickable(source, LocalIndication.current, role = Role.Button) { once(onClick) }
            .heightIn(min = height).padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleSmall, color = content, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
}

@Composable
fun TextAction(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) =
    Box(
        modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).heightIn(min = if (snug()) 40.dp else 48.dp).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = color, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }

@Composable
fun IconAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onBackground, onClick: () -> Unit) =
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(24.dp), tint = tint) }

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) scheme.primary else scheme.surfaceContainerHighest, label = "fundo")
    Box(
        modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.small).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, Modifier.clip(MaterialTheme.shapes.small).background(container).padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge, color = if (selected) scheme.onPrimary else scheme.onSurface, maxLines = 1,
        )
    }
}

@Composable
internal fun bigLetters() = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f

/**
 * Celular baixo (360x640), dentro do Lançar: teclas, respostas e espaços encolhem, para o valor, a frase do dia, a conta e a data
 * ficarem à vista sem rolar. Quem liga é o painel; fora dele, nada muda de tamanho.
 */
internal val LocalSnug = androidx.compose.runtime.compositionLocalOf { false }
@Composable internal fun snug() = LocalSnug.current
/** Em pé e com a letra normal, a frase e as respostas ficam presas no alto, fora do que rola: se ainda faltar altura, são as categorias que passam por baixo. */
@Composable internal fun pinsAnswers() = LocalSnug.current && !bigLetters() && usefulHeight() >= 480.dp
/** A tela é baixa o bastante para o Lançar precisar encolher. */
@Composable internal fun lowScreen() = usefulHeight() < 640.dp

/** Tela estreita demais para duas colunas de nomes compridos, contando a letra aumentada: "Condomínio" não pode partir no meio. */
@Composable
internal fun narrow() = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / androidx.compose.ui.platform.LocalDensity.current.fontScale < 340

/** Até duas linhas, com a letra encolhendo antes de partir uma palavra no meio. */
@Composable
private fun WholeWords(text: String, style: TextStyle, color: Color) {
    val measurer = rememberTextMeasurer()
    val floor = 11f / maxOf(1f, androidx.compose.ui.platform.LocalDensity.current.fontScale)
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val room = constraints.maxWidth
        val fitted = remember(text, style, room, floor) {
            var size = style.fontSize.value
            while (size > floor && text.split(' ').any { measurer.measure(it, style.copy(fontSize = size.sp), softWrap = false, maxLines = 1).size.width > room }) size *= 0.95f
            if (size == style.fontSize.value) style else style.copy(fontSize = size.sp)
        }
        Text(text, style = fitted, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Abas de texto, com um traço embaixo da escolhida. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun <T> Tabs(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) = FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    val scheme = MaterialTheme.colorScheme
    val tall = if (snug()) 40.dp else 48.dp
    options.forEach { (value, label) ->
        val on = value == selected
        Box(
            Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(value) }.semantics { this.selected = on }.heightIn(min = tall)
                .drawBehind { if (on) drawRect(scheme.onSurface, Offset(0f, size.height - (if (tall < 48.dp) 5.dp else 8.dp).toPx()), Size(size.width, 3.dp.toPx())) },
            contentAlignment = Alignment.Center,
        ) { Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), color = if (on) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1) }
    }
}

/** Uma resposta já dada, escrita como ligação: tocar troca. [label] diz, para quem ouve, que resposta é. */
@Composable
fun Pick(label: String, value: String, modifier: Modifier = Modifier, strong: Boolean = true, onClick: () -> Unit) {
    val color = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "$label, $value" }.heightIn(min = if (snug()) 40.dp else 48.dp).widthIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall.copy(textDecoration = TextDecoration.Underline, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(LedgerIcons.Down, null, Modifier.padding(start = 3.dp).size(16.dp), tint = color)
    }
}

/** Uma resposta em grade: tocar já responde. [faint]: ainda falta algo antes, e tocar diz o quê. [bright]: é a resposta que salva. */
@Composable
fun Tile(text: String, modifier: Modifier = Modifier, selected: Boolean = false, faint: Boolean = false, bright: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.sinks(source).clip(MaterialTheme.shapes.medium).background(if (selected) scheme.primary else if (bright) YELLOW else scheme.surfaceContainerHighest)
            .clickable(source, LocalIndication.current, role = Role.Button) { once(onClick) }.semantics { this.selected = selected }.heightIn(min = if (snug()) 42.dp else 48.dp).padding(horizontal = 4.dp, vertical = if (snug()) 4.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) { WholeWords(text, if (text.split(' ').any { it.length > 12 }) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, if (selected) scheme.onPrimary else if (bright) INK else if (faint) scheme.onSurfaceVariant else scheme.onSurface) }
}

/** Uma escolha já feita, com o nome dela em cima. Tocar troca. [on]: é nela que o teclado escreve. */
@Composable
fun Slot(label: String, value: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(scheme.surfaceContainerHighest).then(if (on) Modifier.border(2.dp, scheme.primary, MaterialTheme.shapes.medium) else Modifier)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Respostas lado a lado, cada uma com a sua parte da largura. Se uma palavra não couber na parte dela, ficam uma embaixo da outra. */
@Composable
internal fun SlotRow(vararg slots: Pair<Float, @Composable (Modifier) -> Unit>) = Layout({ slots.forEach { it.second(Modifier) } }, Modifier.fillMaxWidth()) { all, box ->
    val gap = 6.dp.roundToPx()
    val room = box.maxWidth - gap * (all.size - 1)
    val total = slots.sumOf { it.first.toDouble() }
    val parts = slots.map { (room * it.first / total).toInt() }
    if (all.indices.any { all[it].minIntrinsicWidth(Constraints.Infinity) > parts[it] }) {
        val lines = all.map { it.measure(Constraints.fixedWidth(box.maxWidth)) }
        layout(box.maxWidth, lines.sumOf { it.height } + gap * (lines.size - 1)) { var y = 0; lines.forEach { it.placeRelative(0, y); y += it.height + gap } }
    } else {
        val high = all.indices.maxOf { all[it].minIntrinsicHeight(parts[it]) }
        val cells = all.mapIndexed { i, m -> m.measure(Constraints.fixed(parts[i], high)) }
        layout(box.maxWidth, high) { var x = 0; cells.forEach { it.placeRelative(x, 0); x += it.width + gap } }
    }
}

/** Fileira que rola de lado, alinhada à margem do painel. */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = GUTTER),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content,
)

val GUTTER = 20.dp

/** Escolha entre poucas opções, lado a lado. */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val index = options.indexOfFirst { it.first == selected }
    // O marcador desliza até a escolha em vez de piscar no lugar novo.
    val slide = animateFloatAsState(index.coerceAtLeast(0).toFloat(), tween(Motion.BASE, easing = Motion.Glide), label = "marcador")
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(scheme.surfaceContainerHighest).padding(4.dp).drawBehind {
            if (index < 0) return@drawBehind
            val each = size.width / options.size
            drawRoundRect(scheme.primary, Offset(each * slide.value, 0f), Size(each, size.height), CornerRadius(8.dp.toPx()))
        },
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val color by animateColorAsState(if (on) scheme.onPrimary else scheme.onSurfaceVariant, tween(Motion.QUICK), label = "texto")
            Box(
                Modifier.weight(1f).clip(MaterialTheme.shapes.small).selectable(on, role = Role.Tab) { onSelect(value) }.heightIn(min = 48.dp).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1) }
        }
    }
}

@Composable
fun SwitchLine(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Line(title, subtitle = subtitle, onClick = { onChange(!checked) }) { Switch(checked, onChange) }

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, number: Boolean = false, error: String? = null, hint: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    OutlinedTextField(
        value, { onChange(it.take(60)) }, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = (error ?: hint)?.let { { Text(it) } }, shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences, keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
        ),
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = scheme.outline, focusedBorderColor = scheme.primary),
    )
}

/** Campo de valor dentro de formulário: digita-se como no painel, os centavos primeiro. */
@Composable
fun MoneyField(
    cents: Cents?, onChange: (Cents?) -> Unit, label: String, modifier: Modifier = Modifier, signed: Boolean = false, error: String? = null, hint: String? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Com o olho fechado, o que já estava guardado continua escondido; o que a pessoa digita agora aparece.
        var touched by remember { mutableStateOf(cents == null || cents == 0L) }
        val text = cents?.let { if (touched) typedMoney(it) else money(it) }.orEmpty()
        // O sinal escolhido antes de digitar também vale.
        var negative by remember { mutableStateOf((cents ?: 0) < 0) }
        // Valor que já veio preenchido: o primeiro número troca, não emenda.
        var replace by remember { mutableStateOf(cents != null && cents != 0L) }
        OutlinedTextField(
            androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length)),
            { typed ->
                var digits = typed.text.filter(Char::isDigit).take(12)
                if (replace && typed.text != text) { val before = text.filter(Char::isDigit); if (digits.length > before.length && digits.startsWith(before)) digits = digits.removePrefix(before); replace = false }
                if (typed.text != text) touched = true
                if (typed.text != text) onChange(if (digits.isEmpty()) null else digits.toLong().let { if (signed && negative) -it else it })
            },
            Modifier.weight(1f), label = { Text(label) }, singleLine = true, isError = error != null, supportingText = (error ?: hint)?.let { { Text(it) } },
            placeholder = { Text("R$ 0,00") }, textStyle = MaterialTheme.typography.titleLarge.copy(color = Ledger.colors.money), shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        if (signed) {
            HSpace(8.dp)
            SoftButton(if (negative) "−" else "+", Modifier.semantics { contentDescription = "Trocar o sinal" }) { negative = !negative; cents?.let { onChange(-it) } }
        }
    }
}

@Composable
fun ErrorText(text: String?) = text?.let { Text(it, Modifier.padding(vertical = 4.dp).clip(MaterialTheme.shapes.extraSmall).background(YELLOW).padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = INK) }

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text.whole(), modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Empty(text: String, action: String? = null, onAction: () -> Unit = {}) = Column(
    Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    action?.let { SoftButton(it, onClick = onAction) }
}

// -------------------------------------------------------------------- teclado

@Composable
fun Keypad(onKey: (String) -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val snug = snug()
    val high = if (snug) 40.dp else if (usefulHeight() < 700.dp) 42.dp else 50.dp
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (snug) 2.dp else 4.dp)) {
        // As teclas são só os números, sem caixa: um fio separa o teclado do resto.
        Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("00", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val source = remember { MutableInteractionSource() }
                    val press = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); Unit }
                    Box(
                        Modifier.weight(1f).height(high).sinks(source, 0.93f).clip(MaterialTheme.shapes.medium)
                            .longPressClickable(source, LocalIndication.current, onClick = { press(); onKey(key) }, onLong = { if (key == "⌫") onClear() else onKey(key) })
                            .semantics { if (key == "⌫") contentDescription = "Apagar" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key == "⌫") Icon(LedgerIcons.Backspace, null, Modifier.size(24.dp), tint = scheme.onSurface)
                        else Text(key, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface)
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.longPressClickable(source: MutableInteractionSource, indication: Indication, onClick: () -> Unit, onLong: () -> Unit): Modifier =
    combinedClickable(source, indication, role = Role.Button, onLongClick = onLong, onClick = onClick)

/** Treme quando [trigger] muda para dizer "falta algo aqui". */
@Composable
fun Modifier.shake(trigger: Int): Modifier {
    val x = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) x.animateTo(0f, keyframes { durationMillis = 320; -14f at 50; 12f at 110; -8f at 170; 5f at 230 })
    }
    return graphicsLayer { translationX = x.value }
}

/** O valor dá um passo à frente a cada tecla: 4% maior e de volta, sem segurar a digitação. */
@Composable
fun Modifier.pop(value: Cents): Modifier {
    val scale = remember { Animatable(1f) }
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(value) {
        if (first.value) { first.value = false; return@LaunchedEffect }
        scale.snapTo(1.04f)
        scale.animateTo(1f, tween(Motion.QUICK, easing = Motion.Rise))
    }
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

// -------------------------------------------------------------------- gráficos

/** De 0 a 1 quando o gráfico aparece; já em 1 nas fotos e sem animação. */
@Composable
private fun grow(duration: Int): State<Float> {
    val moving = motionOn()
    val t = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(duration, delayMillis = 120, easing = Motion.Rise)) }
    return t.asState()
}

/** Quanto já foi do orçado. Passou, muda de cor e a palavra ao lado diz. */
@Composable
fun Meter(fraction: Float, over: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    // Escondida, toda barra é igual: cheia e cinza. O tamanho dela contaria o valor.
    val blind = Eye.shut
    val full = animateFloatAsState(if (blind) 1f else fraction.coerceIn(0f, 1f), tween(Motion.ENTER, easing = Motion.Glide), label = "barra")
    val grow = grow(700)
    Box(
        modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(scheme.surfaceContainerHighest).drawBehind {
            val end = size.width * full.value * grow.value
            if (blind) return@drawBehind
            if (end > 0f) {
                drawRoundRect(scheme.primary, size = Size(maxOf(end, size.height), size.height), cornerRadius = CornerRadius(size.height))
                // O que passou aparece como um pedaço amarelo na ponta da barra cheia.
                if (over) drawRect(YELLOW, Offset(end * 0.82f, 0f), Size(end * 0.18f, size.height))
            }
        },
    )
}

/** Gasto somado dia a dia, com o mês anterior apagado ao fundo. */
@Composable
fun SpendLineChart(current: List<Cents>, previous: List<Cents>, days: Int, modifier: Modifier = Modifier) {
    if (Eye.shut) return
    val main = MaterialTheme.colorScheme.primary
    val back = MaterialTheme.colorScheme.outline
    val grow = grow(900)
    val top = maxOf(current.maxOrNull() ?: 0, previous.maxOrNull() ?: 0, 1)
    Canvas(modifier.fillMaxWidth().height(132.dp).padding(top = 8.dp, end = 8.dp)) {
        fun path(values: List<Cents>) = Path().apply {
            values.forEachIndexed { i, v ->
                val x = size.width * i / (days - 1).coerceAtLeast(1)
                val y = size.height * (1 - v.toFloat() / top * 0.94f)
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        drawLine(back.copy(alpha = 0.5f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        if (previous.size > 1) drawPath(path(previous), back, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (current.size > 1) {
            val line = path(current)
            val area = Path().apply {
                addPath(line); lineTo(size.width * (current.size - 1) / (days - 1).coerceAtLeast(1), size.height); lineTo(0f, size.height); close()
            }
            val edge = size.width * (current.size - 1) / (days - 1).coerceAtLeast(1)
            clipRect(left = -4.dp.toPx(), top = -8.dp.toPx(), right = (edge + 4.dp.toPx()) * grow.value, bottom = size.height) {
                drawPath(area, main.copy(alpha = 0.10f))
                drawPath(line, main, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            // O total de hoje: o ponto da marca.
            val tip = Offset(edge, size.height * (1 - current.last().toFloat() / top * 0.94f))
            val lit = ((grow.value - 0.9f) / 0.1f).coerceIn(0f, 1f)
            drawCircle(main.copy(alpha = lit), 8.dp.toPx() * lit, tip)
            drawCircle(YELLOW.copy(alpha = lit), 5.dp.toPx() * lit, tip)
        }
    }
}

@Composable
fun BorderedRow(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, content = content,
)

