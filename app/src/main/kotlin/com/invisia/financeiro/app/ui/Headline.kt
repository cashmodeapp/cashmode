package com.invisia.financeiro.app.ui

import com.invisia.financeiro.engine.*

/** O que a tela inicial diz de longe: um valor ou uma palavra, o que ele é, e uma frase. */
internal data class Headline(
    val light: Light,
    /** O valor em letra gigante. Nulo quando quem fala é [word]. */
    val cents: Cents?, val word: String?, val label: String, val phrase: String,
    /** Tudo em uma frase, para o leitor de tela. */
    val spoken: String,
    /** O botão de quem ainda não tem valor do dia. */
    val ask: String? = null,
    /** O olho está fechado: no lugar do valor, o ponto que acende. */
    val hidden: Boolean = false,
) { val big get() = word ?: cents?.let(::plainMoney).orEmpty() }

/** Com o olho fechado a tela inicial é uma só, quanto quer que dê: nada nela pode depender do valor. */
internal val HiddenHead = Headline(Light.OFF, null, "", "Valores escondidos", "Toque no ponto para acender. Lançar funciona assim mesmo.", "Valores escondidos. Toque no ponto para acender.", hidden = true)

/** Só escolhe as palavras. Todos os valores são os que o motor respondeu. */
internal fun headlineOf(engine: Engine, o: Overview): Headline {
    val hero = heroOf(engine, o)
    val light = lightOf(hero, o)
    val tomorrow = "Amanhã, ${money(o.tomorrow)}."
    fun say(cents: Cents?, word: String?, label: String, phrase: String) = Headline(light, cents, word, label, phrase, "${hero.title}. ${if (word != null) "$word " else cents?.let { money(it) + " " }.orEmpty()}${label.replace('\n', ' ')}. $phrase")
    val value = hero.value
    if (value == null) {
        val pending = o.balancePending.firstOrNull()
        return when {
            engine.book.accounts.none { !it.archived } -> Headline(light, null, "Quanto tem na conta?", "", hero.line, "Quanto tem na conta?", "Dizer o saldo")
            pending != null -> Headline(light, null, "Quanto tem em ${pending.name}?", "", "Sem esse saldo, não sei quanto dá para gastar hoje.", "Falta o saldo de ${pending.name}", "Dizer o saldo")
            else -> Headline(light, null, hero.title, "", hero.line, hero.title, "Abrir as contas")
        }
    }
    val lack = missingOf(o)
    return when {
        light == Light.SHORT && lack != null -> say(lack.missing, null, if (o.plan != null) "faltam até ${engine.dateText(o.plan!!.until)}" else if (o.shortfall != null) "faltam no pior dia" else "faltam depois do salário", "A partir de ${shortDate(lack.date)} falta dinheiro. Hoje, melhor não gastar.")
        o.remainingToday < 0 && o.dayBudget > 0 -> say(null, "Passou", "${money(value)} do valor de hoje", tomorrow)
        value == 0L && o.dayBudget > 0 -> say(null, "Acabou", "o valor de hoje", tomorrow)
        value == 0L -> say(0, null, "melhor guardar hoje", hero.line)
        else -> say(value, null, "pra gastar hoje" + where(o.plan?.cashToday), hero.line)
    }
}

/** O valor do dia inclui o cartão: a linha de baixo diz quanto dele a conta aguenta. [cash] nulo: cabe todo na conta. */
private fun where(cash: Cents?) = if (cash == null) "" else if (cash > 0) ",\nsó ${money(cash)} na conta" else ",\nsó no cartão"

/** O que falta, quando já não há o que gastar hoje. */
internal fun missingOf(o: Overview): Shortfall? = (o.shortfall ?: o.laterShortfall)?.takeIf { o.dayBudget == 0L && it.missing > 0 }

/** O maior gasto de hoje, quando ele estourou o dia e pode ser marcado como fora do comum. */
internal fun unusualOf(engine: Engine, o: Overview): Entry? = if (o.dayBudget <= 0 || o.remainingToday >= 0) null
else engine.book.entries.filter { !it.deleted && it.date == engine.today && (it.kind == EntryKind.EXPENSE || it.kind == EntryKind.CARD_PURCHASE) && it.plannedId == null && !it.outsideDay }.maxByOrNull { it.amount }

/** O segundo botão do aviso na tela inicial: o resto dos avisos, a outra resposta, ou deixar para amanhã. */
internal fun secondOf(all: List<Warning>, engine: Engine, actions: Actions, nav: Nav): Pair<String, () -> Unit>? {
    val w = all.first()
    return when {
        all.size > 1 -> "Ver os ${all.size} avisos" to { nav.open(Panel.Notices) }
        w.other != null -> w.other to w.runOther
        w.key != null -> "Agora não" to { actions.note("dispensado-${w.key}", engine.today.toString()) }
        else -> null
    }
}

/** O botão da tela que ainda não tem valor do dia. */
internal fun askFor(engine: Engine, nav: Nav) {
    val pending = engine.overview().balancePending.firstOrNull()
    if (engine.book.accounts.none { !it.archived }) nav.open(Panel.AddBank(Panel.AddBank.Part.ACCOUNT)) else if (pending != null) nav.open(Panel.Check(Source(accountId = pending.id))) else nav.open(Screen.Accounts)
}
