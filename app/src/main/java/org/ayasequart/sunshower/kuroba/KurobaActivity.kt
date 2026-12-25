package org.ayasequart.sunshower.kuroba

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import org.ayasequart.sunshower.R
import org.ayasequart.sunshower.edit.ResizeControl
import org.ayasequart.sunshower.gif.GifSaver
import org.ayasequart.sunshower.ui.BusySpinner
import org.ayasequart.sunshower.ui.StatusMessage
import org.ayasequart.sunshower.ui.setupScreenHeader
import org.ayasequart.sunshower.util.displayName
import org.ayasequart.sunshower.util.fileSize
import org.ayasequart.sunshower.util.formatBytes
import org.ayasequart.sunshower.util.sanitizedFileName
import org.ayasequart.sunshower.util.uriBaseName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

class KurobaActivity : ComponentActivity() {

    private lateinit var statusText: TextView
    private lateinit var fileInfoText: TextView
    private lateinit var extLabel: TextView
    private lateinit var pickButton: Button
    private lateinit var applyButton: Button
    private lateinit var fileNameInput: EditText
    private lateinit var checksumSwitch: CheckBox
    private lateinit var exifSwitch: CheckBox
    private lateinit var metadataSwitch: CheckBox
    private lateinit var reencodeGroup: RadioGroup
    private lateinit var qualityRow: View
    private lateinit var qualityValue: TextView
    private lateinit var qualityBar: SeekBar
    private lateinit var resize: ResizeControl
    private var pickedUri: Uri? = null
    private var pickedWidth = 0
    private var pickedHeight = 0
    private var pickedRotation = 0f
    private var currentFormat: Bitmap.CompressFormat? = null
    private lateinit var savedMessage: StatusMessage
    private val busySpinner = BusySpinner(this)

