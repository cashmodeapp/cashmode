package com.invisia.financeiro.app

import kotlinx.browser.window

/** O banco do navegador, com uma gaveta só: o livro inteiro em texto, e o que havia antes de cada restauração, em pilha. */
internal object Store {
    const val NOW = "atual"
    /** Até a 0.4.1 só cabia um livro anterior, aqui. Ele fica no fundo da pilha. */
    private const val OLD = "antes"
    private const val STACK = "antes-pilha"
    private const val KEEP = 5
    private var db: dynamic = null
    var failed: () -> Unit = {}

    /** Entrega o texto guardado, nulo se não há, e se o banco não abriu. */
    fun open(then: (text: String?, failed: Boolean) -> Unit) {
        var done = false
        fun answer(text: String?, bad: Boolean) { if (!done) { done = true; then(text, bad) } }
        try {
            val ask = window.asDynamic().indexedDB.open("app-financeiro", 1)
            ask.onupgradeneeded = { ask.result.createObjectStore("livro"); Unit }
            ask.onerror = { answer(null, true) }
            ask.onsuccess = { db = ask.result; read(NOW, { answer(null, true) }) { answer(it, false) } }
        } catch (_: Throwable) { answer(null, true) }
    }

    fun read(key: String, bad: () -> Unit = {}, then: (String?) -> Unit) {
        try {
            val ask = db.transaction("livro", "readonly").objectStore("livro").get(key)
            ask.onsuccess = { then(ask.result.unsafeCast<String?>()) }
            ask.onerror = { bad() }
        } catch (_: Throwable) { bad() }
    }

    fun write(key: String, text: String?, done: () -> Unit = {}) {
        try {
            val t = db.transaction("livro", "readwrite")
            if (text == null) t.objectStore("livro").delete(key) else t.objectStore("livro").put(text, key)
            t.oncomplete = { done() }
            t.onerror = { failed() }
            t.onabort = { failed() }
        } catch (_: Throwable) { failed() }
    }

    /** Mexe na pilha e no livro em uma gravação só: ou muda tudo, ou nada muda. [change] recebe a pilha e devolve o livro novo; nulo desiste. */
    private fun swap(change: (MutableList<String>) -> String?, bad: () -> Unit, done: (String?) -> Unit) {
        try {
            val t = db.transaction("livro", "readwrite"); val s = t.objectStore("livro")
            var now: String? = null
            t.oncomplete = { done(now) }
            t.onerror = { bad() }
            t.onabort = { bad() }
            // Erro no meio cancela a gravação inteira: o livro de antes fica como estava.
            fun safely(step: () -> Unit) { try { step() } catch (_: Throwable) { t.abort() } }
            val old = s.get(OLD)
            old.onsuccess = {
                val ask = s.get(STACK)
                ask.onsuccess = { safely {
                    val stack = (listOfNotNull(old.result.unsafeCast<String?>()) + (ask.result.unsafeCast<Array<String>?>()?.toList() ?: emptyList())).toMutableList()
                    now = change(stack)
                    if (now != null) {
                        s.delete(OLD)
                        if (stack.isEmpty()) s.delete(STACK) else s.put(stack.takeLast(KEEP).toTypedArray(), STACK)
                        s.put(now, NOW)
                    }
                }; Unit }
                Unit
            }
        } catch (_: Throwable) { bad() }
    }

    fun restore(before: String, now: String, bad: () -> Unit, done: () -> Unit) = swap({ it.add(before); now }, bad) { done() }

    /** Entrega o livro de antes da última restauração, já gravado; nulo se não há. O que não [opens] fica onde está. */
    fun undo(opens: (String) -> Boolean, bad: () -> Unit, done: (String?) -> Unit) = swap({ it.removeLastOrNull()?.also { t -> check(opens(t)) } }, bad, done)

    fun clear(done: () -> Unit) {
        try {
            val t = db.transaction("livro", "readwrite"); t.objectStore("livro").clear()
            t.oncomplete = { done() }; t.onerror = { failed() }; t.onabort = { failed() }
        } catch (_: Throwable) { failed() }
    }
}
