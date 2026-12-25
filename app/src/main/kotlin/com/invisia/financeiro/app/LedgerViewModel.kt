package com.invisia.financeiro.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.invisia.financeiro.app.ui.Actions
import com.invisia.financeiro.app.ui.Change
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.app.ui.refusedCopy
import com.invisia.financeiro.app.ui.savedWords
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.export.Spreadsheet
import com.invisia.financeiro.ledger.DailySummary
import com.invisia.financeiro.ledger.LedgerRepository
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Um botão da faixa. */
class NoticeAction(val label: String, val run: suspend () -> Unit)

/** A faixa no rodapé: o efeito do que foi feito e o que dá para fazer com ele. */
class Notice(val text: String, val actions: List<NoticeAction> = emptyList(), val id: Long = System.nanoTime())

/** Liga as telas ao livro-caixa. Não faz conta: todo número sai do [Engine]. */
class LedgerViewModel(app: Application) : AndroidViewModel(app), Actions {

    val nav = Nav()

    private val repo = LedgerRepository.get(app)
    private val today = MutableStateFlow(LocalDate.now())

    /** Nulo só enquanto o banco abre. */
    val engine: StateFlow<Engine?> = combine(repo.book, today) { book, day -> Engine(book, day) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val daily: StateFlow<DailySummary> = repo.dailySummary.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DailySummary())

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice

