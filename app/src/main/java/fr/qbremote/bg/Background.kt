package fr.qbremote.bg

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fr.qbremote.MainActivity
import fr.qbremote.R
import fr.qbremote.data.AppPrefs
import fr.qbremote.data.QbClient
import fr.qbremote.data.Server
import fr.qbremote.data.ServerStore
import fr.qbremote.data.Torrent
import fr.qbremote.ui.fmtSpeed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

const val EXTRA_HASH = "fr.qbremote.HASH"
const val EXTRA_SERVER = "fr.qbremote.SERVER"

/** Tells the user when a download finishes. */
object Completion {
    private const val CHANNEL = "done"

    fun check(ctx: Context, server: Server, torrents: List<Torrent>) {
        val prefs = ctx.getSharedPreferences("done", Context.MODE_PRIVATE)
        val known = prefs.getStringSet(server.id, null)
        val doneNow = torrents.filter { it.isComplete }.map { it.hash }.toSet()
        prefs.edit().putStringSet(server.id, doneNow).apply()
        // First look at this server: remember what is already finished, without notifying.
        if (known == null || !AppPrefs(ctx).notifyDone) return
        torrents.filter { it.isComplete && it.hash !in known }.forEach { notify(ctx, server, it) }
    }

    private fun notify(ctx: Context, server: Server, t: Torrent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Téléchargements terminés", NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_HASH, t.hash).putExtra(EXTRA_SERVER, server.id)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(
            ctx, t.hash.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Téléchargement terminé")
            .setContentText(t.name)
            .setSubText(server.name)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(t.hash.hashCode(), n) }
    }
}

/** Every 15 minutes: checks each server for finished downloads and refreshes the widget. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val store = ServerStore(applicationContext)
        val servers = store.load()
        val activeId = store.activeId ?: servers.firstOrNull()?.id
        for (s in servers) {
            runCatching {
                val ts = QbClient(s).torrents()
                Completion.check(applicationContext, s, ts)
                if (s.id == activeId) SpeedWidget.update(applicationContext, s.name, ts)
            }
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun runOnce(ctx: Context) {
            WorkManager.getInstance(ctx).enqueue(OneTimeWorkRequestBuilder<SyncWorker>().build())
        }
    }
}

/** Home screen widget: speeds and active torrents of the server in use. */
class SpeedWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        push(ctx)
        SyncWorker.runOnce(ctx)
    }

    companion object {
        private var lastPush = 0L

        fun update(ctx: Context, serverName: String, torrents: List<Torrent>, throttle: Boolean = false) {
            val now = System.currentTimeMillis()
            if (throttle && now - lastPush < 30_000) return
            lastPush = now
            ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).edit()
                .putString("name", serverName)
                .putLong("dl", torrents.sumOf { it.dlspeed })
                .putLong("up", torrents.sumOf { it.upspeed })
                .putInt("active", torrents.count { it.isActive })
                .putInt("downloading", torrents.count { it.isDownloading })
                .putLong("time", now)
                .apply()
            push(ctx)
        }

        private fun push(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, SpeedWidget::class.java))
            if (ids.isEmpty()) return
            val p = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)
            val views = RemoteViews(ctx.packageName, R.layout.widget_speed)
            val time = p.getLong("time", 0)
            if (time == 0L) {
                views.setTextViewText(R.id.w_name, "QB Remote")
                views.setTextViewText(R.id.w_speed, "En attente du serveur")
                views.setTextViewText(R.id.w_info, "")
            } else {
                views.setTextViewText(R.id.w_name, p.getString("name", ""))
                views.setTextViewText(R.id.w_speed, "↓ ${fmtSpeed(p.getLong("dl", 0))}   ↑ ${fmtSpeed(p.getLong("up", 0))}")
                val hour = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(time))
                views.setTextViewText(
                    R.id.w_info,
                    "${p.getInt("downloading", 0)} en cours · ${p.getInt("active", 0)} actifs · $hour",
                )
            }
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.w_root, pi)
            manager.updateAppWidget(ids, views)
        }
    }
}
