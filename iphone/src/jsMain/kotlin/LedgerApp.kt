package com.invisia.financeiro.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.invisia.financeiro.app.ui.Actions
import com.invisia.financeiro.app.ui.Change
import com.invisia.financeiro.app.ui.FileActions
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.app.ui.copyName
import com.invisia.financeiro.app.ui.localToday
import com.invisia.financeiro.app.ui.refusedCopy
import com.invisia.financeiro.app.ui.savedWords
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.export.Spreadsheet
import com.invisia.financeiro.web.Livro
import java.io.ByteArrayOutputStream
import java.io.StringWriter
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement

class NoticeAction(val label: String, val run: () -> Unit)
private var notices = 0L
/** A faixa no rodapé: o efeito do que foi feito e o que dá para fazer com ele. */
class Notice(val text: String, val actions: List<NoticeAction> = emptyList(), val id: Long = maxOf(notices + 1, (kotlin.js.Date.now() * 1_000_000).toLong()).also { notices = it })

/** Liga as telas ao livro do iPhone, com as mesmas mensagens do LedgerViewModel do Android. Não faz conta: todo número sai do [Engine]. */
class LedgerApp(old: String?, failed: Boolean) : Actions, FileActions {
    val nav = Nav()
    private var livro = Livro(save = ::save)
    private var today = LocalDate.parse(localToday())
    var engine by mutableStateOf(Engine(livro.book, today)); private set
    var notes by mutableStateOf(livro.notes); private set
    var notice by mutableStateOf<Notice?>(null); private set

    init {
        Store.failed = { say("Não consegui gravar. Veja o espaço livre e salve uma cópia em Ajustes.") }
        if (failed) say("Este navegador não deixa guardar dados. O que você lançar aqui se perde ao fechar.")
        // Texto que não abre fica guardado à parte, nunca é trocado calado por um livro vazio.
        else if (old != null && !livro.load(old, keep = false, foreign = false)) { Store.write("estragado", old); say("Não consegui abrir seus dados. Guardei o arquivo e comecei vazio: restaure uma cópia em Ajustes.", NoticeAction("Salvar o arquivo") { hand("app-financeiro-nao-abriu.json", "application/json", old) { say("Arquivo salvo.") } }) }
        show()
        midnight()
    }

    /** O último texto gravado por esta janela. Se o guardado for outro, outra janela mexeu: vale o dela. */
    private var saved = old
    private fun save(text: String) { saved = text; Store.write(Store.NOW, text) }
    fun catchUp() = Store.read(Store.NOW) { now ->
        if (now == saved) return@read
        saved = now
        if (now == null || !livro.load(now, keep = false, foreign = false)) livro = Livro(save = ::save)
        show()
    }
    private fun show() { engine = Engine(livro.book, today); notes = livro.notes }
    private fun midnight() { val now = kotlin.js.Date(); window.setTimeout({ refreshDay(); midnight() }, (kotlin.js.Date(now.getFullYear(), now.getMonth(), now.getDate() + 1).getTime() - now.getTime()).toInt() + 500) }
    fun refreshDay() { val now = LocalDate.parse(localToday()); if (now != today) { today = now; show() } }

    fun noticeShown(id: Long) { if (notice?.id == id) notice = null }
    private fun say(text: String, vararg actions: NoticeAction) { notice = Notice(text, actions.toList()) }
    override fun say(text: String) = say(text, *emptyArray())

    /** Toda gravação passa aqui: se falhar, a pessoa fica sabendo em vez de perder o lançamento calada. */
    private fun act(block: () -> Unit) {
        try { block() } catch (e: IllegalArgumentException) { say(e.message ?: "Confira os dados") } catch (e: Throwable) { console.error(e.stackTraceToString()); say("Não consegui gravar. Tente de novo.") }
        show()
    }
    fun run(action: NoticeAction) = act { action.run() }

