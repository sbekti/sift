package com.bekti.sift

import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bekti.sift.ui.SiftApp
import com.bekti.sift.ui.theme.SiftTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SiftTheme { SiftApp() }
        }
    }

    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += shortcuts(
            R.string.shortcuts_folder,
            R.string.shortcut_open to KeyEvent.KEYCODE_SPACE,
            R.string.shortcut_parent to KeyEvent.KEYCODE_DEL,
            R.string.shortcut_larger to KeyEvent.KEYCODE_PLUS,
            R.string.shortcut_smaller to KeyEvent.KEYCODE_MINUS
        )
        data += shortcuts(
            R.string.shortcuts_viewer,
            R.string.shortcut_previous to KeyEvent.KEYCODE_DPAD_LEFT,
            R.string.shortcut_next to KeyEvent.KEYCODE_DPAD_RIGHT,
            R.string.close to KeyEvent.KEYCODE_ESCAPE,
            R.string.shortcut_zoom_in to KeyEvent.KEYCODE_PLUS,
            R.string.shortcut_zoom_out to KeyEvent.KEYCODE_MINUS,
            R.string.shortcut_fit to KeyEvent.KEYCODE_0,
            R.string.shortcut_bars to KeyEvent.KEYCODE_F,
            R.string.shortcut_play to KeyEvent.KEYCODE_K,
            R.string.shortcut_slideshow to KeyEvent.KEYCODE_S
        )
    }

    private fun shortcuts(title: Int, vararg keys: Pair<Int, Int>) = KeyboardShortcutGroup(
        getString(title),
        keys.map { (label, key) -> KeyboardShortcutInfo(getString(label), key, 0) }
    )
}
