package com.invisia.financeiro.web

import com.invisia.financeiro.engine.*
import java.time.LocalDate
import java.time.YearMonth

/** Como um lançamento era antes de uma mudança. */
data class Revision(val at: Double, val before: Entry)

/**
 * O livro-caixa do iPhone, com as mesmas regras do LedgerRepository do Android:
 * nada é apagado de verdade, o que nasce junto muda junto e toda mudança deixa histórico.
 * Guarda tudo na memória e chama [save] com o texto inteiro a cada mudança.
 */
class Livro(private val now: () -> Double = { kotlin.js.Date.now() }, private val save: (String) -> Unit = {}) {
    var book = Book(categories = firstCategories()); private set
    var revisions = emptyList<Revision>(); private set
    /** Preferências simples, com os mesmos nomes do Android. */
    var notes = emptyMap<String, String>(); private set
    /** Cada gravação soma um: quem desenha sabe se mudou. */
    var version = 0; private set

    private var batching = false

    /** Várias mudanças, uma gravação só. Se der erro no meio, volta tudo. */
    fun <T> together(block: () -> T): T {
        if (batching) return block()
        val before = Triple(book, revisions, notes)
        batching = true
        try {
            return block().also { version++; save(toText()) }
        } catch (e: Throwable) {
            book = before.first; revisions = before.second; notes = before.third
            throw e
        } finally { batching = false }
    }

    private fun <T> List<T>.put(value: T, id: (T) -> Long): List<T> = if (any { id(it) == id(value) }) map { if (id(it) == id(value)) value else it } else this + value
    private fun <T> List<T>.next(id: (T) -> Long) = (maxOfOrNull(id) ?: 0) + 1

    fun saveInstitution(v: Institution) = together { v.copy(id = v.id.orNew(book.institutions.next { it.id })).also { n -> book = book.copy(institutions = book.institutions.put(n) { it.id }) }.id }
    fun saveAccount(v: Account) = together { v.copy(id = v.id.orNew(book.accounts.next { it.id })).also { n -> book = book.copy(accounts = book.accounts.put(n) { it.id }) }.id }
    fun saveCategory(v: Category) = together { v.copy(id = v.id.orNew(book.categories.next { it.id })).also { n -> book = book.copy(categories = book.categories.put(n) { it.id }) }.id }
    fun savePlanned(v: Planned) = together { v.copy(id = v.id.orNew(book.planned.next { it.id })).also { n -> book = book.copy(planned = book.planned.put(n) { it.id }) }.id }
    fun saveOverride(v: PlannedOverride) = together { book = book.copy(overrides = book.overrides.filterNot { it.plannedId == v.plannedId && it.date == v.date } + v) }
    private fun Long.orNew(next: Long) = if (this == 0L) next else this

    /** Se o dia novo muda a relação entre fechar e vencer, os meses guardados andam junto. */
    fun saveCard(v: Card) = together {
        fun Card.monthsToDue() = if (dueDay > closingDay) 0L else 1L
        val old = book.cards.firstOrNull { it.id == v.id }
        val shift = if (old == null) 0L else old.monthsToDue() - v.monthsToDue()
        fun Entry.moved() = if (cardId == v.id && statement != null) copy(statement = statement!!.plusMonths(shift)) else this
        if (shift != 0L) {
            book = book.copy(entries = book.entries.map { it.moved() })
            revisions = revisions.map { it.copy(before = it.before.moved()) }
        }
        val row = v.copy(id = v.id.orNew(book.cards.next { it.id }), checkedMonth = v.checkedMonth?.plusMonths(shift))
        book = book.copy(cards = book.cards.put(row) { it.id })
        row.id
    }

    fun note(name: String, value: String) = together { notes = notes + (name to value); book = book.copy(settings = settingsOf(notes)) }

    fun forget(name: String) = together { notes = notes - name; book = book.copy(settings = settingsOf(notes)) }

    // ---------------------------------------------------------------- lançamentos

    private fun insert(e: Entry): Long = book.entries.next { it.id }.also { id -> book = book.copy(entries = book.entries + e.copy(id = id)) }
    private fun check(all: List<Entry>) = all.forEach { e -> e.problem()?.let { throw IllegalArgumentException(it) } }

    fun add(e: Entry) = addTogether(listOf(e)).first()

    fun addTogether(all: List<Entry>): List<Long> = together {
        check(all)
        val first = insert(all.first())
        if (all.size == 1) return@together listOf(first)
        write(entry(first)!!.copy(groupId = first))
        listOf(first) + all.drop(1).map { insert(it.copy(groupId = first)) }
    }

