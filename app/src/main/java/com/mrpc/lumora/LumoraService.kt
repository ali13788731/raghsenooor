package com.mrpc.lumora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Keeps LUMORA alive while a show is running or a room is open, even when the app is not on screen:
 * the flash, the music and the connection to the other phones keep working, and the notification at the top says so.
 */
class LumoraService : Service() {
    companion object {
        private const val CHANNEL = "lumora_run"
        private const val NOTIF_ID = 77
        private const val ACT_STOP = "com.mrpc.lumora.STOP"
        private const val X_TITLE = "title"
        private const val X_TEXT = "text"
        private const val X_STOP = "stop"
        /** set by the ViewModel: what the notification's button does (stop the show / close the room) */
        @Volatile var onStop: (() -> Unit)? = null

        fun sync(ctx: Context, title: String, text: String, stopLabel: String) {
            val i = Intent(ctx, LumoraService::class.java).putExtra(X_TITLE, title).putExtra(X_TEXT, text).putExtra(X_STOP, stopLabel)
            ContextCompat.startForegroundService(ctx, i)
        }
        fun end(ctx: Context) { ctx.stopService(Intent(ctx, LumoraService::class.java)) }
    }

    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            val ch = NotificationChannel(CHANNEL, "LUMORA", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACT_STOP) { onStop?.invoke(); return START_NOT_STICKY }
        ensureChannel()
        val title = intent?.getStringExtra(X_TITLE) ?: "LUMORA"
        val text = intent?.getStringExtra(X_TEXT) ?: ""
        val stopLabel = intent?.getStringExtra(X_STOP) ?: "Stop"
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, LumoraService::class.java).setAction(ACT_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, stopLabel, stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST else 0
        try { ServiceCompat.startForeground(this, NOTIF_ID, n, type) } catch (e: Exception) {
            // startForegroundService() must always be answered by startForeground(), otherwise Android kills the app
            try { startForeground(NOTIF_ID, n) } catch (e2: Exception) { }
            stopSelf(); return START_NOT_STICKY
        }
        try {
            if (wake == null) wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lumora:run").apply { acquire(6 * 60 * 60 * 1000L) }
            if (wifi == null) wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "lumora:wifi").apply { acquire() }
        } catch (e: Exception) { }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // swiped away from the recent apps: switch everything off safely
        onStop?.invoke(); stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        try { if (wake?.isHeld == true) wake?.release() } catch (e: Exception) { }
        try { if (wifi?.isHeld == true) wifi?.release() } catch (e: Exception) { }
        wake = null; wifi = null
        super.onDestroy()
    }
}