    override fun add(entries: List<Entry>, rest: Planned?, then: () -> Unit) = act {
        val engine = engine
        val ready = entries.map(engine::prepare)
        val entry = ready.first()
        val (id, later) = livro.together { livro.addTogether(ready).first() to rest?.let { it.copy(id = livro.savePlanned(it)) } }
        show(); then()
        nav.settledAccount = null
        val remove = NoticeAction("Desfazer") { livro.together { livro.delete(id); later?.let { livro.savePlanned(it.copy(archived = true)) } } }
        val card = entry.kind == EntryKind.CARD_PURCHASE
        val over = engine.with(ready).overview().remainingToday < 0 && (entry.kind == EntryKind.EXPENSE || card) && entry.date == engine.today && !entry.outsideDay && entry.plannedId == null
        val text = if (justRepeated(entry)) "Você já lançou um igual agora há pouco." else savedWords(engine, ready)
        when {
            ready.size == 1 && engine.mayBeInBalance(entry) && entry.plannedId == null ->
                say(text, remove, NoticeAction(if (card) "Já estava na fatura" else "Já estava no saldo") { livro.expand(id, engine.alreadyInBalance(entry)); say(if (card) "Certo: a fatura não mudou." else "Certo: o saldo não mudou.") })
            over -> say(text, remove, NoticeAction("Foi fora do comum") { livro.update(entry.copy(id = id, outsideDay = true)); say("Certo: o peso se divide pelos dias.") })
            else -> say(text, remove)
        }
    }

    private var last: Pair<Entry, Double>? = null
    /** Mesmo valor, origem e data em menos de 2 minutos: avisa, não impede. */
    private fun justRepeated(entry: Entry): Boolean {
        val now = kotlin.js.Date.now()
        val same = last?.let { (before, at) -> now - at < 120_000 && before.copy(description = "", categoryId = null) == entry.copy(description = "", categoryId = null) } == true
        last = entry to now
        return same
    }

    override fun addQuietly(entries: List<Entry>, message: String, then: () -> Unit) = act {
        if (entries.isNotEmpty()) {
            val ids = livro.together { entries.map { livro.add(it) } }
            say(message, NoticeAction("Desfazer") { livro.together { ids.forEach { livro.delete(it) } } })
        } else say(message)
        show(); then()
    }
    override fun addGroups(groups: List<List<Entry>>, message: String, then: () -> Unit) = act {
        val real = groups.filter { it.isNotEmpty() }
        if (real.isNotEmpty()) {
            val ids = livro.together { real.map { livro.addTogether(it).first() } }
            show(); then()
            say(message, NoticeAction("Desfazer") { livro.together { ids.forEach { livro.delete(it) } } })
        }
    }
    override fun addLinked(entries: List<Entry>, message: String) = act { val id = livro.addTogether(entries).first(); say(message, NoticeAction("Desfazer") { livro.delete(id) }) }

    override fun update(entry: Entry, keep: List<Entry>, then: () -> Unit) = act {
        livro.together {
            if (livro.update(entry)) {
                val kept = keep.map { livro.add(it) }
                say("Mudança salva.", NoticeAction("Desfazer") { livro.together { livro.undo(entry.id); kept.forEach { livro.delete(it) } } })
            }
        }
        show(); then()
    }
    override fun updateLinked(entry: Entry, mates: List<Entry>) = act { if (livro.update(entry, mates)) say("Mudança salva.", NoticeAction("Desfazer") { livro.undo(entry.id) }) }
    override fun delete(entry: Entry, keep: List<Entry>) = act {
        val before = engine
        livro.together {
            if (!livro.delete(entry.id)) return@together
            val kept = keep.map { livro.add(it) }
            // Voltou a pendência inteira: o "(resto)" dela não pode continuar somando.
            val rest = before.restOf(entry)?.also { livro.savePlanned(it.copy(archived = true)) }
            val text = if (entry.plannedId != null || entry.kind == EntryKind.STATEMENT_PAYMENT) "Excluído. Voltou a ficar pendente." else "Excluído."
            say(text, NoticeAction("Desfazer") { livro.together { livro.restore(entry.id); kept.forEach { livro.delete(it) }; rest?.let { livro.savePlanned(it) } } })
        }
    }
    override fun restore(id: Long, keep: List<Entry>) = act { livro.together { if (livro.restore(id)) { keep.forEach { livro.add(it) }; say("Trazido de volta.") } } }

