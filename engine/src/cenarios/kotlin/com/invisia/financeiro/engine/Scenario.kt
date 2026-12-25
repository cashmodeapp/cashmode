package com.invisia.financeiro.engine

import java.time.LocalDate
import java.time.YearMonth

/**
 * Uma vida financeira em texto: cadastro, dia a dia e os valores que alguém calculou à mão.
 * O formato está em cenarios/LEIAME.md. Passa pelo mesmo caminho do app: prepara, pergunta e só então grava.
 */
class Scenario(text: String) {
    /** A bancada começa na regra simples; "organiza" liga a da seção 10. */
    private var book = Book()
    private val ids = mutableMapOf<String, Long>()
    private var next = 1L
    val failures = mutableListOf<String>()
    val log = mutableListOf<String>()
    var checks = 0; private set
    lateinit var last: Engine; private set

    init {
        text.lines().forEachIndexed { i, raw ->
            val line = raw.substringBefore("#").trim()
            if (line.isNotEmpty()) try { run(line, i + 1) } catch (e: Exception) { error("linha ${i + 1}: \"$line\" -> ${e.message}") }
        }
    }

    private fun id(key: String) = ids[key] ?: error("'$key' não foi cadastrado")
    private fun define(key: String): Long { require(key !in ids) { "'$key' já existe" }; return next++.also { ids[key] = it } }
    private fun cents(text: String) = parseMoney(text) ?: error("valor inválido: $text")

    /** Separa por espaço, respeitando aspas. Devolve os soltos e os chave=valor. */
    private fun split(line: String): Pair<List<String>, Map<String, String>> {
        val parts = Regex("""[^\s"]*"[^"]*"|\S+""").findAll(line).map { it.value.replace("\"", "") }.toList()
        val (named, loose) = parts.partition { Regex("^[a-z]+=").containsMatchIn(it) }
        return loose to named.associate { it.substringBefore("=") to it.substringAfter("=") }
    }

    private fun run(line: String, number: Int) {
        val (w, o) = split(line)
        when (w[0]) {
            "conta" -> {
                val kind = mapOf("uso" to AccountKind.EVERYDAY, "caixinha" to AccountKind.POCKET, "reserva" to AccountKind.RESERVE, "guardado" to AccountKind.LOCKED, "dinheiro" to AccountKind.CASH).getValue(w[2])
                book = book.copy(accounts = book.accounts + Account(define(w[1]), bank(o["banco"]), w[1], kind, cents(w[3]), LocalDate.parse(w[4]), o["livre"]?.let { it == "sim" } ?: kind.freeByDefault))
            }
            "cartao" -> book = book.copy(cards = book.cards + Card(define(w[1]), bank(o["banco"]), w[1], o["limite"]?.let(::cents) ?: 0, o.getValue("fecha").toInt(), o.getValue("vence").toInt(), id(o.getValue("paga")), addedOn = o["desde"]?.let(LocalDate::parse)))
            "categoria" -> book = book.copy(categories = book.categories + Category(define(w[1]), w[1], budget = o["orcado"]?.let(::cents), income = o["tipo"] == "entrada"))
            "previsto" -> {
                val kind = mapOf("entra" to PlannedKind.INCOME, "sai" to PlannedKind.EXPENSE, "guarda" to PlannedKind.TRANSFER).getValue(w[2])
                val repeat = mapOf(null to Repeat.NONE, "semana" to Repeat.WEEKLY, "mes" to Repeat.MONTHLY, "ano" to Repeat.YEARLY).getValue(o["cada"])
                book = book.copy(planned = book.planned + Planned(define(w[1]), kind, w[1], cents(w[3]), LocalDate.parse(w[4]), repeat, o["ate"]?.let(LocalDate::parse), o["certo"] != "nao", o["conta"]?.let(::id), o["cartao"]?.let(::id), o["para"]?.let(::id), o["cat"]?.let(::id)))
            }
            "muda" -> book = book.copy(overrides = book.overrides.filterNot { it.plannedId == id(w[1]) && it.date == LocalDate.parse(w[2]) } +
                PlannedOverride(id(w[1]), LocalDate.parse(w[2]), o["valor"]?.let(::cents), o["data"]?.let(LocalDate::parse), o["pula"] == "sim"))
            "encerra" -> book = book.copy(planned = book.planned.map { if (it.id == id(w[1])) it.copy(archived = true) else it })
            "corte" -> book = book.copy(settings = when (w[1]) { "entrada" -> Settings(); "fechamento" -> Settings(DayCut.STATEMENT_CLOSING); else -> Settings(spreadUntil = LocalDate.parse(w[1])) }.copy(level = book.settings.level, organize = book.settings.organize, stepPercent = book.settings.stepPercent, goals = book.settings.goals))
            "nivela" -> book = book.copy(settings = book.settings.copy(level = w[1] == "sim"))
            "organiza" -> book = book.copy(settings = book.settings.copy(organize = w[1] != "nao", stepPercent = w[1].toIntOrNull() ?: 10))
            "meta" -> book = book.copy(settings = book.settings.copy(goals = book.settings.goals.filter { it.accountId != id(w[1]) } + Goal(id(w[1]), cents(w[2]), w.getOrNull(3)?.let(LocalDate::parse))))
            else -> day(LocalDate.parse(w[0]), w.drop(1), o, number)
        }
    }

