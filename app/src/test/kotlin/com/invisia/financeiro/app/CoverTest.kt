package com.invisia.financeiro.app

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** O véu tapa todas as janelas fora da frente, e o print fica livre com o app na frente. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CoverTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val cover = Cover()
    private val screen = activity.window
    private val panel = Dialog(activity).apply {
        // Como o Compose faz nos painéis: conteúdo com elevação.
        setContentView(View(activity).apply { elevation = 8 * resources.displayMetrics.density }); show()
    }.window!!

    private fun secure(w: Window) = w.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    private fun veil(w: Window) = w.decorView.findViewById<ViewGroup>(android.R.id.content).let { it.getChildAt(it.childCount - 1) }
    private fun covered(w: Window) = veil(w).let { v -> v.visibility == View.VISIBLE && (0 until (v.parent as ViewGroup).childCount).all { i -> (v.parent as ViewGroup).getChildAt(i).let { it === v || it.z < v.z } } }

    @Test fun `tapa a tela e o painel, por cima do conteudo elevado`() {
        cover.add(screen); cover.add(panel); cover.cover(true)
        assertTrue(covered(screen)); assertTrue(covered(panel))
        cover.cover(false)
        assertEquals(View.GONE, veil(screen).visibility); assertEquals(View.GONE, veil(panel).visibility)
    }

    @Test fun `painel aberto com o app ja coberto nasce coberto`() { cover.add(screen); cover.cover(true); cover.add(panel); assertTrue(covered(panel)) }

    @Test fun `trancado, o painel some e a tela fica para a porta`() {
        cover.add(screen); cover.add(panel); cover.hide(true)
        assertEquals(View.GONE, panel.decorView.visibility); assertEquals(View.VISIBLE, screen.decorView.visibility)
        cover.hide(false); assertEquals(View.VISIBLE, panel.decorView.visibility)
    }

    @Test fun `do 13 em diante nada impede o print`() { cover.add(screen); cover.add(panel); cover.cover(true); assertTrue(!secure(screen) && !secure(panel)) }

    @Test @Config(sdk = [30]) fun `ate o 12 so impede enquanto coberto`() {
        cover.add(screen); cover.add(panel)
        assertTrue(!secure(screen) && !secure(panel))
        cover.cover(true); assertTrue(secure(screen) && secure(panel))
        cover.cover(false); assertTrue(!secure(screen) && !secure(panel))
    }
}
