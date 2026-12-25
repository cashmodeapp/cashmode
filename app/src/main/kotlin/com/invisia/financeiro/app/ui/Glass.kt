package com.invisia.financeiro.app.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * O menu do alto: uma pílula de vidro com "Menu" que, tocada, se abre para os dois lados com os cinco lugares do app.
 * Do Android 12 em diante o vidro desfoca de verdade o que passa por baixo. Antes dele não existe desfoque no sistema:
 * a pílula fica mais fechada, para o texto de cima continuar legível sobre o que rola por baixo.
 */

/** O que está desenhado atrás do menu, guardado para ele desfocar. Nulo onde o aparelho não desfoca. */
@Stable
internal class Backdrop(val layer: GraphicsLayer)

/** Há desfoque de verdade neste aparelho? Nas fotos de teste, não: elas mostram o vidro dos aparelhos antigos. */
@Composable
internal fun rememberBackdrop(): Backdrop? {
    if (Build.VERSION.SDK_INT < 31 || LocalInspectionMode.current) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

/** A tela se desenha uma vez no [backdrop] e aparece a partir dele: o menu usa o mesmo desenho, sem desenhar a tela de novo. */
internal fun Modifier.feeds(backdrop: Backdrop?) = if (backdrop == null) this else drawWithContent {
    backdrop.layer.record { this@drawWithContent.drawContent() }
    drawLayer(backdrop.layer)
}

private val Spot.icon: ImageVector get() = when (this) { Spot.TODAY -> LedgerIcons.Home; Spot.ACCOUNTS -> LedgerIcons.Wallet; Spot.SUBS -> LedgerIcons.Repeat; Spot.MONTH -> LedgerIcons.Month; Spot.SETTINGS -> LedgerIcons.Gear }

private val Swell = CubicBezierEasing(0.22f, 1.18f, 0.36f, 1f)
internal val MENU_HIGH = 50.dp

/**
 * [light]: letra branca, sobre fundo escuro. [plain]: o que está atrás é uma cor só (a tela inicial), e o vidro pode ser bem transparente mesmo sem desfoque.
 * Fica acima da tela inteira: enquanto está aberto, o primeiro toque fora só fecha.
 */
@Composable
internal fun GlassMenu(nav: Nav, light: Boolean, plain: Boolean, backdrop: Backdrop?) {
    val at = nav.spot ?: return
    val open = nav.menu
    val moving = motionOn()
    val p = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) { if (moving) p.animateTo(if (open) 1f else 0f, tween(460, easing = Swell)) else p.snapTo(if (open) 1f else 0f) }
    BackHandler(open) { nav.menu = false }
    val ink = if (light) PAPER else INK
    val density = LocalDensity.current
    val scale = minOf(density.fontScale, 1.3f) / density.fontScale
    val measurer = rememberTextMeasurer()
    // Se os cinco nomes não couberem lado a lado, a letra de todos encolhe junto, até caber.
    val room = with(density) { (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 36.dp).toPx() }
    val small = remember(scale, room, density) {
        var style = TextStyle(fontFamily = Archivo, fontWeight = FontWeight.Bold, fontSize = 12.sp * scale, lineHeight = 15.sp * scale)
        fun need(s: TextStyle) = Spot.entries.sumOf { maxOf(with(density) { 48.dp.toPx() }.toInt(), measurer.measure(it.label, s, softWrap = false, maxLines = 1).size.width + with(density) { 16.dp.toPx() }.toInt()) }
        var tries = 0
        while (need(style) > room && tries++ < 12) style = style.copy(fontSize = style.fontSize * 0.94f, lineHeight = style.lineHeight * 0.94f)
        style
    }
    // A caixa de tela cheia NÃO leva descrição: quem ocupa a tela inteira por cima esconde do leitor de tela tudo o que está embaixo.
    Box(Modifier.fillMaxSize()) {
        // Aberto, o fundo cobre a tela também para o leitor de tela, que só acha os cinco lugares e este "Fechar o menu".
        if (open) Box(Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "Fechar o menu"; onClick { nav.menu = false; true } }.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume(); nav.menu = false } })
        var spot by remember { mutableStateOf(Offset.Zero) }
        val blur = backdrop?.let { rememberGraphicsLayer() }
        Layout(
            content = {
                val word = MaterialTheme.typography.titleMedium.let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) }
                Row(
                    Modifier.graphicsLayer { alpha = (1f - p.value * 2.4f).coerceIn(0f, 1f) }.clip(RoundedCornerShape(29.dp))
                        .clickable(enabled = !open, role = Role.Button, onClickLabel = "Abrir o menu") { nav.menu = true }.semantics { stateDescription = if (open) "Aberto" else "Fechado" }.padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
                ) { Icon(LedgerIcons.Menu, null, Modifier.size(24.dp), tint = ink); Text("Menu", style = word, color = ink, maxLines = 1, softWrap = false) }
                Spot.entries.forEachIndexed { i, s ->
                    val on = s == at
                    Column(
                        Modifier.graphicsLayer { val t = p.value; alpha = ((t - 0.2f) * 2f).coerceIn(0f, 1f); translationX = (i - 2) * -34.dp.toPx() * (1f - t); (0.7f + 0.3f * t.coerceIn(0f, 1.1f)).let { scaleX = it; scaleY = it } }
                            .clip(RoundedCornerShape(24.dp)).background(if (!on) Color.Transparent else if (light) YELLOW else INK)
                            .selectable(on, enabled = open, role = Role.Tab) { nav.jump(s) }.padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        val tone = if (!on) ink else if (light) INK else YELLOW
                        Icon(s.icon, null, Modifier.size(24.dp), tint = tone)
                        Text(s.label, style = small, color = tone, maxLines = 1, softWrap = false)
                    }
                }
            },
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 5.dp).semantics { isTraversalGroup = true; traversalIndex = -1f }.onGloballyPositioned { spot = it.positionInRoot() }.drawWithContent {
                val round = CornerRadius(29.dp.toPx())
                val pill = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, round)) }
                // A sombra fica só do lado de fora: por baixo de um vidro ela apareceria como mancha.
                clipPath(pill, ClipOp.Difference) {
                    val shade = if (light) 0.45f else 0.16f
                    for (k in 1..9) { val g = k * 1.6.dp.toPx(); drawRoundRect(Color.Black.copy(alpha = shade / 9f * (1f - k / 12f)), Offset(-g, -g + 6.dp.toPx()), Size(size.width + g * 2, size.height + g * 2), CornerRadius(round.x + g)) }
                }
                clipPath(pill) {
                    if (backdrop != null && blur != null) {
                        blur.renderEffect = BlurEffect(16.dp.toPx(), 16.dp.toPx(), TileMode.Clamp)
                        blur.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.8f) })
                        blur.record(size = IntSize(size.width.toInt(), size.height.toInt())) { translate(-spot.x, -spot.y) { drawLayer(backdrop.layer) } }
                        drawLayer(blur)
                    }
                    // Sem desfoque, só a transparência não separa as letras do que passa por baixo.
                    val solid = if (backdrop != null || plain) 0f else 0.86f + 0.1f * p.value.coerceIn(0f, 1f)
                    if (solid > 0f) drawRect((if (light) Color(0xFF1E1E1E) else PAPER).copy(alpha = solid))
                    val a = if (light) 0.2f else 0.34f; val b = if (light) 0.08f else 0.12f
                    drawRect(Brush.linearGradient(listOf(PAPER.copy(alpha = a), PAPER.copy(alpha = b), PAPER.copy(alpha = a)), Offset(0f, 0f), Offset(size.width * 0.27f, size.height)))
                    val veil = p.value.coerceIn(0f, 1f)
                    if (veil > 0f && solid == 0f) drawRect(if (light) Color(0xFF141414).copy(alpha = 0.62f * veil) else PAPER.copy(alpha = 0.5f * veil))
                }
                drawRoundRect(ink.copy(alpha = 0.13f), cornerRadius = round, style = Stroke(1.dp.toPx()))
                clipRect(0f, 0f, size.width, round.x) { drawRoundRect(PAPER.copy(alpha = if (light) 0.42f else 0.75f), Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height), round, style = Stroke(1.dp.toPx())) }
                drawContent()
            },
        ) { all, box ->
            val t = p.value
            val wide = (box.maxWidth - 24.dp.roundToPx()).coerceAtLeast(0)
            val inner = (wide - 12.dp.roundToPx()).coerceAtLeast(0)
            val closedHigh = MENU_HIGH.roundToPx(); val openHigh = 62.dp.roundToPx()
            val button = all[0]
            val narrow = maxOf(118.dp.roundToPx(), button.maxIntrinsicWidth(closedHigh)).coerceAtMost(wide)
            val w = (narrow + (wide - narrow) * t).toInt().coerceAtLeast(1); val h = (closedHigh + (openHigh - closedHigh) * t.coerceIn(0f, 1.1f)).toInt()
            val word = button.measure(Constraints.fixed(narrow, closedHigh))
            // Cada lugar tem a largura do nome, e o que sobra se divide por igual. Se os cinco não couberem, a letra de todos encolhe junto.
            val items = all.drop(1)
            val need = items.map { maxOf(48.dp.roundToPx(), it.maxIntrinsicWidth(openHigh)) }
            val extra = ((inner - need.sum()) / items.size).coerceAtLeast(0)
            val tall = openHigh - 10.dp.roundToPx()
            val fits = need.sum() <= inner
            val cells = items.mapIndexed { i, m -> m.measure(Constraints.fixed(if (fits) need[i] + extra else inner / items.size, tall)) }
            layout(w, h) {
                // Quem é colocado por último fica por cima e recebe o toque, mesmo invisível e desligado.
                // Fechado, os cinco lugares nem entram na tela: por cima do botão eles engoliam o toque e o menu não abria.
                fun places() { var x = (w - cells.sumOf { it.width }) / 2; cells.forEach { it.place(x, (h - tall) / 2); x += it.width } }
                fun button() = word.place((w - narrow) / 2, (h - closedHigh) / 2)
                if (open) { button(); places() } else { if (t > 0f) places(); button() }
            }
        }
    }
}