    private fun bank(name: String?): Long? = name?.let {
        book.institutions.firstOrNull { b -> b.name == it }?.id ?: next++.also { id -> book = book.copy(institutions = book.institutions + Institution(id, it)) }
    }

    private fun source(key: String): Source = id(key).let { if (book.cards.any { c -> c.id == it }) Source(cardId = it) else Source(accountId = it) }

    private fun day(today: LocalDate, w: List<String>, o: Map<String, String>, number: Int) {
        val engine = Engine(book, today).also { last = it }
        val date = o["data"]?.let(LocalDate::parse) ?: today
        fun base(kind: EntryKind, key: String, amount: String): Entry = source(key).let {
            Entry(
                kind = kind, amount = cents(amount), date = date, accountId = it.accountId, cardId = it.cardId, categoryId = o["cat"]?.let(::id), description = o["nome"].orEmpty(),
                installments = o["x"]?.toInt() ?: 1, firstInstallment = o["de"]?.toInt() ?: 1, statement = o["fatura"]?.let(YearMonth::parse),
                statementShift = o["empurra"]?.toInt() ?: 0, outsideDay = o["fora"] == "sim",
            )
        }
        when (w[0]) {
            "gasta" -> save(engine, base(if (source(w[1]).cardId != null) EntryKind.CARD_PURCHASE else EntryKind.EXPENSE, w[1], w[2]), o, number)
            "recebe" -> save(engine, base(EntryKind.INCOME, w[1], w[2]), o, number)
            "devolvem" -> save(engine, base(if (source(w[1]).cardId != null) EntryKind.CARD_REFUND else EntryKind.ACCOUNT_REFUND, w[1], w[2]), o, number)
            "move" -> save(engine, base(EntryKind.TRANSFER, w[1], w[3]).copy(toAccountId = id(w[2])), o, number)
            "paga" -> {
                val card = id(w[1]); val month = YearMonth.parse(w[2])
                val amount = o["valor"]?.let(::cents) ?: engine.statement(card, month).outstanding
                save(engine, Entry(kind = EntryKind.STATEMENT_PAYMENT, amount = amount, date = date, accountId = o["com"]?.let(::id) ?: book.cards.first { it.id == card }.payFromAccountId, cardId = card, statement = month), o, number)
            }
            "jatinha" -> write(listOf(base(EntryKind.CARD_OPENING, w[1], w[2])))
            "aconteceu" -> {
                val p = id(w[1])
                val occurrence = engine.occurrences(today.plusDays(60)).firstOrNull { it.planned.id == p } ?: error("nenhum previsto pendente")
                save(engine, engine.realize(occurrence, o["valor"]?.let(::cents) ?: occurrence.amount, o["data"]?.let(LocalDate::parse) ?: minOf(occurrence.date, today)), o, number)
            }
            "confere" -> {
                val s = source(w[1])
                val fix = if (s.cardId != null) engine.reconcileStatement(s.cardId!!, cents(w[2]), o["fatura"]?.let(YearMonth::parse) ?: engine.openStatement(s.cardId!!).month) else engine.reconcileAccount(s.accountId!!, cents(w[2]))
                engine.pendingOn(s).forEach { log += "linha $number: ao conferir, o app lista ${it.planned.name} como pendente" }
                fix?.let { write(listOf(it)); log += "linha $number: ajuste de ${money(it.amount)}" }
                book = book.copy(accounts = book.accounts.map { if (it.id == s.accountId) it.copy(checkedOn = today) else it }, cards = book.cards.map { if (it.id == s.cardId) it.copy(checkedOn = today, checkedMonth = o["fatura"]?.let(YearMonth::parse) ?: engine.openStatement(it.id).month) else it })
            }
            "exclui" -> book.entries.last { !it.deleted && it.description == w[1] }.let { e -> book = book.copy(entries = book.entries.map { if (it.id == e.id || e.groupId != null && it.groupId == e.groupId) it.copy(deleted = true) else it }) }
            "espera" -> check(engine, w.drop(1), number)
            "mostra" -> show(engine)
            else -> error("não conheço '${w[0]}'")
        }
    }

    private fun save(engine: Engine, entry: Entry, o: Map<String, String>, number: Int) {
        entry.problem()?.let { error(it) }
        var current = engine.prepare(entry)
        val asked = mutableListOf<Question>()
        while (true) {
            val q = engine.question(current, asked) ?: break
            asked += q
            val name = when (q) { is Question.IsStatement -> "fatura"; is Question.IsPlanned -> "previsto"; is Question.AlreadyInBalance -> "saldo"; is Question.AlreadyInStatement -> "nafatura" }
            val yes = o["sim"]?.split(",")?.contains(name) == true
            val what = when (q) { is Question.IsPlanned -> "é ${q.occurrence.planned.name}?"; is Question.IsStatement -> "é o pagamento da fatura?"; is Question.AlreadyInBalance -> "já estava no saldo?"; is Question.AlreadyInStatement -> "já estava na fatura?" }
            log += "linha $number: o app pergunta ($name) $what -> ${if (yes) "sim" else "não"}"
            val answer = engine.answer(current, q, yes)
            if (answer.size > 1) { write(answer); return }
            current = answer.single()
        }
        write(listOf(current))
    }

