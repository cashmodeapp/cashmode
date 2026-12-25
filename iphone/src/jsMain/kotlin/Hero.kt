package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.*
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.web.El
import com.invisia.financeiro.web.Look
import com.invisia.financeiro.web.calm
import kotlinx.browser.window
import kotlinx.coroutines.delay
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

/** Conta de 0 a 1 no tempo pedido, com a curva, quadro a quadro. */
internal suspend fun glide(ms: Int, easing: CubicBezierEasing, step: (Float) -> Unit) {
    val start = withFrameNanos { it }
    while (true) {
        val t = withFrameNanos { it - start } / 1e6f / ms
        step(easing.transform(t))
        if (t >= 1f) return
    }
}

/** Onde o número parou e onde o gesto está. Vive acima das telas: voltar para a inicial não repete nada. */
class HeroState { internal var shown by mutableStateOf<Cents?>(null); internal var t = 0f }
val LocalHeroState = staticCompositionLocalOf { HeroState() }

private val Light.css get() = when (this) { Light.ON -> "aceso"; Light.OFF -> "apagado"; Light.SHORT -> "falta"; Light.WAITING -> "esperando" }
private val BUTTON = mapOf("type" to "button")

/**
 * Move as peças da tela inicial direto na página, sem passar pelo Compose a cada quadro.
 * As contas do gesto são as de Gesture.kt; as posições, as mesmas do Hero.kt do Android.
 */
internal class HomeMotion(private val state: HeroState, private val nav: Nav) {
    private lateinit var root: HTMLElement
    var full = true; var half = 0.57f; var lit = false
    /** Mudou o que a lista mostra: na próxima medida, Hoje volta para perto do alto. */
    var fresh = true
    private var raf = 0; private var rate = 0f; private var mute = false
    private var height = 0f; private var width = 0f; private var rest = 0f; private var head = 0f; private var foot = 0f
    private var drag: Drag? = null; private var finger: Int? = null; private var downY = 0f; private var before = false; private var moved = false
    private var pulling = false; private var pullY = 0f

    private fun el(c: String) = root.querySelector(".$c") as? HTMLElement
    private fun raise(e: HTMLElement?, x: Float, y: Float, scale: Float = 1f, alpha: Float = 1f) { val s = e?.style ?: return; s.transform = "translate(${x}px,${y}px) scale($scale)"; s.opacity = "$alpha" }

    fun attach(el: HTMLElement) {
        root = el
        fun on(name: String, run: (dynamic) -> Unit) = el.addEventListener(name, { e: Event -> run(e.asDynamic()) })
        on("pointerdown") { v ->
            val y = (v.clientY as Double).toFloat()
            // Como no Android: puxar vale até em cima de "Ver a linha"; o canto do "Lançar" fica de fora, para um toque tremido não se perder.
            val button = y > foot && v.clientX as Double > width - 124
            if (finger == null && !button && !(state.t > 0.5f && y > edge(state.t))) { finger = v.pointerId as Int; downY = y; moved = false; before = nav.line; drag = Drag(state.t, height, y, time(v)) }
        }
        on("pointermove") { v ->
            val d = drag
            if (d != null && v.pointerId == finger) {
                val y = (v.clientY as Double).toFloat()
                if (moved || kotlin.math.abs(y - downY) >= 8f) {
                    if (!moved) { moved = true; stop(); runCatching { el.asDynamic().setPointerCapture(finger) } }
                    val t = d.move(y, time(v)); rate = d.rate; apply(t)
                }
            }
        }
        fun end(v: dynamic, cancelled: Boolean) {
            val d = drag
            if (d == null || v.pointerId != finger) return
            drag = null; finger = null
            if (!moved) return
            // O toque que arrastou não vale como toque em um botão.
            mute = true; window.setTimeout({ mute = false }, 60)
            if (cancelled) { rate = 0f; go(before) } else { val to = d.release(time(v)); rate = d.rate; go(to) }
        }
        // O arrasto é todo nosso. Sem isto o navegador ainda "desliza" depois de um gesto rápido e engole o próximo toque.
        el.addEventListener("touchmove", { e -> if (drag != null && e.cancelable) e.preventDefault() }, js("({passive:false})"))
        on("pointerup") { end(it, false) }
        on("pointercancel") { end(it, true) }
        el.addEventListener("click", { e -> if (mute) { e.stopPropagation(); e.preventDefault() } }, true)
        on("wheel") { v -> val dy = v.deltaY as Double; if (raf == 0) { if (!nav.line && dy > 8) go(true) else if (nav.line && dy < -8 && (el("lin")?.scrollTop ?: 0.0) <= 0) go(false) } }
        window.addEventListener("resize", { if (root.isConnected) measure() })
    }

