package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.invisia.financeiro.R
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.max

internal const val OPENING_MS = 2500
private val DrawC = CubicBezierEasing(0.5f, 0f, 0.2f, 1f)
private val Grow = CubicBezierEasing(0.7f, 0f, 0.8f, 0.4f)

/** Quanto de um trecho de [length] ms, que começa em [from], já passou em [t] ms. */
private fun part(t: Float, from: Int, length: Int) = ((t - from) / length).coerceIn(0f, 1f)

/**
 * A marca se desenha uma vez, por cima do app já pronto: o ponto acende, o C sai dele, vem o nome, e o ponto cresce até virar o amarelo da tela.
 * Tocar ou voltar pula. Sem animações, a marca fica parada por um instante. [at] congela um momento, para as fotos.
 */
@Composable
internal fun Opening(at: Int? = null, onDone: () -> Unit) {
    val moving = motionOn()
    val clock = remember { Animatable(at?.toFloat() ?: 0f) }
    LaunchedEffect(Unit) {
        if (at != null) return@LaunchedEffect
        if (moving) clock.animateTo(OPENING_MS.toFloat(), tween(OPENING_MS, easing = LinearEasing)) else delay(600)
        onDone()
    }
    BackHandler { onDone() }
    val still = !moving && at == null
    fun now() = if (still) 1600f else clock.value
    val name = stringResource(R.string.app_name)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - part(now(), 2200, 300) }.pointerInput(Unit) { detectTapGestures { onDone() } }.semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = now()
            // O desenho do ícone, em unidades dele: arco de centro (244, 256) e ponto em (373, 256).
            val unit = 150.dp.toPx() / 380f
            val middle = Offset(size.width / 2, size.height / 2 - 28.dp.toPx())
            fun place(x: Float, y: Float) = middle + Offset((x - 250f) * unit, (y - 256f) * unit)
            drawRect(INK)
            val drawn = DrawC.transform(part(t, 280, 700))
            if (drawn > 0f) {
                val r = 124.6f * unit
                drawArc(PAPER, -45f, -270f * drawn, false, place(244f, 256f) - Offset(r, r), Size(2 * r, 2 * r), style = Stroke(82.3f * unit))
            }
            val dot = place(373f, 256f)
            val lit = Motion.Rise.transform(part(t, 0, 300))
            // O bastante para cobrir o canto mais longe.
            val reach = hypot(max(dot.x, size.width - dot.x), max(dot.y, size.height - dot.y))
            val small = 50f * unit
            drawCircle(YELLOW, small * lit + (reach - small) * Grow.transform(part(t, 1650, 500)), dot, alpha = lit)
        }
        Text(name, Modifier.offset(y = 82.dp).graphicsLayer { alpha = part(now(), 950, 300) * (1f - part(now(), 1650, 200)) }, style = MaterialTheme.typography.headlineMedium, color = PAPER)
    }
}
