package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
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
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.accessibility.AegisAppGuardService
import com.example.accessibility.VisualShieldPatch
import com.example.ml.PersonDetectionEngine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

class AegisVisualShieldService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var detector: PersonDetectionEngine? = null
    private val processingFrame = AtomicBoolean(false)
    private var lastFrameAtMs = 0L
    private var displayWidth = 0
    private var displayHeight = 0
    private var densityDpi = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCapture()
            stopSelf()
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            if (width > 0 && height > 0 && (width != displayWidth || height != displayHeight)) {
                resizeCapture(width, height)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode == 0 || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()
        runCatching {
            startCapture(resultCode, resultData)
        }.onFailure { error ->
            Log.e(TAG, "Unable to start local visual shield", error)
            _isRunning.value = false
            stopCapture()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, resultData: Intent) {
        workerThread = HandlerThread("AegisVisualShield").also { it.start() }
        workerHandler = Handler(checkNotNull(workerThread).looper)

        detector = PersonDetectionEngine(applicationContext)

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, resultData)
            ?: error("Android did not provide a MediaProjection session")

        projection?.registerCallback(projectionCallback, workerHandler)

        val metrics = getDisplayMetrics()
        displayWidth = metrics.widthPixels
        displayHeight = metrics.heightPixels
        densityDpi = metrics.densityDpi

        createReaderAndDisplay(displayWidth, displayHeight)
        _isRunning.value = true
        Log.i(TAG, "Local person detection and screen capture started")
    }

    private fun getDisplayMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    private fun createReaderAndDisplay(width: Int, height: Int) {
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
        imageReader = reader
        reader.setOnImageAvailableListener({ source -> processLatestFrame(source) }, workerHandler)

        val display = projection?.createVirtualDisplay(
            DISPLAY_NAME,
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            workerHandler
        ) ?: error("Android could not create the capture display")
        virtualDisplay = display
    }

    private fun resizeCapture(width: Int, height: Int) {
        runCatching {
            val replacement = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            replacement.setOnImageAvailableListener({ source -> processLatestFrame(source) }, workerHandler)
            virtualDisplay?.resize(width, height, densityDpi)
            virtualDisplay?.setSurface(replacement.surface)
            val previous = imageReader
            imageReader = replacement
            displayWidth = width
            displayHeight = height
            previous?.close()
        }.onFailure { error ->
            Log.e(TAG, "Unable to resize visual capture surface", error)
            stopCapture()
            stopSelf()
        }
    }

    private fun processLatestFrame(reader: ImageReader) {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        if (SystemClock.elapsedRealtime() - lastFrameAtMs < FRAME_INTERVAL_MS ||
            !processingFrame.compareAndSet(false, true)
        ) {
            image.close()
            return
        }
        lastFrameAtMs = SystemClock.elapsedRealtime()

        var frame: Bitmap? = null
        try {
            val capturedFrame = imageToBitmap(image)
            frame = capturedFrame
            val regions = detector?.detectPeople(capturedFrame).orEmpty()
            val patches = regions.mapNotNull { bounds -> createPixelatedPatch(capturedFrame, bounds) }
            AegisAppGuardService.renderVisualPatches(patches)
        } catch (error: Throwable) {
            Log.e(TAG, "Local person detection failed", error)
            val fallbackPatch = frame?.let { captured ->
                runCatching {
                    createPixelatedPatch(
                        captured,
                        RectF(0f, 0f, captured.width.toFloat(), captured.height.toFloat())
                    )
                }.getOrNull()
            }
            AegisAppGuardService.renderVisualPatches(listOfNotNull(fallbackPatch))
        } finally {
            frame?.let { if (!it.isRecycled) it.recycle() }
            image.close()
            processingFrame.set(false)
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        require(image.planes.isNotEmpty()) { "Captured frame has no image planes" }
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        require(pixelStride >= 4 && rowStride >= image.width * pixelStride) {
            "Unsupported captured frame layout: pixelStride=$pixelStride, rowStride=$rowStride"
        }

        val pixels = IntArray(image.width * image.height)
        val limit = buffer.limit()
        for (y in 0 until image.height) {
            val rowStart = y * rowStride
            for (x in 0 until image.width) {
                val offset = rowStart + x * pixelStride
                require(offset + 3 < limit) {
                    "Captured frame buffer is shorter than its row-stride metadata"
                }
                val red = buffer.get(offset).toInt() and 0xFF
                val green = buffer.get(offset + 1).toInt() and 0xFF
                val blue = buffer.get(offset + 2).toInt() and 0xFF
                val alpha = buffer.get(offset + 3).toInt() and 0xFF
                pixels[y * image.width + x] =
                    (alpha shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }

        return Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        }
    }

    private fun createPixelatedPatch(frame: Bitmap, source: RectF): VisualShieldPatch? {
        val horizontalPadding = source.width() * 0.08f
        val verticalPadding = source.height() * 0.06f
        val left = max(0, (source.left - horizontalPadding).toInt())
        val top = max(0, (source.top - verticalPadding).toInt())
        val right = min(frame.width, (source.right + horizontalPadding).toInt())
        val bottom = min(frame.height, (source.bottom + verticalPadding).toInt())
        val width = right - left
        val height = bottom - top
        if (width < 2 || height < 2) return null

        val crop = Bitmap.createBitmap(frame, left, top, width, height)
        val smallWidth = max(1, width / PIXEL_BLOCK_SIZE)
        val smallHeight = max(1, height / PIXEL_BLOCK_SIZE)
        val small = Bitmap.createScaledBitmap(crop, smallWidth, smallHeight, false)
        val pixelated = Bitmap.createScaledBitmap(small, width, height, false)
        if (crop !== frame) crop.recycle()
        if (small !== pixelated) small.recycle()
        return VisualShieldPatch(RectF(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat()), pixelated)
    }

    private fun startAsForeground() {
        createNotificationChannel()
        val stopIntent = Intent(this, AegisVisualShieldService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.visual_shield_notification))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, getString(R.string.visual_shield_stop), stopPendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.visual_shield_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun stopCapture() {
        _isRunning.value = false
        AegisAppGuardService.renderVisualPatches(emptyList())
        runCatching { projection?.unregisterCallback(projectionCallback) }
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { detector?.close() }
        runCatching { projection?.stop() }
        virtualDisplay = null
        imageReader = null
        detector = null
        projection = null
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "AegisVisualShield"
        private const val CHANNEL_ID = "aegis_visual_shield"
        private const val NOTIFICATION_ID = 7412
        private const val DISPLAY_NAME = "AegisLens local visual protection"
        private const val FRAME_INTERVAL_MS = 450L
        private const val PIXEL_BLOCK_SIZE = 14
        const val ACTION_STOP = "com.example.aegislens.action.STOP_VISUAL_SHIELD"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"

        private val _isRunning = kotlinx.coroutines.flow.MutableStateFlow(false)
        val isRunning: kotlinx.coroutines.flow.StateFlow<Boolean> = _isRunning
    }
}
