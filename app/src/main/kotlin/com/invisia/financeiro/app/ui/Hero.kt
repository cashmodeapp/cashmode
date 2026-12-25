package com.invisia.financeiro.app.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.invisia.financeiro.engine.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A posição do gesto e onde o número parou. Vive acima das telas: voltar para a inicial não repete nada. */
@Stable
class HeroState {
    /** 0 é a Acesa, 1 é a Linha. Lido só no desenho: o dedo não recompõe a tela. */
    internal var t by mutableFloatStateOf(0f)
    /** Unidades de [t] por segundo: move a curva da borda e continua na mola. */
    internal var rate by mutableFloatStateOf(0f)
    /** O que é só da Acesa já sumiu de vista. Muda uma vez por gesto, não a cada quadro. */
    internal val past by derivedStateOf { t >= GONE_AT }
    internal val count = Animatable(1f)
    internal var from by mutableLongStateOf(0L)
    internal var to by mutableStateOf<Cents?>(null)
    /** As cores atrás da hora e atrás dos gestos do Android. */
    internal var top by mutableStateOf(YELLOW)
    internal var foot by mutableStateOf(YELLOW)
}

/** A partir daqui os recados e o puxador da Acesa estão transparentes. */
private const val GONE_AT = 0.25f

val LocalHeroState = compositionLocalOf { HeroState() }

/** Passa por cima da margem da lista, até a borda da tela. */
internal fun Modifier.bleed(side: Dp) = layout { measurable, constraints ->
    val extra = side.roundToPx() * 2
    val wide = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(wide.width - extra, wide.height) { wide.place(-extra / 2, 0) }
}

/** As cores da tela inicial: o bloco, e o chão onde a linha aparece. Compara por valor: refazer a tela com as mesmas cores não é mudança. */
@Immutable
private data class Lamp(val pan: Color, val on: Color, val ground: Color, val full: Boolean) {
    val ink = if (ground == INK) PAPER else INK
    val soft = if (ground == INK) Color(0xFFB2B2B2) else Color(0xFF5E5E5E)
    val hair = if (ground == INK) Color(0xFF3A3A3A) else Color(0xFFDCDCDC)
}

private fun lampOf(light: Light, dark: Boolean) = when (light) {
    Light.ON -> Lamp(YELLOW, INK, if (dark) INK else PAPER, !dark)
    Light.OFF -> Lamp(INK, PAPER, if (dark) INK else PAPER, true)
    Light.SHORT -> Lamp(PAPER, INK, INK, false)
    Light.WAITING -> Lamp(PAPER, INK, PAPER, true)
}

/** O que a medida decidiu e o desenho usa. */
@Immutable
private data class Geo(val height: Float = 0f, val rest: Float = 0f, val head: Float = 0f, val foot: Float = 0f) { fun edge(t: Float) = mix(rest, head, t) }

private val SIDE = 20.dp
private val NODE = 24.dp
/** O canto do botão de lançar, da borda da tela para dentro. */
private val LAUNCH = 124.dp

