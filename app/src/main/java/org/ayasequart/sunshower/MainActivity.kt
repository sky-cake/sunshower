package org.ayasequart.sunshower

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.content.ContentUris
import android.content.Intent
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import org.ayasequart.sunshower.gif.GifSaver
import org.ayasequart.sunshower.settings.SettingsActivity
import org.ayasequart.sunshower.settings.Settings
import org.ayasequart.sunshower.settings.SettingsStore
import org.ayasequart.sunshower.ui.StatusMessage
import org.ayasequart.sunshower.ui.applySystemBarInsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var recordButton: ImageButton
    private lateinit var switchCameraButton: ImageButton
    private lateinit var settingsButton: ImageButton
    private lateinit var thumbnailView: ImageView
    private lateinit var statusText: TextView
    private val savedMessage by lazy { StatusMessage(lifecycleScope, statusText) }
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private val cameraDispatcher = cameraExecutor.asCoroutineDispatcher()
    @Volatile private var recording: Capture? = null
    private var latestGifUri: Uri? = null
    private var useFrontCamera = false

    private class Capture(val dir: File, val settings: Settings) {
        var lastFrameMs = 0L
        var frameCount = 0
        var failure: Exception? = null
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                Toast.makeText(this, R.string.camera_permission_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        previewView = findViewById(R.id.preview_view)
        recordButton = findViewById(R.id.record_button)
        switchCameraButton = findViewById(R.id.switch_camera_button)
        settingsButton = findViewById(R.id.settings_button)
        thumbnailView = findViewById(R.id.thumbnail_view)
        statusText = findViewById(R.id.status_text)
        findViewById<View>(R.id.back_button).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        thumbnailView.clipToOutline = true
        recordButton.setOnClickListener { toggleRecording() }
        switchCameraButton.setOnClickListener { toggleCamera() }
        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        thumbnailView.setOnClickListener { openLatestGif() }
        updateThumbnail()
        findViewById<View>(android.R.id.content).applySystemBarInsets()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onResume() {
        super.onResume()
        val settings = SettingsStore.load(this)
        findViewById<TextView>(R.id.camera_summary).text =
            getString(R.string.camera_summary, settings.shortSide, settings.fps)
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val cameraProvider = providerFuture.get()
            val preview = Preview.Builder()
                .build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                            )
                        )
                        .build()
                )
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor, ImageAnalysis.Analyzer { analyzeFrame(it) })
            val selector = if (useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }
            cameraProvider.unbindAll()
            try {
                cameraProvider.bindToLifecycle(this, selector, preview, analysis)
            } catch (e: IllegalArgumentException) {
                useFrontCamera = !useFrontCamera
                Toast.makeText(this, R.string.camera_unavailable, Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun openLatestGif() {
        if (recording != null) return
        val uri = latestGifUri ?: return
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "image/gif")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_viewer, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateThumbnail(uri: Uri? = null) {
        lifecycleScope.launch(Dispatchers.IO) {
            val target = uri ?: latestGifUriOrNull()
            val bitmap = target?.let { decodeThumbnail(it) }
            withContext(Dispatchers.Main) {
                latestGifUri = target
                if (bitmap != null) {
                    thumbnailView.setImageBitmap(bitmap)
                    thumbnailView.visibility = View.VISIBLE
                } else {
                    thumbnailView.visibility = View.GONE
                }
            }
        }
    }

    private fun latestGifUriOrNull(): Uri? {
        return try {
            contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.MIME_TYPE}=?",
                arrayOf("image/gif"),
                "${MediaStore.MediaColumns._ID} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        cursor.getLong(0)
                    )
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun decodeThumbnail(uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 128 && bounds.outHeight / (sample * 2) >= 128) {
                sample *= 2
            }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(
                    it,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun toggleCamera() {
        useFrontCamera = !useFrontCamera
        startCamera()
    }

    private fun analyzeFrame(image: ImageProxy) {
        val capture = recording
        if (capture == null || capture.failure != null) {
            image.close()
            return
        }
        try {
            val bitmap = try {
                val now = SystemClock.elapsedRealtime()
                if (now - capture.lastFrameMs < 1000 / capture.settings.fps) return
                capture.lastFrameMs = now
                decodeFrame(image, capture.settings)
            } finally {
                image.close()
            }
            if (capture.frameCount == 0 && !capture.dir.mkdirs()) {
                throw IOException("Cannot create frame directory")
            }
            val file = File(capture.dir, "frame_%04d.jpg".format(capture.frameCount))
            file.outputStream().use {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) {
                    throw IOException("Cannot write camera frame")
                }
            }
            val count = ++capture.frameCount
            runOnUiThread {
                if (recording === capture) statusText.text = getString(R.string.frames_captured, count)
            }
        } catch (e: Exception) {
            capture.failure = e
            runOnUiThread { if (recording === capture) stopRecording(capture) }
        }
    }

    private fun decodeFrame(image: ImageProxy, settings: Settings): Bitmap {
        val plane = image.planes[0]
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val buffer = plane.buffer
        buffer.rewind()
        val bitmap = if (rowStride == width * 4) {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                .also { it.copyPixelsFromBuffer(buffer) }
        } else if (rowStride % 4 == 0 && buffer.remaining() >= rowStride * height) {
            val padded = Bitmap.createBitmap(rowStride / 4, height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(buffer)
            Bitmap.createBitmap(padded, 0, 0, width, height)
        } else {
            val pixels = IntArray(width * height)
            val row = ByteArray(width * 4)
            val rowBuffer = ByteBuffer.wrap(row).order(ByteOrder.LITTLE_ENDIAN)
            for (r in 0 until height) {
                buffer.position(r * rowStride)
                buffer.get(row, 0, width * 4)
                rowBuffer.rewind()
                for (c in 0 until width) {
                    pixels[r * width + c] = rowBuffer.int
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                it.setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }
        val rotation = image.imageInfo.rotationDegrees
        var rotated = if (rotation == 0) {
            bitmap
        } else {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        if (useFrontCamera) {
            val matrix = Matrix().apply {
                postScale(-1f, 1f, rotated.width / 2f, rotated.height / 2f)
            }
            rotated = Bitmap.createBitmap(rotated, 0, 0, rotated.width, rotated.height, matrix, true)
        }
        return scaleFrame(rotated, settings)
    }

    private fun scaleFrame(source: Bitmap, settings: Settings): Bitmap {
        val targetAspect = SettingsStore.aspectRatio(settings.aspect)
        val srcAspect = source.width.toFloat() / source.height
        val cropW: Int
        val cropH: Int
        if (srcAspect > targetAspect) {
            cropH = source.height
            cropW = (cropH * targetAspect).roundToInt().coerceIn(1, source.width)
        } else {
            cropW = source.width
            cropH = (cropW / targetAspect).roundToInt().coerceIn(1, source.height)
        }
        val scale = settings.shortSide.toFloat() / minOf(cropW, cropH).coerceAtLeast(1)
        val outW = (cropW * scale).roundToInt().coerceAtLeast(1)
        val outH = (cropH * scale).roundToInt().coerceAtLeast(1)
        val matrix = Matrix().apply {
            postTranslate(
                -(source.width - cropW) / 2f,
                -(source.height - cropH) / 2f
            )
            postScale(scale, scale)
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            source,
            matrix,
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        )
        return out
    }

    private fun toggleRecording() {
        val capture = recording
        if (capture != null) {
            stopRecording(capture)
            return
        }
        savedMessage.clear()
        recording = Capture(File(cacheDir, "capture_${System.nanoTime()}"), SettingsStore.load(this))
        settingsButton.isEnabled = false
        switchCameraButton.isEnabled = false
        recordButton.setBackgroundResource(R.drawable.shutter_recording)
        recordButton.contentDescription = getString(R.string.stop)
        statusText.setText(R.string.recording)
    }

    private fun stopRecording(capture: Capture) {
        recording = null
        recordButton.isEnabled = false
        recordButton.alpha = 0.5f
        recordButton.setBackgroundResource(R.drawable.shutter)
        recordButton.contentDescription = getString(R.string.record)
        statusText.setText(R.string.encoding)
        lifecycleScope.launch {
            try {
                // Queue behind the last analyzer call, including its JPEG write.
                val count = withContext(cameraDispatcher) {
                    capture.failure?.let { throw it }
                    capture.frameCount
                }
                if (count == 0) {
                    statusText.setText(R.string.no_frames)
                    return@launch
                }
                val settings = capture.settings
                statusText.text = getString(R.string.encoding_progress, 0, count)
                val uri = withContext(Dispatchers.IO) {
                    GifSaver.saveCapture(
                        this@MainActivity, "${settings.fileName}.gif", capture.dir, count,
                        settings.fps, settings.loopMode, settings.loopCount, settings.dithering
                    ) { done ->
                        ensureActive()
                        runOnUiThread {
                            statusText.text = if (done == count) getString(R.string.saving_gif)
                            else getString(R.string.encoding_progress, done, count)
                        }
                    }
                }
                if (uri == null) {
                    statusText.setText(R.string.save_failed)
                } else {
                    savedMessage.show(getString(R.string.saved))
                    updateThumbnail(uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MainActivity", "GIF capture failed", e)
                statusText.text = getString(R.string.save_failed_reason, e.message ?: e.javaClass.simpleName)
            } finally {
                recordButton.isEnabled = true
                recordButton.alpha = 1f
                settingsButton.isEnabled = true
                switchCameraButton.isEnabled = true
                withContext(NonCancellable + Dispatchers.IO) { capture.dir.deleteRecursively() }
            }
        }
    }

    override fun onDestroy() {
        val capture = recording
        recording = null
        if (capture != null) cameraExecutor.execute { capture.dir.deleteRecursively() }
        super.onDestroy()
        cameraDispatcher.close()
    }
}
