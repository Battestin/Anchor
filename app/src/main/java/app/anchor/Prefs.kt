package app.anchor

import android.content.SharedPreferences

/** Per-app orientation choices: package name -> mode. Missing key means "automatic". */
object Prefs {
    const val NAME = "orientation"

    // Values match the order of the options in the selection dialog.
    const val AUTO = 0
    const val LANDSCAPE = 1
    const val PORTRAIT = 2

    fun get(p: SharedPreferences, pkg: String): Int = p.getInt(pkg, AUTO)

    fun set(p: SharedPreferences, pkg: String, mode: Int) {
        p.edit().apply {
            if (mode == AUTO) remove(pkg) else putInt(pkg, mode)
        }.apply()
    }
}