@Composable
internal fun LitHome(engine: Engine, head: Headline, notices: List<Warning>, pages: LinePages, actions: Actions, nav: Nav) {
    val lamp = lampOf(head.light, MaterialTheme.colorScheme.background == INK)
    if (head.ask != null) { AskHome(engine, head, notices, lamp, nav); return }
    val state = LocalHeroState.current
    val moving = motionOn()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Ao chegar aqui, a posição é a que a navegação diz.
    remember(state, nav) { state.t = if (nav.line) 1f else 0f; state.rate = 0f }
    val running = remember { arrayOfNulls<Job>(1) }
    fun stop() { running[0]?.cancel(); running[0] = null }
    fun go(open: Boolean) {
        stop(); nav.line = open
        val to = if (open) 1f else 0f
        if (!moving) { state.t = to; state.rate = 0f; return }
        running[0] = scope.launch {
            val spring = Spring(state.t, state.rate, to)
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val done = spring.step((now - last) / 1e9f); last = now
                state.rate = spring.v; state.t = spring.x
                if (done) break
            }
        }
    }
    LaunchedEffect(nav.line) { if (running[0]?.isActive != true && state.t != (if (nav.line) 1f else 0f)) go(nav.line) }
    BackHandler(nav.line && nav.panels.isEmpty()) { go(false) }

    val open = nav.line
    val pan by animateColorAsState(lamp.pan, if (moving) tween(Motion.BASE, easing = Motion.Glide) else snap(), label = "luz")
    val geo = remember { mutableStateOf(Geo()) }
    val overFoot by remember(lamp) { derivedStateOf { lamp.full && (if (geo.value.height == 0f) state.t < 0.5f else geo.value.edge(state.t) > geo.value.foot + 40) } }
    // Lido aqui, e não dentro do efeito: quando a linha abre, o pé troca de cor e os botões do celular precisam trocar junto.
    val covered = overFoot
    SideEffect { state.top = lamp.pan; state.foot = if (covered) lamp.pan else lamp.ground }
    CountEffect(state, head, moving)

    val insets = WindowInsets.systemGestures.getBottom(density)
    val top = WindowInsets.statusBars.getTop(density)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(lamp.ground).pointerInput(state, nav, moving) {
            val px = density.density
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val g = geo.value
                // A faixa de baixo é do Android (ir para o início); com a linha aberta, a lista rola sozinha e o pé só tem o botão.
                // Com ela fechada, puxar vale até em cima de "Ver a linha", que tem uma seta para cima. Só o canto do "Lançar" fica de fora: um toque tremido nele não pode se perder.
                val button = down.position.y > g.foot && down.position.x > size.width - LAUNCH.toPx()
                if (down.position.y > g.height - insets || button || state.t > 0.5f && down.position.y > g.edge(state.t)) return@awaitEachGesture
                val before = nav.line
                val drag = Drag(state.t, g.height / px, down.position.y / px, down.uptimeMillis)
                val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                stop()
                fun follow(y: Float, time: Long) { state.t = drag.move(y / px, time); state.rate = drag.rate }
                follow(first.position.y, first.uptimeMillis)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    // O Android tomou o gesto para si: volta para onde estava, sem decidir nada.
                    if (change == null || change.changedToUpIgnoreConsumed() && change.isConsumed) { state.rate = 0f; go(before); break }
                    if (change.changedToUpIgnoreConsumed()) { val to = drag.release(change.uptimeMillis); state.rate = drag.rate; go(to); break }
                    follow(change.position.y, change.uptimeMillis); change.consume()
                }
            }
        },
    ) {
        val width = constraints.maxWidth
        val tall = constraints.maxHeight
        // Hoje fica à vista ao abrir, com o que vem logo acima dele.
        val lead = -(tall * 0.3f).toInt()
        val list = remember(state) { LazyListState(pages.todayIndex, lead) }
        LaunchedEffect(open, pages) { if (!open) list.scrollToItem(pages.todayIndex, lead) }
        val pull = remember(state, moving) { Pull(state, { nav.line }, { geo.value.height }, ::stop, ::go) }
        Layout(
            content = {
                Timeline(pages, lamp, list, state, open, geo, nav, Modifier.layoutId("list").semantics { isTraversalGroup = true; traversalIndex = 1f }.nestedScroll(pull))
                Spacer(Modifier.layoutId("pan").drawBehind { drawPan(state, geo.value, pan, lamp.hair.takeIf { lamp.pan == lamp.ground }); if (lamp.pan == YELLOW) drawDrop(state, geo.value, list) })
                Text(homeTitle(engine.today), Modifier.layoutId("date"), style = MaterialTheme.typography.titleSmall.upTo(1.5f), color = lamp.on, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (head.word == null) "R$" else "", Modifier.layoutId("cur").clearAndSetSemantics { }, style = MaterialTheme.typography.headlineMedium, color = lamp.on)
                val door = LocalDoor.current
                Box(
                    Modifier.layoutId("num").clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = if (head.hidden) "Mostrar valores" else if (open) "Voltar para a tela acesa" else "Ver a conta") { if (head.hidden) door.blink() else if (open) go(false) else nav.open(Screen.Count) }
                        .clearAndSetSemantics { contentDescription = head.spoken.glued() },
                ) { if (head.hidden) Spacer(Modifier.padding(vertical = 6.dp).size(74.dp).background(YELLOW, CircleShape)) else BigText(state, head, width - with(density) { (SIDE * 2).roundToPx() }, moving, lamp.on) }
                FitLine(head.label.glued(), Modifier.layoutId("label").clearAndSetSemantics { }, lamp.on)
                // Escondida, a conta também está: o caminho até ela some junto.
                if (head.hidden) Spacer(Modifier.layoutId("why")) else Under("Ver a conta", lamp.on, Modifier.layoutId("why")) { nav.open(Screen.Count) }
                EyeButton(Modifier.layoutId("eye"), lamp.on)
                val tone = if (lamp.full) lamp.on else lamp.ink
                Fit.entries.forEach { Slot(head.phrase, notices, it, tone, Modifier.layoutId(it).leaves(state).hiddenIf(open), engine, actions, nav) }
                Foot(nav, tone, dark = head.light == Light.ON && lamp.full, Puller(state, open) { go(true) }, Modifier.layoutId("foot").semantics { isTraversalGroup = true; traversalIndex = 2f }.drawBehind {
                    val a = clamp(state.t * 3 - 1.6f)
                    if (a > 0f) { drawRect(lamp.ground, alpha = a); drawRect(lamp.hair, Offset.Zero, Size(size.width, 1.dp.toPx()), alpha = a) }
                })
            },
            modifier = Modifier.fillMaxSize(),
        ) { all, _ ->
            fun of(id: String) = all.first { it.layoutId == id }
            val side = SIDE.roundToPx(); val inner = width - side * 2
            val loose = Constraints(maxWidth = inner)
            val date = of("date").measure(Constraints(maxWidth = inner - all.first { it.layoutId == "why" }.maxIntrinsicWidth(0) - 8.dp.roundToPx()))
            val cur = of("cur").measure(loose); val num = of("num").measure(loose); val label = of("label").measure(loose); val why = of("why").measure(loose); val eye = of("eye").measure(Constraints())
            val foot = of("foot").measure(Constraints.fixedWidth(width))
            // O alto é do menu; a data vem logo abaixo dele.
            val row = top + MENU_HIGH.roundToPx() + 8.dp.roundToPx(); val rowEnd = row + 48.dp.roundToPx()
            val footTop = tall - foot.height; val hintTop = footTop
            // De baixo para cima a partir de B: "Ver a conta", o que é o valor, o valor, o cifrão.
            val whyUp = why.height + (if (lamp.full) 0 else 8.dp.roundToPx()); val labelUp = whyUp + label.height + 2.dp.roundToPx(); val numUp = labelUp + num.height + 6.dp.roundToPx()
            val curUp = numUp + if (head.word == null) cur.height else 0
            val gap = (if (lamp.full) 6.dp else 16.dp).roundToPx()
            val least = rowEnd + curUp
            val room = (hintTop - least - gap).coerceAtLeast(0)
            val slot = Fit.entries.map { fit -> all.first { it.layoutId == fit } }.let { fits -> fits.firstOrNull { it.minIntrinsicHeight(inner) <= room } ?: fits.last() }.measure(Constraints(maxWidth = inner, maxHeight = room))
            val b = minOf((tall * if (head.light == Light.SHORT) 0.5f else 0.57f).toInt(), hintTop - gap - slot.height).coerceAtLeast(least)
            val numTop = rowEnd - 2.dp.roundToPx()
            val labelTop = numTop + (num.height * 0.62f).toInt() + 6.dp.roundToPx()
            val headEnd = labelTop + (label.height * 0.74f).toInt() + 14.dp.roundToPx()
            val now = Geo(tall.toFloat(), if (lamp.full) tall + 30.dp.toPx() else b.toFloat(), headEnd.toFloat(), footTop.toFloat())
            if (geo.value != now) geo.value = now
            val lines = of("list").measure(Constraints.fixed(width, (tall - headEnd).coerceAtLeast(0)))
            val sheet = of("pan").measure(Constraints.fixed(width, tall))
            layout(width, tall) {
                val origin = TransformOrigin(0f, 0f)
                lines.place(0, headEnd); sheet.place(0, 0)
                date.place(side, row + (48.dp.roundToPx() - date.height) / 2)
                cur.placeWithLayer(side, 0) { translationY = mix((b - curUp).toFloat(), row.toFloat(), state.t); alpha = clamp(1 - state.t * 3) }
                num.placeWithLayer(side, 0) { transformOrigin = origin; translationY = mix((b - numUp).toFloat(), numTop.toFloat(), state.t); mix(1f, 0.62f, state.t).let { scaleX = it; scaleY = it } }
                label.placeWithLayer(side, 0) { transformOrigin = origin; translationY = mix((b - labelUp).toFloat(), labelTop.toFloat(), state.t); mix(1f, 0.74f, state.t).let { scaleX = it; scaleY = it } }
                // Some embaixo e reaparece no alto: não atravessa o número.
                why.placeWithLayer(side, 0) {
                    val t = state.t
                    if (t < 0.5f) { translationY = mix((b - whyUp).toFloat(), b - 140.dp.toPx(), t); alpha = clamp(1 - t * 6) }
                    else { translationX = (inner - why.width).toFloat(); translationY = row.toFloat(); alpha = clamp(t * 4 - 3) }
                }
                slot.placeWithLayer(side, 0) { translationY = mix((b + gap).toFloat(), b - 60.dp.toPx(), state.t); alpha = clamp(1 - state.t * 4) }
                // O olho mora na altura do cifrão, à direita; com a linha aberta, ao lado do valor pequeno.
                eye.placeWithLayer(width - side - eye.width + 12.dp.roundToPx(), 0) { translationY = mix(b - numUp - (cur.height + eye.height) / 2f, numTop + num.height * 0.31f - eye.height / 2f, state.t) }
                foot.place(0, footTop)
            }
        }
    }
}