    fun expand(id: Long, all: List<Entry>) = together {
        val at = stamp()
        change(id, at) { all.first().copy(groupId = id) }
        all.drop(1).forEach { insert(it.copy(groupId = id)) }
    }

    /** [mates] são acertos novos, que passam a andar com o lançamento. Nascem fora de vista e entram nesta mudança: desfazê-la os tira de novo. */
    fun update(entry: Entry, mates: List<Entry> = emptyList()): Boolean = together {
        check(mates + entry)
        val old = entry(entry.id) ?: return@together false
        val engine = Engine(book, entry.date)
        val fresh = if (mates.isEmpty()) emptyList() else {
            val group = old.groupId ?: entry.id.also { write(old.copy(groupId = it)) }
            mates.map { insert(it.copy(groupId = group, deleted = true)) }
        }
        changeTogether(entry.id) { e ->
            when {
                e.id == entry.id -> entry.copy(groupId = e.groupId)
                e.id in fresh -> e.copy(deleted = false)
                e.deleted -> e
                else -> engine.follow(old, entry, e) ?: e.copy(deleted = true)
            }
        }
    }

    fun delete(id: Long) = together { changeTogether(id) { it.copy(deleted = true) } }

    /** Volta o lançamento e o que saiu junto com ele. Acerto que já tinha saído antes, em uma correção, continua fora. */
    fun restore(id: Long) = together {
        fun gone(e: Long) = history(e).firstOrNull { !it.before.deleted }?.at
        val at = gone(id)
        changeTogether(id) { if (it.id == id || !it.deleted || gone(it.id) == at) it.copy(deleted = false) else it }
    }

    fun undo(id: Long): Boolean = together {
        val last = history(id).firstOrNull() ?: return@together false
        val rows = last.before.groupId?.let { g -> book.entries.filter { it.groupId == g }.map { it.id } } ?: listOf(id)
        val back = rows.mapNotNull { row -> history(row).firstOrNull { it.at == last.at } }
        val at = stamp()
        back.forEach { rev -> change(rev.before.id, at) { rev.before } }
        true
    }

    fun entry(id: Long) = book.entries.firstOrNull { it.id == id }
    fun history(id: Long) = revisions.filter { it.before.id == id }.asReversed()

    private fun stamp() = maxOf(now(), (revisions.maxOfOrNull { it.at } ?: 0.0) + 1)
    private fun write(e: Entry) { book = book.copy(entries = book.entries.map { if (it.id == e.id) e else it }) }

    private fun changeTogether(id: Long, transform: (Entry) -> Entry): Boolean {
        val current = entry(id) ?: return false
        val at = stamp()
        return (current.groupId?.let { g -> book.entries.filter { it.groupId == g } } ?: listOf(current)).map { change(it.id, at, transform) }.any { it }
    }

    private fun change(id: Long, at: Double, transform: (Entry) -> Entry): Boolean {
        val current = entry(id) ?: return false
        val next = transform(current).copy(id = id)
        if (next == current) return false
        revisions = revisions + Revision(at, current)
        write(next)
        return true
    }

    // ---------------------------------------------------------------- texto, para guardar e para a cópia

    fun toText(): String = JSON.stringify(Texto.write(book, revisions, notes))

    /** Troca tudo pelo texto. Texto que não é do app é recusado sem mexer em nada. */
    /** [foreign]: veio de um arquivo, então os valores também são conferidos. O livro que já é da pessoa só precisa abrir. */
    fun load(text: String, keep: Boolean = true, foreign: Boolean = true): Boolean {
        val read = runCatching { Texto.read(JSON.parse<dynamic>(text)) }.getOrNull() ?: return false
        // Formato certo não basta: um valor impossível faria o app não abrir mais.
        val today = kotlin.js.Date(now()).let { LocalDate.of(it.getFullYear(), it.getMonth() + 1, it.getDate()) }
        val fits = runCatching {
            val b = read.first.copy(settings = settingsOf(read.third))
            if (foreign) read.third.opens() && b.linkedAll(read.second.map { it.before }) && b.opens(today, read.second.map { it.before }) else b.computes(today)
        }.getOrDefault(false)
        if (!fits) return false
        fun set() { book = read.first.copy(settings = settingsOf(read.third)); revisions = read.second; notes = read.third }
        if (keep) together { set() } else set()
        return true
    }
}