    private fun institutionId(name: String): Long? {
        val clean = name.trim().ifEmpty { return null }
        return livro.book.institutions.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.id ?: livro.saveInstitution(Institution(0, clean))
    }
    override fun saveAccount(account: Account, bank: String?, then: (Long) -> Unit) = act { val id = livro.together { livro.saveAccount(if (bank == null) account else account.copy(institutionId = institutionId(bank))) }; show(); then(id) }
    override fun saveCard(card: Card, bank: String?, openings: List<Entry>, then: (Long) -> Unit) = act {
        val id = livro.together { livro.saveCard(if (bank == null) card else card.copy(institutionId = institutionId(bank))).also { id -> openings.filter { it.amount > 0 }.forEach { livro.add(it.copy(cardId = id)) } } }
        show(); then(id)
    }
    override fun saveCategory(category: Category, then: (Long) -> Unit) = act { val id = livro.saveCategory(category); show(); then(id) }
    override fun savePlanned(planned: Planned, then: () -> Unit) = act { livro.savePlanned(planned); show(); then() }
    override fun change(message: String, change: Change, then: (Source) -> Unit) = act {
        val was = engine
        val before = livro.book
        var made = Source()
        livro.together {
            val bank = change.bank?.let(::institutionId)
            val accounts = change.accounts.map { a -> (if (change.bank != null) a.copy(institutionId = bank) else a).let { it.copy(id = livro.saveAccount(it)) } }
            val newAccount = accounts.firstOrNull { a -> before.accounts.none { it.id == a.id } }?.id
            val cards = change.cards.map { c -> (if (change.bank != null) c.copy(institutionId = bank) else c).let { if (it.payFromAccountId == 0L) it.copy(payFromAccountId = newAccount) else it }.let { it.copy(id = livro.saveCard(it)) } }
            val newCard = cards.firstOrNull { c -> before.cards.none { it.id == c.id } }?.id
            val planned = change.planned.map { it.copy(id = livro.savePlanned(it)) }
            val dropped = change.drop.filter { livro.delete(it.id) }
            val newPlanned = planned.firstOrNull { p -> before.planned.none { it.id == p.id } }?.id
            val ready = change.add.map { e -> e.copy(cardId = if (e.cardId == 0L) newCard else e.cardId, accountId = if (e.accountId == 0L) newAccount else e.accountId, plannedId = if (e.plannedId == 0L) newPlanned else e.plannedId) }
            val added = ready.map { livro.add(it) }
            val back = change.back(before, Change(accounts.filter { it.id == newAccount }, cards.filter { it.id == newCard }, planned.filter { p -> before.planned.none { it.id == p.id } }))
            // A cobrança que já aconteceu pode estar no saldo ou na fatura que a pessoa informou hoje.
            val charged = ready.singleOrNull()?.takeIf { it.plannedId != null && was.mayBeInBalance(it) }
            val inside = charged?.let { e -> NoticeAction(if (e.cardId != null) "Já estava na fatura" else "Já estava no saldo") { livro.expand(added.single(), was.alreadyInBalance(e)); say(if (e.cardId != null) "Certo: a fatura não mudou." else "Certo: o saldo não mudou.") } }
            say(message, *listOfNotNull(NoticeAction("Desfazer") {
                livro.together {
                    added.forEach { livro.delete(it) }; dropped.forEach { livro.restore(it.id) }
                    back.accounts.forEach { livro.saveAccount(it) }; back.cards.forEach { livro.saveCard(it) }; back.planned.forEach { livro.savePlanned(it) }
                }
            }, inside).toTypedArray())
            made = Source(newAccount, newCard)
        }
        show(); then(made)
    }
    override fun replacePlanned(old: Planned, new: Planned, keep: List<PlannedOverride>) = act {
        val before = livro.book.overrides
        val id = livro.together {
            keep.forEach { livro.saveOverride(it) }
            if (new.id != old.id) livro.savePlanned(old.copy(archived = true))
            livro.savePlanned(new)
        }
        say(if (new.archived) "${old.name} saiu." else "Mudança salva.", NoticeAction("Desfazer") {
            livro.together {
                if (id != old.id) livro.savePlanned(new.copy(id = id, archived = true))
                livro.savePlanned(old)
                keep.forEach { k -> livro.saveOverride(before.firstOrNull { it.plannedId == k.plannedId && it.date == k.date } ?: PlannedOverride(k.plannedId, k.date)) }
            }
        })
    }
    override fun changeOnce(value: PlannedOverride, before: PlannedOverride?, message: String) = act { livro.saveOverride(value); say(message, NoticeAction("Desfazer") { livro.saveOverride(before ?: PlannedOverride(value.plannedId, value.date)) }) }

