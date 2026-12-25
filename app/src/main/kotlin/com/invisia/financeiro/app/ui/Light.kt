package com.invisia.financeiro.app.ui

import com.invisia.financeiro.engine.Overview

/** A tela Acesa: amarela enquanto dá para gastar, preta quando acabou ou passou, branca sobre preto quando falta, branca enquanto não se sabe o saldo. Cor chapada, sem desenho atrás do número. */
internal enum class Light { ON, OFF, SHORT, WAITING }

/** O estado que o motor respondeu, em cor. Nenhum valor nasce aqui. */
internal fun lightOf(hero: Hero, o: Overview) = when {
    hero.value == null -> Light.WAITING
    hero.value > 0 && o.remainingToday > 0 -> Light.ON
    missingOf(o) != null -> Light.SHORT
    else -> Light.OFF
}