    init {
        // Aparelho novo, com a cópia restaurada, ainda não tem o horário marcado.
        viewModelScope.launch { repo.dailySummary.first().let { if (it.enabled) DailyWorker.schedule(getApplication(), it) } }
        // O app pode ficar aberto na virada do dia.
        viewModelScope.launch {
            while (true) {
                val now = LocalDateTime.now()
                delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis() + 500)
                refreshDay()
            }
        }
    }

    fun refreshDay() { today.value = LocalDate.now() }

    fun noticeShown(id: Long) = _notice.update { if (it?.id == id) null else it }

    private fun say(text: String, vararg actions: NoticeAction) { _notice.value = Notice(text, actions.toList()) }

    /**
     * Toda gravação passa aqui: se falhar, a pessoa fica sabendo em vez de perder o lançamento calada.
     * Ação ou Desfazer que grava mais de uma coisa vai em [LedgerRepository.together]. Mexer na tela fica fora dele, que roda em outra linha de execução.
     */
    private fun act(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            say(e.message ?: "Confira os dados")
        } catch (_: Exception) {
            say("Não consegui gravar. Tente de novo.")
        }
    }

    fun run(action: NoticeAction) = act { action.run() }

    override fun add(entries: List<Entry>, rest: Planned?, then: () -> Unit) {
        act {
            val engine = engine.value ?: return@act
            val ready = entries.map(engine::prepare)
            val entry = ready.first()
            val (id, later) = repo.together { repo.addTogether(ready).first() to rest?.let { it.copy(id = repo.savePlanned(it)) } }
            then()
            nav.settledAccount = null
            val remove = NoticeAction("Desfazer") { repo.together { repo.delete(id); later?.let { repo.savePlanned(it.copy(archived = true)) } } }
            val over = engine.with(ready).overview().remainingToday < 0 && (entry.kind == EntryKind.EXPENSE || entry.kind == EntryKind.CARD_PURCHASE) && entry.date == engine.today && !entry.outsideDay && entry.plannedId == null
            val text = if (engine.justRepeated(entry)) "Você já lançou um igual agora há pouco." else savedWords(engine, ready)
            when {
                ready.size == 1 && engine.mayBeInBalance(entry) && entry.plannedId == null ->
                    say(text, remove, NoticeAction(if (entry.kind == EntryKind.CARD_PURCHASE) "Já estava na fatura" else "Já estava no saldo") { repo.expand(id, engine.alreadyInBalance(entry)); say(if (entry.kind == EntryKind.CARD_PURCHASE) "Certo: a fatura não mudou." else "Certo: o saldo não mudou.") })
                over -> say(text, remove, NoticeAction("Foi fora do comum") { repo.update(entry.copy(id = id, outsideDay = true)); say("Certo: o peso se divide pelos dias.") })
                else -> say(text, remove)
            }
        }
    }

    private var last: Pair<Entry, Long>? = null

    /** Mesmo valor, origem e data em menos de 2 minutos: avisa, não impede. */
    private fun Engine.justRepeated(entry: Entry): Boolean {
        val now = System.currentTimeMillis()
        val same = last?.let { (before, at) -> now - at < 120_000 && before.copy(description = "", categoryId = null) == entry.copy(description = "", categoryId = null) } == true
        last = entry to now
        return same
    }

    override fun addQuietly(entries: List<Entry>, message: String, then: () -> Unit) {
        act {
            if (entries.isNotEmpty()) {
                val ids = repo.together { entries.map { repo.add(it) } }
                say(message, NoticeAction("Desfazer") { repo.together { ids.forEach { repo.delete(it) } } })
            } else say(message)
            then()
        }
    }

    override fun addGroups(groups: List<List<Entry>>, message: String, then: () -> Unit) {
        act {
            val real = groups.filter { it.isNotEmpty() }
            if (real.isEmpty()) return@act
            val ids = repo.together { real.map { repo.addTogether(it).first() } }
            then()
            say(message, NoticeAction("Desfazer") { repo.together { ids.forEach { repo.delete(it) } } })
        }
    }

    override fun addLinked(entries: List<Entry>, message: String) {
        act { val id = repo.addTogether(entries).first(); say(message, NoticeAction("Desfazer") { repo.delete(id) }) }
    }

    override fun update(entry: Entry, keep: List<Entry>, then: () -> Unit) {
        act {
            val kept = repo.together { if (repo.update(entry)) keep.map { repo.add(it) } else null }
            if (kept != null) say("Mudança salva.", NoticeAction("Desfazer") { repo.together { repo.undo(entry.id); kept.forEach { repo.delete(it) } } })
            then()
        }
    }

    override fun updateLinked(entry: Entry, mates: List<Entry>) {
        act { if (repo.update(entry, mates)) say("Mudança salva.", NoticeAction("Desfazer") { repo.undo(entry.id) }) }
    }

    override fun delete(entry: Entry, keep: List<Entry>) {
        act {
            // Voltou a pendência inteira: o "(resto)" dela não pode continuar somando.
            val rest = engine.value?.restOf(entry)
            val kept = repo.together { if (repo.delete(entry.id)) keep.map { repo.add(it) }.also { rest?.let { r -> repo.savePlanned(r.copy(archived = true)) } } else null } ?: return@act
            val text = if (entry.plannedId != null || entry.kind == EntryKind.STATEMENT_PAYMENT) "Excluído. Voltou a ficar pendente." else "Excluído."
            say(text, NoticeAction("Desfazer") { repo.together { repo.restore(entry.id); kept.forEach { repo.delete(it) }; rest?.let { repo.savePlanned(it) } } })
        }
    }

    override fun restore(id: Long, keep: List<Entry>) { act { if (repo.together { repo.restore(id).also { if (it) keep.forEach { e -> repo.add(e) } } }) say("Trazido de volta.") } }

    private suspend fun institutionId(name: String): Long? {
        val clean = name.trim().ifEmpty { return null }
        return engine.value?.book?.institutions?.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.id ?: repo.saveInstitution(Institution(0, clean))
    }

    override fun saveAccount(account: Account, bank: String?, then: (Long) -> Unit) {
        act { then(repo.together { repo.saveAccount(if (bank == null) account else account.copy(institutionId = institutionId(bank))) }) }
    }

    override fun saveCard(card: Card, bank: String?, openings: List<Entry>, then: (Long) -> Unit) {
        act {
            then(repo.together { repo.saveCard(if (bank == null) card else card.copy(institutionId = institutionId(bank))).also { id -> openings.filter { it.amount > 0 }.forEach { repo.add(it.copy(cardId = id)) } } })
        }
    }

    override fun saveCategory(category: Category, then: (Long) -> Unit) { act { then(repo.saveCategory(category)) } }

    override fun savePlanned(planned: Planned, then: () -> Unit) { act { repo.savePlanned(planned); then() } }

    override fun change(message: String, change: Change, then: (Source) -> Unit) {
        act {
            val was = engine.value ?: return@act
            val before = was.book
            var accounts = emptyList<Account>(); var cards = emptyList<Card>(); var planned = emptyList<Planned>(); var dropped = emptyList<Entry>()
            var ready = emptyList<Entry>(); var added = emptyList<Long>(); var newAccount: Long? = null; var newCard: Long? = null
            repo.together {
                val bank = change.bank?.let { institutionId(it) }
                accounts = change.accounts.map { a -> (if (change.bank != null) a.copy(institutionId = bank) else a).let { it.copy(id = repo.saveAccount(it)) } }
                newAccount = accounts.firstOrNull { a -> before.accounts.none { it.id == a.id } }?.id
                cards = change.cards.map { c -> (if (change.bank != null) c.copy(institutionId = bank) else c).let { if (it.payFromAccountId == 0L) it.copy(payFromAccountId = newAccount) else it }.let { it.copy(id = repo.saveCard(it)) } }
                newCard = cards.firstOrNull { c -> before.cards.none { it.id == c.id } }?.id
                planned = change.planned.map { it.copy(id = repo.savePlanned(it)) }
                dropped = change.drop.filter { repo.delete(it.id) }
                val newPlanned = planned.firstOrNull { p -> before.planned.none { it.id == p.id } }?.id
                ready = change.add.map { e -> e.copy(cardId = if (e.cardId == 0L) newCard else e.cardId, accountId = if (e.accountId == 0L) newAccount else e.accountId, plannedId = if (e.plannedId == 0L) newPlanned else e.plannedId) }
                added = ready.map { repo.add(it) }
            }
            val back = change.back(before, Change(accounts.filter { it.id == newAccount }, cards.filter { it.id == newCard }, planned.filter { p -> before.planned.none { it.id == p.id } }))
            // A cobrança que já aconteceu pode estar no saldo ou na fatura que a pessoa informou hoje.
            val charged = ready.singleOrNull()?.takeIf { it.plannedId != null && was.mayBeInBalance(it) }
            val inside = charged?.let { e -> NoticeAction(if (e.cardId != null) "Já estava na fatura" else "Já estava no saldo") { repo.expand(added.single(), was.alreadyInBalance(e)); say(if (e.cardId != null) "Certo: a fatura não mudou." else "Certo: o saldo não mudou.") } }
            say(message, *listOfNotNull(NoticeAction("Desfazer") {
                repo.together {
                    added.forEach { repo.delete(it) }; dropped.forEach { repo.restore(it.id) }
                    back.accounts.forEach { repo.saveAccount(it) }; back.cards.forEach { repo.saveCard(it) }; back.planned.forEach { repo.savePlanned(it) }
                }
            }, inside).toTypedArray())
            then(Source(newAccount, newCard))
        }
    }

    override fun replacePlanned(old: Planned, new: Planned, keep: List<PlannedOverride>) {
        act {
            val before = engine.value?.book?.overrides.orEmpty()
            val id = repo.together {
                keep.forEach { repo.saveOverride(it) }
                if (new.id != old.id) repo.savePlanned(old.copy(archived = true))
                repo.savePlanned(new)
            }
            say(if (new.archived) "${old.name} saiu." else "Mudança salva.", NoticeAction("Desfazer") {
                repo.together {
                    if (id != old.id) repo.savePlanned(new.copy(id = id, archived = true))
                    repo.savePlanned(old)
                    keep.forEach { k -> repo.saveOverride(before.firstOrNull { it.plannedId == k.plannedId && it.date == k.date } ?: PlannedOverride(k.plannedId, k.date)) }
                }
            })
        }
    }

    override fun changeOnce(value: PlannedOverride, before: PlannedOverride?, message: String) {
        act { repo.saveOverride(value); say(message, NoticeAction("Desfazer") { repo.saveOverride(before ?: PlannedOverride(value.plannedId, value.date)) }) }
    }

    override fun note(name: String, value: String) { act { repo.note(name, value) } }
    override fun setCut(cut: DayCut) { act { repo.setCut(cut) } }
    override fun setLevel(on: Boolean) { act { repo.setLevel(on) } }
    override fun setOrganize(on: Boolean) { act { repo.setOrganize(on) } }
    override fun setStep(percent: Int) { act { repo.setStep(percent) } }
    override fun saveGoal(goal: Goal, then: () -> Unit) { act { repo.saveGoal(goal); then() } }
    override fun removeGoal(goal: Goal) { act { repo.removeGoal(goal.accountId); say("Meta tirada. O dinheiro continua na conta.", NoticeAction("Desfazer") { repo.saveGoal(goal) }) } }
    override fun setSpreadUntil(date: LocalDate?) { act { repo.setSpreadUntil(date) } }
    override fun say(text: String) = say(text, *emptyArray())

    val notes: StateFlow<Map<String, String>> = repo.notes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    override fun setDaily(value: DailySummary) {
        act { repo.setDailySummary(value); DailyWorker.schedule(getApplication(), value) }
    }

    // ---------------------------------------------------------------- arquivos

    private suspend fun write(uri: Uri, done: String, block: suspend (java.io.OutputStream) -> Unit): Boolean {
        val ok = withContext(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { block(it) } }.isSuccess
        }
        say(if (ok) done else "Não consegui salvar. Veja o espaço livre e tente de novo.")
        return ok
    }

    fun exportMonth(uri: Uri, month: YearMonth, csv: Boolean) = export(uri) { e, out ->
        if (csv) out.writer().also { Spreadsheet.writeMonthCsv(e, month, it); it.flush() } else Spreadsheet.writeMonth(e, month, out)
    }

    fun exportYear(uri: Uri, year: Int, csv: Boolean) = export(uri) { e, out ->
        if (csv) out.writer().also { Spreadsheet.writeYearCsv(e, year, it); it.flush() } else Spreadsheet.writeYear(e, year, out)
    }

    private fun export(uri: Uri, block: (Engine, java.io.OutputStream) -> Unit) = act {
        val current = engine.filterNotNull().first()
        write(uri, "Planilha salva.") { block(current, it) }
    }

    fun backup(uri: Uri) = act {
        if (write(uri, "Cópia salva.") { repo.backupTo(it) }) repo.note("ultima_copia", LocalDate.now().toString())
    }

    fun restoreBackup(uri: Uri) = act {
        // Vazio antes: é celular novo, ou o app recomeçou.
        val fresh = repo.book.first().let { b -> b.accounts.isEmpty() && b.cards.isEmpty() && b.entries.isEmpty() }
        val ok = try {
            withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openInputStream(uri)!!.use { repo.restoreKeeping(it, LocalDate.now()) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@act say("Não consegui trazer a cópia. Nada foi mudado. Veja o espaço livre e tente de novo.")
        }
        if (!ok) return@act say(refusedCopy(startOf(uri)))
        // O que está no app agora é o que está no arquivo: a cópia mais nova é a que acabou de chegar.
        repo.note("ultima_copia", LocalDate.now().toString())
        DailyWorker.schedule(getApplication(), repo.dailySummary.first())
        val book = repo.book.first()
        val last = book.entries.filter { !it.deleted }.maxOfOrNull { it.date }
        say("Cópia restaurada: ${book.entries.count { !it.deleted }} lançamentos${last?.let { ", até ${shortDate(it)}" }.orEmpty()}.${if (fresh && !Device(getApplication()).locked) " A trava não vem na cópia: neste celular ela está desligada. Ligue em Ajustes." else ""}", NoticeAction("Desfazer") { bringBack() })
    }

    /** As primeiras letras do arquivo. Vazio se não deu para ler. */
    private suspend fun startOf(uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching { getApplication<Application>().contentResolver.openInputStream(uri)!!.use { s -> ByteArray(200).let { b -> String(b, 0, maxOf(0, s.read(b)), Charsets.UTF_8) } } }.getOrDefault("")
    }

    override fun undoRestore() { act { bringBack() } }

    private suspend fun bringBack() {
        val ok = withContext(Dispatchers.IO) { repo.undoRestore() }
        if (ok == true) DailyWorker.schedule(getApplication(), repo.dailySummary.first())
        say(when (ok) { true -> "Voltou ao que era."; false -> "O que estava guardado não abre. Nada foi mudado."; null -> "Não achei o que havia antes." })
    }

    /** O que é da tela e também volta ao primeiro dia. */
    var onReset: () -> Unit = {}
    override fun reset() {
        act {
            DailyWorker.schedule(getApplication(), DailySummary())
            androidx.core.app.NotificationManagerCompat.from(getApplication<Application>()).cancelAll()
            repo.reset()
            Device(getApplication()).forget()
            onReset()
            last = null
            nav.reset()
            say("Tudo apagado. O app está como novo.")
        }
    }
}