    override fun note(name: String, value: String) = act { livro.note(name, value) }
    override fun setCut(cut: DayCut) = note("corte", cut.name)
    override fun setLevel(on: Boolean) = note("nivelar", if (on) "1" else "0")
    override fun setOrganize(on: Boolean) = note("organizar", if (on) "1" else "0")
    override fun setStep(percent: Int) = note("passo_do_mes", percent.toString())
    override fun setSpreadUntil(date: LocalDate?) = note("durar_ate", date?.toString().orEmpty())
    private fun writeGoal(g: Goal) = livro.note("meta-${g.accountId}", "${g.target}|${g.until?.toString().orEmpty()}")
    override fun saveGoal(goal: Goal, then: () -> Unit) = act { writeGoal(goal); show(); then() }
    override fun removeGoal(goal: Goal) = act { livro.note("meta-${goal.accountId}", ""); say("Meta tirada. O dinheiro continua na conta.", NoticeAction("Desfazer") { writeGoal(goal) }) }

    /** O que o app guarda neste aparelho fora do livro: a abertura já vista, o olho, "Abrir com valores escondidos" e a aparência. "Apagar tudo" tira os quatro. */
    private val DEVICE_KEYS = listOf("abertura", "olho", "abre-escondido", "tema")

    /** Quem guarda as escolhas do aparelho em memória (a porta) esquece junto. */
    var onReset: () -> Unit = {}

    /** Apaga tudo de verdade, até o que foi guardado antes de restaurar. Não tem volta. */
    override fun reset() {
        livro = Livro(save = ::save)
        last = null
        nav.reset(); nav.life++
        saved = null
        // O que é deste aparelho sai junto, cada coisa pelo nome: o endereço pode ser dividido com outras páginas, e limpar tudo de uma vez apagaria o que é delas.
        DEVICE_KEYS.forEach { key -> try { window.localStorage.removeItem(key) } catch (_: Throwable) { } }
        onReset()
        Store.clear { say("Tudo apagado. O app está como novo.") }
        show()
    }

    // ---------------------------------------------------------------- arquivos

    private fun export(name: String, month: YearMonth?, year: Int, csv: Boolean) = act {
        if (csv) StringWriter().also { w -> if (month != null) Spreadsheet.writeMonthCsv(engine, month, w) else Spreadsheet.writeYearCsv(engine, year, w) }.let { hand("$name.csv", "text/csv", it.toString()) { say("Planilha salva.") } }
        else ByteArrayOutputStream().also { o -> if (month != null) Spreadsheet.writeMonth(engine, month, o) else Spreadsheet.writeYear(engine, year, o) }.let { hand("$name.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", it.toByteArray()) { say("Planilha salva.") } }
    }
    override fun exportMonth(month: YearMonth, csv: Boolean) = export("financas-$month", month, month.year, csv)
    override fun exportYear(year: Int, csv: Boolean) = export("financas-$year", null, year, csv)
    override fun openLink(url: String) { window.open(url, "_blank", "noopener,noreferrer") }
    /** Os textos de licença moram na pasta licencas/ do próprio app, guardada no aparelho com o resto: abrem sem internet. Só os nomes da lista. */
    override fun readLicense(file: String, then: (String?) -> Unit) {
        if (com.invisia.financeiro.app.ui.LICENSE_DOCS.none { it.file == file }) return then(null)
        try {
            window.asDynamic().fetch("licencas/$file").then({ r: dynamic -> if (r.ok == true) r.text().then({ t: dynamic -> then(t as? String) }, { _: dynamic -> then(null) }) else then(null) }, { _: dynamic -> then(null) })
        } catch (_: Throwable) { then(null) }
    }
    override fun backup() = act { hand("${copyName(today)}.json", "application/json", livro.toText()) { note("ultima_copia", today.toString()); say("Cópia salva.") } }

