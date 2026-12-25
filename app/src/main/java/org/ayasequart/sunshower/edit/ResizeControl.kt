package org.ayasequart.sunshower.edit

import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import org.ayasequart.sunshower.R

internal class ResizeControl(val container: View, initialPercent: Int) {
    private val value = container.findViewById<TextView>(R.id.reduce_value)
    private val bar = container.findViewById<SeekBar>(R.id.reduce_bar)
    private val context = container.context
    private val arrow = ImageSpan(context, R.drawable.ic_resize_arrow,
        if (Build.VERSION.SDK_INT >= 29) ImageSpan.ALIGN_CENTER else ImageSpan.ALIGN_BOTTOM)
    private var source: ImageDimensions? = null
    private var rotation = 0f
    val percent get() = bar.progress

    init {
        bar.max = MAX_REDUCE_PERCENT
        bar.progress = initialPercent
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) = update()
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
        update()
    }

    fun setSource(width: Int, height: Int, rotationDegrees: Float = 0f) {
        source = if (width > 0 && height > 0) ImageDimensions(width, height) else null
        rotation = rotationDegrees
        update()
    }

    private fun update() {
        val current = source
        bar.isEnabled = current != null
        if (current == null) {
            value.contentDescription = null
            value.setText(R.string.reduce_pick_image)
            return
        }
        val target = current.reduced(percent, rotation)
        val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        value.text = SpannableStringBuilder()
            .append("${current.width}×${current.height}  ")
            .append("\uFFFC", arrow, flags)
            .append("  ")
            .append("${target.width}×${target.height}", ForegroundColorSpan(context.getColor(R.color.accent)), flags)
        value.contentDescription = context.getString(
            R.string.reduce_description, current.width, current.height, target.width, target.height
        )
    }
}