    /** Puxar a lista para baixo, com ela já no topo, acende de novo. */
    fun attachList(list: HTMLElement) {
        fun y(e: Event) = (e.asDynamic().touches[0].clientY as Double).toFloat()
        list.addEventListener("touchstart", { e -> pullY = y(e); pulling = false }, js("({passive:true})"))
        list.addEventListener("touchmove", { e ->
            val now = y(e)
            if (!pulling && nav.line && list.scrollTop <= 0 && now - pullY > 6) { pulling = true; stop() } else if (!pulling && list.scrollTop > 0) pullY = now
            // Desde o primeiro ponto: depois que o Safari começa a esticar a lista, ele não solta mais.
            if (!pulling && nav.line && list.scrollTop <= 0 && now > pullY && e.cancelable) e.preventDefault()
            if (pulling) { e.preventDefault(); rate = -1f; apply(Gesture.pulled(now - pullY, height)) }
        }, js("({passive:false})"))
        listOf("touchend", "touchcancel").forEach { name -> list.addEventListener(name, { if (pulling) { pulling = false; go(name == "touchcancel" || Gesture.settlePull(state.t)) } }) }
    }

    private fun time(v: dynamic): Long = (v.timeStamp as Double).toLong()
    private fun edge(t: Float) = mix(rest, head, t)
    private fun stop() { if (raf != 0) window.cancelAnimationFrame(raf); raf = 0 }
    fun leave() = stop()
    fun follow(open: Boolean) { if (raf == 0 && drag == null && !pulling && state.t != (if (open) 1f else 0f)) go(open) }

    fun go(open: Boolean) {
        stop(); nav.line = open
        val to = if (open) 1f else 0f
        if (calm) { rate = 0f; apply(to); return }
        val spring = Spring(state.t, rate, to)
        var last = window.performance.now()
        fun frame() {
            val now = window.performance.now(); val done = spring.step(((now - last) / 1000).toFloat()); last = now
            rate = spring.v; raf = if (done) 0 else window.requestAnimationFrame { frame() }
            apply(spring.x)
        }
        raf = window.requestAnimationFrame { frame() }
    }

    private var numY = 0f; private var curY = 0f; private var labelY = 0f; private var whyY = 0f; private var slotY = 0f
    private var numTop = 0f; private var labelTop = 0f; private var row = 0f; private var whyX = 0f; private var hintY = 0f
    private var eyeY = 0f; private var eyeTop = 0f

    /** Mede tudo e arruma. A lista acaba onde o pé começa: no meio do gesto ele ainda é transparente, e a linha passava por cima de "Contas". A tela baixa esconde a frase antes de encostar o aviso no pé. */
    fun measure() {
        if (!root.isConnected) return
        height = root.clientHeight.toFloat(); width = root.clientWidth.toFloat()
        wide = height < 480 && width >= 560; root.mark("data-deitado", wide)
        val full = whole; val inner = if (wide) (width - 60) / 2 else width - 40
        val num = el("nu") ?: return
        val text = num.firstElementChild as HTMLElement
        // Um terço da largura é o teto: "0,00" não pode tomar a tela.
        val size = minOf(inner * 0.3f, 132f); text.style.fontSize = "${size}px"
        val need = (text.asDynamic().getBoundingClientRect().width as Double).toFloat() / (if (lastScale == 0f) 1f else lastScale)
        if (need > inner) text.style.fontSize = "${size * inner / need * 0.99f}px"
        fun h(c: String) = el(c)?.offsetHeight?.toFloat() ?: 0f
        val label = el("lb")!!; label.style.fontSize = ""; if (label.offsetWidth > inner) label.style.fontSize = "${26 * inner / label.offsetWidth * 0.99f}px"
        row = (el("dia")?.offsetTop ?: 0).toFloat(); val rowEnd = row + 48; foot = height - h("pe")
        if (wide) {
            // Baixo demais: o número encolhe até o que está embaixo dele não encostar no pé.
            val free = foot - rowEnd - h("rs") - label.offsetHeight - el("conta")!!.offsetHeight - 14; val tall = num.offsetHeight.toFloat()
            if (tall > free) text.style.fontSize = "${maxOf(40f, (window.getComputedStyle(text).fontSize.removeSuffix("px").toFloat()) * free / tall)}px"
        }
        val nh = num.offsetHeight.toFloat(); val lh = label.offsetHeight.toFloat()
        val why = el("conta")!!
        hintY = foot
        val whyUp = why.offsetHeight + (if (full) 0f else 8f); val labelUp = whyUp + lh + 2; val numUp = labelUp + nh + 6; val curUp = numUp + h("rs")
        val gap = if (full) 6f else 16f; val least = rowEnd + curUp; val room = maxOf(0f, if (wide) foot - rowEnd - 8 else hintY - least - gap)
        val slot = el("recado")!!; slot.classList.remove("curto"); slot.style.maxHeight = ""; slot.style.width = if (wide) "${inner}px" else ""; slotX = if (wide) inner + 20 else 0f
        if (slot.offsetHeight > room) { slot.classList.add("curto"); slot.style.maxHeight = "${room}px" }
        val b = if (wide) maxOf(least, foot - 6) else maxOf(least, minOf(height * half, hintY - gap - slot.offsetHeight - 8))
        numY = b - numUp; curY = b - curUp; labelY = b - labelUp; whyY = b - whyUp; slotY = if (wide) rowEnd + 8 else b + gap
        numTop = rowEnd - 2; labelTop = numTop + nh * 0.62f + 6; head = labelTop + lh * 0.74f + 14; whyX = width - 40 - why.offsetWidth
        // O olho mora na altura do cifrão, à direita; com a linha aberta, ao lado do valor pequeno.
        eyeY = numY - 41; eyeTop = numTop + nh * 0.31f - 24
        rest = if (full) height + 30 else b
        el("lin")?.style?.let { it.top = "${head}px"; it.height = "${foot - head}px"; it.paddingBottom = "24px" }
        if (fresh && !nav.line) center()
        fresh = false
        apply(state.t)
    }
    private var lastScale = 1f
    /** Celular deitado: o recado fica ao lado do número, e o puxador entre as telas e o Lançar. */
    private var wide = false; private var slotX = 0f
    private val whole get() = full || wide

