package com.invisia.financeiro.app.ui

/*
 * O gesto que transforma a Acesa em Linha, sem nada de tela: o mesmo código decide no Android e no iPhone.
 * Distâncias em dp (ou px do CSS) e tempo em ms. Os números foram aprovados no protótipo: não mude sem mostrar.
 */
internal object Gesture {
    /** Quanto o dedo anda, em alturas de tela, para ir de 0 (acesa) a 1 (linha). */
    const val TRAVEL = 0.62f
    /** Rapidez, em dp por ms, que decide sozinha para que lado ir. */
    const val FLICK = 0.35f
    /** Devagar, decide a posição. */
    const val OPEN_AT = 0.42f
    /** Puxando a lista para baixo, basta sair um quinto do lugar para acender. */
    const val STAY_OPEN = 0.8f
    /** Dedo parado por mais que isto não tem mais velocidade. */
    const val STILL = 90L
    const val STIFFNESS = 190f
    const val DAMPING = 21f

    fun settle(t: Float, speed: Float): Boolean = if (speed > FLICK) true else if (speed < -FLICK) false else t > OPEN_AT
    /** Soltou depois de puxar a lista para baixo. */
    fun settlePull(t: Float): Boolean = t >= STAY_OPEN
    /** A posição durante o puxão para baixo, a partir da linha aberta. */
    fun pulled(down: Float, height: Float): Float = 1f - maxOf(0f, down) / (height * TRAVEL)
}

/** Um dedo na tela, do toque até soltar. [y] cresce para baixo. */
internal class Drag(private val from: Float, private val height: Float, private val y: Float, time: Long) {
    private var lastY = y
    private var lastTime = time
    /** Média que pesa mais o que acabou de acontecer. Positiva para cima. */
    var speed = 0f; private set
    var t = from; private set
    /** A mesma velocidade na unidade de [t], por segundo: é com ela que a mola continua o movimento. */
    val rate get() = speed * 1000f / (height * Gesture.TRAVEL)

    /** Acompanha o dedo. Fora de 0 a 1 ele pesa, em vez de parar seco. */
    fun move(y: Float, time: Long): Float {
        val dt = maxOf(1L, time - lastTime)
        speed = 0.6f * speed + 0.4f * ((lastY - y) / dt)
        lastY = y; lastTime = time
        val raw = from + (this.y - y) / (height * Gesture.TRAVEL)
        t = if (raw < 0f) raw * 0.25f else if (raw > 1f) 1f + (raw - 1f) * 0.2f else raw
        return t
    }

    /** Verdadeiro: vira linha. Falso: acende. */
    fun release(time: Long): Boolean {
        if (time - lastTime > Gesture.STILL) speed = 0f
        return Gesture.settle(t, speed)
    }
}

/** A mola que termina o movimento. [v] em unidades de [x] por segundo. */
internal class Spring(var x: Float, var v: Float, private val to: Float) {
    /** Um quadro. Devolve verdadeiro quando chegou. */
    fun step(seconds: Float): Boolean {
        val dt = minOf(0.032f, seconds) / 4
        repeat(4) { v += (-Gesture.STIFFNESS * (x - to) - Gesture.DAMPING * v) * dt; x += v * dt }
        if (kotlin.math.abs(x - to) < 0.001f && kotlin.math.abs(v) < 0.01f) { x = to; v = 0f; return true }
        return false
    }
}

internal fun clamp(v: Float, low: Float = 0f, high: Float = 1f) = minOf(high, maxOf(low, v))
internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Quanto a linha [i] da lista já entrou: uma atrás da outra, até a décima. */
internal fun rowIn(t: Float, i: Int) = clamp((t - 0.3f - minOf(i, 9) * 0.05f) / 0.24f)
/** A queda da gota, do amarelo até Hoje. */
internal fun dropAt(t: Float) = clamp((t - 0.5f) / 0.42f)
/** Quanto a borda do bloco curva no meio, conforme a pressa. [below] é o que falta até o pé da tela. */
internal fun bulge(rate: Float, below: Float) = clamp(rate * 16f, -46f, 46f) * clamp(below / 60f + 0.2f)
