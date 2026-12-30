package com.osesantos.bobiverse

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.osesantos.bobiverse.data.Alert
import com.osesantos.bobiverse.data.AlertKind
import com.osesantos.bobiverse.data.Ttl
import com.osesantos.bobiverse.data.eventFrom
import com.osesantos.bobiverse.data.obj
import com.osesantos.bobiverse.data.objs
import com.osesantos.bobiverse.data.toNotify
import java.util.concurrent.TimeUnit

/** The background notifications switch, saved on the phone; on by default (José, 2026-12-30). */
object BackgroundChecks {
    private const val WORK = "bobiverse-check"
    private const val KEY = "notifications"

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(c: Context) = prefs(c).getBoolean(KEY, true)

    /** Saves the switch and schedules or cancels the check: off means nothing runs while the app is closed. */
    fun set(c: Context, on: Boolean) {
        prefs(c).edit { putBoolean(KEY, on) }
        apply(c)
    }

    fun apply(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (!enabled(c)) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<NotifyWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    const val WORK_NAME = WORK
}

/**
 * The 15-minute check: reads /v1/accounts/me and /v1/events through the shared cache and budget, and raises a
 * notification for each alert not shown before (at most 5, then a summary).
 */
class NotifyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? BobiverseApp ?: return Result.success()
        val c = app.container
        if (!BackgroundChecks.enabled(app) || c.tokens.get() == null) return Result.success()
        val me = c.api.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME).data.obj()
        val events = c.api.get("events", "/v1/events", mapOf("limit" to "50"), Ttl.EVENTS).data.obj().objs("events").map { eventFrom(it) }
        val notified = c.notified.all()
        val fresh = toNotify(me, events, notified)
        c.notified.add(events.map { it.id })
        Notify.post(app, fresh)
        return Result.success()
    }
}

/** Android notifications for alerts; tapping one opens the station that explains it. */
object Notify {
    private const val CHANNEL = "alerts"
    const val EXTRA_STATION = "station"

    fun station(k: AlertKind) = when (k) {
        AlertKind.MESSAGE, AlertKind.MISSION -> "COMMS"
        AlertKind.ARRIVED -> "STARMAP"
        else -> "BRIDGE"
    }

    fun post(c: Context, alerts: List<Alert>) {
        if (alerts.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Game alerts", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Impacts, arrivals, missions, depletion, messages" },
        )
        val nm = NotificationManagerCompat.from(c)
        val shown = alerts.take(5)
        shown.forEachIndexed { i, a -> nm.notify(a.eventId.hashCode(), build(c, a.kind.label, a.text, station(a.kind), i)) }
        if (alerts.size > shown.size) nm.notify(SUMMARY, build(c, "Bobiverse", "${alerts.size - shown.size} more alerts", "BRIDGE", 99))
    }

    private const val SUMMARY = 0x0B0B

    private fun build(c: Context, title: String, text: String, station: String, req: Int) =
        NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    c, req, Intent(c, MainActivity::class.java).putExtra(EXTRA_STATION, station).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
}