    /** Abre a folha de compartilhar do iPhone, com "Salvar em Arquivos". Sem ela, baixa. Só conta como salvo se a pessoa concluiu. */
    private fun hand(name: String, type: String, content: Any, done: () -> Unit) {
        val kind = js("({})"); kind.type = type
        val file = js("(function(c,n,k){return new File([c],n,k)})")(content, name, kind)
        val navigator = window.asDynamic().navigator
        val pack = js("({})"); pack.files = arrayOf(file)
        val touch = js("matchMedia('(pointer: coarse)').matches") as Boolean
        if (touch && navigator.canShare != null && navigator.canShare(pack) == true) {
            navigator.share(pack).then({ done() }, { e: dynamic -> if (e.name != "AbortError") download(file, name, done) })
        } else download(file, name, done)
    }
    private fun download(file: dynamic, name: String, done: () -> Unit) {
        val url = window.asDynamic().URL.createObjectURL(file) as String
        val a = document.createElement("a") as HTMLElement
        a.setAttribute("href", url); a.setAttribute("download", name); document.body!!.appendChild(a); a.click(); a.remove()
        window.setTimeout({ window.asDynamic().URL.revokeObjectURL(url) }, 60_000)
        done()
    }

    override fun restore() {
        val input = document.createElement("input").asDynamic()
        input.type = "file"; input.accept = ".json,.db,application/json,application/octet-stream"; input.style.display = "none"
        input.onchange = { val f = input.files[0]; input.remove(); if (f != null) f.text().then({ t: String -> bring(t) }, { _: dynamic -> say("Não consegui ler o arquivo.") }); Unit }
        document.body!!.appendChild(input.unsafeCast<HTMLElement>()); input.click()
    }

    override fun pickStatement(then: (String, ByteArray?) -> Unit) {
        val input = document.createElement("input").asDynamic()
        input.type = "file"; input.accept = ".ofx,.csv,.txt,text/csv,text/plain,application/x-ofx,application/octet-stream"; input.style.display = "none"
        input.onchange = {
            val f = input.files[0]; input.remove()
            if (f != null) {
                val name = (f.name as? String) ?: "arquivo"
                // Arquivo maior que o limite nem é lido.
                if ((f.size as Number).toDouble() > com.invisia.financeiro.export.StatementReader.MAX_BYTES) then(name, null)
                else f.arrayBuffer().then({ b: dynamic -> val a = js("new Int8Array(b)"); then(name, ByteArray(a.length as Int) { i -> a[i] as Byte }) }, { _: dynamic -> then(name, null) })
            }
            Unit
        }
        document.body!!.appendChild(input.unsafeCast<HTMLElement>()); input.click()
    }

    internal fun bring(text: String) {
        // Lê e confere à parte. O livro da tela só troca depois que o aparelho gravou o novo e o de antes, juntos.
        val next = Livro()
        if (!next.load(text, keep = false)) return say(refusedCopy(text.take(200)))
        next.note(BEFORE, today.toString())
        // O que fica no app é o que está no arquivo: a cópia mais nova é a que acabou de chegar.
        next.note("ultima_copia", today.toString())
        val now = next.toText()
        Store.restore(livro.toText(), now, { say("Não consegui trazer a cópia. Nada foi mudado. Veja o espaço livre e tente de novo.") }) {
            take(now)
            val live = livro.book.entries.filter { !it.deleted }
            say("Cópia restaurada: ${live.size} lançamentos${live.maxOfOrNull { it.date }?.let { ", até ${shortDate(it)}" }.orEmpty()}.", NoticeAction("Desfazer") { undoRestore() })
        }
    }
    override fun undoRestore() = Store.undo({ Livro().load(it, keep = false, foreign = false) }, { say("Não consegui voltar. Nada foi mudado.") }) { old ->
        if (old != null) { take(old); say("Voltou ao que era.") } else say("Não achei o que havia antes.")
    }
    /** Põe na tela o que já está gravado. */
    private fun take(text: String) { saved = text; livro.load(text, keep = false, foreign = false); nav.life++; show() }
    private companion object { const val BEFORE = "antes_restaurar" }
}