/** As preferências do motor moram nas notas, com os mesmos nomes do Android. */
fun settingsOf(n: Map<String, String>) = Settings(
    cut = n["corte"]?.let { name -> DayCut.entries.firstOrNull { it.name == name } } ?: DayCut.NEXT_INCOME,
    spreadUntil = noteDate(n["durar_ate"]),
    level = n["nivelar"] != "0", organize = n["organizar"] != "0", stepPercent = n["passo_do_mes"]?.toIntOrNull() ?: 10,
    goals = n.filter { it.key.startsWith("meta-") && it.value.isNotEmpty() }.mapNotNull { (k, v) ->
        val (target, until) = v.split("|").let { it[0] to it.getOrElse(1) { "" } }
        Goal(k.removePrefix("meta-").toLongOrNull() ?: return@mapNotNull null, target.toLongOrNull() ?: return@mapNotNull null, until.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
    },
)

fun firstCategories(): List<Category> {
    val out = "Alimentação 🍽️,Mercado 🛒,iFood 🛵,Lanche 🥐,Transporte 🚗,Compras gerais 🛍️,Contas da casa 🏠,Assinaturas 📺,Saúde 💊,Lazer 🎉,Roupas 👕,Presentes 🎁,Estudo 📚,Pet 🐾,Empréstimos 🤝,Outros 📌"
    val into = "Salário 💼,Pix recebido 📥,Venda 🏷️,Outras entradas ➕"
    fun read(t: String, income: Boolean) = t.split(",").map { Category(0, it.substringBeforeLast(' '), it.substringAfterLast(' '), income = income) }
    return (read(out, false) + read(into, true)).mapIndexed { i, c -> c.copy(id = i + 1L) }
}

/** O formato do arquivo: JSON legível, com versão. Centavos são números inteiros. */
private object Texto {
    const val APP = "app-financeiro"
    const val VERSION = 1

    private fun obj(vararg p: Pair<String, Any?>): dynamic { val o = js("({})"); p.forEach { (k, v) -> if (v != null) o[k] = v }; return o }
    private fun Long.n() = toDouble()
    private fun num(v: dynamic): Long? = if (v == null) null else {
        val d = v.unsafeCast<Double>()
        require(jsTypeOf(v) == "number" && d == kotlin.math.floor(d) && kotlin.math.abs(d) < 9e15) { "número" }
        d.toLong()
    }
    private fun str(v: dynamic): String? = if (v == null) null else { require(jsTypeOf(v) == "string") { "texto" }; v.unsafeCast<String>() }
    private fun on(v: dynamic) = v == true
    private fun day(v: dynamic) = str(v)?.let { LocalDate.parse(it) }
    private fun month(v: dynamic) = str(v)?.let { YearMonth.parse(it) }
    private fun <T> list(v: dynamic, read: (dynamic) -> T): List<T> = if (v == null) emptyList() else v.unsafeCast<Array<dynamic>>().map(read)

    fun write(b: Book, r: List<Revision>, n: Map<String, String>): dynamic = obj(
        "app" to APP, "versao" to VERSION,
        "bancos" to b.institutions.map { obj("id" to it.id.n(), "nome" to it.name) }.toTypedArray(),
        "contas" to b.accounts.map { obj("id" to it.id.n(), "banco" to it.institutionId?.n(), "nome" to it.name, "tipo" to it.kind.name, "saldo" to it.openingBalance.n(), "desde" to it.openedOn.toString(), "livre" to it.countsAsFree, "arquivada" to it.archived, "conferida" to it.checkedOn?.toString(), "semSaldo" to it.balancePending) }.toTypedArray(),
        "cartoes" to b.cards.map { obj("id" to it.id.n(), "banco" to it.institutionId?.n(), "nome" to it.name, "limite" to it.limit.n(), "fecha" to it.closingDay, "vence" to it.dueDay, "paga" to it.payFromAccountId?.n(), "arquivado" to it.archived, "desde" to it.addedOn?.toString(), "conferido" to it.checkedOn?.toString(), "mesConferido" to it.checkedMonth?.toString()) }.toTypedArray(),
        "categorias" to b.categories.map { obj("id" to it.id.n(), "nome" to it.name, "icone" to it.icon, "orcamento" to it.budget?.n(), "entrada" to it.income, "arquivada" to it.archived) }.toTypedArray(),
        "lancamentos" to b.entries.map { entry(it) }.toTypedArray(),
        "historico" to r.map { obj("em" to it.at, "antes" to entry(it.before)) }.toTypedArray(),
        "previstos" to b.planned.map { obj("id" to it.id.n(), "tipo" to it.kind.name, "nome" to it.name, "valor" to it.amount.n(), "data" to it.date.toString(), "repete" to it.repeat.name, "ate" to it.until?.toString(), "certo" to it.certain, "conta" to it.accountId?.n(), "cartao" to it.cardId?.n(), "destino" to it.toAccountId?.n(), "categoria" to it.categoryId?.n(), "arquivado" to it.archived) }.toTypedArray(),
        "excecoes" to b.overrides.map { obj("previsto" to it.plannedId.n(), "data" to it.date.toString(), "valor" to it.amount?.n(), "novaData" to it.newDate?.toString(), "pulado" to it.skipped) }.toTypedArray(),
        "preferencias" to obj(*n.map { it.key to it.value }.toTypedArray()),
    )

    private fun entry(e: Entry): dynamic = obj(
        "id" to e.id.n(), "tipo" to e.kind.name, "valor" to e.amount.n(), "data" to e.date.toString(), "conta" to e.accountId?.n(), "cartao" to e.cardId?.n(), "destino" to e.toAccountId?.n(),
        "categoria" to e.categoryId?.n(), "descricao" to e.description, "parcelas" to e.installments, "primeira" to e.firstInstallment, "fatura" to e.statement?.toString(), "empurra" to e.statementShift,
        "previsto" to e.plannedId?.n(), "dataPrevista" to e.plannedDate?.toString(), "foraDoDia" to e.outsideDay, "grupo" to e.groupId?.n(), "excluido" to e.deleted,
    )

    private fun entryOf(o: dynamic) = Entry(
        num(o.id)!!, EntryKind.valueOf(str(o.tipo)!!), num(o.valor)!!, day(o.data)!!, num(o.conta), num(o.cartao), num(o.destino), num(o.categoria), str(o.descricao) ?: "",
        num(o.parcelas)!!.toInt(), num(o.primeira)!!.toInt(), month(o.fatura), num(o.empurra)!!.toInt(), num(o.previsto), day(o.dataPrevista), on(o.foraDoDia), num(o.grupo), on(o.excluido),
    )

    fun read(o: dynamic): Triple<Book, List<Revision>, Map<String, String>>? {
        if (o == null || o.app != APP || (num(o.versao) ?: 0) !in 1L..VERSION.toLong()) return null
        val notes = mutableMapOf<String, String>()
        val p = o.preferencias
        if (p != null) js("Object").keys(p).unsafeCast<Array<String>>().forEach { notes[it] = str(p[it])!! }
        val book = Book(
            list(o.bancos) { Institution(num(it.id)!!, str(it.nome)!!) },
            list(o.contas) { Account(num(it.id)!!, num(it.banco), str(it.nome)!!, AccountKind.valueOf(str(it.tipo)!!), num(it.saldo)!!, day(it.desde)!!, on(it.livre), on(it.arquivada), day(it.conferida), on(it.semSaldo)) },
            list(o.cartoes) { Card(num(it.id)!!, num(it.banco), str(it.nome)!!, num(it.limite)!!, num(it.fecha)!!.toInt(), num(it.vence)!!.toInt(), num(it.paga), on(it.arquivado), day(it.desde), day(it.conferido), month(it.mesConferido)) },
            list(o.categorias) { Category(num(it.id)!!, str(it.nome)!!, str(it.icone) ?: "", num(it.orcamento), on(it.entrada), on(it.arquivada)) },
            list(o.lancamentos) { entryOf(it) },
            list(o.previstos) { Planned(num(it.id)!!, PlannedKind.valueOf(str(it.tipo)!!), str(it.nome)!!, num(it.valor)!!, day(it.data)!!, Repeat.valueOf(str(it.repete)!!), day(it.ate), on(it.certo), num(it.conta), num(it.cartao), num(it.destino), num(it.categoria), on(it.arquivado)) },
            list(o.excecoes) { PlannedOverride(num(it.previsto)!!, day(it.data)!!, num(it.valor), day(it.novaData), on(it.pulado)) },
        )
        // Uma cópia com ligação quebrada faria o app parar depois: melhor recusar agora.
        if (!book.linked()) return null
        return Triple(book, list(o.historico) { Revision(it.em.unsafeCast<Double>(), entryOf(it.antes)) }, notes)
    }
}
