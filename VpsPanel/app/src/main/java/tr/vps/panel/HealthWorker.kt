package tr.vps.panel

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class HealthWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val v = Vault(applicationContext)
        for (h in v.hosts()) {
            val sample = collect(v, h)
            val alerts = mutableListOf<String>()
            if (!sample.optBoolean("ok")) alerts.add("SSH kontrolü başarısız")
            else
                listOf("CPU", "RAM", "Disk", "Swap")
                    .filter { sample.optInt(it) >= 90 }
                    .forEach { alerts.add("$it %${sample.getInt(it)}") }
            if (h.domain.isNotBlank())
                try {
                    val days = certificateDays(h.domain)
                    if (days <= 21) alerts.add("TLS sertifikası için $days gün kaldı")
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    alerts.add("TLS doğrulaması başarısız")
                }
            val message = alerts.joinToString(" · ")
            v.prefs.edit().putString("alert/" + h.id, message).apply()
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            if (message.isEmpty()) {
                manager.cancel(h.id.hashCode())
                continue
            }
            manager.createNotificationChannel(
                NotificationChannel(
                    "health",
                    "Sunucu uyarıları",
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
            if (
                Build.VERSION.SDK_INT < 33 ||
                    applicationContext.checkSelfPermission(
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
            ) {
                val open =
                    PendingIntent.getActivity(
                        applicationContext,
                        0,
                        Intent(applicationContext, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                manager.notify(
                    h.id.hashCode(),
                    NotificationCompat.Builder(applicationContext, "health")
                        .setSmallIcon(android.R.drawable.stat_notify_error)
                        .setContentTitle(h.name)
                        .setContentText(message)
                        .setContentIntent(open)
                        .setOnlyAlertOnce(true)
                        .setAutoCancel(true)
                        .build(),
                )
            }
        }
        return Result.success()
    }
}
