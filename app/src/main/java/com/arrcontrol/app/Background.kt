package com.arrcontrol.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.arrcontrol.app.data.*
import com.arrcontrol.app.ui.Routes
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private fun openAppIntent(ctx: Context, route: String?, req: Int): PendingIntent {
    val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    route?.let { i.putExtra("route", it) }
    return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

// =========================================================================== live download notification
class DownloadMonitor : Service() {
    companion object {
        private const val CHANNEL = "arr_progress"
        private const val ID = 4242
        private const val ACTION_STOP = "com.arrcontrol.app.STOP"
        private const val ACTION_PAUSE = "com.arrcontrol.app.PAUSE"
        private const val ACTION_RESUME = "com.arrcontrol.app.RESUME"
        @Volatile var running = false
        /** The user hid the notification: don't bring it back until the app restarts. */
        @Volatile var dismissed = false

        fun ensure(ctx: Context, s: AppSettings, activeDownloads: Int) {
            if (running || dismissed || activeDownloads == 0 || !s.downloadNotification || !s.of(ServiceType.QBIT).configured) return
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadMonitor::class.java)) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var qbit: QbitApi? = null
    private var pausedByUser = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        qbit = Services(ConfigStore(this).current).qbit
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Downloading", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { dismissed = true; stop(); return START_NOT_STICKY }
            ACTION_PAUSE -> { pausedByUser = true; scope.launch { runCatching { qbit?.pause("all") } } }
            ACTION_RESUME -> { pausedByUser = false; scope.launch { runCatching { qbit?.resume("all") } } }
        }
        if (!running) {
            ServiceCompat.startForeground(
                this, ID, build(null, emptyList()),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
            running = true
        }
        if (job == null) job = scope.launch { loop() }
        return START_NOT_STICKY
    }

    private suspend fun loop() {
        val q = qbit ?: return stop()
        var idle = 0
        while (currentCoroutineContext().isActive) {
            val d = runCatching { q.mainData() }.getOrNull()
            if (d != null) {
                val active = d.torrents.filter { it.downloading && !it.paused }
                if (active.isEmpty() && !pausedByUser) { if (++idle >= 3) break } else idle = 0
                runCatching { NotificationManagerCompat.from(this).notify(ID, build(d, active)) }
                Widgets.push(this, d, null)
            }
            delay(3000)
        }
        stop()
    }

    private fun stop() {
        running = false
        job?.cancel(); job = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun action(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, DownloadMonitor::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)

    private fun build(d: QbitData?, active: List<Torrent>): android.app.Notification {
        val size = active.sumOf { it.size }.coerceAtLeast(1)
        val pct = (active.sumOf { (it.size * it.progress).toLong() } * 100 / size).toInt()
        if (Build.VERSION.SDK_INT >= 36 && d != null && active.isNotEmpty()) return buildLive(d, active, pct)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFF8AB4FF.toInt())
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(this, Routes.DOWNLOADS, 7))
        when {
            d == null -> b.setContentTitle("Downloading").setContentText("Connecting to qBittorrent…").setProgress(0, 0, true)
            pausedByUser && active.isEmpty() -> b.setContentTitle("Downloads paused")
                .setContentText("${d.torrents.count { it.paused && it.progress < 1f }} torrents stopped")
                .addAction(0, "Resume all", action(ACTION_RESUME))
            else -> {
                val style = NotificationCompat.InboxStyle()
                active.sortedByDescending { it.dlSpeed }.take(5).forEach { style.addLine("${(it.progress * 100).toInt()}% · ${it.name}") }
                val eta = active.filter { it.dlSpeed > 0 }.maxOfOrNull { it.eta }
                b.setContentTitle("${active.size} download · ↓ ${Fmt.speed(d.dl)}")
                    .setContentText(active.maxByOrNull { it.dlSpeed }?.let { "${(it.progress * 100).toInt()}% · ${it.name}" } ?: "")
                    .setSubText("$pct%" + (eta?.let { " · ${Fmt.eta(it)}" } ?: ""))
                    .setProgress(100, pct, false)
                    .setStyle(style.setSummaryText("↑ ${Fmt.speed(d.up)}" + if (d.altSpeed) " · speed limited" else ""))
                    .addAction(0, "Pause all", action(ACTION_PAUSE))
            }
        }
        return b.addAction(0, "Hide", action(ACTION_STOP)).build()
    }

    /**
     * Android 16+ "Live Update": promoted ongoing notification with ProgressStyle.
     * Shown in the status-bar chip and, on One UI 8+, in Samsung's Now Bar.
     */
    @androidx.annotation.RequiresApi(36)
    private fun buildLive(d: QbitData, active: List<Torrent>, pct: Int): android.app.Notification {
        val top = active.maxByOrNull { it.dlSpeed }
        val eta = active.filter { it.dlSpeed > 0 }.maxOfOrNull { it.eta }
        val accent = 0xFF8AB4FF.toInt()
        val style = android.app.Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgressSegments(listOf(android.app.Notification.ProgressStyle.Segment(100).setColor(accent)))
            .setProgressTrackerIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_notify))
            .setProgress(pct.coerceIn(0, 100))
        val b = android.app.Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(accent)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(android.app.Notification.CATEGORY_PROGRESS)
            .setContentTitle(if (active.size == 1) "${top?.name ?: "Download"}" else "${active.size} download · $pct%")
            .setContentText("↓ ${Fmt.speed(d.dl)}" + (eta?.let { " · ${Fmt.eta(it)} left" } ?: "") + if (d.altSpeed) " · limited" else "")
            .setSubText("$pct%")
            .setShortCriticalText("$pct%")
            .setStyle(style)
            .setContentIntent(openAppIntent(this, Routes.DOWNLOADS, 7))
            .setForegroundServiceBehavior(android.app.Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(android.app.Notification.Action.Builder(null, "Pause all", action(ACTION_PAUSE)).build())
            .addAction(android.app.Notification.Action.Builder(null, "Hide", action(ACTION_STOP)).build())
        b.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        return b.build()
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }
}

