package com.invisia.financeiro.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import com.invisia.financeiro.web.El
import com.invisia.financeiro.web.Look

/* O menu do alto: uma pílula de vidro com "Menu" que, tocada, se abre para os dois lados com os cinco lugares do app. O vidro está em site/app.css. */

private val Spot.icon get() = when (this) { Spot.TODAY -> LedgerIcons.Home; Spot.ACCOUNTS -> LedgerIcons.Wallet; Spot.SUBS -> LedgerIcons.Repeat; Spot.MONTH -> LedgerIcons.Month; Spot.SETTINGS -> LedgerIcons.Gear }
private val BUTTON = mapOf("type" to "button")

/** [light]: letra branca, sobre fundo escuro. Enquanto está aberto, o primeiro toque fora só fecha. */
@Composable
internal fun GlassMenu(nav: Nav, light: Boolean) {
    val at = nav.spot ?: return
    val open = nav.menu
    BackHandler(open) { nav.menu = false }
    if (open) El("div", Look("menu-fora", "", mapOf("aria-hidden" to "true")), setup = { el -> el.addEventListener("pointerdown", { e -> e.preventDefault(); nav.menu = false }) })
    El("nav", Look("menu" + (if (light) " claro" else "") + if (open) " on" else "", "", mapOf("aria-label" to "Telas"))) {
        El("button", Look("mb", "", BUTTON + ("aria-expanded" to "$open") + if (open) mapOf("inert" to "") else emptyMap()), click = { nav.menu = true }, setup = { it.innerHTML = LedgerIcons.Menu.svg + "<span>Menu</span>" })
        El("div", Look("ml", "", if (open) emptyMap() else mapOf("inert" to ""))) {
            Spot.entries.forEachIndexed { i, s -> El("button", Look("", "--d:${i - 2}", BUTTON + if (s == at) mapOf("aria-current" to "page") else emptyMap()), click = { nav.jump(s) }, setup = { it.innerHTML = s.icon.svg + "<span>${s.label}</span>" }) }
        }
    }
}
