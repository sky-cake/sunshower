package org.ayasequart.sunshower.edit

import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import org.ayasequart.sunshower.R

object OutputOptionsPopup {

    fun showImageOptions(
        activity: android.app.Activity,
        sourceWidth: Int,
        sourceHeight: Int,
        initial: ImageOutputOptions,
        onOk: (ImageOutputOptions) -> Unit
    ) {
        val builder = CardBuilder(activity)

        val formatRow = builder.addRadioRow(
            activity.getString(R.string.image_format),
            listOf(
                activity.getString(R.string.reencode_as_is),
                activity.getString(R.string.reencode_jpeg),
                activity.getString(R.string.reencode_png)
            )
        )
        formatRow.checkIndex(
            when (initial.format) {
                ImageOutputOptions.AS_JPEG -> 1
                ImageOutputOptions.AS_PNG -> 2
                else -> 0
            }
        )

        val qualityRow = builder.addSliderRow(
            activity.getString(R.string.quality_label),
            99, (initial.jpegQuality - 1).coerceIn(0, 99),
            { activity.getString(R.string.quality_value, it + 1) }
        )

        val reduceRow = builder.addResizeRow(initial.reducePercent)
        reduceRow.setSource(sourceWidth, sourceHeight)

        fun updateVisibility() {
            qualityRow.container.visibility =
                if (formatRow.checkedIndex() == ImageOutputOptions.AS_JPEG) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            reduceRow.container.visibility =
                if (formatRow.checkedIndex() == ImageOutputOptions.AS_IS) {
                    View.GONE
                } else {
                    View.VISIBLE
                }
        }
        formatRow.setOnCheckedListener { updateVisibility() }
        updateVisibility()

        builder.finish {
            onOk(
                ImageOutputOptions(
                    format = formatRow.checkedIndex(),
                    jpegQuality = qualityRow.bar.progress + 1,
                    reducePercent = if (formatRow.checkedIndex() == ImageOutputOptions.AS_IS) 0
                        else reduceRow.percent
                )
            )
        }
    }

    private class RadioRow(
        private val group: RadioGroup,
        private val ids: List<Int>
    ) {
        fun checkIndex(index: Int) {
            if (index in ids.indices) group.check(ids[index])
        }

        fun checkedIndex(): Int {
            val idx = ids.indexOf(group.checkedRadioButtonId)
            return if (idx < 0) 0 else idx
        }

        fun setOnCheckedListener(listener: () -> Unit) {
            group.setOnCheckedChangeListener { _, _ -> listener() }
        }
    }

    private class SliderRow(val container: LinearLayout, val bar: SeekBar)

    private class CardBuilder(private val activity: android.app.Activity) {

        private val card = LinearLayout(activity)

        init {
            card.orientation = LinearLayout.VERTICAL
            val pad = (20 * density()).toInt()
            card.setPadding(pad, 0, pad, pad / 2)
        }

        fun finish(onOk: () -> Unit) {
            AlertDialog.Builder(activity)
                .setTitle(R.string.output_options)
                .setView(ScrollView(activity).apply { addView(card) })
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok) { _, _ -> onOk() }
                .show()
                .window?.setBackgroundDrawableResource(R.drawable.popup_card)
        }

        fun addRadioRow(label: String, options: List<String>): RadioRow {
            addSmallLabel(label)
            val group = RadioGroup(activity)
            group.orientation = LinearLayout.HORIZONTAL
            val ids = ArrayList<Int>(options.size)
            for (option in options) {
                val radio = RadioButton(activity)
                radio.text = option
                radio.textSize = 14f
                radio.minHeight = (48 * density()).toInt()
                radio.id = View.generateViewId()
                ids.add(radio.id)
                group.addView(
                    radio,
                    RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
            }
            card.addView(group, linearLp())
            return RadioRow(group, ids)
        }

        fun addResizeRow(initialPercent: Int): ResizeControl {
            val row = activity.layoutInflater.inflate(R.layout.reduce_row, card, false)
            card.addView(row)
            return ResizeControl(row, initialPercent)
        }

        fun addSliderRow(
            label: String,
            max: Int,
            initialProgress: Int,
            labelFor: (Int) -> String
        ): SliderRow {
            val density = density()
            val container = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }
            container.addView(
                TextView(activity).apply {
                    text = label
                    textSize = 14f
                    setTextColor(activity.getColor(R.color.text_dim))
                },
                linearLp()
            )
            val value = TextView(activity).apply {
                textSize = 16f
                setTextColor(activity.getColor(R.color.accent))
                text = labelFor(initialProgress)
            }
            container.addView(value, linearLp())
            val bar = SeekBar(activity)
            bar.minimumHeight = (48 * density).toInt()
            bar.contentDescription = label
            bar.max = max
            bar.progress = initialProgress
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    value.text = labelFor(progress)
                }

                override fun onStartTrackingTouch(bar: SeekBar) {}

                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
            container.addView(bar, linearLp().also { it.topMargin = (4 * density).toInt() })
            card.addView(container, linearLp().also { it.topMargin = (10 * density).toInt() })
            return SliderRow(container, bar)
        }

        private fun density() = activity.resources.displayMetrics.density

        private fun addSmallLabel(label: String) {
            val density = density()
            val view = TextView(activity)
            view.text = label
            view.textSize = 14f
            view.setTextColor(activity.getColor(R.color.text_dim))
            card.addView(view, linearLp().also { it.topMargin = (10 * density).toInt() })
        }

        private fun linearLp() = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }
}