/**
 * Transparente ainda recebe toque: um "Foi fora do comum" invisível por cima da lista mudava o valor do dia.
 * Depois que some de vista, o conteúdo deixa de ser posto na tela, e o dedo chega ao que está embaixo.
 */
private fun Modifier.leaves(state: HeroState) = layout { measurable, constraints ->
    val it = measurable.measure(constraints)
    layout(it.width, it.height) { if (!state.past) it.place(0, 0) }
}

/** Fora da vista também não existe para o leitor de tela. Para o toque, veja [leaves]. */
private fun Modifier.hiddenIf(hidden: Boolean) = if (hidden) clearAndSetSemantics { } else this

/** Puxar a lista para baixo, com ela já no topo, acende de novo. */
private class Pull(val state: HeroState, val open: () -> Boolean, val height: () -> Float, val stop: () -> Unit, val go: (Boolean) -> Unit) : NestedScrollConnection {
    private var down = 0f
    private fun follow() { state.t = Gesture.pulled(down, height()); state.rate = if (down > 0f) -1f else 0f }
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (down <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
        val before = down
        down = maxOf(0f, down + available.y); follow()
        return Offset(0f, down - before)
    }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f || !open()) return Offset.Zero
        if (down == 0f) stop()
        down += available.y; follow()
        return Offset(0f, available.y)
    }
    override suspend fun onPreFling(available: Velocity): Velocity {
        if (down <= 0f) return Velocity.Zero
        down = 0f; go(Gesture.settlePull(state.t))
        return available
    }
}

