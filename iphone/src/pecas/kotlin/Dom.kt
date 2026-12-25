package com.invisia.financeiro.web

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ComposeNode
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event

/** Liga o Compose às etiquetas da página: cada nó é um elemento de HTML. */
internal class DomApplier(root: HTMLElement) : AbstractApplier<HTMLElement>(root) {
    override fun insertTopDown(index: Int, instance: HTMLElement) {}
    override fun insertBottomUp(index: Int, instance: HTMLElement) { current.insertBefore(instance, current.childNodes.item(index)) }
    override fun remove(index: Int, count: Int) = repeat(count) { current.childNodes.item(index)?.let { current.removeChild(it) } }
    override fun move(from: Int, to: Int, count: Int) {
        val moving = (0 until count).map { current.childNodes.item(from + it)!! }
        moving.forEach { current.removeChild(it) }
        val before = current.childNodes.item(if (from > to) to else to - count)
        moving.forEach { current.insertBefore(it, before) }
    }
    override fun onClear() { root.textContent = "" }
}

/** Começa a desenhar dentro de [root]. Uma mudança de estado redesenha só o que depende dela, no próximo quadro. */
fun mount(root: HTMLElement, content: @Composable () -> Unit) {
    // Só pede quadro quando alguém espera por um: com a tela parada, o aparelho descansa.
    lateinit var clock: BroadcastFrameClock
    clock = BroadcastFrameClock { window.requestAnimationFrame { clock.sendFrame((it * 1_000_000).toLong()) } }
    val scope = CoroutineScope(Dispatchers.Main + clock)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
    var asked = false
    Snapshot.registerGlobalWriteObserver { if (!asked) { asked = true; scope.launch { asked = false; Snapshot.sendApplyNotifications() } } }
    Composition(DomApplier(root), recomposer).setContent(content)
}

/** O que um elemento precisa saber. Comparado por valor: igual ao de antes, a página não é tocada. */
data class Look(val classes: String = "", val style: String = "", val attrs: Map<String, String> = emptyMap())

@Composable
fun El(tag: String, look: Look = Look(), text: String? = null, click: (() -> Unit)? = null, setup: (HTMLElement) -> Unit = {}, change: (HTMLElement) -> Unit = {}, content: @Composable () -> Unit = {}) =
    ComposeNode<HTMLElement, DomApplier>(
        factory = { (document.createElement(tag) as HTMLElement).also(setup) },
        update = {
            set(look) { new ->
                val old = asDynamic().__look.unsafeCast<Look?>()
                asDynamic().__look = new
                if (old?.classes != new.classes) setAttribute("class", new.classes)
                if (old?.style != new.style) setAttribute("style", new.style)
                old?.attrs?.keys?.forEach { if (it !in new.attrs) removeAttribute(it) }
                new.attrs.forEach { (k, v) -> if (old?.attrs?.get(k) != v) setAttribute(k, v) }
            }
            set(text) { if (it != null && it != textContent) textContent = it }
            set(click) { listen(this, it) }
            set(change) { it(this) }
        },
        content = content,
    )

private fun clickOf(el: HTMLElement): (() -> Unit)? = el.asDynamic().__click.unsafeCast<(() -> Unit)?>()
private fun keyOf(e: Event): String = (e.asDynamic().key as? String).orEmpty()

private fun listen(el: HTMLElement, run: (() -> Unit)?) {
    el.asDynamic().__click = run
    if (run == null || el.asDynamic().__listening == true) return
    el.asDynamic().__listening = true
    el.addEventListener("click", { e: Event -> val go = clickOf(el); if (go != null) { e.stopPropagation(); go() } })
    el.addEventListener("keydown", { e: Event ->
        val go = clickOf(el)
        if (go != null && e.target == el && el.tagName != "BUTTON" && (keyOf(e) == "Enter" || keyOf(e) == " ")) { e.preventDefault(); go() }
    })
}

/** O celular pede menos movimento? Então tudo aparece pronto. */
val calm: Boolean get() = window.matchMedia("(prefers-reduced-motion: reduce)").matches