    private fun write(list: List<Entry>) {
        val group = if (list.size > 1) next else null
        book = book.copy(entries = book.entries + list.map { it.copy(id = next++, groupId = group) })
    }

    private fun check(engine: Engine, w: List<String>, number: Int) {
        val o = engine.overview()
        fun same(what: String, expected: Any?, actual: Any?) { checks++; if (expected != actual) failures += "linha $number, ${engine.today}: $what esperado ${text(expected)}, o app deu ${text(actual)}" }
        when (w[0]) {
            "saldo" -> same("saldo de ${w[1]}", cents(w[2]), engine.balance(id(w[1])))
            "fatura" -> same("fatura ${w[1]} ${w[2]} a pagar", cents(w[3]), engine.statement(id(w[1]), YearMonth.parse(w[2])).outstanding)
            "estado" -> same("estado da fatura ${w[1]} ${w[2]}", mapOf("aberta" to StatementStatus.OPEN, "fechada" to StatementStatus.CLOSED, "atrasada" to StatementStatus.OVERDUE, "paga" to StatementStatus.PAID, "futura" to StatementStatus.FUTURE).getValue(w[3]), engine.statement(id(w[1]), YearMonth.parse(w[2])).status)
            "livre" -> same("livre", cents(w[1]), o.free)
            "dia" -> same("valor do dia", cents(w[1]), o.dayBudget)
            "resta" -> same("resta hoje", cents(w[1]), o.remainingToday)
            "amanha" -> same("amanhã", cents(w[1]), o.tomorrow)
            "sobra" -> same("sobra", cents(w[1]), o.leftover)
            "guardado" -> same("guardado", cents(w[1]), o.guarded)
            "dias" -> same("dias até o corte", w[1].toInt(), o.daysLeft)
            "depois" -> same("depois do corte, por dia", cents(w[1]), o.after?.perDay)
            "faltadepois" -> same("falta no período seguinte", cents(w[1]), o.laterShortfall?.missing ?: 0L)
            "falta" -> same("falta no pior dia", cents(w[1]), o.shortfall?.missing ?: 0L)
            "folga" -> same("folga sem usar o próximo salário", cents(w[1]), o.plan?.slack)
            "permitido" -> same("limite do mês para o próximo salário", cents(w[1]), o.plan?.allowance)
            "comprometido" -> same("compras que saem do próximo salário", cents(w[1]), o.plan?.next?.purchases)
            "etapa" -> same("etapa", w[1].toInt(), o.plan?.stage?.ordinal?.plus(1))
            "limite" -> same("limite livre de ${w[1]}", cents(w[2]), engine.availableLimit(id(w[1])))
            "gastou" -> same("gasto de ${w[1]}", cents(w[2]), engine.month(YearMonth.parse(w[1])).spent)
            "entrou" -> same("entradas de ${w[1]}", cents(w[2]), engine.month(YearMonth.parse(w[1])).income)
            "guardou" -> same("guardado em ${w[1]}", cents(w[2]), engine.month(YearMonth.parse(w[1])).saved)
            "categoria" -> same("${w[1]} em ${w[2]}", cents(w[3]), engine.month(YearMonth.parse(w[2])).byCategory[id(w[1])] ?: 0L)
            else -> error("não sei conferir '${w[0]}'")
        }
    }

    private fun text(v: Any?) = if (v is Long) money(v) else v.toString()

    private fun show(engine: Engine) {
        val o = engine.overview()
        log += "--- ${engine.today}: dia ${money(o.dayBudget)} · resta ${money(o.remainingToday)} · amanhã ${money(o.tomorrow)} · livre ${money(o.free)} em ${o.freeDate} · corte ${o.cutoff} (${o.daysLeft} dias) · sobra ${money(o.leftover)} em ${o.leftoverDate} · depois ${o.after?.let { money(it.perDay) }}" +
            (o.plan?.let { "\n    plano: etapa ${it.stage.ordinal + 1} · conta ${money(it.cash)} · cartão ${money(it.purchases)} · folga ${money(it.slack)} · limite ${money(it.allowance)} · do próximo salário ${money(it.next?.purchases ?: 0)}" }.orEmpty()) +
            "\n    contas: ${book.accounts.joinToString { "${it.name} ${money(engine.balance(it.id))}" }}" +
            "\n    faturas: ${book.cards.joinToString { c -> c.name + engine.statements(c.id).filter { it.outstanding > 0 }.joinToString(prefix = "[", postfix = "]") { "${it.month} ${money(it.outstanding)} ${it.status}" } }}"
    }
}
