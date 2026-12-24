package com.huort4.smartclockclicker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import com.huort4.smartclockclicker.Diagnostics
import com.huort4.smartclockclicker.detector.PixelSource
import com.huort4.smartclockclicker.engine.ClickEngine

/**
 * Foreground service with MediaProjection. It mirrors the screen into an ImageReader and
 * hands every frame to [ClickEngine].
 */
class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_START = "com.huort4.smartclockclicker.START_CAPTURE"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        private const val CHANNEL_ID = "screen_capture"
        private const val NOTIFICATION_ID = 7

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) {
            Diagnostics.log("Capture", "start without START action, stopping")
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
        Diagnostics.log("Capture", "start requested, resultCode=$resultCode, hasData=${resultData != null}")

        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (mediaProjection != null) return START_NOT_STICKY
        if (resultData == null) {
            return fail("داده اجازه ضبط صفحه خالی است")
        }

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = try {
            projectionManager.getMediaProjection(resultCode, resultData)
        } catch (e: Exception) {
            Diagnostics.error("Capture", "getMediaProjection failed", e)
            null
        }
        if (projection == null) {
            return fail("MediaProjection ساخته نشد")
        }
        mediaProjection = projection

        val thread = HandlerThread("clock-capture").also { it.start() }
        handlerThread = thread
        val h = Handler(thread.looper)
        handler = h

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Diagnostics.log("Capture", "projection stopped by system")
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
            "SmartClockCapture",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            h
        )
        if (virtualDisplay == null) {
            return fail("VirtualDisplay ساخته نشد")
        }

        isRunning = true
        Diagnostics.captureError = null
        Diagnostics.framesSeen = 0L
        ClickEngine.captureActive = true
        ClickEngine.refreshStatusNow()
        Diagnostics.log("Capture", "recording ${width}x$height")
        return START_NOT_STICKY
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.displayMetrics.densityDpi
        } else {
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
        }
        return metrics
    }

    private fun onImageAvailable(reader: ImageReader) {
        val image: Image = try {
            reader.acquireLatestImage()
        } catch (e: Exception) {
            null
        } ?: return
        try {
            Diagnostics.framesSeen++
            if (Diagnostics.framesSeen == 1L) {
                Diagnostics.log("Capture", "first frame ${image.width}x${image.height}")
            }
            if (!ClickEngine.running || !ClickEngine.captureActive) return
            val plane = image.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val width = image.width
            val height = image.height
            val now = SystemClock.elapsedRealtime()
            ClickEngine.onFrame(now, BufferPixelSource(buffer, rowStride, pixelStride, width, height))
        } catch (e: Exception) {
            // Ignore a broken frame and try the next one.
        } finally {
            try {
                image.close()
            } catch (e: Exception) {
                // ignored
            }
        }
    }

    override fun onDestroy() {
        if (isRunning) Diagnostics.log("Capture", "service stopped")
        isRunning = false
        ClickEngine.captureActive = false
        ClickEngine.refreshStatusNow()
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

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(CHANNEL_ID, "ضبط صفحه", NotificationManager.IMPORTANCE_LOW)
                channel.description = "برای تشخیص عقربه ساعت"
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setContentTitle("Smart Clock Clicker")
            .setContentText("ضبط صفحه فعال است")
            .setOngoing(true)
            .build()
    }
}

/** Reads ARGB pixels straight from the ImageReader buffer (RGBA_8888). */
class BufferPixelSource(
    private val buffer: java.nio.ByteBuffer,
    private val rowStride: Int,
    private val pixelStride: Int,
    private val width: Int,
    private val height: Int
) : PixelSource {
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
