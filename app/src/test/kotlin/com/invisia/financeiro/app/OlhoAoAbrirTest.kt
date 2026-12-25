package com.invisia.financeiro.app

import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.Eye
import com.invisia.financeiro.ledger.LedgerRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * O olho ao abrir. O Android pode encerrar o app parado e, na volta, entregar a tela guardada: processo novo, tela "antiga".
 * Na primeira 0.6.0 o olho só fechava quando não havia tela guardada, e nessa volta os valores apareciam abertos.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OlhoAoAbrirTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @After fun limpa() {
        Device(app).forget(); Eye.shut = false; Wake.sleep()
        // Mexer no olho fora de uma tela de teste deixa um recado na fila da linha principal. A máquina de teste joga a fila fora no fim,
        // e o Compose ficaria esperando esse recado para sempre nos testes seguintes: aqui a fila anda até o fim.
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        // A tela de verdade abre o livro, e o livro é um só no processo: fechado aqui, o teste seguinte abre o dele.
        val shared = LedgerRepository::class.java.getDeclaredField("shared").apply { isAccessible = true }
        (shared.get(null) as? LedgerRepository)?.close(); shared.set(null, null)
        app.databaseList().forEach { app.deleteDatabase(it) }
    }

    /** Processo novo, com a tela guardada que o Android devolve. */
    private fun volta(prepare: Device.() -> Unit): Boolean {
        Device(app).apply { forget(); opened = true; prepare() }
        Eye.shut = false; Wake.sleep()
        val screen = Robolectric.buildActivity(MainActivity::class.java).create(Bundle())
        return Eye.shut.also { screen.destroy() }
    }

    @Test fun abrir_escondido_vale_com_a_tela_guardada() = assertTrue(volta { opensHidden = true })
    @Test fun olho_fechado_da_ultima_vez_vale_com_a_tela_guardada() = assertTrue(volta { hidden = true })
    @Test fun sem_nenhuma_das_duas_abre_a_vista() = assertFalse(volta { })

    @Test fun tela_refeita_no_mesmo_processo_nao_mexe_no_olho() {
        val device = Device(app).apply { forget(); opened = true; opensHidden = true }
        Wake.sleep(); Wake.start(device); assertTrue(Eye.shut)
        // A pessoa acendeu o ponto; girar o celular refaz a tela e o olho continua aberto.
        Eye.shut = false
        val screen = Robolectric.buildActivity(MainActivity::class.java).create(Bundle())
        assertFalse(Eye.shut); screen.destroy()
    }

    @Test fun apagar_tudo_esquece_as_escolhas_tambem_na_tela_aberta() {
        Device(app).forget()
        val lock = Lock(Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).get()) {}
        lock.opensHidden = true; lock.theme = "escuro"; lock.hidden = true; Eye.shut = true
        // O mesmo que o "Apagar tudo" faz: o aparelho esquece, e a porta é avisada.
        Device(app).forget(); lock.forget()
        assertFalse(lock.opensHidden); assertEquals("auto", lock.theme); assertFalse(Eye.shut)
        val device = Device(app); assertFalse(device.opensHidden); assertFalse(device.hidden); assertEquals("auto", device.theme)
    }

    @Test fun a_hora_da_saida_nao_depende_da_tela() {
        val device = Device(app).apply { forget(); opensHidden = true }
        Wake.sleep(); Wake.start(device); Eye.shut = false
        Wake.left(1_000); Wake.back(60_000, device); assertFalse("menos de um minuto fora", Eye.shut)
        // Saiu, a tela foi refeita lá fora (outra saída avisada), e voltou mais de um minuto depois da primeira.
        Wake.left(100_000); Wake.left(150_000); Wake.back(161_000, device); assertTrue(Eye.shut)
        Eye.shut = false; device.opensHidden = false
        Wake.left(200_000); Wake.back(900_000, device); assertFalse("sem a opção, só o olho guardado vale", Eye.shut)
    }
}