    /** Hoje fica à vista ao abrir, com o que vem logo acima dele. */
    private fun center() { val list = el("lin") ?: return; val today = el("hj") ?: return; list.scrollTop = maxOf(0.0, today.offsetTop - height * 0.3) }

    fun apply(t: Float) {
        state.t = t
        if (t == 0f && raf == 0 && drag == null && !pulling) center()
        val y = edge(t); val curve = bulge(rate, height - y)
        el("bloco-vivo")?.querySelector("path")?.let { it.setAttribute("d", "M0 0H${width}V${y}Q${width / 2} ${y + curve * 2} 0 ${y}Z") }
        el("bloco-vivo")?.querySelector(".fio")?.setAttribute("d", if (t > 0f) "M0 ${y}Q${width / 2} ${y + curve * 2} $width $y" else "")
        raise(el("rs"), 0f, mix(curY, row, t), alpha = clamp(1 - t * 3))
        lastScale = mix(1f, 0.62f, t); raise(el("nu"), 0f, mix(numY, numTop, t), lastScale)
        raise(el("lb"), 0f, mix(labelY, labelTop, t), mix(1f, 0.74f, t))
        // Some embaixo e reaparece no alto: não atravessa o número.
        if (t < 0.5f) raise(el("conta"), 0f, mix(whyY, whyY - 78, t), alpha = clamp(1 - t * 6)) else raise(el("conta"), whyX, row, alpha = clamp(t * 4 - 3))
        val away = clamp(1 - t * 4)
        raise(el("recado"), slotX, mix(slotY, slotY - 66, t), alpha = away); raise(el("puxa"), 0f, -t * 90, alpha = away)
        raise(el("olho"), if (wide) -(width / 2) else 0f, mix(eyeY, eyeTop, t))
        root.mark("data-pe", whole && y > foot + 40)
        root.style.setProperty("--pe", "${clamp(t * 3 - 1.6f)}")
        el("trilho")?.style?.transform = "scaleY(${clamp((t - 0.12f) / 0.8f)})"
        val list = el("lin"); val top = list?.scrollTop ?: 0.0
        if (list != null) {
            // Só o que está à vista entra em sequência; o resto já nasce no lugar.
            val bottom = top + height; var seen = 0
            val rows = list.querySelectorAll(".it")
            val settled = t >= 1f && list.asDynamic().__pronta == true
            if (!settled) for (i in 0 until rows.length) {
                val r = rows.item(i) as HTMLElement; val at = r.offsetTop
                if (at > bottom) break
                if (at + r.offsetHeight < top) continue
                val p = rowIn(t, seen++); r.style.opacity = "$p"; r.style.transform = if (p >= 1f) "" else "translateY(${(1 - p) * 46}px)"
            }
            list.asDynamic().__pronta = t >= 1f
        }
        // A gota sai do amarelo, desce pela linha e pousa em Hoje.
        val p = dropAt(t); val drop = root.querySelector(".gota"); val today = el("hj")
        val falling = lit && p > 0f && p < 1f && today != null
        drop?.setAttribute("style", if (falling) "" else "display:none")
        if (falling) {
            val to = head + today!!.offsetTop + 32 - top.toFloat(); val at = mix(y, to, p * p); val wave = kotlin.math.sin(p * 3.14f)
            drop?.setAttribute("transform", "translate(31 $at) scale(${1 - 0.25f * wave} ${1 + 0.7f * wave})")
        }
        root.mark("data-pousou", p >= 1f)
        root.asDynamic().dataset.t = t
    }
}