    private val pickMedia = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) lifecycleScope.launch {
            savedMessage.clear()
            pickButton.isEnabled = false
            applyButton.isEnabled = false
            pickedUri = null
            pickedWidth = 0
            pickedHeight = 0
            currentFormat = null
            updateResize()
            fileInfoText.setText(R.string.loading)
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                val (name, format, sizeBytes) = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val format = contentResolver.openInputStream(uri)?.use { ImageReencoder.getImageFormat(it) }
                    Triple(uriBaseName(uri.displayName(this@KurobaActivity)), format, uri.fileSize(this@KurobaActivity))
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    fileInfoText.setText(R.string.load_failed)
                    return@launch
                }
                pickedRotation = withContext(Dispatchers.IO) {
                    ImageReencoder.exifRotationDegrees(contentResolver, uri)
                }
                pickedUri = uri
                pickedWidth = bounds.outWidth
                pickedHeight = bounds.outHeight
                currentFormat = format
                name?.let { fileNameInput.setText(it) }
                val size = if (sizeBytes > 0) ", ${formatBytes(sizeBytes)}" else ""
                fileInfoText.text = getString(R.string.file_info, "${pickedWidth}×$pickedHeight$size")
                updateResize()
                applyButton.isEnabled = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fileInfoText.setText(R.string.load_failed)
            } finally {
                pickButton.isEnabled = true
                updateExtLabel()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_kuroba)
        setupScreenHeader()
        val options = KurobaOptionsStore.load(this)

        statusText = findViewById(R.id.kuroba_status)
        fileInfoText = findViewById(R.id.kuroba_file_info)
        extLabel = findViewById(R.id.kuroba_ext_label)
        pickButton = findViewById(R.id.kuroba_pick_button)
        applyButton = findViewById(R.id.kuroba_apply_button)
        fileNameInput = findViewById(R.id.kuroba_file_name_input)
        savedMessage = StatusMessage(lifecycleScope, statusText)
        checksumSwitch = findViewById(R.id.change_checksum_switch)
        exifSwitch = findViewById(R.id.fix_exif_switch)
        metadataSwitch = findViewById(R.id.remove_metadata_switch)
        reencodeGroup = findViewById(R.id.reencode_group)
        qualityRow = findViewById(R.id.quality_row)
        qualityValue = findViewById(R.id.quality_value)
        qualityBar = findViewById(R.id.quality_bar)
        resize = ResizeControl(findViewById(R.id.reduce_row), options.reducePercent)

        fileNameInput.setText(options.fileName)
        checksumSwitch.isChecked = options.changeChecksum
        exifSwitch.isChecked = options.fixExif
        metadataSwitch.isChecked = options.removeMetadata
        reencodeGroup.check(
            when (options.reencodeType) {
                KurobaOptions.AS_JPEG -> R.id.reencode_as_jpeg
                KurobaOptions.AS_PNG -> R.id.reencode_as_png
                else -> R.id.reencode_as_is
            }
        )

        qualityBar.progress = options.jpegQuality - 1
        qualityValue.text = getString(R.string.quality_value, qualityBar.progress + 1)
        qualityBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                qualityValue.text = getString(R.string.quality_value, progress + 1)
            }

            override fun onStartTrackingTouch(bar: SeekBar) {}

            override fun onStopTrackingTouch(bar: SeekBar) {}
        })

        exifSwitch.setOnCheckedChangeListener { _, _ -> updateResize() }
        reencodeGroup.setOnCheckedChangeListener { _, _ -> updateOptionVisibility() }
        updateOptionVisibility()

        findViewById<Button>(R.id.kuroba_set_unix_button).setOnClickListener {
            fileNameInput.setText((System.currentTimeMillis() / 1000L).toString())
        }

        pickButton.setOnClickListener { pickMedia.launch("image/*") }
        applyButton.setOnClickListener {
            val uri = pickedUri ?: return@setOnClickListener
            val options = optionsFromUi()
            val rotation = if (options.fixExif) pickedRotation else 0f
            lifecycleScope.launch(Dispatchers.IO) { applyToPickedFile(uri, options, rotation) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::fileNameInput.isInitialized) {
            KurobaOptionsStore.save(this, optionsFromUi())
        }
    }

    private fun updateOptionVisibility() {
        val type = reencodeType()
        qualityRow.visibility = if (type == KurobaOptions.AS_JPEG) View.VISIBLE else View.GONE
        resize.container.visibility = if (type == KurobaOptions.AS_IS) View.GONE else View.VISIBLE
        updateExtLabel()
    }

    private fun updateExtLabel() {
        extLabel.text = when (reencodeType()) {
            KurobaOptions.AS_JPEG -> ".jpg"
            KurobaOptions.AS_PNG -> ".png"
            else -> when (currentFormat) {
                Bitmap.CompressFormat.JPEG -> ".jpg"
                Bitmap.CompressFormat.WEBP -> ".webp"
                else -> ".png"
            }
        }
    }

    private fun reencodeType(): Int = when (reencodeGroup.checkedRadioButtonId) {
        R.id.reencode_as_jpeg -> KurobaOptions.AS_JPEG
        R.id.reencode_as_png -> KurobaOptions.AS_PNG
        else -> KurobaOptions.AS_IS
    }

    private fun optionsFromUi(): KurobaOptions {
        return KurobaOptions(
            fileName = fileNameInput.text.toString()
                .sanitizedFileName(KurobaOptions.DEFAULT_FILE_NAME),
            changeChecksum = checksumSwitch.isChecked,
            fixExif = exifSwitch.isChecked,
            removeMetadata = metadataSwitch.isChecked,
            reencodeType = reencodeType(),
            jpegQuality = qualityBar.progress + 1,
            reducePercent = resize.percent
        )
    }

    private fun updateResize() {
        resize.setSource(pickedWidth, pickedHeight, if (exifSwitch.isChecked) pickedRotation else 0f)
    }

    private suspend fun applyToPickedFile(uri: Uri, raw: KurobaOptions, rotate: Float) {
        KurobaOptionsStore.save(this, raw)
        val opts = if (raw.reencodeType == KurobaOptions.AS_IS) {
            raw.copy(jpegQuality = 100, reducePercent = 0)
        } else {
            raw
        }
        withContext(Dispatchers.Main) {
            setBusy(true)
            savedMessage.cancel()
            statusText.text = getString(R.string.processing)
        }
        try {
            val resolver = contentResolver
            val sourceFormat = resolver.openInputStream(uri)?.use {
                ImageReencoder.getImageFormat(it)
            }
            val decodeOptions = BitmapFactory.Options().apply { inMutable = true }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOptions)
            } ?: throw IOException("could not decode file")
            val out = ImageReencoder.reencode(decoded, opts, rotate)

            val format = when (opts.reencodeType) {
                KurobaOptions.AS_JPEG -> Bitmap.CompressFormat.JPEG
                KurobaOptions.AS_PNG -> Bitmap.CompressFormat.PNG
                else -> sourceFormat ?: Bitmap.CompressFormat.PNG
            }
            val isJpeg = format == Bitmap.CompressFormat.JPEG
            val ext = if (isJpeg) "jpg" else "png"
            val mime = if (isJpeg) "image/jpeg" else "image/png"
            val quality = if (isJpeg) opts.jpegQuality else 100
            val bytes = ByteArrayOutputStream().also {
                out.compress(format, quality, it)
            }.toByteArray()

            val base = opts.fileName
            GifSaver.saveBytes(this, bytes, "$base.$ext", mime)
            withContext(Dispatchers.Main) { onSaved() }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                savedMessage.cancel()
                val reason = e.message ?: e.javaClass.simpleName
                statusText.text = getString(R.string.save_failed_reason, reason)
            }
        } finally {
            withContext(Dispatchers.Main) { setBusy(false) }
        }
    }

    private fun setBusy(busy: Boolean) {
        pickButton.isEnabled = !busy
        applyButton.isEnabled = !busy && pickedUri != null
        if (busy) busySpinner.show() else busySpinner.hide()
    }

    private fun onSaved() {
        savedMessage.show(getString(R.string.saved))
    }

}
