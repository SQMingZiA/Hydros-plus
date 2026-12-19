package org.cqutosp.hydros.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import org.cqutosp.hydros.MainActivity
import org.cqutosp.hydros.R
import org.cqutosp.hydros.data.HydrosApplication
import org.cqutosp.hydros.data.safely
import org.cqutosp.hydros.ui.state.SessionUi
import org.cqutosp.hydros.ui.state.sessionActionLabel
import org.cqutosp.hydros.ui.state.sessionNotificationText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import org.cqutosp.hydros.ui.state.SessionStage
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Android host for the session monitor and its foreground notification. */
class SessionWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = (application as HydrosApplication).dependencies
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("session", "设备使用", NotificationManager.IMPORTANCE_LOW))
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(1, notification())
        }
    }

    private fun notification(value: SessionUi? = graph.sessions.session.value): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra(
                org.cqutosp.hydros.data.notify.HydrosNotifier.EXTRA_DEEP_LINK, "session"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val closeIntent = Intent(this, SessionWatchService::class.java).setAction("finish")
            .setData(android.net.Uri.parse("hydros:finish/" + value?.startedAt))
        val close = PendingIntent.getService(
            this, 1, closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, "session")
            .setSmallIcon(R.drawable.ic_water)
            .setContentTitle(value?.device?.name ?: "设备使用准备中")
            .setContentText(sessionNotificationText(value, graph.sessions.observation.value))
            .setStyle(Notification.BigTextStyle().bigText(sessionNotificationText(value, graph.sessions.observation.value)))
            .setContentIntent(open)
            .setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .apply {
                if (value != null) {
                    setWhen(value.startedAt)
                    setUsesChronometer(value.endedAt == null)
                    addAction(Notification.Action.Builder(null, sessionActionLabel(value), close)
                        .setAuthenticationRequired(true).build())
                }
            }
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "finish") {
            scope.launch {
                try {
                    graph.restore()
                    val active = graph.sessions.session.value ?: return@launch
                    if (intent.dataString == "hydros:finish/" + active.startedAt)
                        graph.sessions.finish(graph.auth.credentials.value)
                }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) {
                    graph.sessions.reportActionFailure(error)
                    getSystemService(NotificationManager::class.java).notify(1, notification())
                }
            }
        }
        if (watch == null) {
            watch = scope.launch {
                try {
                    safely {
                        graph.restore()
                        val notificationUpdates = launch {
                            combine(graph.sessions.session, graph.sessions.observation) { session, _ -> session }.collect { session ->
                                if (session != null) getSystemService(NotificationManager::class.java).notify(1, notification(session))
                            }
                        }
                        val reminders = launch {
                            graph.sessions.session.collectLatest { active ->
                                if (active == null || active.endedAt != null) return@collectLatest
                                val prefs = getSharedPreferences("experience", MODE_PRIVATE)
                                val uncertain = active.stage in setOf(SessionStage.OPEN_UNCONFIRMED, SessionStage.CLOSE_UNCONFIRMED)
                                val times = if (uncertain) listOf(1) else listOf(10, 20)
                                val since = if (uncertain) System.currentTimeMillis() else active.startedAt
                                for (minute in times) {
                                    kotlinx.coroutines.delay((since + minute * 60000L - System.currentTimeMillis()).coerceAtLeast(0))
                                    val key = if (uncertain) "unknown" else "minute$minute"
                                    if (prefs.getLong("last$key", -1) == active.startedAt || !prefs.getBoolean(key, true)) continue
                                    if (graph.sessions.session.value != active) break
                                    val posted = org.cqutosp.hydros.data.notify.HydrosNotifier.notify(
                                        this@SessionWatchService, graph.store.notifications(),
                                        org.cqutosp.hydros.data.notify.NotificationTopic.WATER,
                                        if (uncertain) "用水状态待核实" else "用水已满 ${minute} 分钟",
                                        "请确认是否仍在用水，停止后请核对结算状态。", 1510, "session")
                                    if (posted) prefs.edit().putLong("last$key", active.startedAt).apply()
                                }
                            }
                        }
                        try { graph.sessionMonitor().watch {} } finally { notificationUpdates.cancel(); reminders.cancel() }
                    }
                } finally {
                    watch = null
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            context.startForegroundService(Intent(context, SessionWatchService::class.java))
        }
    }
}
