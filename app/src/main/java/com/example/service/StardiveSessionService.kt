package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.protocol.AgentPhase
import com.example.core.protocol.AgentStatus

/**
 * Foreground microphone service providing Stardive's ongoing live status notification
 * (Android counterpart to Dynamic Island / Live Activity) plus optional floating pill overlay.
 */
class StardiveSessionService : Service() {

    private var windowManager: WindowManager? = null
    private var pillView: LinearLayout? = null
    private var pillLabel: TextView? = null
    private var pillDetail: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_FROM_NOTIFICATION -> {
                onStopRequested?.invoke()
                stopForegroundCompat()
                removePill()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_STATUS -> {
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Listening"
                val detail = intent.getStringExtra(EXTRA_DETAIL).orEmpty()
                val phase = runCatching {
                    AgentPhase.valueOf(intent.getStringExtra(EXTRA_PHASE) ?: AgentPhase.LISTENING.name)
                }.getOrDefault(AgentPhase.LISTENING)
                val countdown = intent.getIntExtra(EXTRA_COUNTDOWN, -1).takeIf { it > 0 }
                val notification = buildNotification(label, detail, countdown)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, notification)
                updatePill(phase, label, detail, countdown)
            }
            else -> {
                val notification = buildNotification("Listening", "Speak a command…", null)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                showPillIfPermitted()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removePill()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_description)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(label: String, detail: String, countdown: Int?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, StardiveSessionService::class.java).setAction(ACTION_STOP_FROM_NOTIFICATION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (countdown != null) "$label · ${countdown}s" else label
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Stardive · $title")
            .setContentText(detail.ifEmpty { "Ready for your voice command" })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, if (countdown != null) "Cancel" else "Stop", stopIntent)
            .build()
    }

    private fun showPillIfPermitted() {
        if (pillView != null) return
        if (!Settings.canDrawOverlays(this)) return
        runCatching {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(40, 20, 40, 20)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 60f
                    setColor(Color.parseColor("#E60B1220"))
                    setStroke(2, Color.parseColor("#5538BDF8"))
                }
                setOnClickListener { onStopRequested?.invoke() }
            }
            val title = TextView(this).apply {
                text = "Stardive · Listening"
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 12f
                gravity = Gravity.CENTER
            }
            val sub = TextView(this).apply {
                text = "Tap pill to stop"
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
            }
            container.addView(title)
            container.addView(sub)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = 48
            }
            wm.addView(container, params)
            pillView = container
            pillLabel = title
            pillDetail = sub
        }
    }

    private fun updatePill(phase: AgentPhase, label: String, detail: String, countdown: Int?) {
        val color = when (phase) {
            AgentPhase.LISTENING -> "#38BDF8"
            AgentPhase.THINKING -> "#818CF8"
            AgentPhase.ACTING -> "#34D399"
            AgentPhase.CONFIRMING -> "#F59E0B"
            AgentPhase.DONE -> "#34D399"
            AgentPhase.ERROR -> "#F43F5E"
        }
        pillLabel?.apply {
            text = if (countdown != null) "$label · ${countdown}s" else label
            setTextColor(Color.parseColor(color))
        }
        pillDetail?.text = detail.ifEmpty { "Tap pill to stop" }.take(38)
    }

    private fun removePill() {
        pillView?.let { v -> runCatching { windowManager?.removeView(v) } }
        pillView = null
        pillLabel = null
        pillDetail = null
    }

    companion object {
        private const val CHANNEL_ID = "stardive_session"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_UPDATE_STATUS = "com.example.action.UPDATE_STATUS"
        private const val ACTION_STOP_FROM_NOTIFICATION = "com.example.action.STOP_SESSION"
        private const val EXTRA_PHASE = "phase"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_DETAIL = "detail"
        private const val EXTRA_COUNTDOWN = "countdown"

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        fun start(context: Context) {
            val intent = Intent(context, StardiveSessionService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun updateStatus(context: Context, status: AgentStatus) {
            val intent = Intent(context, StardiveSessionService::class.java).apply {
                action = ACTION_UPDATE_STATUS
                putExtra(EXTRA_PHASE, status.phase.name)
                putExtra(EXTRA_LABEL, status.label)
                putExtra(EXTRA_DETAIL, status.detail)
                putExtra(EXTRA_COUNTDOWN, status.countdown ?: -1)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StardiveSessionService::class.java))
        }
    }
}