@Composable
internal fun LitHome(engine: Engine, head: Headline, notices: List<Warning>, pages: LinePages, actions: Actions, nav: Nav) {
    val state = LocalHeroState.current
    if (head.ask != null) { AskHome(engine, head, notices, nav); return }
    val stage = remember { state.t = if (nav.line) 1f else 0f; HomeMotion(state, nav) }
    stage.full = head.light == Light.OFF || head.light == Light.ON && !dark(); stage.half = if (head.light == Light.SHORT) 0.5f else 0.57f; stage.lit = head.light == Light.ON
    remember(pages) { stage.fresh = true }
    var count by remember(pages) { mutableStateOf(pages.rows.size) }
    val open = nav.line

    LaunchedEffect(engine) {
        val from = state.shown; val to = head.cents
        if (calm || from == null || to == null || from == to) { state.shown = to; return@LaunchedEffect }
        // Espera o painel sair da frente: a mudança precisa ser vista.
        delay(220)
        glide(700, Motion.Glide) { t -> state.shown = if (t >= 1f) to else from + ((to - from) * t.toDouble()).toLong() }
    }
    LaunchedEffect(open) { stage.follow(open) }
    // Depois que a página muda, mede de novo; e outra vez quando a letra certa chegar.
    val big = head.word ?: plainMoney(state.shown ?: head.cents ?: 0)
    LaunchedEffect(engine, big, count, notices.size, notices.firstOrNull()?.text, head.hidden) { stage.measure() }
    LaunchedEffect(Unit) { kotlinx.browser.document.asDynamic().fonts?.ready?.then { stage.measure() } }
    DisposableEffect(Unit) { onDispose { stage.leave() } }
    BackHandler(open && nav.panels.isEmpty()) { stage.go(false) }

    val hidden = if (open) mapOf("inert" to "", "aria-hidden" to "true") else emptyMap()
    El("div", Look("heroi ${head.light.css}" + if (open) " aberta" else ""), setup = stage::attach) {
        El("div", Look("lin", "", if (open) emptyMap() else mapOf("inert" to "", "aria-hidden" to "true")), setup = { list ->
            stage.attachList(list)
            list.addEventListener("scroll", { if (list.scrollTop + list.clientHeight * 3 > list.scrollHeight && nav.line) list.asDynamic().__mais() })
        }, change = { it.asDynamic().__mais = { if (!pages.ended) { pages.more(80); count = pages.rows.size } } }) {
            El("div", Look("fila" + if (pages.ended) " fim" else "")) {
                El("i", Look("trilho"))
                pages.rows.subList(0, count).toList().forEach { row -> key(row.key) { RowView(row, nav) } }
            }
        }
        El("div", Look("bloco-vivo", "", mapOf("aria-hidden" to "true")), setup = { it.innerHTML = "<svg><path class=\"pano\"/><path class=\"fio\"/><circle class=\"gota\" r=\"9\" style=\"display:none\"/></svg>" })
        El("div", Look("mv dia titleSmall"), text = homeTitle(engine.today))
        El("div", Look("mv rs headlineMedium", "", mapOf("aria-hidden" to "true")), text = if (head.word == null) "R$" else "")
        val door = LocalDoor.current
        if (head.hidden) El("button", Look("mv nu", "", BUTTON + ("aria-label" to "Valores escondidos. Mostrar valores.")), click = { door.blink() }) { El("span", Look("ponto")) }
        else El("button", Look("mv nu", "", BUTTON + ("aria-label" to head.spoken.glued() + if (open) " Voltar para a tela acesa." else " Ver a conta.")), click = { if (nav.line) stage.go(false) else nav.open(Screen.Count) }) { El("span", Look("displayLarge"), text = big) }
        El("div", Look("mv lb", "", mapOf("aria-hidden" to "true")), text = head.label.glued())
        // Escondida, a conta também está: o caminho até ela some junto.
        El("button", Look("mv conta sob titleMedium" + if (head.hidden) " some" else "", "", BUTTON), text = "Ver a conta", click = { nav.open(Screen.Count) })
        El("div", Look("mv olho")) { EyeButton(tint = ON) }
        El("div", Look("mv recado", "", hidden)) {
            El("p", Look("frase"), text = head.phrase.glued())
            notices.firstOrNull()?.let { w ->
                El("p", Look("aviso bodyLarge"), text = w.text.whole())
                El("div", Look("acoes")) {
                    w.action?.let { El("button", Look("sob titleMedium", "", BUTTON), text = it, click = w.run) }
                    secondOf(notices, engine, actions, nav)?.let { (text, run) -> El("button", Look("sob titleMedium", "", BUTTON), text = text, click = run) }
                }
            }
        }
        Foot(nav) { El("button", Look("puxa titleMedium", "", BUTTON + hidden), click = { stage.go(true) }) { El("i"); El("span", text = "Ver a linha") } }
    }
}

