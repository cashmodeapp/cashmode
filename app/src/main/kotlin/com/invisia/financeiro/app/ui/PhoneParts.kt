package com.invisia.financeiro.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.invisia.financeiro.engine.*
import com.invisia.financeiro.engine.Engine
import com.invisia.financeiro.ledger.DailySummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/*
 * O que só existe no Android. O iPhone tem o próprio arquivo, com os mesmos nomes, em iphone/src/jsMain.
 * Tudo o mais das telas é o mesmo código nos dois.
 */

/** O aparelho consegue avisar no fim do dia com o app fechado. */
internal const val HAS_DAILY = true
/** A partir de quantos lançamentos uma conta pesada sai da linha principal. */
internal const val HEAVY = 400

/**
 * Conta pesada que a tela pode esperar. Com livro pequeno sai na hora. Com livro grande roda fora da linha principal, para o toque não engasgar:
 * a tela mostra [empty] (ou o resultado anterior) até o novo chegar. O motor não muda depois de criado, então pode ser lido de outra linha.
 */
@Composable
internal fun <T> heavy(engine: Engine, empty: T, compute: () -> T): T =
    if (engine.book.entries.size < HEAVY) remember(engine) { compute() }
    else androidx.compose.runtime.produceState(empty, engine) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { compute() } }.value

/** A marca num quadrado preto, como o ícone: serve no claro e no escuro. */
@Composable
internal fun BrandTile() = Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(INK)) { BrandMark(56.dp) }
/** A hora do aviso, como aparece em Ajustes. */
internal fun clock(daily: com.invisia.financeiro.ledger.DailySummary) = "${daily.at.hour.toString().padStart(2, '0')}:${daily.at.minute.toString().padStart(2, '0')}"
/** De que tipo é este aparelho, e o outro: a cópia só abre no mesmo tipo. */
internal const val PHONE = "Android"
internal const val OTHER_PHONE = "iPhone"
/** Quantos dias sem cópia até lembrar, e a partir de quantos lançamentos. */
internal const val COPY_DAYS = 30L
internal const val COPY_ENTRIES = 30

/** O mesmo que o gesto de voltar do celular. */
@Composable
internal fun systemBack(): () -> Unit { val owner = LocalOnBackPressedDispatcherOwner.current; return { owner?.onBackPressedDispatcher?.onBackPressed() } }

/** Tela cheia sobre o preto da marca, nos dois temas. */
@Composable
internal fun DarkFrame(content: @Composable () -> Unit) = FinanceiroTheme(dark = true) { TriageFrame(yellow = false, content) }

/** Uma pergunta da primeira vez ocupa a tela toda. A primeira é acesa: preto sobre amarelo, nos dois temas. */
@Composable
internal fun TriageFrame(yellow: Boolean, content: @Composable () -> Unit) {
    val page = @Composable { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() } } }
    if (!yellow) return page()
    val c = Ledger.colors
    CompositionLocalProvider(LocalLedgerColors provides c.copy(money = INK)) {
        MaterialTheme(
            MaterialTheme.colorScheme.copy(
                primary = INK, onPrimary = YELLOW, background = YELLOW, onBackground = INK, surface = YELLOW, onSurface = INK, onSurfaceVariant = Color(0xFF333333),
                surfaceContainerHighest = Color(0xFFE5B000), surfaceContainerHigh = Color(0xFFE5B000), primaryContainer = Color(0xFFE5B000), onPrimaryContainer = INK, outline = INK,
            ), MaterialTheme.shapes, MaterialTheme.typography, page,
        )
    }
}

/** Como ontem fechou, na tela inicial. No Android o resumo chega como aviso do celular, então não há nada aqui. */
internal fun yesterdayOf(engine: Engine, notes: Map<String, String>, actions: Actions, nav: Nav): Warning? = null

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(current: LocalDate, onClose: () -> Unit, first: LocalDate? = null, last: LocalDate? = null, onPick: (LocalDate) -> Unit) {
    fun millis(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(
        millis(current),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = (first == null || utcTimeMillis >= millis(first)) && (last == null || utcTimeMillis <= millis(last))
        },
    )
    DatePickerDialog(onClose, confirmButton = { TextAction("Escolher") { state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } } }, dismissButton = { TextAction("Cancelar", onClick = onClose) }) { CoverThisWindow(); DatePicker(state) }
}

@Composable
internal fun DailyBlock(daily: DailySummary, actions: Actions, files: FileActions) =
    Block {
        SectionTitle("Aviso no fim do dia")
        SwitchLine("Resumo diário", "Como foi o dia e quanto dá para gastar amanhã. É o único aviso do app.", daily.enabled) { on -> if (on) files.enableDaily(daily.copy(enabled = true)) else actions.setDaily(daily.copy(enabled = false)) }
        if (daily.enabled) {
            val context = LocalContext.current
            if (!remember(context) { runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true) })
                Text("O Android está bloqueando o aviso. Desligue e ligue aqui, ou libere nas configurações do celular.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Hora", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                SoftButton("−") { actions.setDaily(daily.copy(at = daily.at.minusMinutes(30))) }
                Text("%02d:%02d".format(daily.at.hour, daily.at.minute), style = MaterialTheme.typography.titleLarge)
                SoftButton("+") { actions.setDaily(daily.copy(at = daily.at.plusMinutes(30))) }
            }
            val door = LocalDoor.current
            if (door.lockOn) Hint("Com a tela trancada, o aviso vem sem valores.")
            else if (door.opensHidden || Eye.shut) Hint("Com os valores escondidos, o aviso vem sem eles.")
            else SwitchLine("Mostrar valores na tela bloqueada", null, daily.showValues) { actions.setDaily(daily.copy(showValues = it)) }
        }
    }

/**
 * A rolagem do formulário de lançar. Em tela baixa com letra grande ele não cabe inteiro: fica mostrando o teclado até a última fileira
 * (o que está para cima aparece cortado sob o valor, e dá para ver que há mais), e vai ao alto quando há um erro ou alerta para ler.
 */
@Composable
internal fun formScroll(alert: String?): androidx.compose.foundation.ScrollState {
    val state = androidx.compose.foundation.rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(state.maxValue, alert) {
        if (state.maxValue !in 1 until Int.MAX_VALUE) return@LaunchedEffect
        if (alert != null) state.animateScrollTo(0) else state.scrollTo(state.maxValue)
    }
    return state
}
