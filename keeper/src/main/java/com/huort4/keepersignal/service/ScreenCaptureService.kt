package com.huort4.keepersignal.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.huort4.keepersignal.Diagnostics
import com.huort4.keepersignal.MainActivity
import com.huort4.keepersignal.R
import com.huort4.keepersignal.engine.KeeperEngine

/** MediaProjection foreground service, the same capture approach as the clock clicker app. */
class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_START = "com.huort4.keepersignal.START_CAPTURE"
        const val ACTION_STOP = "com.huort4.keepersignal.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        private const val CHANNEL_CAPTURE = "keeper_capture"
        private const val CHANNEL_SIGNAL = "keeper_signals"
        private const val NOTIFICATION_CAPTURE = 21
        private const val NOTIFICATION_SIGNAL = 22

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var lastFrameAt = 0L
    private var notifiedVersion = -1L
    private var lastNotificationText = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) {
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            handleStart(intent)
        } catch (e: Exception) {
            Diagnostics.captureError = "${e.javaClass.simpleName}: ${e.message}"
            Diagnostics.error("Capture", "start failed", e)
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun handleStart(intent: Intent): Int {
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val resultData: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
        createChannels()
        startForegroundCompat(buildCaptureNotification("ضبط صفحه فعال است"))

        if (mediaProjection != null) return START_NOT_STICKY
        if (resultData == null) return fail("داده اجازه ضبط صفحه خالی است")

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = try {
            projectionManager.getMediaProjection(resultCode, resultData)
        } catch (e: Exception) {
            Diagnostics.error("Capture", "getMediaProjection failed", e)
            null
        } ?: return fail("MediaProjection ساخته نشد")
        mediaProjection = projection

        val thread = HandlerThread("keeper-capture").also { it.start() }
        handlerThread = thread
        val h = Handler(thread.looper)
        handler = h
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Diagnostics.log("Capture", "projection stopped")
                stopSelf()
            }
        }, h)

        val metrics = screenMetrics()
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        reader.setOnImageAvailableListener({ r -> onImageAvailable(r) }, h)
        virtualDisplay = projection.createVirtualDisplay(
            "KeeperSignalCapture",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            h
        ) ?: return fail("VirtualDisplay ساخته نشد")

        isRunning = true
        Diagnostics.captureError = null
        Diagnostics.framesSeen = 0L
        Diagnostics.log("Capture", "recording ${width}x$height")
        h.post(notificationTick)
        return START_NOT_STICKY
    }

    private val notificationTick = object : Runnable {
        override fun run() {
            updateSignalNotification()
            handler?.postDelayed(this, 1000L)
        }
    }

    private fun updateSignalNotification() {
        val text = KeeperEngine.signalText.replace("\n", " • ")
        if (text != lastNotificationText) {
            lastNotificationText = text
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            try {
                nm.notify(NOTIFICATION_CAPTURE, buildCaptureNotification(text))
            } catch (e: Exception) {
                Diagnostics.error("Capture", "notification update failed", e)
            }
        }
        if (KeeperEngine.signalVersion != notifiedVersion) {
            val isNewSignal = notifiedVersion >= 0 && KeeperEngine.lastSignal != null
            notifiedVersion = KeeperEngine.signalVersion
            if (isNewSignal) postSignalNotification()
        }
    }

    private fun postSignalNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(this, CHANNEL_SIGNAL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("سیگنال Keeper")
            .setContentText(KeeperEngine.signalText.replace("\n", " • "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(KeeperEngine.signalText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        try {
            nm.notify(NOTIFICATION_SIGNAL, notification)
        } catch (e: Exception) {
            Diagnostics.error("Capture", "signal notification failed", e)
        }
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
        return PendingIntent.getActivity(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun fail(message: String): Int {
        Diagnostics.captureError = message
        Diagnostics.error("Capture", message)
        stopSelf()
        return START_NOT_STICKY
    }

    private fun screenMetrics(): DisplayMetrics {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        val bounds = wm.currentWindowMetrics.bounds
        metrics.widthPixels = bounds.width()
        metrics.heightPixels = bounds.height()
        metrics.densityDpi = resources.displayMetrics.densityDpi
        return metrics
    }

    private fun onImageAvailable(reader: ImageReader) {
        val image: Image = try {
            reader.acquireLatestImage()
        } catch (e: Exception) {
            null
        } ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastFrameAt < 500L) return
            lastFrameAt = now
            Diagnostics.framesSeen++
            if (!KeeperEngine.running) return
            val plane = image.planes[0]
            val buffer = plane.buffer
            val source = BufferPixelSource(buffer, plane.rowStride, plane.pixelStride, image.width, image.height)
            KeeperEngine.onFrame(now, source, image.width, image.height)
        } catch (e: Exception) {
            // Drop a broken frame.
        } finally {
            try {
                image.close()
            } catch (e: Exception) {
                // ignored
            }
        }
    }

    override fun onDestroy() {
        isRunning = false
        Diagnostics.log("Capture", "service stopped")
        handler?.removeCallbacks(notificationTick)
        try {
            virtualDisplay?.release()
        } catch (e: Exception) {
            // ignored
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (e: Exception) {
            // ignored
        }
        imageReader = null
        try {
            mediaProjection?.stop()
        } catch (e: Exception) {
            // ignored
        }
        mediaProjection = null
        handlerThread?.quitSafely()
        handlerThread = null
        handler = null
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_CAPTURE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_CAPTURE, notification)
        }
    }

    private fun buildCaptureNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Keeper Signal — فقط سیگنال")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setContentIntent(openAppIntent())
            .build()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_CAPTURE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_CAPTURE, "ضبط صفحه", NotificationManager.IMPORTANCE_LOW)
                )
            }
            if (nm.getNotificationChannel(CHANNEL_SIGNAL) == null) {
                val channel = NotificationChannel(
                    CHANNEL_SIGNAL,
                    "سیگنال‌های معاملاتی",
                    NotificationManager.IMPORTANCE_HIGH
                )
                channel.description = "سیگنال لانگ و شورت Keeper"
                nm.createNotificationChannel(channel)
            }
        }
    }
}

/** Reads ARGB pixels straight from the ImageReader buffer (RGBA_8888). */
class BufferPixelSource(
    private val buffer: java.nio.ByteBuffer,
    private val rowStride: Int,
    private val pixelStride: Int,
    private val width: Int,
    private val height: Int
) : com.huort4.keepersignal.detector.PixelSource {
    override fun argb(x: Int, y: Int): Int {
        if (x < 0 || y < 0 || x >= width || y >= height) return 0
        val idx = y * rowStride + x * pixelStride
        if (idx < 0 || idx + 3 >= buffer.limit()) return 0
        val r = buffer.get(idx).toInt() and 0xFF
        val g = buffer.get(idx + 1).toInt() and 0xFF
        val b = buffer.get(idx + 2).toInt() and 0xFF
        val a = buffer.get(idx + 3).toInt() and 0xFF
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