private val ON = androidx.compose.ui.graphics.Color.theme("var(--on-hero)")
private fun dark() = when (runCatching { window.localStorage.getItem("tema") }.getOrNull()) { "claro" -> false; "escuro" -> true; else -> window.matchMedia("(prefers-color-scheme: dark)").matches }

@Composable
private fun RowView(row: LineRow, nav: Nav) {
    val kind = when (row.kind) { LineRow.Kind.TODAY -> "dia-l hj"; LineRow.Kind.DAY -> "dia-l"; LineRow.Kind.ENTRY -> "sm"; LineRow.Kind.NOTE -> "sm nota"; LineRow.Kind.AFTER -> "depois"; LineRow.Kind.INCOME -> "entra"; LineRow.Kind.COMING -> "" }
    val run = row.open
    El(if (run != null) "button" else "div", Look("it $kind", "", if (run != null) BUTTON else emptyMap()), click = run?.let { { it(nav) } }) {
        if (row.kind == LineRow.Kind.INCOME) El("span", Look("marca-l", "", mapOf("aria-hidden" to "true")), setup = { it.innerHTML = "<svg viewBox=\"60 60 392 392\"><path fill=\"none\" stroke=\"currentColor\" stroke-width=\"82.3\" d=\"M332.1 167.9A124.6 124.6 0 1 0 332.1 344.1\"/><circle cx=\"373\" cy=\"256\" r=\"50\"/></svg>" })
        else if (row.kind != LineRow.Kind.ENTRY && row.kind != LineRow.Kind.NOTE && row.kind != LineRow.Kind.AFTER) El("u", Look("", "", mapOf("aria-hidden" to "true")))
        El("span", Look("txt")) { El("span", Look("t"), text = row.title); row.meta?.let { El("small", text = it.glued()) } }
        row.money?.let { El("b", text = it) }
    }
}

/** O pé: "Ver a linha" à esquerda, para quem não desliza, e o botão de lançar. Os lugares do app ficam no menu do alto. */
@Composable
private fun Foot(nav: Nav, pull: @Composable () -> Unit = { El("span") }) = El("div", Look("pe")) {
    pull()
    El("button", Look("lanca titleMedium", "", BUTTON), text = "Lançar", click = { nav.open(Panel.Add()) })
}

/** Marca fora do class, que é do Compose e se refaz quando a linha abre. */
private fun HTMLElement.mark(name: String, on: Boolean) { if (on) setAttribute(name, "") else removeAttribute(name) }

/** Ainda sem valor do dia: uma pergunta e um botão. */
@Composable
private fun AskHome(engine: Engine, head: Headline, notices: List<Warning>, nav: Nav) {
    val state = LocalHeroState.current
    SideEffect { state.shown = null; state.t = 0f; nav.line = false }
    El("div", Look("heroi esperando")) {
        El("div", Look("mv dia titleSmall"), text = homeTitle(engine.today))
        El("div", Look("pergunta")) {
            El("h1", Look("displaySmall"), text = head.word)
            El("p", Look("bodyLarge"), text = head.phrase.glued())
            El("button", Look("botao titleSmall", "", BUTTON), text = head.ask, click = { askFor(engine, nav) })
            if (notices.isNotEmpty()) El("button", Look("sob titleMedium", "", BUTTON), text = if (notices.size == 1) "Ver 1 aviso" else "Ver os ${notices.size} avisos", click = { nav.open(Panel.Notices) })
        }
        Foot(nav)
    }
}
