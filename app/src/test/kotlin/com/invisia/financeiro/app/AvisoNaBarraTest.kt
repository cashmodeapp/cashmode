package com.invisia.financeiro.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.invisia.financeiro.app.ui.Eye
import com.invisia.financeiro.app.ui.blink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Um aviso que já está na barra do celular pode ter valores. Esconder os valores no app tira esse aviso de lá. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AvisoNaBarraTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val bar get() = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    // A fila da linha principal anda até o fim: ver OlhoAoAbrirTest.
    @After fun limpa() { Device(app).forget(); Eye.shut = false; org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }

    private fun lockWithNotice(): Lock {
        Device(app).forget(); Eye.shut = false
        bar.createNotificationChannel(NotificationChannel("teste", "Teste", NotificationManager.IMPORTANCE_DEFAULT))
        bar.notify(7, Notification.Builder(app, "teste").setContentTitle("Hoje: R$ 121,17").setSmallIcon(android.R.drawable.ic_dialog_info).build())
        assertEquals(1, bar.activeNotifications.size)
        return Lock(Robolectric.buildActivity(FragmentActivity::class.java).get()) {}
    }

    @Test fun fechar_o_olho_tira_o_aviso() { val lock = lockWithNotice(); lock.blink(); assertEquals(true, Eye.shut); assertEquals(0, bar.activeNotifications.size) }

    @Test fun abrir_o_olho_nao_mexe_na_barra() {
        val lock = lockWithNotice(); Eye.shut = true; lock.blink()
        assertEquals(false, Eye.shut); assertEquals(1, bar.activeNotifications.size)
    }

    @Test fun ligar_abrir_com_valores_escondidos_tira_o_aviso() { val lock = lockWithNotice(); lock.opensHidden = true; assertEquals(0, bar.activeNotifications.size) }

    @Test fun desligar_a_opcao_nao_mexe_na_barra() {
        Device(app).opensHidden = true
        val lock = lockWithNotice(); Device(app).opensHidden = true
        lock.opensHidden = false; assertEquals(1, bar.activeNotifications.size)
    }
}
