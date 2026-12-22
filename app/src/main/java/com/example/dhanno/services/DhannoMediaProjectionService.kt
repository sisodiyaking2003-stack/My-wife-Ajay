package com.example.dhanno.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Play-Policy compliant Foreground Service for MediaProjection active sharing indicator.
 * - Requires explicit MediaProjectionManager consent token from Activity before start.
 * - Always displays a visible persistent notification with a 1-tap Stop Sharing action.
 * - Never performs hidden background recording or credential capture.
 */
class DhannoMediaProjectionService : Service() {
    private var mediaProjection: MediaProjection? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSharingAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSharingAndSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildActiveNotification()
        val foregroundStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        }.getOrElse { ex ->
            _lastStatusMessage.value = "OS blocked MediaProjection foreground start: ${ex.message}"
            false
        }

        if (!foregroundStarted) {
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Int.MIN_VALUE && resultData != null) {
            runCatching {
                val mgr = getSystemService(MediaProjectionManager::class.java)
                val projection = mgr?.getMediaProjection(resultCode, resultData)
                projection?.registerCallback(projectionCallback, null)
                mediaProjection = projection
                _lastStatusMessage.value = "Active MediaProjection consent verified."
            }.onFailure { ex ->
                _lastStatusMessage.value = "Could not bind MediaProjection token: ${ex.message}"
                stopSharingAndSelf()
                return START_NOT_STICKY
            }
        } else {
            _lastStatusMessage.value = "Indicator active (no capture frame stream attached)."
        }

        _isSharingActive.value = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
        _isSharingActive.value = false
        super.onDestroy()
    }

    private fun stopSharingAndSelf() {
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
        _isSharingActive.value = false
        _lastStatusMessage.value = "Screen sharing stopped by owner."
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.media_projection_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Visible indicator whenever DHANNO AI screen sharing consent is active."
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildActiveNotification(): Notification {
        val stopIntent = Intent(this, DhannoMediaProjectionService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.media_projection_notification_title))
            .setContentText(getString(R.string.media_projection_notification_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.action_stop_sharing), stopPi)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "dhanno_screen_share_channel"
        const val NOTIFICATION_ID = 4207
        const val ACTION_START = "com.ajaysisodiya.dhannoai.ACTION_START_PROJECTION"
        const val ACTION_STOP = "com.ajaysisodiya.dhannoai.ACTION_STOP_PROJECTION"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _isSharingActive = MutableStateFlow(false)
        val isSharingActive: StateFlow<Boolean> = _isSharingActive.asStateFlow()

        private val _lastStatusMessage = MutableStateFlow("Screen sharing OFF.")
        val lastStatusMessage: StateFlow<String> = _lastStatusMessage.asStateFlow()

        fun startIndicator(context: Context, resultCode: Int? = null, resultData: Intent? = null) {
            val intent = Intent(context, DhannoMediaProjectionService::class.java).apply {
                action = ACTION_START
                if (resultCode != null && resultData != null) {
                    putExtra(EXTRA_RESULT_CODE, resultCode)
                    putExtra(EXTRA_RESULT_DATA, resultData)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopIndicator(context: Context) {
            val intent = Intent(context, DhannoMediaProjectionService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            _isSharingActive.value = false
            _lastStatusMessage.value = "Screen sharing OFF."
        }
    }
}