private fun DrawScope.drawPan(state: HeroState, geo: Geo, color: Color, hair: Color?) {
    val y = geo.edge(state.t)
    val curve = bulge(state.rate, (geo.height - y) / density) * density
    drawPath(Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, y); quadraticTo(size.width / 2, y + curve * 2, 0f, y); close() }, color)
    // Preto sobre preto: um fio mostra onde o bloco acaba.
    if (hair != null && state.t > 0f) drawPath(Path().apply { moveTo(size.width, y); quadraticTo(size.width / 2, y + curve * 2, 0f, y) }, hair, style = Stroke(1.dp.toPx()))
}

/** Onde está o centro da marca de Hoje, a partir do alto da lista. Nulo se ela rolou para longe. */
private fun LazyListState.todayY(node: Float) = layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hoje" }?.let { it.offset - layoutInfo.viewportStartOffset + node }

private fun DrawScope.drawDrop(state: HeroState, geo: Geo, list: LazyListState) {
    val p = dropAt(state.t)
    if (p <= 0f || p >= 1f) return
    val to = geo.head + (list.todayY((NODE + 8.dp).toPx()) ?: return)
    val y = mix(geo.edge(state.t), to, p * p)
    val wave = kotlin.math.sin(p * 3.14f); val r = 9.dp.toPx()
    val w = r * (1 - 0.25f * wave); val h = r * (1 + 0.7f * wave)
    drawOval(YELLOW, Offset((SIDE + 11.dp).toPx() - w, y - h), Size(w * 2, h * 2))
}

