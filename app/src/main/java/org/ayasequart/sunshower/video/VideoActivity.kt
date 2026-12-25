package org.ayasequart.sunshower.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.Gravity
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ayasequart.sunshower.R
import org.ayasequart.sunshower.edit.CropUtils
import org.ayasequart.sunshower.edit.OverlayView
import org.ayasequart.sunshower.edit.PaletteController
import org.ayasequart.sunshower.ui.BusySpinner
import org.ayasequart.sunshower.ui.StatusMessage
import org.ayasequart.sunshower.ui.setupScreenHeader
import org.ayasequart.sunshower.util.durationText
import org.ayasequart.sunshower.util.trimTimestamp
import org.ayasequart.sunshower.util.displayName
import org.ayasequart.sunshower.util.extForMime
import org.ayasequart.sunshower.util.formatBytes
import org.ayasequart.sunshower.util.sanitizedFileName
import org.ayasequart.sunshower.util.uriBaseName
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

class VideoActivity : ComponentActivity() {

    private lateinit var statusText: TextView
    private lateinit var fileInfoText: TextView
    private lateinit var extLabel: TextView
    private lateinit var pickButton: Button
    private lateinit var applyButton: Button
    private lateinit var fileNameInput: EditText
    private lateinit var resolutionSpinner: Spinner
    private lateinit var fpsSpinner: Spinner
    private lateinit var qualityValue: TextView
    private lateinit var qualityBar: SeekBar
    private lateinit var videoFormatGroup: RadioGroup
    private lateinit var videoDefaultRadio: RadioButton
    private lateinit var videoAltRadio: RadioButton
    private lateinit var audioRemoveSwitch: CheckBox
    private lateinit var audioQualitySwitch: CheckBox
    private lateinit var audioQualityRow: View
    private lateinit var audioQualityValue: TextView
    private lateinit var audioQualityBar: SeekBar
    private lateinit var audioExtractButton: Button
    private lateinit var audioNoAudioText: TextView
    private lateinit var estimateText: TextView
    private lateinit var videoOverlay: OverlayView
    private lateinit var videoCropButton: Button
    private lateinit var videoCropApply: Button
    private lateinit var cropAspectSpinner: Spinner
    private lateinit var sectionVideo: View
    private lateinit var sectionCrop: View
    private lateinit var sectionAudio: View
    private lateinit var videoTabCrop: Button
    private lateinit var videoTabVideo: Button
    private lateinit var videoTabAudio: Button
    private lateinit var videoTabTrim: Button
    private lateinit var videoTabOverlay: Button
    private lateinit var cropControls: View
    private lateinit var overlayControls: View
    private lateinit var videoBorderRow: View
    private lateinit var paletteScroll: View
    private lateinit var videoStrokeBar: SeekBar
    private lateinit var palette: PaletteController
    private lateinit var sectionTrim: View
    private lateinit var trimPreview: OverlayView
    private lateinit var trimOverlay: TrimOverlayView
    private lateinit var trimTimeText: TextView
    private lateinit var coarseButton: Button
    private lateinit var fineButton: Button
    private lateinit var trimBackButton: Button
    private lateinit var trimResetButton: Button
    private val trimBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            changeTrimWindow {
                if (trimOverlay.mode == TrimMode.FINE) trimOverlay.focus(TrimMode.COARSE)
                else trimOverlay.zoomOut()
            }
        }
    }
    private lateinit var savedMessage: StatusMessage
    private var section = SECTION_VIDEO

    private var pickedUri: Uri? = null
    private var info: VideoInfo? = null
    private var busy = false
    private var cropRect: RectF? = null
    private var decodedFrame: Bitmap? = null
    private var borderRowActive = false
    private val cropBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = cancelCrop()
    }
    private val busySpinner = BusySpinner(this)
    private var trimStartMs = 0L
    private var trimEndMs = -1L
    private var previews: VideoPreviewSource? = null
    private var loadJob: Job? = null
    private var firstFrameJob: Job? = null
    private var lastPreviewFrameUs = -1L
    private var exactPreviewShown = false
    private var trimPreviewJob: Job? = null
    private var pendingPreviewUs = -1L
    private var settlePreviewJob: Job? = null
    private var thumbnailJob: Job? = null

    private var opusAvailable = false
    private var h264Available = false
    private var h265Available = false
    private var vp8Available = false
    private var vp9Available = false

    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pickedUri = uri
            info = null
            onPicked(uri)
        } else if (pickedUri == null) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_video)
        setupScreenHeader()
        onBackPressedDispatcher.addCallback(this, cropBack)

        statusText = findViewById(R.id.video_status)
        fileInfoText = findViewById(R.id.video_file_info)
        extLabel = findViewById(R.id.video_ext_label)
        pickButton = findViewById(R.id.video_pick_button)
        applyButton = findViewById(R.id.video_apply_button)
        fileNameInput = findViewById(R.id.video_file_name_input)
        resolutionSpinner = findViewById(R.id.video_resolution_spinner)
        fpsSpinner = findViewById(R.id.video_fps_spinner)
        qualityValue = findViewById(R.id.video_quality_value)
        qualityBar = findViewById(R.id.video_quality_bar)
        videoFormatGroup = findViewById(R.id.video_format_group)
        videoDefaultRadio = findViewById(R.id.radio_video_fmt_default)
        videoAltRadio = findViewById(R.id.radio_video_fmt_alt)
        audioRemoveSwitch = findViewById(R.id.audio_remove_switch)
        audioQualitySwitch = findViewById(R.id.audio_quality_switch)
        audioQualityRow = findViewById(R.id.audio_quality_row)
        audioQualityValue = findViewById(R.id.audio_quality_value)
        audioQualityBar = findViewById(R.id.audio_quality_bar)
        audioExtractButton = findViewById(R.id.audio_extract_button)
        audioNoAudioText = findViewById(R.id.audio_no_audio)
        estimateText = findViewById(R.id.video_estimate)
        videoOverlay = findViewById(R.id.video_overlay_view)
        videoCropButton = findViewById(R.id.video_crop_button)
        videoCropApply = findViewById(R.id.video_crop_apply)
        cropAspectSpinner = findViewById(R.id.video_crop_aspect_spinner)
        sectionVideo = findViewById(R.id.section_video)
        sectionCrop = findViewById(R.id.section_crop)
        sectionAudio = findViewById(R.id.section_audio)
        videoTabCrop = findViewById(R.id.video_tab_crop)
        videoTabVideo = findViewById(R.id.video_tab_video)
        videoTabAudio = findViewById(R.id.video_tab_audio)
        videoTabTrim = findViewById(R.id.video_tab_trim)
        videoTabOverlay = findViewById(R.id.video_tab_overlay)
        cropControls = findViewById(R.id.video_crop_controls)
        overlayControls = findViewById(R.id.video_overlay_controls)
        videoBorderRow = findViewById(R.id.video_border_row)
        paletteScroll = findViewById(R.id.video_palette_scroll)
        videoStrokeBar = findViewById(R.id.video_stroke_bar)
        sectionTrim = findViewById(R.id.section_trim)
        trimPreview = findViewById(R.id.trim_preview_view)
        trimOverlay = findViewById(R.id.trim_overlay)
        trimTimeText = findViewById(R.id.trim_time_text)
        savedMessage = StatusMessage(lifecycleScope, statusText)
        videoTabCrop.setOnClickListener { selectSection(SECTION_CROP) }
        videoTabVideo.setOnClickListener { selectSection(SECTION_VIDEO) }
        videoTabAudio.setOnClickListener { selectSection(SECTION_AUDIO) }
        videoTabTrim.setOnClickListener { selectSection(SECTION_TRIM) }
        videoTabOverlay.setOnClickListener { selectSection(SECTION_OVERLAY) }
        setupCropControls()
        setupOverlayControls()
        setupTrimControls()

        qualityBar.progress = 4
        qualityValue.text = getString(R.string.video_quality_value, 5)
        qualityBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                qualityValue.text = getString(R.string.video_quality_value, progress + 1)
                updateEstimate()
            }

            override fun onStartTrackingTouch(bar: SeekBar) {}

            override fun onStopTrackingTouch(bar: SeekBar) {}
        })

        resolutionSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            listOf(
                getString(R.string.video_res_original),
                getString(R.string.video_res_320),
                getString(R.string.video_res_480),
                getString(R.string.video_res_640),
                getString(R.string.video_res_720)
            )
        ).also { it.setDropDownViewResource(R.layout.spinner_dropdown_item) }
        resolutionSpinner.setSelection(0)

        fpsSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            listOf(
                getString(R.string.video_fps_original),
                getString(R.string.video_fps_24),
                getString(R.string.video_fps_25),
                getString(R.string.video_fps_30)
            )
        ).also { it.setDropDownViewResource(R.layout.spinner_dropdown_item) }
        fpsSpinner.setSelection(0)

        audioQualityBar.progress = 4
        audioQualityValue.text = getString(R.string.audio_quality_value, defaultAudioKbps())
        audioQualityBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                audioQualityValue.text =
                    getString(R.string.audio_quality_value, customAudioKbps())
                updateEstimate()
            }

            override fun onStartTrackingTouch(bar: SeekBar) {}

            override fun onStopTrackingTouch(bar: SeekBar) {}
        })

        audioRemoveSwitch.setOnCheckedChangeListener { _, _ ->
            updateAudioUi()
            updateEstimate()
        }

        audioQualitySwitch.setOnCheckedChangeListener { _, _ ->
            updateAudioUi()
            updateEstimate()
        }

        audioExtractButton.setOnClickListener {
            lifecycleScope.launch { exportAudio() }
        }

        val settingsChanged = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>,
                view: View?,
                position: Int,
                id: Long
            ) {
                onVideoSettingsChanged()
            }

            override fun onNothingSelected(parent: AdapterView<*>) {}
        }
        resolutionSpinner.onItemSelectedListener = settingsChanged
        fpsSpinner.onItemSelectedListener = settingsChanged
        videoFormatGroup.setOnCheckedChangeListener { _, _ -> onVideoSettingsChanged() }

        pickButton.setOnClickListener { pickVideo.launch("video/*") }
        findViewById<Button>(R.id.video_set_unix_button).setOnClickListener {
            fileNameInput.setText((System.currentTimeMillis() / 1000L).toString())
        }
        applyButton.setOnClickListener {
            lifecycleScope.launch { applyToPickedFile() }
        }

        selectSection(SECTION_VIDEO)
        updateAudioUi()
        updateFormatLabels()
        updateExtLabel()
        updateEstimate()
        pickVideo.launch("video/*")

        lifecycleScope.launch(Dispatchers.IO) {
            val mimes = CodecSupport.hardwareEncoderMimes()
            val allMimes = CodecSupport.encoderMimes(hardwareOnly = false)
            val opus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                allMimes.contains(MediaFormat.MIMETYPE_AUDIO_OPUS)
            val h264 = mimes.contains(MimeTypes.VIDEO_H264)
            val h265 = mimes.contains(MimeTypes.VIDEO_H265)
            val vp8 = allMimes.contains(MimeTypes.VIDEO_VP8)
            val vp9 = allMimes.contains(MimeTypes.VIDEO_VP9)
            withContext(Dispatchers.Main) {
                opusAvailable = opus
                h264Available = h264
                h265Available = h265
                vp8Available = vp8
                vp9Available = vp9
                updateAudioUi()
                updateFormatLabels()
                updateEstimate()
            }
        }
    }

    override fun onDestroy() {
        stopPreviews()
        super.onDestroy()
    }

    private fun setupCropControls() {
        videoCropButton.setOnClickListener {
            if (videoOverlay.isCropMode()) {
                cancelCrop()
            } else if (decodedFrame != null) {
                beginCrop()
            }
        }
        val aspects = listOf<Float?>(null, 1f, 4f / 3f, 16f / 9f, 9f / 16f)
        cropAspectSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            listOf(
                getString(R.string.crop_aspect_free),
                getString(R.string.crop_aspect_1_1),
                getString(R.string.crop_aspect_4_3),
                getString(R.string.crop_aspect_16_9),
                getString(R.string.crop_aspect_9_16)
            )
        ).also { it.setDropDownViewResource(R.layout.spinner_dropdown_item) }
        cropAspectSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>,
                view: View?,
                position: Int,
                id: Long
            ) {
                if (videoOverlay.isCropMode()) {
                    videoOverlay.setCropAspect(aspects[position])
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>) {}
        }
        videoCropApply.setOnClickListener {
            applyCrop()
        }
        setCropUi(false)
    }

    private fun beginCrop() {
        videoOverlay.beginCrop()
        cropAspectSpinner.setSelection(0)
        setCropUi(true)
    }

    private fun cancelCrop() {
        videoOverlay.cancelCrop()
        setCropUi(false)
    }

    private fun setupOverlayControls() {
        palette = PaletteController(this, findViewById(R.id.video_palette_row)) {
            videoOverlay.updateSelectedColor(it)
        }
        palette.build()
        findViewById<Button>(R.id.video_add_rect_button).setOnClickListener {
            videoOverlay.addOverlay(palette.selectedColor)
        }
        findViewById<Button>(R.id.video_add_border_button).setOnClickListener {
            videoOverlay.addOutline(palette.selectedColor)
            borderRowActive = true
            videoBorderRow.visibility = View.VISIBLE
        }
        val deleteButton = findViewById<Button>(R.id.video_delete_button)
        deleteButton.isEnabled = false
        videoOverlay.onSelectionChanged = { deleteButton.isEnabled = it }
        deleteButton.setOnClickListener { videoOverlay.deleteSelected() }
        videoStrokeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                videoOverlay.setStrokeWidth(progress.coerceAtLeast(1))
            }

            override fun onStartTrackingTouch(bar: SeekBar) {}

            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
    }

    private fun setupTrimControls() {
        val config = resources.configuration
        if (config.screenHeightDp < 520 && config.screenWidthDp >= 600) {
            val panel = sectionTrim as LinearLayout
            panel.orientation = LinearLayout.HORIZONTAL
            panel.gravity = Gravity.CENTER_VERTICAL
            trimPreview.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            findViewById<View>(R.id.trim_controls).layoutParams =
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
        }
        onBackPressedDispatcher.addCallback(this, trimBack)
        coarseButton = findViewById(R.id.trim_coarse)
        fineButton = findViewById(R.id.trim_fine)
        trimBackButton = findViewById(R.id.trim_back)
        trimResetButton = findViewById(R.id.trim_reset)
        trimBackButton.setOnClickListener { trimBack.handleOnBackPressed() }
        trimResetButton.setOnClickListener {
            changeTrimWindow(resetPreview = true) { trimOverlay.resetTrim() }
        }
        coarseButton.setOnClickListener {
            when {
                trimOverlay.mode == TrimMode.FINE -> changeTrimWindow { trimOverlay.focus(TrimMode.COARSE) }
                trimOverlay.canSelect -> changeTrimWindow { trimOverlay.selectRange() }
            }
        }
        fineButton.setOnClickListener {
            if (trimOverlay.mode != TrimMode.FINE) changeTrimWindow { trimOverlay.focus(TrimMode.FINE) }
        }
        trimOverlay.listener = object : TrimOverlayView.Listener {
            override fun onTrimStarted() {
                settlePreviewJob?.cancel()
                thumbnailJob?.cancel()
            }

            override fun onTrimChanged(startUs: Long, endUs: Long, activeUs: Long) {
                updateRange(startUs, endUs)
                updateTrimPreview(activeUs)
            }

            override fun onTrimSettled(activeUs: Long, startHandle: Boolean) {
                settleTrimPreview(activeUs, startHandle)
                trimOverlay.requestThumbnails()
            }

            override fun onThumbnailsNeeded(keyframes: LongArray, refinements: LongArray) {
                val source = previews ?: return
                thumbnailJob?.cancel()
                thumbnailJob = lifecycleScope.launch {
                    val edge = (40 * resources.displayMetrics.density).roundToInt().coerceIn(48, 160)
                    for (t in keyframes) {
                        val bmp = source.frameAt(t, edge) ?: continue
                        trimOverlay.setThumbnail(t, bmp, exact = false)
                    }
                    if (refinements.isNotEmpty()) {
                        // A drag or a mode switch cancels this pass before the next decode.
                        delay(THUMBNAIL_REFINE_DELAY_MS)
                        for (t in refinements) {
                            val bmp = source.frameAt(t, edge, exact = true) ?: continue
                            trimOverlay.setThumbnail(t, bmp, exact = true)
                        }
                    }
                }
            }
        }
    }

    private fun updateTrimControls() {
        val fine = trimOverlay.mode == TrimMode.FINE
        val label = getString(if (trimOverlay.canSelect) R.string.trim_select else R.string.trim_coarse)
        if (coarseButton.text != label) coarseButton.text = label
        coarseButton.isSelected = !fine
        fineButton.isSelected = fine
        trimBack.isEnabled = section == SECTION_TRIM && (fine || trimOverlay.canZoomOut)
        trimBackButton.isEnabled = trimBack.isEnabled
        trimResetButton.isEnabled = trimBack.isEnabled || trimOverlay.canSelect
    }

    private fun changeTrimWindow(resetPreview: Boolean = false, change: () -> Unit) {
        trimPreviewJob?.cancel()
        pendingPreviewUs = -1L
        settlePreviewJob?.cancel()
        thumbnailJob?.cancel()
        change()
        updateRange(trimOverlay.startUs, trimOverlay.endUs)
        val atStart = lastPreviewFrameUs == trimOverlay.startUs
        val atEnd = lastPreviewFrameUs == trimOverlay.endUs
        if (exactPreviewShown && (atStart || (!resetPreview && atEnd))) return
        val source = previews ?: return
        val duration = info?.durationUs ?: return
        settlePreviewJob = lifecycleScope.launch { showExactPreview(source, trimOverlay.startUs, duration) }
    }

    private fun updateRange(startUs: Long, endUs: Long) {
        trimStartMs = startUs / 1000
        trimEndMs = if (endUs == info?.durationUs) -1L else endUs / 1000
        updateTrimControls()
        updateTrimTimeText()
        updateEstimate()
    }

    private fun updateTrimPreview(positionUs: Long) {
        val source = previews ?: return
        settlePreviewJob?.cancel()
        if (trimPreviewJob?.isActive == true) {
            pendingPreviewUs = positionUs
            return
        }
        trimPreviewJob = lifecycleScope.launch {
            var next = positionUs
            while (next >= 0) {
                if (next != lastPreviewFrameUs) {
                    val frame = source.frameAt(next, SCRUB_EDGE, exact = trimOverlay.useExactPreviews)
                    if (frame != null) {
                        exactPreviewShown = false
                        lastPreviewFrameUs = next
                        trimPreview.setBase(frame)
                    }
                }
                next = pendingPreviewUs
                pendingPreviewUs = -1L
            }
        }
    }

    private fun settleTrimPreview(target: Long, startHandle: Boolean) {
        val source = previews ?: return
        val durationUs = info?.durationUs ?: return
        trimPreviewJob?.cancel()
        pendingPreviewUs = -1L
        settlePreviewJob?.cancel()
        settlePreviewJob = lifecycleScope.launch {
            val timeUs = if (trimOverlay.isWindowEdge(target)) target else source.nearestFrameUs(target)
            trimOverlay.snapHandle(startHandle, timeUs)
            updateRange(trimOverlay.startUs, trimOverlay.endUs)
            val position = if (startHandle) trimOverlay.startUs else trimOverlay.endUs
            showExactPreview(source, position, durationUs)
        }
    }

    private suspend fun showExactPreview(source: VideoPreviewSource, position: Long, durationUs: Long) {
        val frame = source.frameAt(position.coerceAtMost(durationUs - 1), PREVIEW_EDGE, exact = true) ?: return
        exactPreviewShown = true
        lastPreviewFrameUs = position
        trimPreview.setBase(frame)
    }

    private fun stopPreviews() {
        firstFrameJob?.cancel()
        trimPreviewJob?.cancel()
        settlePreviewJob?.cancel()
        thumbnailJob?.cancel()
        pendingPreviewUs = -1L
        previews?.close()
        previews = null
    }

    private fun updateTrimTimeText() {
        val i = info ?: return
        val start = trimTimestamp(trimStartMs * 1000)
        val end = trimTimestamp(if (trimEndMs >= 0) trimEndMs * 1000 else i.durationUs)
        trimTimeText.text = getString(R.string.trim_endpoints, start, end)
    }

    private fun setCropUi(cropping: Boolean) {
        cropBack.isEnabled = cropping
        videoCropButton.setText(if (cropping) R.string.crop_cancel else R.string.crop)
        videoCropApply.isEnabled = cropping
        cropAspectSpinner.isEnabled = cropping
        findViewById<View>(R.id.video_tabs).isVisible = !cropping
        findViewById<View>(R.id.video_actions).isVisible = !cropping
    }

    private fun applyCrop() {
        val crop = videoOverlay.applyCrop()
        if (crop.width() < 0.999f || crop.height() < 0.999f) {
            cropRect = CropUtils.composeCrop(cropRect, crop)
            val current = decodedFrame
            if (current != null) {
                val cropped = CropUtils.cropBitmap(current, crop)
                decodedFrame = cropped
                videoOverlay.setBase(cropped)
            }
            updateEstimate()
        }
        setCropUi(false)
    }

    private fun resetCrop() {
        videoOverlay.cancelCrop()
        setCropUi(false)
        cropRect = null
    }

    private fun startPreviews() {
        val uri = pickedUri ?: return
        if (busy || info?.hasVideo != true) return
        if (section != SECTION_TRIM && !sectionCrop.isVisible) return
        if (section != SECTION_TRIM && decodedFrame != null) return
        val source = previews ?: VideoPreviewSource(applicationContext, uri).also { previews = it }
        if (decodedFrame == null && firstFrameJob?.isActive != true) {
            firstFrameJob = lifecycleScope.launch {
                val frame = source.frameAt(0, PREVIEW_EDGE)
                if (frame == null) {
                    savedMessage.show(getString(R.string.preview_unavailable))
                } else {
                    decodedFrame = frame
                    videoOverlay.setBase(frame)
                    if (lastPreviewFrameUs < 0) {
                        trimPreview.setBase(frame)
                        exactPreviewShown = true
                        lastPreviewFrameUs = 0
                    }
                    setFrameToolsEnabled(true)
                }
            }
        }
        if (section == SECTION_TRIM) trimOverlay.requestThumbnails()
    }

    private fun setFrameToolsEnabled(enabled: Boolean) {
        videoCropButton.isEnabled = enabled
        findViewById<Button>(R.id.video_add_rect_button).isEnabled = enabled
        findViewById<Button>(R.id.video_add_border_button).isEnabled = enabled
    }

    private fun onPicked(uri: Uri) {
        loadJob?.cancel()
        stopPreviews()
        applyButton.isEnabled = false
        savedMessage.clear()
        fileInfoText.setText(R.string.loading)
        updateAudioUi()
        selectSection(SECTION_VIDEO)
        videoTabCrop.isEnabled = false
        videoTabOverlay.isEnabled = false
        videoTabTrim.isEnabled = false
        videoTabAudio.isEnabled = false
        estimateText.text = ""
        setFrameToolsEnabled(false)
        resetCrop()
        decodedFrame = null
        videoOverlay.clearMedia()
        borderRowActive = false
        trimPreview.clearMedia()
        lastPreviewFrameUs = -1L
        exactPreviewShown = false
        trimStartMs = 0L
        trimEndMs = -1L
        trimOverlay.setDuration(0)
        fileNameInput.text.clear()
        loadJob = lifecycleScope.launch {
            val (name, probed) = withContext(Dispatchers.IO) {
                uriBaseName(uri.displayName(this@VideoActivity)) to VideoInfo.probe(this@VideoActivity, uri)
            }
            if (fileNameInput.text.isEmpty()) fileNameInput.setText(name)
            info = probed
            videoTabCrop.isEnabled = probed.hasVideo
            videoTabOverlay.isEnabled = probed.hasVideo
            videoTabTrim.isEnabled = probed.hasVideo && probed.durationUs > 0
            videoTabAudio.isEnabled = true
            if (!probed.hasVideo) statusText.setText(R.string.load_failed)
            trimOverlay.setDuration(probed.durationUs, probed.frameRate)
            updateTrimControls()
            updateTrimTimeText()
            updateFileInfo()
            updateAudioUi()
            updateExtLabel()
            updateEstimate()
            updateApplyEnabled()
        }
    }

    private fun updateFileInfo() {
        val i = info ?: return
        val parts = ArrayList<String>()
        val duration = durationText(i.durationUs)
        if (duration != null) parts.add(duration)
        if (i.width > 0 && i.height > 0) parts.add("${i.width}×${i.height}")
        val codecs = ArrayList<String>()
        if (i.videoMime != null) codecs.add(VideoInfo.codecName(i.videoMime))
        if (i.audioMime != null) codecs.add(VideoInfo.codecName(i.audioMime))
        if (codecs.isNotEmpty()) parts.add(codecs.joinToString(" + "))
        if (i.totalBytes > 0) parts.add(formatBytes(i.totalBytes))
        if (parts.isEmpty()) {
            fileInfoText.text = ""
            return
        }
        fileInfoText.text = getString(R.string.file_info, parts.joinToString(", "))
    }

    private class CompressChoice(
        val videoMime: String?,
        val containerMime: String,
        val audioMime: String?
    )

    private fun sourceWebm(): Boolean {
        val mime = info?.videoMime
        return mime == MimeTypes.VIDEO_VP8 || mime == MimeTypes.VIDEO_VP9
    }

    private fun asisAvailable(): Boolean {
        val i = info ?: return false
        return if (sourceWebm()) {
            i.videoMime != null && encoderAvailable(i.videoMime)
        } else {
            true
        }
    }

    private fun altAvailable(): Boolean {
        return if (sourceWebm()) true else vp9Available
    }

    private fun compressChoice(): CompressChoice {
        val i = info ?: return CompressChoice(MimeTypes.VIDEO_H264, "video/mp4", null)
        val useAlt = altSelected() && altAvailable()
        val videoMime: String
        val container: String
        when {
            useAlt && sourceWebm() -> {
                videoMime = MimeTypes.VIDEO_H264
                container = "video/mp4"
            }
            useAlt -> {
                if (vp9Available) {
                    videoMime = MimeTypes.VIDEO_VP9
                    container = "video/webm"
                } else {
                    videoMime = MimeTypes.VIDEO_H264
                    container = "video/mp4"
                }
            }
            asisAvailable() -> {
                val webmOutput = sourceWebm() &&
                    (i.videoMime != MimeTypes.VIDEO_VP8 || vp9Available)
                container = if (webmOutput) "video/webm" else "video/mp4"
                videoMime =
                    if (webmOutput) {
                        i.videoMime ?: MimeTypes.VIDEO_VP9
                    } else {
                        MimeTypes.VIDEO_H264
                    }
            }
            else -> {
                videoMime = MimeTypes.VIDEO_H264
                container = "video/mp4"
            }
        }
        val removeAudio = audioRemoveSwitch.isChecked
        val audioMime = when {
            removeAudio || !i.hasAudio -> null
            container == "video/webm" -> MimeTypes.AUDIO_OPUS
            else -> MimeTypes.AUDIO_AAC
        }
        if (container == "video/webm" && !removeAudio && i.hasAudio && !opusAvailable) {
            val fallbackMime =
                if (videoMime == MimeTypes.VIDEO_VP8 || videoMime == MimeTypes.VIDEO_VP9) {
                    MimeTypes.VIDEO_H264
                } else {
                    videoMime
                }
            return CompressChoice(fallbackMime, "video/mp4", MimeTypes.AUDIO_AAC)
        }
        return CompressChoice(videoMime, container, audioMime)
    }

    private fun selectedTargetHeight(): Int? =
        when (resolutionSpinner.selectedItemPosition) {
            1 -> 320
            2 -> 480
            3 -> 640
            4 -> 720
            else -> null
        }

    private fun selectedFps(): Int? = when (fpsSpinner.selectedItemPosition) {
        1 -> 24
        2 -> 25
        3 -> 30
        else -> null
    }

    private fun altSelected(): Boolean =
        videoFormatGroup.checkedRadioButtonId == R.id.radio_video_fmt_alt

    private fun encoderAvailable(mime: String): Boolean = when (mime) {
        MimeTypes.VIDEO_H264 -> h264Available
        MimeTypes.VIDEO_H265 -> h265Available
        MimeTypes.VIDEO_VP8 -> vp8Available
        MimeTypes.VIDEO_VP9 -> vp9Available
        else -> false
    }

    private fun outputDims(i: VideoInfo): Pair<Int, Int> {
        val crop = cropRect
        val baseW: Int
        val baseH: Int
        if (crop != null && i.width > 0 && i.height > 0) {
            baseW = (crop.width() * i.width).roundToInt().coerceAtLeast(2)
            baseH = (crop.height() * i.height).roundToInt().coerceAtLeast(2)
        } else {
            baseW = i.width.coerceAtLeast(0)
            baseH = i.height.coerceAtLeast(0)
        }
        val target = selectedTargetHeight()
        if (target == null) {
            return Pair(baseW - (baseW % 2), baseH - (baseH % 2))
        }
        if (baseH <= 0 || baseW <= 0) return Pair(0, target)
        val h = minOf(target, baseH)
        val w = (baseW.toDouble() * h / baseH).roundToInt()
        return Pair(w - (w % 2), h)
    }

    private fun effectiveFps(i: VideoInfo): Int {
        val target = selectedFps()
        if (target == null) return i.frameRate.coerceAtLeast(1)
        return if (i.frameRate in 1 until target) i.frameRate else target
    }

    private fun videoBitrateBps(w: Int, h: Int, fps: Int, mime: String?): Int {
        val q = qualityBar.progress + 1
        var bpp = 0.02 + (q - 1) * 0.18 / 9.0
        when (mime) {
            MimeTypes.VIDEO_H265 -> bpp *= 0.75
            MimeTypes.VIDEO_VP9 -> bpp *= 0.72
        }
        return (bpp * w * h * fps).toInt().coerceAtLeast(100_000)
    }

    private fun customAudioKbps(): Int {
        val q = audioQualityBar.progress + 1
        return 48 + (q - 1) * 208 / 9
    }

    private fun defaultAudioKbps(): Int = 128

    private fun chosenAudioBitrateBps(): Int {
        return if (audioQualitySwitch.isChecked) customAudioKbps() * 1000
        else defaultAudioKbps() * 1000
    }

    private fun sourceAac(): Boolean = info?.audioMime == MimeTypes.AUDIO_AAC

    private fun selectSection(target: Int) {
        if (target != section && (section == SECTION_TRIM || target == SECTION_VIDEO || target == SECTION_AUDIO)) {
            stopPreviews()
        }
        section = target
        updateTrimControls()
        sectionVideo.visibility = if (target == SECTION_VIDEO) View.VISIBLE else View.GONE
        sectionCrop.visibility =
            if (target == SECTION_CROP || target == SECTION_OVERLAY) View.VISIBLE else View.GONE
        cropControls.visibility = if (target == SECTION_CROP) View.VISIBLE else View.GONE
        overlayControls.visibility = if (target == SECTION_OVERLAY) View.VISIBLE else View.GONE
        paletteScroll.visibility = if (target == SECTION_OVERLAY) View.VISIBLE else View.GONE
        videoBorderRow.visibility =
            if (target == SECTION_OVERLAY && borderRowActive) View.VISIBLE else View.GONE
        sectionAudio.visibility = if (target == SECTION_AUDIO) View.VISIBLE else View.GONE
        sectionTrim.visibility = if (target == SECTION_TRIM) View.VISIBLE else View.GONE
        videoTabCrop.isSelected = target == SECTION_CROP
        videoTabVideo.isSelected = target == SECTION_VIDEO
        videoTabAudio.isSelected = target == SECTION_AUDIO
        videoTabTrim.isSelected = target == SECTION_TRIM
        videoTabOverlay.isSelected = target == SECTION_OVERLAY
        val compactPreview = resources.configuration.screenHeightDp < 520 &&
            (sectionCrop.isVisible || sectionTrim.isVisible)
        findViewById<View>(R.id.video_name_row).isVisible = !compactPreview
        fileInfoText.isVisible = !compactPreview
        estimateText.isVisible = !compactPreview
        startPreviews()
    }

    private fun onVideoSettingsChanged() {
        updateExtLabel()
        updateEstimate()
    }

    private fun updateAudioUi() {
        val hasAudio = info?.hasAudio == true
        audioRemoveSwitch.isEnabled = hasAudio
        audioExtractButton.isEnabled = hasAudio && !busy
        audioNoAudioText.visibility = if (hasAudio) View.GONE else View.VISIBLE
        audioQualitySwitch.isEnabled = hasAudio && !audioRemoveSwitch.isChecked
        audioQualityRow.visibility =
            if (hasAudio && !audioRemoveSwitch.isChecked && audioQualitySwitch.isChecked) {
                View.VISIBLE
            } else {
                View.GONE
            }
        updateFormatLabels()
    }

    private fun updateFormatLabels() {
        val i = info
        if (i == null) {
            videoDefaultRadio.text = "—"
            videoAltRadio.text = "—"
            return
        }
        videoDefaultRadio.text =
            when {
                sourceWebm() && (i.videoMime != MimeTypes.VIDEO_VP8 || vp9Available) ->
                    getString(R.string.video_fmt_asis, "WebM")
                !sourceWebm() && i.videoMime == MimeTypes.VIDEO_H264 ->
                    getString(R.string.video_fmt_asis, "MP4")
                else -> getString(R.string.video_format_mp4)
            }
        if (sourceWebm()) {
            videoAltRadio.text = getString(R.string.video_format_mp4)
        } else {
            videoAltRadio.text = getString(R.string.video_format_webm, "VP9")
        }
        videoDefaultRadio.visibility = if (asisAvailable()) View.VISIBLE else View.GONE
        videoAltRadio.visibility = if (altAvailable()) View.VISIBLE else View.GONE
        val checked = videoFormatGroup.checkedRadioButtonId
        val checkedHidden =
            (checked == R.id.radio_video_fmt_default && !asisAvailable()) ||
                (checked == R.id.radio_video_fmt_alt && !altAvailable())
        if (checkedHidden || checked == -1) {
            videoFormatGroup.check(
                if (asisAvailable()) R.id.radio_video_fmt_default else R.id.radio_video_fmt_alt
            )
        }
    }

    private fun updateExtLabel() {
        extLabel.text = if (compressChoice().containerMime == "video/webm") {
            ".webm"
        } else {
            ".mp4"
        }
    }

    private fun trimmedDurationUs(i: VideoInfo): Long {
        val startUs = trimStartMs * 1000
        val endUs = if (trimEndMs < 0) i.durationUs else minOf(trimEndMs * 1000, i.durationUs)
        return (endUs - startUs).coerceIn(0L, i.durationUs)
    }

    private fun updateEstimate() {
        val i = info
        if (i == null) {
            estimateText.text = ""
            return
        }
        val choice = compressChoice()
        val (w, h) = outputDims(i)
        val durUs = trimmedDurationUs(i)
        val bytes = if (w <= 0 || durUs <= 0) {
            0L
        } else {
            val fps = effectiveFps(i)
            val vbps = videoBitrateBps(w, h, fps, choice.videoMime)
            val abps = if (choice.audioMime != null) {
                chosenAudioBitrateBps()
            } else {
                0
            }
            (vbps + abps).toLong() * durUs / 8_000_000L
        }
        estimateText.text = getString(R.string.video_estimate, formatBytes(bytes))
    }

    private fun updateApplyEnabled() {
        applyButton.isEnabled = !busy && pickedUri != null && info?.hasVideo == true
    }

    private fun applyToPickedFile() = lifecycleScope.launch {
        val uri = pickedUri ?: return@launch
        val i = info ?: return@launch
        setBusy(true)
        savedMessage.clear()
        try {
            val dir = File(cacheDir, "video_out")
            dir.mkdirs()
            val choice = compressChoice()
            val outFile = File(dir, "out_${System.currentTimeMillis()}.mp4")
            val (w, h) = outputDims(i)
            val targetHeight = selectedTargetHeight()?.let { h }
            val overlayBitmap = if (videoOverlay.hasOverlays() && w > 0 && h > 0) {
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                    videoOverlay.drawOverlays(Canvas(it), w, h)
                }
            } else {
                null
            }
            val output = VideoProcessor.runTransformer(
                this@VideoActivity,
                uri,
                outFile,
                removeAudio = audioRemoveSwitch.isChecked || !i.hasAudio,
                targetHeight = targetHeight,
                targetFps = selectedFps()?.takeIf { i.frameRate > it },
                videoMime = choice.videoMime,
                audioMime = choice.audioMime,
                videoBitrateBps = videoBitrateBps(w, h, effectiveFps(i), choice.videoMime),
                audioBitrateBps = if (choice.audioMime != null) {
                    chosenAudioBitrateBps()
                } else {
                    null
                },
                trimStartMs = trimStartMs,
                trimEndMs = if (trimEndMs < 0) C.TIME_END_OF_SOURCE else trimEndMs,
                cropRect = CropUtils.evenCrop(cropRect, i.width, i.height),
                overlayBitmap = overlayBitmap,
                onProgress = { p -> runOnUiThread { updateProgress(p) } }
            )
            var finalFile = output.file
            var finalMime = "video/mp4"
            if (choice.containerMime == "video/webm") {
                val webmFile = File(dir, "out_${System.currentTimeMillis()}.webm")
                VideoProcessor.remuxToWebm(output.file, webmFile)
                output.file.delete()
                finalFile = webmFile
                finalMime = "video/webm"
            }
            val base = fileNameInput.text.toString().sanitizedFileName("video")
            val ext = extForMime(finalMime)
            val savedUri = withContext(Dispatchers.IO) {
                VideoSaver.saveFile(this@VideoActivity, finalFile, "$base$ext", finalMime, true)
            }
            finalFile.delete()
            if (savedUri == null) throw IOException("save failed")
            onSaved("Movies")
        } catch (e: Exception) {
            Log.e(TAG, "export failed", e)
            statusText.text =
                getString(R.string.save_failed_reason, e.message ?: e.javaClass.simpleName)
        } finally {
            setBusy(false)
        }
    }

    private suspend fun exportAudio() {
        val uri = pickedUri ?: return
        val i = info ?: return
        if (!i.hasAudio) return
        setBusy(true)
        savedMessage.clear()
        try {
            val dir = File(cacheDir, "video_out")
            dir.mkdirs()
            val outFile = File(dir, "out_${System.currentTimeMillis()}")
            val output = VideoProcessor.extractAudio(
                this@VideoActivity,
                uri,
                outFile,
                passthrough = sourceAac(),
                bitrateBps = chosenAudioBitrateBps(),
                durationUs = i.durationUs,
                trimStartUs = trimStartMs * 1000,
                trimEndUs = if (trimEndMs < 0) -1L else trimEndMs * 1000,
                onProgress = { p -> runOnUiThread { updateProgress(p) } }
            )
            val base = fileNameInput.text.toString().sanitizedFileName("audio")
            val ext = extForMime(output.mime)
            val savedUri = withContext(Dispatchers.IO) {
                VideoSaver.saveFile(this@VideoActivity, output.file, "$base$ext", output.mime, false)
            }
            output.file.delete()
            if (savedUri == null) throw IOException("save failed")
            onSaved("Music")
        } catch (e: Exception) {
            Log.e(TAG, "export failed", e)
            statusText.text =
                getString(R.string.save_failed_reason, e.message ?: e.javaClass.simpleName)
        } finally {
            setBusy(false)
        }
    }

    private fun updateProgress(percent: Int) {
        savedMessage.cancel()
        statusText.text = getString(R.string.processing_percent, percent.coerceIn(0, 100))
    }

    private fun setBusy(value: Boolean) {
        busy = value
        pickButton.isEnabled = !value
        if (value) {
            stopPreviews()
            busySpinner.show()
        } else {
            busySpinner.hide()
            startPreviews()
        }
        updateApplyEnabled()
        updateAudioUi()
    }

    private fun onSaved(directory: String) {
        savedMessage.show(getString(R.string.video_saved_to, directory))
    }

    companion object {
        private const val TAG = "VideoActivity"
        private const val SECTION_CROP = 0
        private const val SECTION_VIDEO = 1
        private const val SECTION_AUDIO = 2
        private const val SECTION_TRIM = 3
        private const val SECTION_OVERLAY = 4
        private const val THUMBNAIL_REFINE_DELAY_MS = 350L
        private const val SCRUB_EDGE = 480
        private const val PREVIEW_EDGE = 960
    }
}