// =========================================================================== quick settings tile
class AltSpeedTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private fun qbit() = Services(ConfigStore(applicationContext).current).qbit

    override fun onStartListening() { refresh() }

    override fun onClick() {
        val t = qsTile ?: return
        t.state = if (t.state == Tile.STATE_ACTIVE) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        t.updateTile()
        scope.launch {
            runCatching { qbit()?.toggleAltSpeed() }
            delay(400)
            refresh()
        }
    }

    private fun refresh() = scope.launch {
        val t = qsTile ?: return@launch
        val q = qbit()
        val d = q?.let { runCatching { it.mainData() }.getOrNull() }
        t.label = "Alt. speed"
        t.state = when { d == null -> Tile.STATE_UNAVAILABLE; d.altSpeed -> Tile.STATE_ACTIVE; else -> Tile.STATE_INACTIVE }
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = when {
            q == null -> "qBittorrent not set up"
            d == null -> "Offline"
            else -> "↓ ${Fmt.speed(d.dl)}"
        }
        t.updateTile()
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

// =========================================================================== home-screen widget
class ArrWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.render(context)
        LibraryCache.init(context.applicationContext)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { withTimeout(20_000) { Widgets.refresh(context) } } catch (_: Exception) {} finally { pending.finish() }
        }
    }
}

object Widgets {
    private const val PREFS = "arr_widget"
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    /** Saves fresh data (null = keep previous) and redraws every widget. */
    fun push(ctx: Context, qb: QbitData?, upcoming: List<CalendarItem>?) {
        val ids = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, ArrWidget::class.java))
        if (ids.isEmpty()) return
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        qb?.let { d ->
            val active = d.torrents.filter { it.downloading && !it.paused }
            e.putString("speed", "↓ ${Fmt.speed(d.dl)}")
            e.putString("active", (if (active.isEmpty()) "No active downloads" else "${active.size} active download${if (active.size == 1) "" else "s"}") + " · ↑ ${Fmt.speed(d.up)}")
        }
        upcoming?.let { u ->
            e.putString("up", u.take(3).joinToString("\n") { "${Fmt.day(it.dateUtc)} · ${it.title}" + if (!it.isMovie) " ${it.sub}" else "" }.ifBlank { "Nothing coming out this week" })
        }
        e.putString("time", LocalTime.now().format(timeFmt)).apply()
        render(ctx)
    }

    fun render(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, ArrWidget::class.java))
        if (ids.isEmpty()) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val v = RemoteViews(ctx.packageName, R.layout.widget_arr)
        v.setTextViewText(R.id.w_speed, p.getString("speed", "↓ —"))
        v.setTextViewText(R.id.w_active, p.getString("active", "Open the app to connect qBittorrent"))
        v.setTextViewText(R.id.w_up, p.getString("up", "—"))
        v.setTextViewText(R.id.w_time, p.getString("time", ""))
        v.setOnClickPendingIntent(R.id.w_root, openAppIntent(ctx, null, 8))
        v.setOnClickPendingIntent(R.id.w_dl, openAppIntent(ctx, Routes.DOWNLOADS, 9))
        mgr.updateAppWidget(ids, v)
    }

    suspend fun refresh(ctx: Context) = coroutineScope {
        // no widget on the home screen: nothing to download
        if (AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, ArrWidget::class.java)).isEmpty()) return@coroutineScope
        val svc = Services(ConfigStore(ctx).current)
        val qb = async { runCatching { svc.qbit?.mainData() }.getOrNull() }
        val up = async {
            val start = LocalDate.now().toString(); val end = LocalDate.now().plusDays(7).toString()
            val a = runCatching { svc.sonarr?.calendar(start, end)?.fresh() }.getOrNull().orEmpty()
            val b = runCatching { svc.radarr?.calendar(start, end)?.fresh() }.getOrNull().orEmpty()
            if (svc.sonarr == null && svc.radarr == null) null else (a + b).sortedBy { it.dateUtc ?: "9" }
        }
        push(ctx, qb.await(), up.await())
    }
}