@Composable
private fun CountEffect(state: HeroState, head: Headline, moving: Boolean) {
    val view = LocalView.current
    LaunchedEffect(head.big) {
        val before = state.to; val to = head.cents
        val changed = before != null && to != null && before != to
        if (!moving) { state.to = to; state.count.snapTo(1f); return@LaunchedEffect }
        // Sem mudança, o número vai direto ao valor: uma contagem cortada por troca de tela nunca fica pela metade.
        if (changed) { state.from = before!!; state.count.snapTo(0f) } else state.count.snapTo(1f)
        state.to = to
        if (changed) {
            // Espera o painel sair da frente: a mudança precisa ser vista.
            delay(220)
            view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
            state.count.animateTo(1f, tween(700, easing = Motion.Glide))
        }
    }
}

/** O valor em letra gigante. Ao mudar, conta do antigo até o novo; o tamanho já serve para os dois. */
@Composable
private fun BigText(state: HeroState, head: Headline, room: Int, moving: Boolean, color: Color) {
    val base = MaterialTheme.typography.displayLarge
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val counting = head.cents != null && state.count.value < 1f
    val longest = if (counting) maxOf(head.big, plainMoney(state.from), compareBy { it.length }) else head.big
    // Um terço da largura é o teto: "0,00" não pode tomar a tela.
    val style = remember(longest, room, base, density) {
        var size = with(density) { minOf(room * 0.3f, 132.dp.toPx()).toSp().value }
        while (size > 12f && measurer.measure(longest, base.copy(fontSize = size.sp), softWrap = false, maxLines = 1).size.width > room) size *= 0.96f
        base.copy(fontSize = size.sp, lineHeight = size.sp)
    }
    val value = head.cents
    if (value == null) Text(head.big, color = color, style = style, maxLines = 1, softWrap = false)
    else Counting(style, color) {
        val t = state.count.value
        when {
            !moving || state.to == null -> value
            // O motor já respondeu, mas a contagem ainda não começou: segura o número antigo por um quadro.
            state.to != value -> state.to ?: value
            t >= 1f -> value
            else -> state.from + ((value - state.from) * t.toDouble()).toLong()
        }
    }
}

/** Só esta linha se refaz a cada quadro da contagem. */
@Composable
private fun Counting(style: TextStyle, color: Color, cents: () -> Cents) = Text(plainMoney(cents()), color = color, style = style, maxLines = 1, softWrap = false)

@Composable
private fun FitLine(text: String, modifier: Modifier, color: Color) = Column(modifier) {
    text.split('\n').forEach { FitText(it, MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold), Modifier, color) }
}

/** Cresce com a letra do sistema só até [limit]: o que mora em lugar de tamanho fixo não pode ser cortado. */
@Composable
private fun TextStyle.upTo(limit: Float): TextStyle { val s = LocalDensity.current.fontScale; return if (s <= limit) this else copy(fontSize = fontSize * (limit / s), lineHeight = lineHeight * (limit / s)) }

/** Ação sublinhada, com alvo de 48 dp. */
@Composable
private fun Under(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart,
) { Text(text, style = MaterialTheme.typography.titleMedium, color = color, textDecoration = TextDecoration.Underline) }

/** Quanto do recado cabe entre o valor e o pé: tudo; só o aviso, que é o que muda o dia; ou só o caminho para ler. Nunca um texto pela metade. */
private enum class Fit { WHOLE, NOTICE, LINK }

/** A frase e o aviso da vez, até onde [fit] deixa. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Slot(phrase: String, notices: List<Warning>, fit: Fit, color: Color, modifier: Modifier, engine: Engine, actions: Actions, nav: Nav) = Column(modifier) {
    val w = notices.firstOrNull()
    if (fit == Fit.LINK) { if (w != null) Under(if (notices.size == 1) "Ver 1 aviso" else "Ver os ${notices.size} avisos", color) { nav.open(Panel.Notices) }; return@Column }
    val whole = fit == Fit.WHOLE
    val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp)
    if (w == null || whole) Text(phrase.whole(), Modifier.weight(1f, fill = false), style = style, color = color, overflow = TextOverflow.Ellipsis)
    if (w != null) {
        Row(Modifier.weight(1f, fill = false).padding(top = if (whole) 10.dp else 0.dp)) {
            if (whole) Box(Modifier.padding(top = 7.dp, end = 10.dp).size(10.dp).clip(CircleShape).background(color))
            Text(w.text.whole(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), color = color, overflow = TextOverflow.Ellipsis)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            w.action?.let { Under(it, color, onClick = w.run) }
            secondOf(notices, engine, actions, nav)?.let { (text, run) -> Under(text, color, onClick = run) }
        }
    }
}

/** O puxador da linha, para o pé: some junto com o gesto. */
private class Puller(val state: HeroState, val open: Boolean, val go: () -> Unit)

