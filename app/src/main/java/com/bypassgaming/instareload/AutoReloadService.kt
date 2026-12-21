package com.bypassgaming.instareload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.webkit.CookieManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Foreground service that reloads the Instagram URL every N seconds,
 * also when the app is in the background or the screen is off.
 */
class AutoReloadService : Service() {

    companion object {
        const val ACTION_STOP = "com.bypassgaming.instareload.action.STOP"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_DELAY = "extra_delay"
        const val DEFAULT_DELAY = 30
        const val MIN_DELAY = 5
        const val MAX_DELAY = 86_400

        private const val CHANNEL_ID = "auto_reload"
        private const val NOTIF_ID = 1
    }

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null

    private var url = ""
    private var delaySec = DEFAULT_DELAY
    private var secondsLeft = 0
    private var count = 0
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            secondsLeft--
            if (secondsLeft <= 0) {
                reloadNow()
            } else {
                publish()
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Must be called quickly after startForegroundService().
        enterForeground()

        val target = intent?.getStringExtra(EXTRA_URL)?.let { UrlValidator.normalizeInstagram(it) }
        if (target == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        val delay = (intent?.getIntExtra(EXTRA_DELAY, DEFAULT_DELAY) ?: DEFAULT_DELAY)
            .coerceIn(MIN_DELAY, MAX_DELAY)
        begin(target, delay)
        return START_NOT_STICKY
    }

    private fun begin(target: String, delay: Int) {
        handler.removeCallbacks(tick)
        url = target
        delaySec = delay
        count = 0
        secondsLeft = delay
        running = true

        acquireWakeLock()
        WebViewHolder.load(this, url)   // first load, not counted as a "reload"
        publish()
        updateNotification()
        handler.postDelayed(tick, 1000L)
    }

    private fun reloadNow() {
        count++
        secondsLeft = delaySec
        WebViewHolder.load(this, url)
        publish()
        updateNotification()
    }

    private fun publish() {
        ReloadState.set(ReloadStatus(running = running, count = count, secondsLeft = secondsLeft))
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "InstaReload::Loop").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    // ---- Notification -------------------------------------------------------------------------

    private fun enterForeground() {
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            flags
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, AutoReloadService::class.java).setAction(ACTION_STOP),
            flags
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_text, count))
            .setContentIntent(openApp)
            .addAction(R.drawable.ic_notif, getString(R.string.notif_stop), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    // Updated only once per reload (not every second) to stay light.
    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    // ---- Lifecycle ----------------------------------------------------------------------------

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL) WebViewHolder.trimMemory()
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        ReloadState.set(ReloadStatus(running = false, count = count, secondsLeft = 0))
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        CookieManager.getInstance().flush()
        WebViewHolder.destroyIfDetached()   // frees RAM when the app UI isn't open
        super.onDestroy()
    }
}
