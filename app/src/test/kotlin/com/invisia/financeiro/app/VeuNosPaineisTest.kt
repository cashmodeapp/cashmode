package com.invisia.financeiro.app

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import com.invisia.financeiro.app.ui.CoverThisWindow
import com.invisia.financeiro.app.ui.HEAVY
import com.invisia.financeiro.app.ui.LocalCover
import com.invisia.financeiro.app.ui.heavy
import com.invisia.financeiro.app.ui.panelWindow
import com.invisia.financeiro.engine.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * O véu de cada painel depende de achar a janela dele por dentro do Compose. Se uma versão nova do Compose mudar isso,
 * o véu deixaria de cobrir os painéis sem ninguém notar. Este teste monta um painel e um diálogo de verdade e falha se a janela não for achada.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class VeuNosPaineisTest {
    private fun settle() { repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)) } }

    @Test fun `painel e dialogo do Compose ganham o veu`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val cover = Cover(); cover.add(activity.window)
        val found = mutableSetOf<String>()
        activity.setContent {
            CompositionLocalProvider(LocalCover provides cover) {
                ModalBottomSheet(onDismissRequest = {}) {
                    CoverThisWindow()
                    val window = panelWindow(LocalView.current)
                    SideEffect { if (window != null && window !== activity.window) found += "painel" }
                    Text("painel")
                }
                Dialog(onDismissRequest = {}) {
                    CoverThisWindow()
                    val window = panelWindow(LocalView.current)
                    SideEffect { if (window != null && window !== activity.window) found += "diálogo" }
                    Text("diálogo")
                }
            }
        }
        settle()
        assertEquals("o véu não achou a janela de: ${setOf("painel", "diálogo") - found}", setOf("painel", "diálogo"), found)
        assertEquals("a tela, o painel e o diálogo", 3, cover.size)
    }

    @Test fun `fora de painel nao ha janela para cobrir`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var asked = false; var window: android.view.Window? = activity.window
        activity.setContent { val w = panelWindow(LocalView.current); SideEffect { asked = true; window = w } }
        settle()
        assertTrue(asked); assertEquals(null, window)
    }

    @Test fun `conta pesada - livro pequeno sai na hora, livro grande chega depois sem travar a tela`() {
        val day = LocalDate.of(2026, 12, 22)
        val account = Account(1, null, "Conta", AccountKind.EVERYDAY, 1_000_00, day.minusYears(1))
        fun book(n: Int) = Book(accounts = listOf(account), entries = (1..n).map { Entry(it.toLong(), EntryKind.EXPENSE, 1_00, day.minusDays(it % 300L), 1) })
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var small: List<Int>? = null; var first: List<Int>? = null; var last: List<Int>? = null; var thread: Thread? = null
        val little = Engine(book(3), day); val big = Engine(book(HEAVY), day)
        activity.setContent {
            val a = heavy(little, emptyList()) { listOf(1) }
            val b = heavy(big, emptyList()) { thread = Thread.currentThread(); listOf(2) }
            SideEffect { small = a; if (first == null) first = b; last = b }
        }
        val start = System.currentTimeMillis()
        while (last != listOf(2) && System.currentTimeMillis() - start < 10_000) { settle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); Thread.sleep(20) }
        println("conta pesada: linha ${thread?.name}, primeira $first, última $last")
        assertEquals(listOf(1), small); assertEquals("o livro grande não espera na primeira tela", emptyList<Int>(), first); assertEquals(listOf(2), last)
        assertNotNull(thread); assertTrue("a conta pesada rodou na linha principal", thread !== Looper.getMainLooper().thread)
    }
}
