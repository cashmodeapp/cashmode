package com.invisia.financeiro.app.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * Uma linguagem de movimento só. Três curvas e cinco durações; a especificação de cada uso está em docs/IDENTIDADE.md.
 */
object Motion {
    /** Entrar: chega rápido e pousa. */
    val Rise = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    /** Sair: some sem chamar atenção. */
    val Leave = CubicBezierEasing(0.4f, 0f, 1f, 1f)
    /** Mudar de lugar à vista: a cor de Hoje, o marcador da aba. */
    val Glide = CubicBezierEasing(0.4f, 0.08f, 0.15f, 1f)

    const val TAP = 90
    const val QUICK = 180
    const val BASE = 320
    const val ENTER = 520
}

/** Falso deixa tudo no estado final, parado. As fotos de teste usam assim. */
val LocalMotionAllowed = staticCompositionLocalOf { true }

/** Há movimento? Não nas fotos, nem com "remover animações" ligado no Android. */
@Composable
fun motionOn(): Boolean = LocalMotionAllowed.current && !LocalInspectionMode.current && remember { ValueAnimator.areAnimatorsEnabled() }

/**
 * Aberta só nos primeiros quadros da tela. O que nasce junto com ela entra em sequência; o que aparece rolando já está
 * no lugar. Conta quadros, e não tempo: em celular lento o primeiro quadro pode demorar mais que a própria entrada.
 */
class Entrance { var open = true; internal set }

val LocalEntrance = compositionLocalOf<Entrance?> { null }

/** Sobe 22 dp e aparece. Quanto mais baixo na tela, mais tarde, até 150 ms: a sequência segue o olho, sem numerar nada. */
fun Modifier.riseIn(): Modifier = composed {
    val entrance = LocalEntrance.current
    if (entrance == null || !motionOn()) return@composed this
    val play = remember { entrance.open }
    if (!play) return@composed this
    val progress = remember { Animatable(0f) }
    val top = remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        delay((top.floatValue * 0.18f).toLong().coerceIn(0L, 150L))
        progress.animateTo(1f, tween(Motion.ENTER, easing = Motion.Rise))
    }
    val density = LocalDensity.current
    onPlaced { if (top.floatValue < 0f) top.floatValue = it.positionInRoot().y / density.density }.graphicsLayer {
        alpha = (progress.value * 1.6f).coerceAtMost(1f)
        translationY = (1f - progress.value) * 22.dp.toPx()
    }
}

/** Afunda um pouco enquanto o dedo está em cima. Nunca atrasa o toque. */
fun Modifier.sinks(source: InteractionSource, to: Float = 0.96f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) to else 1f, tween(if (pressed) Motion.TAP else Motion.QUICK, easing = Motion.Rise), label = "toque")
    graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** Uma linha que chega na sua vez: sobe 8 dp e aparece. O lugar dela já existe, e nada pula. */
@Composable
fun Modifier.emerge(visible: Boolean): Modifier {
    val t = animateFloatAsState(if (visible) 1f else 0f, tween(if (motionOn()) 240 else 0, easing = Motion.Rise), label = "linha")
    return graphicsLayer { alpha = t.value; translationY = (1f - t.value) * 8.dp.toPx() }
}

/** O número que estava no meio da tela inicial sobe para o visor. */
@Composable
fun Modifier.lands(play: Boolean = true): Modifier {
    val moving = play && motionOn()
    val t = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(Motion.ENTER, easing = Motion.Rise)) }
    return graphicsLayer { translationY = (1f - t.value) * 180.dp.toPx() }
}
