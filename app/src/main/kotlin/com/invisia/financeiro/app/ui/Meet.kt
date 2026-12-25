package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A porta do app neste aparelho. A trava é só daqui: não vai na cópia de segurança. */
interface Door {
    /** Este aparelho já tinha aberto o app antes desta vez. */
    val returning: Boolean get() = false
    /** O aparelho tem a trava. Falso no iPhone, onde ela ainda não foi testada em aparelho real. */
    val hasLock: Boolean get() = false
    /** O celular tem senha, desenho ou digital: sem isso não há com o que trancar. */
    val canLock: Boolean get() = false
    val lockOn: Boolean get() = false
    /** Pede a confirmação do celular antes de ligar e antes de desligar. [then] diz se mudou. */
    fun setLock(on: Boolean, then: (Boolean) -> Unit = {}) = then(false)
    /** O olho ficou fechado da última vez. */
    var hidden: Boolean get() = false; set(_) {}
    /** "Abrir com valores escondidos": toda vez que o app abre, o olho começa fechado. */
    var opensHidden: Boolean get() = false; set(_) {}
    /** A aparência que a pessoa escolheu: "auto" segue o celular, "claro" ou "escuro" ficam sempre assim. */
    var theme: String get() = "auto"; set(_) {}

    object None : Door
}

internal val LocalDoor = staticCompositionLocalOf<Door> { Door.None }

/** Abre ou fecha o olho, e o aparelho lembra. */
internal fun Door.blink() { Eye.shut = !Eye.shut; hidden = Eye.shut }

/** Como a pessoa quer ser chamada; vazio se não disse. */
internal val LocalName = staticCompositionLocalOf { "" }

/** O alto da tela inicial: o dia e, para quem disse o nome, o primeiro nome na frente. */
@Composable
internal fun homeTitle(today: java.time.LocalDate) = homeWords(LocalName.current, homeDay(today))
internal fun homeWords(name: String, day: String): String = name.trim().substringBefore(' ').take(14).let { if (it.isEmpty()) day else "$it, ${day.replaceFirstChar { c -> c.lowercase() }}" }

/** Pergunta uma vez, na segunda abertura. Qualquer resposta encerra; depois, só em Ajustes. */
internal fun meets(notes: Map<String, String>, door: Door) = door.returning && notes["apresentado"].isNullOrEmpty() && (notes["entrou"].isNullOrEmpty() || door.hasLock && door.canLock && !door.lockOn)

/** "Como te chamo?" e, onde dá, trancar a tela. */
@Composable
internal fun MeetScreen(notes: Map<String, String>, actions: Actions) = DarkFrame {
    val door = LocalDoor.current
    var name by remember { mutableStateOf(notes["nome"].orEmpty()) }
    // O nome já foi perguntado nas boas-vindas: aqui fica só a trava.
    val asked = !notes["entrou"].isNullOrEmpty()
    fun done() { name.trim().let { if (it != notes["nome"].orEmpty()) actions.note("nome", it) }; actions.note("apresentado", "1") }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BrandMark(112.dp)
            Text(if (asked) "Trancar o app?" else "Como te chamo?", style = MaterialTheme.typography.displaySmall, color = PAPER)
            if (!asked) Field(name, { name = it }, "Seu nome", hint = "Pode deixar em branco.")
            if (door.canLock) Text("Trancar esconde a tela de quem pegar seu celular. Para abrir, o app pede a digital, o rosto ou a senha do celular.", style = MaterialTheme.typography.bodyLarge, color = PAPER)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (door.canLock) {
                ButtonShape("Trancar o app", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp) { door.setLock(true) { if (it) done() } }
                if (name.isNotBlank() && !asked) ButtonShape("Salvar só o nome", PAPER, INK, Modifier.fillMaxWidth().padding(top = 6.dp), 56.dp) { done() } else TextAction("Agora não") { done() }
            } else {
                ButtonShape("Pronto", YELLOW, INK, Modifier.fillMaxWidth(), 56.dp) { done() }
                TextAction("Agora não") { done() }
            }
        }
    }
}

/** Nome e trava, em Ajustes. */
@Composable
internal fun MeBlock(notes: Map<String, String>, actions: Actions) = Block {
    val door = LocalDoor.current
    val saved = notes["nome"].orEmpty()
    var name by remember(saved) { mutableStateOf(saved) }
    SectionTitle("Você")
    Field(name, { name = it }, "Como te chamo?")
    if (name.trim() != saved) SoftButton("Salvar nome") { actions.note("nome", name.trim()) }
    if (door.hasLock) {
        SwitchLine("Trancar a tela", "Pede a digital, o rosto ou a senha do celular ao abrir, e de novo após 1 minuto fora. Só esconde a tela de quem pegar seu celular.", door.lockOn) { on -> if (on && !door.canLock) actions.say("Ponha uma senha no celular para poder trancar.") else door.setLock(on) }
        if (door.lockOn) Hint("Com a trava, a lista de recentes não mostra seus valores, e o aviso do dia vem sem eles. Print, gravação e transmissão da tela mostram.")
    }
}
