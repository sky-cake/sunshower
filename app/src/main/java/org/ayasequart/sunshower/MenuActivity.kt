package org.ayasequart.sunshower

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import org.ayasequart.sunshower.audio.AudioActivity
import org.ayasequart.sunshower.edit.EditorActivity
import org.ayasequart.sunshower.kuroba.KurobaActivity
import org.ayasequart.sunshower.ui.applySystemBarInsets
import org.ayasequart.sunshower.video.VideoActivity

class MenuActivity : ComponentActivity() {

    private val pickMedia =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                startActivity(
                    Intent(this, EditorActivity::class.java)
                        .putExtra(EditorActivity.EXTRA_URI, uri.toString())
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_menu)
        bindItem(R.id.take_gif_button, R.string.gif_camera, R.string.camera_description,
            R.drawable.ic_camera, R.color.accent) {
            startActivity(Intent(this, MainActivity::class.java))
        }
        bindItem(R.id.edit_menu_button, R.string.menu_image, R.string.image_summary,
            R.drawable.ic_image, R.color.accent) {
            pickMedia.launch(arrayOf("image/*"))
        }
        bindItem(R.id.video_menu_button, R.string.menu_video, R.string.video_summary,
            R.drawable.ic_video, R.color.lilac) {
            startActivity(Intent(this, VideoActivity::class.java))
        }
        bindItem(R.id.audio_menu_button, R.string.menu_audio, R.string.audio_summary,
            R.drawable.ic_audio, R.color.mint) {
            startActivity(Intent(this, AudioActivity::class.java))
        }
        bindItem(R.id.kuroba_menu_button, R.string.kuroba, R.string.kuroba_summary,
            R.drawable.ic_adjust, R.color.sunlight) {
            startActivity(Intent(this, KurobaActivity::class.java))
        }
        findViewById<View>(R.id.about_button).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        findViewById<View>(android.R.id.content).applySystemBarInsets()
    }

    private fun bindItem(id: Int, title: Int, summary: Int, icon: Int, tint: Int, open: () -> Unit) {
        val row = findViewById<View>(id)
        row.clipToOutline = true
        row.findViewById<TextView>(R.id.menu_title).setText(title)
        row.findViewById<TextView>(R.id.menu_summary).setText(summary)
        row.findViewById<ImageView>(R.id.menu_icon).apply {
            setImageResource(icon)
            backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(getColor(tint), 32))
        }
        row.contentDescription = "${getString(title)}. ${getString(summary)}"
        row.setOnClickListener { open() }
    }
}