/** O pé: "Ver a linha" à esquerda, para quem não desliza, e o botão de lançar. Os lugares do app ficam no menu do alto. */
@Composable
private fun Foot(nav: Nav, color: Color, dark: Boolean, pull: Puller?, modifier: Modifier) = Row(
    modifier.fillMaxWidth().navigationBarsPadding().padding(start = SIDE, end = SIDE, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween,
) {
    if (pull == null) Spacer(Modifier.size(1.dp)) else Column(
        Modifier.weight(1f, fill = false).leaves(pull.state).graphicsLayer { translationY = -pull.state.t * 90.dp.toPx(); alpha = clamp(1 - pull.state.t * 4) }.hiddenIf(pull.open).clip(MaterialTheme.shapes.small)
            .clickable(enabled = !pull.open, role = Role.Button, onClick = pull.go).heightIn(min = 56.dp).padding(end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Spacer(Modifier.size(20.dp, 12.dp).drawBehind { val w = 3.dp.toPx(); drawLine(color, Offset(2.dp.toPx(), size.height - w), Offset(size.width / 2, w), w, StrokeCap.Round); drawLine(color, Offset(size.width / 2, w), Offset(size.width - 2.dp.toPx(), size.height - w), w, StrokeCap.Round) })
        Spacer(Modifier.height(5.dp))
        Text("Ver a linha", style = MaterialTheme.typography.titleMedium.upTo(1.5f), color = color, maxLines = 2)
    }
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.padding(start = 10.dp).size(88.dp).sinks(source, 0.95f).clip(CircleShape).background(if (dark) INK else YELLOW).clickable(source, LocalIndication.current, role = Role.Button) { nav.open(Panel.Add()) },
        contentAlignment = Alignment.Center,
    ) { Text("Lançar", style = MaterialTheme.typography.titleMedium.upTo(1.25f), color = if (dark) PAPER else INK, maxLines = 1, softWrap = false) }
}

/** Ainda sem valor do dia: uma pergunta e um botão. */
@Composable
private fun AskHome(engine: Engine, head: Headline, notices: List<Warning>, lamp: Lamp, nav: Nav) {
    val state = LocalHeroState.current
    SideEffect { state.top = lamp.pan; state.foot = lamp.pan; state.t = 0f; state.to = null; nav.line = false }
    Column(Modifier.fillMaxSize().background(lamp.pan).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = SIDE, end = SIDE, top = MENU_HIGH + 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(homeTitle(engine.today), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = lamp.on)
        }
        Column(Modifier.weight(1f).padding(horizontal = SIDE).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(head.word.orEmpty(), style = MaterialTheme.typography.displaySmall, color = lamp.on)
            Text(head.phrase.glued(), style = MaterialTheme.typography.bodyLarge, color = lamp.soft)
            ButtonShape(head.ask.orEmpty(), INK, PAPER, Modifier.fillMaxWidth().padding(top = 6.dp), 58.dp) { askFor(engine, nav) }
            if (notices.isNotEmpty()) Under(if (notices.size == 1) "Ver 1 aviso" else "Ver os ${notices.size} avisos", lamp.on) { nav.open(Panel.Notices) }
        }
        Foot(nav, lamp.on, dark = true, null, Modifier)
    }
}

// -------------------------------------------------------------------- a linha

