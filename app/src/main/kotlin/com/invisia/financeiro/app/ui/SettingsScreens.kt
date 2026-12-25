package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.ledger.DailySummary
import java.time.LocalDate
import java.time.YearMonth

/** O que depende de janelas do Android: escolher arquivo e pedir permissão. */
interface FileActions {
    /** Abre o navegador do celular. O app em si não usa a internet. */
    fun openLink(url: String) {}
    fun exportMonth(month: YearMonth, csv: Boolean) {}
    fun exportYear(year: Int, csv: Boolean) {}
    fun backup() {}
    fun restore() {}
    /** Abre o seletor para um extrato OFX ou CSV e entrega o nome e o conteúdo. Conteúdo nulo: não deu para ler, ou passa do limite. */
    fun pickStatement(then: (String, ByteArray?) -> Unit) {}
    /** Entrega o texto de uma licença que vai no pacote do app ([LICENSE_DOCS]). Nulo: não deu para abrir. */
    fun readLicense(file: String, then: (String?) -> Unit) = then(null)
    /** Liga o aviso, pedindo a permissão se faltar. */
    fun enableDaily(value: DailySummary) {}

    object None : FileActions
}

/**
 * Onde o Cash Mode mora na internet, e o que as telas dizem sobre o código. Um lugar só para os dois:
 * mudou o nome da organização no GitHub, muda [ORG]; o código deixou de estar publicado, desliga [CODE_IS_PUBLIC].
 */
internal object Home {
    /** A organização do Cash Mode no GitHub. */
    const val ORG = "cashmodeapp"
    /** A página do projeto: dúvidas, problemas, o código e o APK. É o único contato. */
    const val PAGE = "https://github.com/$ORG/cashmode"
    /**
     * Verdadeiro só com o código publicado em [PAGE]. Falso, nenhuma tela afirma que alguém pode ler o código:
     * fica "Licença GPL-3.0" e "Página do projeto".
     */
    const val CODE_IS_PUBLIC = true

    /** [group]: título do grupo no Sobre. [link]: a linha que abre [PAGE]. [free] e [terms]: o fim das frases "é grátis…" da Ajuda e dos Termos. */
    class Words(val group: String, val link: String, val madeBy: String, val licenses: String, val free: String, val terms: String)

    fun words(public: Boolean = CODE_IS_PUBLIC) =
        if (public) Words(
            "Código aberto (GPL-3.0)", "Ver o código", "Feito pela Invisia Studio. Código aberto, licença GPL-3.0.",
            "O Cash Mode é de código aberto, com a licença GPL-3.0. Qualquer pessoa pode ler o código, usar e melhorar, desde que mantenha a mesma licença.",
            "O Cash Mode é grátis e o código é aberto.", "É grátis e de código aberto.",
        ) else Words(
            "Licença GPL-3.0", "Página do projeto", "Feito pela Invisia Studio. Licença GPL-3.0.",
            "O Cash Mode usa a licença GPL-3.0.",
            "O Cash Mode é grátis.", "É grátis.",
        )
}
/** Vazio, a linha do e-mail não aparece em lugar nenhum. */
internal const val CONTACT_MAIL = ""
/** Enquanto não há e-mail: onde se fala com quem faz o app, e o que esse lugar pede. */
internal const val CONTACT_BY_PAGE = "Por enquanto, o contato é pela página do app, no GitHub. Para escrever lá é preciso ter uma conta no GitHub, que é grátis."

/** O mesmo que a conta do dia mostra: o próximo salário só aparece nela nos dois casos ditos aqui. */
internal const val ORGANIZE_WORDS = "O cartão pesa no dia da compra. O valor do dia sai do dinheiro que você já tem. O próximo salário só entra na conta se você já depende dele ou se o período seguinte for mais apertado. Se depende, diminui um pouco por mês."
private fun lastCopy(notes: Map<String, String>) = noteDate(notes["ultima_copia"])?.let(::shortDate) ?: "Nunca"
private fun themeName(theme: String) = when (theme) { "claro" -> "Claro"; "escuro" -> "Escuro"; else -> "Automático" }

