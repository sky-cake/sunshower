package org.ayasequart.sunshower.ui

import android.view.View
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.ayasequart.sunshower.R

fun ComponentActivity.setupScreenHeader() {
    findViewById<View>(android.R.id.content).applySystemBarInsets()
    findViewById<TextView>(R.id.screen_title).text = title
    findViewById<View>(R.id.back_button).setOnClickListener {
        onBackPressedDispatcher.onBackPressed()
    }
}

fun View.applySystemBarInsets(extraTopPx: Int = 0, extraBottomPx: Int = 0) {
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        view.setPadding(
            bars.left,
            bars.top + extraTopPx,
            bars.right,
            bars.bottom + extraBottomPx
        )
        WindowInsetsCompat.CONSUMED
    }
}