@Composable
private fun Timeline(pages: LinePages, lamp: Lamp, list: LazyListState, state: HeroState, open: Boolean, geo: State<Geo>, nav: Nav, modifier: Modifier) {
    var count by remember(pages) { mutableIntStateOf(pages.rows.size) }
    LaunchedEffect(pages) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { if (it > count - 30 && !pages.ended) { pages.more(80); count = pages.rows.size } }
    }
    val rows = remember(pages, count) { pages.rows.toList() }
    val foot = with(LocalDensity.current) { (geo.value.height - geo.value.foot).toDp() }
    LazyColumn(
        modifier.hiddenIf(!open).drawBehind {
            // O trilho cresce com o gesto e termina na última linha.
            val g = clamp((state.t - 0.12f) / 0.8f)
            if (g <= 0f) return@drawBehind
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull() ?: return@drawBehind
            val end = if (last.index == rows.lastIndex && pages.ended) (last.offset + last.size - 16.dp.toPx()) else size.height
            val first = list.layoutInfo.visibleItemsInfo.first().let { if (it.index == 0) maxOf(0f, it.offset + NODE.toPx()) else 0f }
            drawRect(lamp.ink, Offset((SIDE + 8.dp).toPx(), first), Size(6.dp.toPx(), maxOf(0f, (minOf(size.height, end) - first) * g)))
        },
        list, contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = foot + 24.dp), userScrollEnabled = open,
    ) {
        itemsIndexed(rows, key = { _, r -> r.key }, contentType = { _, r -> r.kind }) { i, row -> RowView(row, i, lamp, state, list, open, nav) }
    }
}

@Composable
private fun RowView(row: LineRow, index: Int, lamp: Lamp, state: HeroState, list: LazyListState, open: Boolean, nav: Nav) {
    val kind = row.kind
    val day = kind == LineRow.Kind.TODAY || kind == LineRow.Kind.DAY
    val small = kind == LineRow.Kind.ENTRY || kind == LineRow.Kind.NOTE
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().graphicsLayer {
            // A ordem de entrada conta a partir do que está à vista, não do começo da lista.
            val p = rowIn(state.t, maxOf(0, index - list.firstVisibleItemIndex)); alpha = p; translationY = (1 - p) * 46.dp.toPx()
        }.then(row.open?.let { run -> Modifier.clickable(enabled = open, role = Role.Button) { run(nav) } } ?: Modifier)
            .drawBehind { if (!small && kind != LineRow.Kind.AFTER) drawNode(kind, lamp, state, if (day) 8.dp.toPx() else 0f) }
            .heightIn(min = if (small) 48.dp else 56.dp).padding(start = 36.dp, top = if (day) 18.dp else 6.dp, bottom = 6.dp),
        verticalAlignment = if (day) Alignment.Top else Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                row.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (kind == LineRow.Kind.NOTE) lamp.soft else lamp.ink,
                style = when (kind) { LineRow.Kind.TODAY -> type.headlineSmall; LineRow.Kind.DAY -> type.titleLarge; else -> type.titleMedium },
                textDecoration = if (kind == LineRow.Kind.AFTER) TextDecoration.Underline else null,
            )
            row.meta?.let { Text(it, style = type.bodyMedium, color = lamp.soft, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        row.money?.let { Text(it, style = if (small) type.titleMedium.copy(fontWeight = FontWeight.SemiBold) else type.titleMedium.copy(fontSize = 18.sp), color = lamp.ink, maxLines = 1) }
    }
}

private fun DrawScope.drawNode(kind: LineRow.Kind, lamp: Lamp, state: HeroState, down: Float) {
    val center = Offset(11.dp.toPx(), NODE.toPx() + down); val r = 8.dp.toPx(); val line = 4.dp.toPx()
    if (kind == LineRow.Kind.INCOME) {
        // Entrada de dinheiro leva a marca: o C com o ponto.
        val s = 40.dp.toPx()
        drawCircle(lamp.ground, s / 2, center)
        val arc = 9.dp.toPx()
        drawArc(lamp.ink, 45f, 270f, false, Offset(center.x - arc, center.y - arc), Size(arc * 2, arc * 2), style = Stroke(5.5.dp.toPx()))
        // O ponto é sempre amarelo, como na marca.
        drawCircle(YELLOW, 3.2.dp.toPx(), Offset(center.x + 9.5.dp.toPx(), center.y))
        return
    }
    if (kind == LineRow.Kind.TODAY && state.t >= 0.92f) {
        drawCircle(lamp.ink, r * 1.25f, center); drawCircle(if (lamp.pan == YELLOW) YELLOW else lamp.ink, r * 1.25f - line, center)
    } else { drawCircle(lamp.ink, r, center); drawCircle(lamp.ground, r - line, center) }
}