/** Ajustes: uma lista só, como a do celular. Cada linha abre a sua página. */
@Composable
fun SettingsScreen(engine: Engine, daily: DailySummary, notes: Map<String, String>, actions: Actions, files: FileActions, nav: Nav, version: String) {
    val book = engine.book
    val door = LocalDoor.current
    val name = notes["nome"].orEmpty().trim()
    fun open(leaf: Leaf) = nav.open(Screen.More(leaf))
    val gone = book.entries.count { it.deleted && (it.groupId == null || it.id == it.groupId) } + book.accounts.count { it.archived } + book.cards.count { it.archived } + book.categories.count { it.archived } + if (notes["antes_restaurar"] != null) 1 else 0
    Page {
        item { TopBar("Ajustes", nav::back, eye = false) }
        item { Group { Go(name.ifEmpty { "Meu perfil" }, subtitle = "Neste celular", icon = if (name.isEmpty()) LedgerIcons.Person else null, spoken = "Meu perfil: ${name.ifEmpty { "sem nome" }}", lead = if (name.isEmpty()) null else ({ Avatar(name.take(1).uppercase()) })) { open(Leaf.PROFILE) } } }
        item { GroupLabel("Você") }
        item {
            Group {
                Go("Segurança", icon = LedgerIcons.Shield) { open(Leaf.SECURITY) }
                Go("Privacidade", icon = LedgerIcons.Lock) { open(Leaf.PRIVACY) }
            }
        }
        item { GroupLabel("App") }
        item {
            Group {
                Go("Valor do dia", icon = LedgerIcons.Coin) { open(Leaf.DAY) }
                if (HAS_DAILY) Go("Notificações", icon = LedgerIcons.Bell, value = if (daily.enabled) clock(daily) else "Desligadas") { open(Leaf.NOTICES) }
                Go("Aparência", icon = LedgerIcons.Contrast, value = themeName(door.theme)) { open(Leaf.LOOK) }
            }
        }
        item { GroupLabel("Seus dados") }
        item {
            Group {
                Go("Salvar uma cópia", icon = LedgerIcons.Save, value = lastCopy(notes)) { open(Leaf.SAVE_COPY) }
                Go("Trazer uma cópia", icon = LedgerIcons.Bring) { open(Leaf.BRING_COPY) }
                Go("Importar extrato", icon = LedgerIcons.File, subtitle = "Arquivo OFX ou CSV do seu banco") { open(Leaf.IMPORT) }
                Go("Exportar planilha", icon = LedgerIcons.Table) { open(Leaf.SHEET) }
                Go("Excluídos e arquivados", icon = LedgerIcons.Box, value = gone.takeIf { it > 0 }?.toString()) { nav.open(Screen.Trash) }
            }
        }
        item { GroupLabel("Suporte") }
        item {
            Group {
                Go("Ajuda", icon = LedgerIcons.Help) { open(Leaf.HELP) }
                Go("Sobre", icon = LedgerIcons.Info) { open(Leaf.ABOUT) }
            }
        }
        item { Group(Modifier.padding(top = 8.dp)) { Go("Apagar tudo deste celular", icon = LedgerIcons.Trash) { open(Leaf.RESET) } } }
        item { Text("Cash Mode, versão $version", Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
    }
}


/** Uma frase de abertura de página. */
@Composable private fun Lead(text: String) = Text(text.whole(), Modifier.fillMaxWidth().padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)

/** As páginas de dentro de Ajustes. Cada uma diz só o que o app faz de verdade neste aparelho. */
@Composable
fun SettingsLeaf(engine: Engine, leaf: Leaf, daily: DailySummary, notes: Map<String, String>, actions: Actions, files: FileActions, nav: Nav, version: String) {
    val door = LocalDoor.current
    val settings = engine.book.settings
    fun open(to: Leaf) = nav.open(Screen.More(to))
    when (leaf) {
        Leaf.PROFILE -> Page {
            val name = notes["nome"].orEmpty().trim()
            item { TopBar("Meu perfil", nav::back, eye = false) }
            item { Lead("O app só guarda o nome que você quiser dar.") }
            item {
                Group {
                    Go("Nome", icon = LedgerIcons.Person, value = name.ifEmpty { "Sem nome" }) { open(Leaf.NAME) }
                    Go("Onde ficam seus dados", subtitle = "Só neste celular. Nada vai para a internet.", icon = LedgerIcons.Lock, chevron = false, onClick = null)
                    Go("Salvar uma cópia", icon = LedgerIcons.Save, value = lastCopy(notes)) { open(Leaf.SAVE_COPY) }
                }
            }
            item { Hint("Sem a cópia, quem troca de celular perde o que anotou.", Modifier.padding(horizontal = 4.dp)) }
        }
        Leaf.NAME -> Page {
            item { TopBar("Como te chamamos?", nav::back, eye = false) }
            item {
                val saved = notes["nome"].orEmpty()
                var name by remember { mutableStateOf(saved) }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field(name, { name = it.take(24) }, "Seu nome", hint = "Aparece no alto da tela inicial. Pode deixar em branco.")
                    PrimaryButton("Salvar nome") { actions.note("nome", name.trim()); actions.say(if (name.isBlank()) "Nome apagado." else "Nome salvo."); nav.back() }
                }
            }
        }
        Leaf.SECURITY -> Page {
            item { TopBar("Segurança", nav::back, eye = false) }
            item { Lead("O que esconde o app neste celular.") }
            if (door.hasLock) item {
                Block {
                    SwitchLine("Trancar a tela", "Pede a digital, o rosto ou a senha do celular ao abrir, e de novo após 1 minuto fora. Só esconde a tela de quem pegar seu celular.", door.lockOn) { on -> if (on && !door.canLock) actions.say("Ponha uma senha no celular para poder trancar.") else door.setLock(on) }
                    if (door.lockOn) Hint("Com a trava, a lista de recentes não mostra seus valores, e o aviso do dia vem sem eles. Print, gravação e transmissão da tela mostram.")
                }
            }
            item { Block { SwitchLine("Abrir com valores escondidos", "O app abre sem mostrar nenhum valor. O olho, no alto das telas, mostra e esconde.", door.opensHidden) { door.opensHidden = it; if (it && !Eye.shut) door.blink() } } }
            item {
                Hint(
                    if (door.hasLock) "Quem confere a digital, o rosto ou a senha é o celular. O app não vê nem guarda."
                    else "No $PHONE, o app não tem trava própria. Quem tranca é o celular, com o rosto ou o código dele. Para ninguém ver seus valores de relance, ligue Abrir com valores escondidos.",
                    Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        Leaf.PRIVACY -> Page {
            item { TopBar("Privacidade", nav::back, eye = false) }
            item { Lead("Seus dados ficam só neste celular.") }
            item { GroupLabel("O que o app guarda") }
            item {
                Group {
                    Go("Seu nome", subtitle = "Só se você escreveu.", icon = LedgerIcons.Person, chevron = false, onClick = null)
                    Go("O que você anota", subtitle = "Contas, cartões, gastos, entradas e assinaturas.", icon = LedgerIcons.Table, chevron = false, onClick = null)
                    Go("Seus ajustes", subtitle = if (PHONE == "Android") "Categorias, limites, aviso e aparência." else "Categorias, limites e aparência.", icon = LedgerIcons.Gear, chevron = false, onClick = null)
                }
            }
            item { GroupLabel("O que nunca sai do celular") }
            item {
                Group {
                    Go("Seus dados", subtitle = "O app não manda nada para a internet. Não tem cadastro nem anúncio.", icon = LedgerIcons.Lock, chevron = false, onClick = null)
                    if (door.hasLock) Go("Sua digital e sua senha", subtitle = "Quem confere é o celular. O app não vê nem guarda.", icon = LedgerIcons.Finger, chevron = false, onClick = null)
                }
            }
            item { Hint("A cópia só existe quando você salva. O arquivo fica onde você escolher.", Modifier.padding(horizontal = 4.dp)) }
            item { Group { Go("Política de privacidade", icon = LedgerIcons.File) { open(Leaf.POLICY) } } }
        }
        Leaf.DAY -> {
            var pick by remember { mutableStateOf(false) }
            val limits = engine.book.categories.count { !it.archived && it.budget != null }
            val main = engine.book.incomes.mainIncome()
            Page {
                item { TopBar("Valor do dia", nav::back, eye = false) }
                item { Lead("Como o app faz a conta do que dá para gastar por dia.") }
                item {
                    Block {
                        SwitchLine("Ajudar a me organizar", ORGANIZE_WORDS, settings.organize) { actions.setOrganize(it) }
                        if (settings.organize) StepPicker(settings.stepPercent, actions)
                        else {
                            Hint("Fazer o dinheiro durar até")
                            VSpace(8.dp)
                            Segments(listOf(DayCut.NEXT_INCOME to "Próxima entrada", DayCut.STATEMENT_CLOSING to "Fechar o cartão"), settings.cut) { actions.setCut(it) }
                            Hint(if (settings.cut == DayCut.STATEMENT_CLOSING) (engine.mainCard()?.let { "Segue o ${it.name}, o cartão que você mais usa." } ?: "Cadastre um cartão para usar esta opção.") else "O próximo salário ou entrada certa que você anotou em Renda.", Modifier.padding(vertical = 8.dp))
                            SwitchLine("Guardar para o período seguinte", "Se depois da próxima entrada o dinheiro aperta, o valor do dia já desconta. Desligado, libera tudo até lá.", settings.level) { actions.setLevel(it) }
                        }
                    }
                }
                item {
                    Block {
                        Hint("Sem renda certa, o dinheiro dura")
                        VSpace(4.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip("${settings.spreadDays} dias, sempre", settings.spreadUntil == null) { actions.setSpreadUntil(null) }
                            Chip(settings.spreadUntil?.let { "Até ${shortDate(it)}" } ?: "Até uma data", settings.spreadUntil != null) { pick = true }
                        }
                    }
                }
                item {
                    Group {
                        Go("Renda", icon = LedgerIcons.Coin, value = main?.let { "Dia ${it.date.dayOfMonth}" } ?: if (notes[NO_INCOME].orEmpty().isNotEmpty()) "Sem renda certa" else null) { nav.open(Screen.Income) }
                        Go("Categorias e limites", icon = LedgerIcons.Tag, value = limits.takeIf { it > 0 }?.toString()) { nav.open(Screen.Categories) }
                    }
                }
            }
            if (pick) PickDate(settings.spreadUntil ?: engine.today.plusDays(30), onClose = { pick = false }, first = engine.today.plusDays(1)) { actions.setSpreadUntil(it); pick = false }
        }
        Leaf.NOTICES -> Page {
            item { TopBar("Notificações", nav::back, eye = false) }
            item { DailyBlock(daily, actions, files) }
        }
        Leaf.LOOK -> Page {
            item { TopBar("Aparência", nav::back, eye = false) }
            item {
                Group {
                    listOf(Triple("auto", "Automático", "Segue o que está no seu celular."), Triple("claro", "Claro", "Fundo branco, sempre."), Triple("escuro", "Escuro", "Fundo preto, sempre.")).forEach { (key, title, text) ->
                        val on = door.theme == key
                        Go(title, subtitle = text, chevron = false, spoken = title + if (on) ", escolhido" else "", lead = { Radio(on) }) { door.theme = key }
                    }
                }
            }
            item { Hint("O amarelo da marca não muda.", Modifier.padding(horizontal = 4.dp)) }
        }
        Leaf.SAVE_COPY -> Page {
            item { TopBar("Salvar uma cópia", nav::back, eye = false) }
            item { Lead("Se você trocar de celular ou desinstalar o app, só a cópia traz tudo de volta.") }
            item {
                Group {
                    Go("Última cópia", icon = LedgerIcons.Clock, value = lastCopy(notes), chevron = false, onClick = null)
                    Go("O que vai no arquivo", subtitle = "Contas, cartões, lançamentos e ajustes.", icon = LedgerIcons.File, chevron = false, onClick = null)
                    Go("Guarde em um lugar só seu", subtitle = "O arquivo não tem senha: qualquer pessoa com ele consegue abrir.", icon = LedgerIcons.Lock, chevron = false, onClick = null)
                }
            }
            item { Hint("Por enquanto, a cópia deste $PHONE só abre em outro $PHONE, não em $OTHER_PHONE.", Modifier.padding(horizontal = 4.dp)) }
            item { PrimaryButton("Salvar cópia", onClick = files::backup) }
        }
        Leaf.BRING_COPY -> Page {
            item { TopBar("Trazer uma cópia", nav::back, eye = false) }
            item { Lead("Escolha o arquivo que você salvou. Tudo volta como estava nele: contas, cartões, lançamentos e ajustes.") }
            item {
                Group {
                    Go("Troca tudo", subtitle = "O que está no app agora sai, e entra o que está na cópia. Não junta os dois.", icon = LedgerIcons.Bring, chevron = false, onClick = null)
                    Go("Dá para voltar", subtitle = "O que estava no app fica em Excluídos e arquivados.", icon = LedgerIcons.Box, chevron = false, onClick = null)
                }
            }
            item { Hint("Por enquanto, a cópia de um $PHONE só abre em outro $PHONE, não em $OTHER_PHONE.", Modifier.padding(horizontal = 4.dp)) }
            item { PrimaryButton("Escolher o arquivo", onClick = files::restore) }
        }
        Leaf.IMPORT -> ImportScreen(engine, actions, files, nav)
        Leaf.SHEET -> Page {
            item { TopBar("Exportar planilha", nav::back, eye = false) }
            item {
                var year by remember { mutableStateOf(false) }
                var month by remember { mutableStateOf(YearMonth.from(engine.today)) }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Lead("Planilha de qual período?")
                    Segments(listOf(false to "Um mês", true to "O ano todo"), year) { year = it }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconAction(LedgerIcons.Previous, "Anterior") { month = if (year) month.minusYears(1) else month.minusMonths(1) }
                        Text(if (year) "${month.year}" else "${monthName(month)} ${month.year}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        IconAction(LedgerIcons.Next, "Próximo") { month = if (year) month.plusYears(1) else month.plusMonths(1) }
                    }
                    PrimaryButton("Salvar em Excel") { if (year) files.exportYear(month.year, false) else files.exportMonth(month, false) }
                    SoftButton("Salvar em texto (.csv)", Modifier.fillMaxWidth()) { if (year) files.exportYear(month.year, true) else files.exportMonth(month, true) }
                    Hint("A planilha mostra os valores, mesmo com o olho fechado. O arquivo fica onde você escolher.")
                }
            }
        }
        Leaf.HELP -> Page {
            item { TopBar("Ajuda", nav::back, eye = false) }
            item { GroupLabel("Perguntas frequentes") }
            item {
                var open by remember { mutableStateOf(-1) }
                Group {
                    FAQ.forEachIndexed { i, (question, answer) ->
                        Go(question, chevron = false, value = if (open == i) "−" else "+", spoken = question + if (open == i) ", aberta" else "") { open = if (open == i) -1 else i }
                        if (open == i) Text(answer.whole(), Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            item { GroupLabel("Falar com a gente") }
            // Sem e-mail de contato, a tela diz antes do toque o que a pessoa vai encontrar: outro site, que pede conta.
            if (CONTACT_MAIL.isEmpty()) item { Hint(CONTACT_BY_PAGE, Modifier.padding(horizontal = 4.dp)) }
            item {
                Group {
                    if (CONTACT_MAIL.isNotEmpty()) Go("Mandar um e-mail", subtitle = CONTACT_MAIL, icon = LedgerIcons.File) { files.openLink("mailto:$CONTACT_MAIL") }
                    Go("Página do app", subtitle = "Dúvidas e problemas: escreva lá. Abre o navegador.", icon = LedgerIcons.Code) { files.openLink(Home.PAGE) }
                }
            }
        }
        Leaf.ABOUT -> Page {
            item { TopBar("Sobre", nav::back, eye = false) }
            item {
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        BrandTile()
                        Column { Text("Cash Mode", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface); Hint("Versão $version") }
                    }
                    Text("O Cash Mode não é banco e não movimenta dinheiro. Ele só faz a conta do que dá para gastar. Para maiores de 18 anos.".whole(), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            item {
                Group {
                    Go("Termos de uso", icon = LedgerIcons.File) { open(Leaf.TERMS) }
                    Go("Política de privacidade", icon = LedgerIcons.Shield) { open(Leaf.POLICY) }
                }
            }
            val code = Home.words()
            item { GroupLabel(code.group) }
            item {
                Group {
                    Go(code.link, subtitle = "Abre o navegador.", icon = LedgerIcons.Code) { files.openLink(Home.PAGE) }
                    Go("Licenças", icon = LedgerIcons.File) { open(Leaf.LICENSES) }
                }
            }
            item { Hint(code.madeBy + if (CONTACT_MAIL.isNotEmpty()) " Contato: $CONTACT_MAIL." else " Contato pela página do app, em Ajuda.", Modifier.padding(horizontal = 4.dp)) }
        }
        Leaf.POLICY, Leaf.TERMS -> Page {
            val (title, parts) = if (leaf == Leaf.POLICY) "Política de privacidade" to POLICY else "Termos de uso" to TERMS
            item { TopBar(title, nav::back, eye = false) }
            parts.forEach { (head, text) ->
                item {
                    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(head, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(text.whole(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        Leaf.LICENSES -> Licenses(files, nav)
        Leaf.RESET -> Page {
            item { TopBar("Apagar tudo deste celular?", nav::back, eye = false) }
            item { ResetBlock(engine, notes, actions, files, start = true) }
        }
    }
}

/** Um texto de licença que vai dentro do app. [file] é o nome dele na pasta licenses/ do projeto. */
internal class LicenseDoc(val file: String, val title: String, val english: Boolean = true)
internal val GPL_DOC = LicenseDoc("GPL-3.0.txt", "Licença GPL-3.0")
internal val APACHE_DOC = LicenseDoc("Apache-2.0.txt", "Licença Apache 2.0")
internal val FONT_DOC = LicenseDoc("Archivo-OFL.txt", "Licença da letra Archivo")
internal val NOTICES_DOC = LicenseDoc("AVISOS.txt", "Avisos das bibliotecas", english = false)
internal val LICENSE_DOCS = listOf(GPL_DOC, APACHE_DOC, FONT_DOC, NOTICES_DOC)

/** O arquivo vem com as linhas cortadas em 70 colunas. Na tela, cada parágrafo vira um texto só, que quebra na largura do celular. */
internal fun paragraphs(text: String): List<String> =
    text.replace("\r", "").split(Regex("\n[ \t]*\n")).map { p -> p.lines().joinToString(" ") { it.trim() }.replace(Regex(" {2,}"), " ").trim() }.filter { it.isNotEmpty() }

/** Licenças: a lista e, por dentro, o texto completo de cada uma. Os textos vão no pacote do app: abrem sem internet. */
@Composable
private fun Licenses(files: FileActions, nav: Nav) {
    var doc by remember { mutableStateOf<LicenseDoc?>(null) }
    var text by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    // O voltar do celular fecha o texto antes de sair da página.
    DisposableEffect(nav) { nav.inner = { if (doc != null) { doc = null; true } else false }; onDispose { nav.inner = null } }
    fun read(d: LicenseDoc) { doc = d; text = null; failed = false; files.readLicense(d.file) { t -> if (doc == d) { text = t; failed = t == null } } }
    val shown = doc
    if (shown == null) Page {
        item { TopBar("Licenças", nav::back, eye = false) }
        item { Lead(Home.words().licenses) }
        item { Group { Go(GPL_DOC.title, subtitle = "A licença do Cash Mode. Texto completo.", icon = LedgerIcons.File) { read(GPL_DOC) } } }
        item { GroupLabel("Também usamos") }
        item {
            Group {
                Go("Archivo", subtitle = "A letra do app. Licença SIL Open Font 1.1.") { read(FONT_DOC) }
                Go("Kotlin e Jetpack Compose", subtitle = "A linguagem e as telas. Licença Apache 2.0.") { read(APACHE_DOC) }
                if (PHONE == "Android") Go("AndroidX", subtitle = "Banco de dados, aviso do dia e a digital. Licença Apache 2.0.") { read(APACHE_DOC) }
                Go(NOTICES_DOC.title, subtitle = "Quem fez cada parte e com qual licença.") { read(NOTICES_DOC) }
            }
        }
    } else Page {
        item { TopBar(shown.title, { doc = null }, eye = false) }
        val body = text
        when {
            failed -> item { ErrorText("Não deu para abrir este texto.") }
            body == null -> item { Hint("Abrindo…", Modifier.padding(horizontal = 4.dp)) }
            else -> {
                if (shown.english) item { Hint("O texto está em inglês, como foi publicado por quem o escreveu.", Modifier.padding(horizontal = 4.dp)) }
                paragraphs(body).forEach { p -> item { Text(p, Modifier.fillMaxWidth().padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) } }
            }
        }
    }
}

/** As perguntas de sempre, com o que o app faz hoje. */
internal val FAQ = listOf(
    "Como o app calcula o valor do dia?" to "Ele pega o que você tem, tira o que vence antes da sua próxima renda e divide pelos dias até lá. Se o período seguinte for mais apertado, ele já guarda um pouco, para o mês que vem não começar no aperto. Na tela inicial, toque em Ver a conta para ver os números.",
    "O app mexe no meu dinheiro?" to "Não. O Cash Mode não é banco. Ele não paga, não transfere e não guarda dinheiro. Só faz a conta com o que você anota.",
    "Preciso ligar meu banco?" to "Não. O app não se liga a banco nenhum. Você anota o que tem e o que gasta. Se quiser, baixe o extrato no app do banco (OFX ou CSV) e traga em Ajustes, Importar extrato: você confere antes de entrar.",
    "Como escondo os valores?" to "Toque no olho, no alto da tela. Para o app abrir sempre escondido, ligue em Ajustes, Segurança.",
    "Onde ficam meus dados?" to "Só no seu celular. O app não tem cadastro e não manda nada para a internet. Por isso, quem perde o celular ou desinstala o app sem uma cópia perde o que anotou.",
    "Troquei de celular, e agora?" to "No celular antigo, abra Ajustes, toque em Salvar uma cópia e guarde o arquivo. No celular novo, instale o app, toque em Trazer minha cópia e escolha o arquivo. Tudo volta como estava. Por enquanto, a cópia de um $PHONE só abre em outro $PHONE.",
    "Como apago tudo?" to "Em Ajustes, Apagar tudo deste celular. Some tudo o que está no app. Se quiser guardar, salve uma cópia antes.",
    // O app não fala com a internet: um aviso só chega junto com uma atualização.
    "O app é pago?" to "Não. ${Home.words().free} Se um dia isso mudar, o aviso vem na atualização.",
)

internal val TERMS = listOf(
    "Em resumo" to "O Cash Mode ajuda você a saber quanto dá para gastar por dia. Ele não é banco e não movimenta dinheiro. É para maiores de 18 anos. Não pede cadastro. ${Home.words().terms}",
    "O que o app faz" to "Você anota o que tem, o que ganha e o que gasta. O app faz a conta e mostra um valor para o dia. A conta depende do que você anota: confira sempre com o seu banco.",
    "Seus dados" to "Ficam só no seu celular. Guardar uma cópia é com você: sem ela, quem troca de celular ou desinstala o app perde o que anotou.",
    "O que o app não faz" to "Não paga contas, não transfere dinheiro, não empresta e não dá conselho de investimento.",
    "Se algo mudar" to "Se estes termos mudarem, o aviso vem na atualização do app.",
)

internal val POLICY = listOfNotNull(
    "Em resumo" to "O app guarda no seu celular o nome que você escrever e o que você anotar. Nada disso vai para a internet. Não tem cadastro, não tem anúncio e ninguém recebe seus dados.",
    "O que fica no celular" to "Seu nome, se você escreveu. Contas, cartões, gastos, entradas, assinaturas e ajustes. O extrato que você importar é lido no celular e não sai dele.",
    if (PHONE == "Android") "A trava" to "Quem confere a digital, o rosto ou a senha é o celular. O app não vê nem guarda."
    // No iPhone o app é uma página: quem a hospeda vê de onde ela foi pedida, e a política diz isso.
    else "A página do app" to "No iPhone, o app é uma página guardada no GitHub. Quando ela abre ou atualiza, o GitHub vê o endereço de internet do seu aparelho, como acontece em qualquer site. O que você anota não vai junto.",
    "A cópia" to "Quando você salva uma cópia, o arquivo vai para onde você escolher. Cuide dele: o arquivo não tem senha, e qualquer pessoa com ele consegue abrir.",
    "Como apagar" to "Em Ajustes, Apagar tudo deste celular. Desinstalar o app também apaga.",
    "Com quem falar" to if (CONTACT_MAIL.isNotEmpty()) "Pelo e-mail $CONTACT_MAIL ou pela página do app, em Ajustes, Ajuda." else "Pela página do app, em Ajustes, Ajuda. Para escrever lá é preciso ter uma conta no GitHub, que é grátis.",
)

/** O nome do arquivo da cópia, sem o final. */
internal fun copyName(today: LocalDate) = "cash-mode-copia-$today"

/** O que dizer quando o arquivo não abre. [start] é o começo dele: basta para saber se é a cópia do outro tipo de aparelho. */
internal fun refusedCopy(start: String): String {
    val from = if (start.startsWith("SQLite format 3")) "Android" else if (Regex("^\\uFEFF?\\s*\\{\\s*\"app\"\\s*:\\s*\"app-financeiro\"").containsMatchIn(start)) "iPhone" else null
    return if (from == OTHER_PHONE) "Esta cópia é de um $from. Por enquanto, ela só abre em outro $from. Nada foi mudado."
    else "Este arquivo não é uma cópia do app, ou está estragado. Nada foi mudado."
}

/** A única ação do app que não tem volta: oferece a cópia antes e pede a palavra por extenso. */
@Composable
internal fun ResetBlock(engine: Engine, notes: Map<String, String>, actions: Actions, files: FileActions, start: Boolean = false) = Block {
    var open by remember { mutableStateOf(start) }
    var word by remember { mutableStateOf("") }
    if (!start) SectionTitle("Apagar tudo")
    if (!open) {
        Hint("Apaga todos os dados e deixa o app como no primeiro dia.", Modifier.padding(bottom = 8.dp))
        TextAction("Apagar tudo e recomeçar", color = MaterialTheme.colorScheme.error) { open = true }
        return@Block
    }
    val count = engine.book.entries.count { !it.deleted }
    Text("Some para sempre: $count ${if (count == 1) "lançamento" else "lançamentos"}, contas, cartões, previstos, metas e ajustes.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    Hint("Não dá para desfazer. Só uma cópia salva fora do app traz de volta. Última cópia: ${noteDate(notes["ultima_copia"])?.let(::shortDate) ?: "nunca"}.", Modifier.padding(vertical = 8.dp))
    SoftButton("Salvar cópia antes", onClick = files::backup)
    VSpace(8.dp)
    Field(word, { word = it }, "Digite APAGAR para confirmar")
    val sure = word.trim().equals("APAGAR", ignoreCase = true)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (sure) ButtonShape("Apagar tudo", MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, Modifier, 48.dp) { actions.reset() }
        if (!start) TextAction("Cancelar") { open = false; word = "" }
    }
}

@Composable
fun CategoriesScreen(engine: Engine, nav: Nav) = Page {
    item { TopBar("Categorias", nav::back) { SoftButton("+ Nova") { nav.open(Panel.EditCategory()) } } }
    listOf(false to "Gastos", true to "Entradas").forEach { (income, title) ->
        item {
            Block {
                SectionTitle(title)
                engine.book.categories.filter { !it.archived && it.income == income }.forEach { c ->
                    Line(c.name, leading = { BankTile(c.name) }, subtitle = c.budget?.let { "Até ${money(it)} por mês" }, onClick = { nav.open(Panel.EditCategory(c)) })
                }
            }
        }
    }
}

@Composable
fun CategoryPanel(engine: Engine, panel: Panel.EditCategory, actions: Actions, onClose: () -> Unit) {
    val old = panel.existing
    val income = old?.income ?: panel.income
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var budget by remember { mutableStateOf<Cents?>(old?.budget) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (old == null) "Nova categoria" else "Editar categoria", Modifier.padding(horizontal = GUTTER), style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.padding(horizontal = GUTTER), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, { name = it; error = null }, "Nome", error = error)
            if (!income) MoneyField(budget, { budget = it }, "Quanto pretende gastar por mês (se quiser)")
            PrimaryButton("Pronto") {
                val clean = name.trim()
                error = when {
                    clean.isEmpty() -> "Dê um nome"
                    engine.book.categories.any { !it.archived && it.id != old?.id && it.income == income && it.name.equals(clean, true) } -> "Já existe uma com esse nome"
                    else -> null
                }
                if (error == null) actions.saveCategory(Category(old?.id ?: 0, clean, old?.icon ?: "📌", budget?.takeIf { it > 0 }, income)) { panel.then(it); onClose() }
            }
            if (old != null) TextAction("Arquivar", color = MaterialTheme.colorScheme.error) { actions.saveCategory(old.copy(archived = true)); onClose() }
        }
    }
}

@Composable
fun TrashScreen(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav) = Page {
    val book = engine.book
    item { TopBar("Excluídos e arquivados", nav::back) }
    val deleted = book.entries.filter { it.deleted }.sortedByDescending { it.id }.filter { it.groupId == null || it.id == it.groupId }
    val archived = book.accounts.filter { it.archived }.map { it.name to { actions.saveAccount(it.copy(archived = false)) } } +
        book.cards.filter { it.archived }.map { it.name to { actions.saveCard(it.copy(archived = false)) } } +
        book.categories.filter { it.archived }.map { it.name to { actions.saveCategory(it.copy(archived = false)) } } +
        // Previsto trocado por outro de mesmo nome não volta: ficariam dois. O que volta começa na próxima data.
        book.planned.filter { p -> p.archived && book.planned.none { !it.archived && it.kind == p.kind && it.name == p.name } }.mapNotNull { engine.fromNow(it) }.map { "${it.name} (previsto, ${shortDate(it.date)})" to { actions.savePlanned(it) } }
    notes["antes_restaurar"]?.let { day ->
        item {
            Block {
                SectionTitle("Antes da restauração")
                Hint("O que estava no app${noteDate(day)?.let { " em ${shortDate(it)}" }.orEmpty()}, antes de você trazer uma cópia. Voltar apaga o que foi lançado depois.")
                SoftButton("Trazer de volta", Modifier.padding(top = 8.dp)) { actions.undoRestore() }
            }
        }
    }
    if (deleted.isEmpty() && archived.isEmpty() && notes["antes_restaurar"] == null) item { Empty("Nada por aqui.") }
    if (archived.isNotEmpty()) item { Block { SectionTitle("Arquivados"); archived.forEach { (name, back) -> Line(name) { TextAction("Trazer de volta") { back() } } } } }
    if (deleted.isNotEmpty()) item { Block { SectionTitle("Excluídos"); deleted.take(100).forEach { e -> Line(book.title(e), subtitle = "${money(e.amount)} · ${dayLabel(e.date, engine.today)}") { TextAction("Trazer de volta") { nav.open(Panel.Restore(e)) } } } } }
}
