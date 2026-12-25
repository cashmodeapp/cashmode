package com.invisia.financeiro.app

import android.content.ComponentName
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.GlassMenu
import com.invisia.financeiro.app.ui.Nav
import com.invisia.financeiro.app.ui.Screen
import com.invisia.financeiro.app.ui.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * O menu de vidro com toque de verdade. As fotos não pegam isto: na primeira 0.6.0 o menu saiu bonito e não abria,
 * porque os cinco lugares, invisíveis com o menu fechado, ficavam por cima do botão e engoliam o toque.
 * O que o leitor de tela enxerga não dá para conferir aqui (a máquina de teste não calcula o que está coberto): isso se confere no emulador.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 26], application = android.app.Application::class)
class MenuDeVidroTest {
    /** A tela vazia em que o teste desenha não está no manifesto do app, de propósito: ela só existe aqui. */
    @get:Rule(order = 0) val door = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<android.app.Application>(); shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }
    @get:Rule(order = 1) val rule = createComposeRule()

    private val nav = Nav()
    private var under = 0
    private var view: View? = null

    private fun stage(menu: Boolean = true) {
        rule.setContent {
            view = LocalView.current
            Box(Modifier.fillMaxSize()) {
                // O que está na tela, por baixo do menu.
                // Com tamanho fixo: nesta máquina de teste a letra não tem a largura de verdade.
                Box(Modifier.padding(top = 200.dp).size(120.dp, 48.dp).clickable { under++ }) { Text("embaixo") }
                if (menu) GlassMenu(nav, light = false, plain = true, backdrop = null)
            }
        }
        rule.waitForIdle()
    }

    /** Toca num ponto da tela, em dp, como um dedo: quem estiver por cima é que recebe. */
    private fun tap(x: Float, y: Float) { rule.onRoot().performTouchInput { click(Offset(x * density, y * density)) }; rule.mainClock.advanceTimeBy(900); rule.waitForIdle() }
    private val wide get() = rule.runOnUiThread<Float> { view!!.width / view!!.resources.displayMetrics.density }

    /** Sem o menu, o toque do teste chega: se este caso falhar, o defeito é do teste e não do menu. */
    @Test fun `o toque do teste chega na tela`() {
        stage(menu = false)
        tap(30f, 224f); assertEquals(1, under)
    }

    @Test fun `tocar em Menu abre, tocar num lugar leva ate la`() {
        stage()
        assertFalse(nav.menu)
        tap(wide / 2, 30f)
        assertTrue("o toque no botão Menu não abriu o menu", nav.menu)
        // Aberto, o último lugar da direita é Ajustes.
        tap(wide - 50f, 36f)
        assertFalse("escolher um lugar fecha o menu", nav.menu)
        assertEquals(listOf<Screen>(Screen.Settings), nav.screens.toList()); assertEquals(Spot.SETTINGS, nav.spot)
    }

    @Test fun `aberto, o primeiro toque fora so fecha`() {
        stage()
        tap(wide / 2, 30f); assertTrue(nav.menu)
        tap(30f, 224f)
        assertFalse(nav.menu); assertEquals("o toque que fecha o menu não aperta o que está embaixo", 0, under)
        tap(30f, 224f); assertEquals(1, under)
    }

    @Test fun `fechado, o menu nao segura toque que e da tela`() {
        stage()
        tap(30f, 224f); assertEquals("o menu fechado segurou um toque que era da tela", 1, under)
        // Ao lado do botão, na mesma altura, não há nada do menu.
        tap(20f, 30f); assertFalse(nav.menu)
    }
}
