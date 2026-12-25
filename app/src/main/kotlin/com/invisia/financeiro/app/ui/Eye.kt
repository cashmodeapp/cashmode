package com.invisia.financeiro.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.engine.Cents

/**
 * O olho. Fechado, nenhum valor aparece em tela nenhuma: todo valor vira a mesma marca, do mesmo tamanho, sem sinal e sem cor.
 * Vale para o app inteiro. Quem lembra a escolha é o aparelho ([Door]), não a cópia de segurança.
 */
internal object Eye { var shut by mutableStateOf(false) }

internal const val MASK = "•••"
internal const val HIDDEN = "valor escondido"

/** Dentro das telas, todo dinheiro escrito passa por aqui (estes nomes ficam na frente dos do motor). */
internal fun money(cents: Cents): String = if (Eye.shut) "R$ $MASK" else com.invisia.financeiro.engine.money(cents)
internal fun plainMoney(cents: Cents): String = if (Eye.shut) MASK else com.invisia.financeiro.engine.plainMoney(cents)

/** O que a pessoa está digitando agora continua à vista. */
internal fun typedMoney(cents: Cents): String = com.invisia.financeiro.engine.money(cents)

/** Sinal, "voltou", "passou": o que diria se o valor é bom ou ruim some junto com ele. */
internal fun seen(text: String): String = if (Eye.shut) "" else text

/** Como o leitor de tela diz um texto que tem valor escondido. */
internal fun spokenMask(text: String): String = text.replace("R$ $MASK", HIDDEN).replace("R$\u00A0$MASK", HIDDEN).replace(MASK, HIDDEN)

private val VALUE = Regex("\\d{1,3}(\\.\\d{3})*,\\d{2}")
private val SENTENCE = Regex("(?<=[.!?])\\s+")

/**
 * Frase que chega pronta, do motor ou de um aviso guardado: com o olho fechado, as partes que têm valor saem inteiras
 * (esconder só o número deixaria "passou" e "ainda dá" contando o resto) e entra [instead] no lugar.
 */
internal fun hush(text: String, instead: String = "O valor do dia foi atualizado."): String {
    if (!Eye.shut) return text
    // "Salvo. O que você tem ainda cobre." não tem número, mas conta como ficou: escondido, o Salvo é sempre o mesmo.
    if (text.startsWith("Salvo.")) return "Salvo. $instead".trim()
    if (!VALUE.containsMatchIn(text)) return text
    val kept = text.split(SENTENCE).filter { !VALUE.containsMatchIn(it) }
    return (kept + instead).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Valores escondidos." }
}

/** O botão do olho. Aparece em toda tela que tem valor. */
@Composable
internal fun EyeButton(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onBackground) {
    val door = LocalDoor.current
    IconAction(if (Eye.shut) LedgerIcons.EyeShut else LedgerIcons.Eye, if (Eye.shut) "Mostrar valores" else "Esconder valores", modifier, tint) { door.blink() }
}

/** O ponto que acende: tocar nele mostra os valores de novo. */
@Composable
internal fun EyeDot(modifier: Modifier = Modifier) {
    val door = LocalDoor.current
    Box(modifier.size(74.dp).clip(CircleShape).background(YELLOW).clickable(role = Role.Button) { door.blink() }.semantics { contentDescription = "Mostrar valores" })
}

/** Uma tela que é feita só de valores, com o olho fechado: em vez de uma lista de marcas iguais, diz que está escondida. */
@Composable
internal fun HiddenPage(title: String, words: String, made: String, back: () -> Unit) = Page {
    item { TopBar(title, back) }
    item {
        Column(Modifier.fillMaxWidth().padding(top = 28.dp)) {
            EyeDot()
            VSpace(18.dp)
            Text(words, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            VSpace(6.dp)
            Hint("$made só de valores. Toque no ponto para acender.")
        }
    }
}
