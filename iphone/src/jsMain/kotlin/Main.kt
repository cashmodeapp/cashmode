@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package com.invisia.financeiro.app

import androidx.activity.compose.BackStack
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.invisia.financeiro.app.ui.Door
import com.invisia.financeiro.app.ui.Eye
import com.invisia.financeiro.app.ui.FinanceiroApp
import com.invisia.financeiro.app.ui.LocalDoor
import com.invisia.financeiro.web.mount
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement

const val VERSION = "0.6.0"

fun main() {
    // Só no navegador. No Node, os testes importam este mesmo arquivo.
    if (js("typeof document === 'undefined'") as Boolean) return
    Store.open { old, failed ->
        val app = LedgerApp(old, failed)
        document.addEventListener("keydown", { if (it.asDynamic().key == "Escape" && BackStack.back()) it.preventDefault() })
        // Sem isto o Safari não mostra que o botão foi tocado.
        document.addEventListener("touchstart", {}, js("({passive:true})"))
        document.addEventListener("visibilitychange", { if (document.asDynamic().hidden != true) { app.catchUp(); app.refreshDay() } })
        val v = window.asDynamic().visualViewport
        if (v != null) {
            // O teclado do iPhone cobre a página em vez de encolhê-la: o painel sobe o mesmo tanto.
            val fit = { document.documentElement.unsafeCast<HTMLElement>().style.setProperty("--teclado", "${maxOf(0.0, window.innerHeight - (v.height as Double) - (v.offsetTop as Double))}px") }
            v.addEventListener("resize", fit); v.addEventListener("scroll", fit)
        }
        val root = document.getElementById("app") as HTMLElement
        root.textContent = ""
        // A trava não existe aqui: falta testar em um iPhone de verdade. O nome, sim.
        val door = object : Door {
            override val returning = window.asDynamic().volta == true
            private fun has(key: String) = runCatching { window.localStorage.getItem(key) == "1" }.getOrDefault(false)
            private fun put(key: String, on: Boolean) { runCatching { if (on) window.localStorage.setItem(key, "1") else window.localStorage.removeItem(key) } }
            override var hidden: Boolean get() = has("olho"); set(value) = put("olho", value)
            private var opens by mutableStateOf(has("abre-escondido"))
            override var opensHidden: Boolean get() = opens; set(value) { opens = value; put("abre-escondido", value) }
            private var look by mutableStateOf(runCatching { window.localStorage.getItem("tema") }.getOrNull() ?: "auto")
            override var theme: String
                get() = look
                set(value) { look = value; runCatching { if (value == "auto") window.localStorage.removeItem("tema") else window.localStorage.setItem("tema", value) }; window.asDynamic().tema(value) }
            /** "Apagar tudo": as escolhas voltam ao começo também na tela aberta, e não só na próxima vez. */
            fun forget() { opens = false; look = "auto"; window.asDynamic().tema("auto"); Eye.shut = false }
        }
        app.onReset = { door.forget() }
        // O olho volta como estava; com "Abrir com valores escondidos", volta sempre fechado. Voltar depois de um minuto conta como abrir de novo.
        Eye.shut = door.opensHidden || door.hidden
        var left = 0.0
        document.addEventListener("visibilitychange", { if (document.asDynamic().hidden == true) left = window.performance.now() else if (left != 0.0 && window.performance.now() - left > 60_000 && door.opensHidden) Eye.shut = true })
        mount(root) { CompositionLocalProvider(LocalDoor provides door) { FinanceiroApp(app.engine, app.notes, app.notice, app.nav, app, app, VERSION, app::run, app::noticeShown) } }
        window.asDynamic().navigator.storage?.persist?.call(window.asDynamic().navigator.storage)
        window.asDynamic().pronto = true
        window.requestAnimationFrame { window.asDynamic().abertura() }
    }
}
