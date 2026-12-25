package org.ayasequart.sunshower.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import org.ayasequart.sunshower.util.trimTimestamp
import kotlin.math.ceil

class TrimOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onTrimStarted() {}
        fun onTrimChanged(startUs: Long, endUs: Long, activeUs: Long)
        fun onTrimSettled(activeUs: Long, startHandle: Boolean) {}
        fun onThumbnailsNeeded(keyframes: LongArray, refinements: LongArray) {}
    }

    var listener: Listener? = null

    private val barRect = RectF()
    private val barPath = Path()
    private val dimPaint = Paint()
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint()
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var leftLabel = ""
    private var rightLabel = ""
    private val thumbPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val thumbDst = RectF()
    private val handleWidth = resources.displayMetrics.density * 10f
    private val handleHeight = resources.displayMetrics.density * 26f
    private val handleCorner = resources.displayMetrics.density * 3f
    private val fineScrubStartPx = resources.displayMetrics.density * 24f

    private var dragHandle = -1
    private var timeline = TrimTimeline(0L, 0)
    internal val mode get() = timeline.mode
    val canSelect get() = timeline.canSelect
    val canZoomOut get() = timeline.canZoomOut
    val useExactPreviews get() = mode == TrimMode.FINE || (canZoomOut && timeline.spanUs <= 30_000_000L)
    val startUs get() = timeline.startUs
    val endUs get() = timeline.endUs
    fun isWindowEdge(timeUs: Long) = timeUs == timeline.leftUs || timeUs == timeline.rightUs
    private val startFraction get() = timeline.fractionAt(startUs)
    private val endFraction get() = timeline.fractionAt(endUs)
    private val hasVideo get() = timeline.durationUs > 0L
    private var frameRate = 0

    private var dragStartY = 0f
    private var lastTouchX = 0f
    private var virtualX = 0f
    private var handleVisLeft = 0f
    private var handleVisRight = 0f

    private val thumbnailCache = TrimThumbnails<Bitmap>(MAX_THUMBNAILS * 2)

    fun setDuration(durationUs: Long, frameRate: Int = 0) {
        timeline = TrimTimeline(durationUs.coerceAtLeast(0L), frameRate)
        this.frameRate = frameRate
        dragHandle = -1
        updateLabels()
        thumbnailCache.clear()
        invalidate()
    }

    internal fun focus(mode: TrimMode) {
        dragHandle = -1
        timeline.focus(mode)
        refreshWindow()
    }

    fun selectRange() {
        if (!canSelect) return
        dragHandle = -1
        timeline.select()
        refreshWindow()
    }

    fun zoomOut() {
        dragHandle = -1
        timeline.zoomOut()
        refreshWindow()
    }

    fun resetTrim() {
        dragHandle = -1
        timeline.reset()
        refreshWindow()
    }

    private fun refreshWindow() {
        updateLabels()
        invalidate()
        requestThumbnails()
    }

    private fun updateLabels() {
        fun label(timeUs: Long): String {
            val stamp = trimTimestamp(timeUs)
            return if (mode == TrimMode.COARSE && !canZoomOut) stamp.substringBefore('.') else stamp
        }
        leftLabel = label(timeline.leftUs)
        rightLabel = label(timeline.rightUs)
    }

    fun setThumbnail(timeUs: Long, bitmap: Bitmap, exact: Boolean) {
        thumbnailCache.put(timeUs, bitmap, exact)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutBar()
        refreshWindow()
    }

    private fun layoutBar() {
        val density = resources.displayMetrics.density
        val sidePadding = 24 * density
        val verticalMargin = 12 * density
        val barHeight = 24 * density
        val y = height - verticalMargin - barHeight
        barRect.set(sidePadding, y, width - sidePadding, y + barHeight)
        barPath.reset()
        barPath.addRoundRect(barRect, 4 * density, 4 * density, Path.Direction.CW)
        labelPaint.textSize = 11 * density
        labelPaint.color = LABEL_COLOR
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hasVideo || barRect.width() <= 0f) return
        val density = resources.displayMetrics.density

        barPaint.color = BAR_COLOR
        canvas.drawRoundRect(barRect, 4 * density, 4 * density, barPaint)

        val save = canvas.save()
        canvas.clipPath(barPath)
        drawThumbnails(canvas)
        drawTicks(canvas)

        val selLeft = barLeft(startFraction)
        val selRight = barLeft(endFraction)
        selectedPaint.color = SELECTED_COLOR
        canvas.drawRect(selLeft, barRect.top, selRight, barRect.bottom, selectedPaint)

        dimPaint.color = DIM_COLOR
        canvas.drawRect(barRect.left, barRect.top, selLeft, barRect.bottom, dimPaint)
        canvas.drawRect(selRight, barRect.top, barRect.right, barRect.bottom, dimPaint)
        canvas.restoreToCount(save)

        drawEdgeLabels(canvas)
        layoutHandles()
        drawHandle(canvas, handleVisLeft)
        drawHandle(canvas, handleVisRight)
    }

    private fun drawThumbnails(canvas: Canvas) {
        if (barRect.height() <= 0f) return
        val count = thumbnailCount()
        val slotW = barRect.width() / count
        for (i in 0 until count) {
            val time = slotTimeUs(i, count)
            val bmp = thumbnailCache[time] ?: continue
            val left = barRect.left + i * slotW
            val scale = maxOf(slotW / bmp.width, barRect.height() / bmp.height)
            val halfW = bmp.width * scale / 2f
            val halfH = bmp.height * scale / 2f
            thumbDst.set(
                left + slotW / 2f - halfW,
                barRect.centerY() - halfH,
                left + slotW / 2f + halfW,
                barRect.centerY() + halfH
            )
            canvas.save()
            canvas.clipRect(left, barRect.top, left + slotW, barRect.bottom)
            canvas.drawBitmap(bmp, null, thumbDst, thumbPaint)
            canvas.restore()
        }
    }

    private fun drawTicks(canvas: Canvas) {
        if (frameRate <= 0) return
        val frameCount = timeline.spanUs / 1_000_000.0 * frameRate
        if (frameCount <= 1 || frameCount * 4 > barRect.width()) return
        tickPaint.color = TICK_COLOR
        tickPaint.strokeWidth = resources.displayMetrics.density
        val first = timeline.leftUs / 1_000_000.0 * frameRate
        for (i in 0 until ceil(frameCount).toInt()) {
            val x = barLeft(((ceil(first) - first + i) / frameCount).toFloat())
            canvas.drawLine(x, barRect.top, x, barRect.bottom, tickPaint)
        }
    }

    private fun drawEdgeLabels(canvas: Canvas) {
        val fm = labelPaint.fontMetrics
        val y = barRect.top - 4 * resources.displayMetrics.density - fm.descent
        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(leftLabel, barRect.left, y, labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(rightLabel, barRect.right, y, labelPaint)
    }

    private fun drawHandle(canvas: Canvas, x: Float) {
        val rect = RectF(
            x - handleWidth / 2f,
            barRect.centerY() - handleHeight / 2f,
            x + handleWidth / 2f,
            barRect.centerY() + handleHeight / 2f
        )
        handlePaint.style = Paint.Style.FILL
        handlePaint.color = Color.WHITE
        canvas.drawRoundRect(rect, handleCorner, handleCorner, handlePaint)
        handlePaint.style = Paint.Style.STROKE
        handlePaint.color = Color.DKGRAY
        handlePaint.strokeWidth = resources.displayMetrics.density * 2f
        canvas.drawRoundRect(rect, handleCorner, handleCorner, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!hasVideo || barRect.width() <= 0f) return false
        val x = event.x
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                listener?.onTrimStarted()
                dragStartY = event.y
                lastTouchX = x
                layoutHandles()
                val dStart = Math.abs(x - handleVisLeft)
                val dEnd = Math.abs(x - handleVisRight)
                dragHandle = if (dStart <= dEnd) HANDLE_START else HANDLE_END
                val handleX = if (dragHandle == HANDLE_START) handleVisLeft else handleVisRight
                // Grabbing the side of a handle must not cause a jump on a long timeline.
                if (Math.abs(x - handleX) <= handleWidth * 1.5f) {
                    virtualX = barLeft(if (dragHandle == HANDLE_START) startFraction else endFraction)
                } else {
                    virtualX = x
                    updateTrim(virtualX)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragHandle != -1) {
                    val dy = dragStartY - event.y
                    val speed = if (dy <= fineScrubStartPx) {
                        1f
                    } else {
                        (fineScrubStartPx / dy).coerceAtLeast(MIN_SCRUB_SPEED)
                    }
                    virtualX = (virtualX + (x - lastTouchX) * speed).coerceIn(barRect.left, barRect.right)
                    lastTouchX = x
                    updateTrim(virtualX)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val handle = dragHandle
                val active = if (handle == HANDLE_START) startUs else endUs
                dragHandle = -1
                parent?.requestDisallowInterceptTouchEvent(false)
                if (handle != -1) {
                    listener?.onTrimSettled(active, handle == HANDLE_START)
                }
                return true
            }

        }
        return super.onTouchEvent(event)
    }

    private fun updateTrim(x: Float) {
        val start = dragHandle == HANDLE_START
        timeline.move(start, timeline.timeAt(xToFraction(x).toDouble()))
        invalidate()
        listener?.onTrimChanged(startUs, endUs, if (start) startUs else endUs)
    }

    fun snapHandle(start: Boolean, timeUs: Long) {
        timeline.move(start, timeUs)
        invalidate()
    }

    private fun barLeft(fraction: Float): Float =
        barRect.left + fraction * barRect.width()

    private fun layoutHandles() {
        val rawLeft = barLeft(startFraction)
        val rawRight = barLeft(endFraction)
        val minSep = handleWidth * 0.6f
        if (rawRight - rawLeft >= minSep) {
            handleVisLeft = rawLeft
            handleVisRight = rawRight
        } else {
            val mid = (rawLeft + rawRight) / 2f
            handleVisLeft = mid - minSep / 2f
            handleVisRight = mid + minSep / 2f
        }
    }

    private fun xToFraction(x: Float): Float =
        ((x - barRect.left) / barRect.width()).coerceIn(0f, 1f)

    fun requestThumbnails() {
        if (!isShown || !hasVideo || barRect.width() <= 0f || barRect.height() <= 0f) return
        val count = thumbnailCount()
        val times = LongArray(count) { slotTimeUs(it, count) }
        val refine = mode == TrimMode.FINE && timeline.spanUs / count < 2_000_000L
        thumbnailCache.request(times, refine) { keyframes, refinements ->
            listener?.onThumbnailsNeeded(keyframes, refinements)
        }
    }

    private fun thumbnailCount() =
        ceil(barRect.width() / (barRect.height() * 1.3f)).toInt().coerceIn(1, MAX_THUMBNAILS)

    private fun slotTimeUs(slot: Int, count: Int) =
        timeline.timeAt((slot + 0.5) / count)

    companion object {
        private const val HANDLE_START = 0
        private const val HANDLE_END = 1
        private const val MIN_SCRUB_SPEED = 0.05f
        private const val MAX_THUMBNAILS = 16
        private const val BAR_COLOR = 0xFF444444.toInt()
        private const val SELECTED_COLOR = 0x803E5876.toInt()
        private const val DIM_COLOR = 0x66000000
        private const val TICK_COLOR = 0x40FFFFFF
        private const val LABEL_COLOR = 0xFFCCCCCC.toInt()
    }
}
