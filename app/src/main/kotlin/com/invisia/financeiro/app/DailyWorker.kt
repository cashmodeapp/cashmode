package com.invisia.financeiro.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.invisia.financeiro.R
import com.invisia.financeiro.engine.Engine
import com.invisia.financeiro.engine.dailyDigest
import com.invisia.financeiro.ledger.DailySummary
import com.invisia.financeiro.ledger.LedgerRepository
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.first

/** Falta quanto para a próxima vez que o relógio marcar [at]. */
internal fun delayUntil(at: LocalTime, now: LocalDateTime): Duration {
    val today = now.toLocalDate().atTime(at)
    return Duration.between(now, if (today > now) today else today.plusDays(1))
}

/** A única notificação do app: o fechamento do dia, na hora escolhida. Cada execução marca a seguinte. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = LedgerRepository.get(applicationContext)
        val settings = repo.dailySummary.first()
        if (!settings.enabled) return Result.success()
        Engine(repo.book.first(), LocalDate.now()).dailyDigest()?.let {
            // Quem trancou a tela ou fechou o olho não quer os valores fora do app.
            if (Device(applicationContext).discreet) show(applicationContext, READY, "Abra para ver.", false) else show(applicationContext, it.title, it.text, settings.showValues)
        }
        schedule(applicationContext, settings, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val WORK = "resumo-diario"
        private const val CHANNEL = "resumo-diario"
        private const val NOTIFICATION_ID = 1
        internal const val READY = "Resumo do dia pronto"

        fun schedule(context: Context, settings: DailySummary, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
            val manager = WorkManager.getInstance(context)
            if (!settings.enabled) {
                manager.cancelUniqueWork(WORK)
                return
            }
            val request = OneTimeWorkRequestBuilder<DailyWorker>().setInitialDelay(delayUntil(settings.at, LocalDateTime.now())).build()
            manager.enqueueUniqueWork(WORK, policy, request)
        }

        private fun show(context: Context, title: String, text: String, showValues: Boolean) {
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (android.os.Build.VERSION.SDK_INT >= 33 && !allowed) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Resumo do dia", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
            )
            manager.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_monochrome).setContentTitle(title).setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    // Na tela bloqueada, sem valores, a menos que a pessoa queira.
                    .setVisibility(if (showValues) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_monochrome).setContentTitle(READY).build())
                    .setContentIntent(open).setAutoCancel(true).build(),
            )
        }
    }
}
