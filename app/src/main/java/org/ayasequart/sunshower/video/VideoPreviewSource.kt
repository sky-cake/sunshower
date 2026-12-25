package org.ayasequart.sunshower.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** All access, including release, runs in sequence off the UI thread. */
internal class VideoPreviewSource(
    private val context: Context,
    private val uri: Uri
) : Closeable {
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private var retriever: MediaMetadataRetriever? = null
    private var extractor: MediaExtractor? = null

    suspend fun frameAt(timeUs: Long, maxEdge: Int, exact: Boolean = false): Bitmap? =
        withContext(dispatcher) {
            ensureActive()
            try {
                val reader = retriever ?: MediaMetadataRetriever().also {
                    retriever = it
                    it.setDataSource(context, uri)
                }
                val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST
                    else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    // This API fits the frame inside the requested bounds, preserving aspect ratio.
                    reader.getScaledFrameAtTime(timeUs, option, maxEdge, maxEdge)
                } else {
                    val frame = reader.getFrameAtTime(timeUs, option) ?: return@withContext null
                    val scale = maxEdge.toFloat() / maxOf(frame.width, frame.height)
                    if (scale >= 1f) return@withContext frame
                    val small = Bitmap.createScaledBitmap(
                        frame,
                        (frame.width * scale).roundToInt().coerceAtLeast(1),
                        (frame.height * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (small !== frame) frame.recycle()
                    small
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun nearestFrameUs(timeUs: Long): Long = withContext(dispatcher) {
        ensureActive()
        try {
            val reader = extractor ?: MediaExtractor().also { media ->
                extractor = media
                media.setDataSource(context, uri, null)
                val track = (0 until media.trackCount).first {
                    media.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                }
                media.selectTrack(track)
            }
            reader.seekTo(timeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            nearestSampleUs(timeUs) {
                ensureActive()
                val sample = reader.sampleTime
                if (sample >= 0) reader.advance()
                sample
            }
        } catch (e: Exception) {
            ensureActive()
            timeUs
        }
    }

    override fun close() {
        // A cancelled coroutine can still be inside a native frame decode.
        executor.execute {
            runCatching { retriever?.release() }
            runCatching { extractor?.release() }
        }
        dispatcher.close()
    }
}
