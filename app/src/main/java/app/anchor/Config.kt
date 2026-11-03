package app.anchor

import android.content.Context
import android.content.SharedPreferences

/** App-wide settings. The service listens to this file and reacts to every change. */
object Config {
    const val NAME = "settings"

    const val STYLE = "style"
    const val AWAKE = "awake"
    const val UNLOCK_VOLUME = "unlock_volume"
    const val UNLOCK_TRIPLE = "unlock_triple"
    const val BX = "bubble_x"
    const val BY = "bubble_y"

    const val STYLE_OFF = 0
    const val FLOATING = 1
    const val NOTIFICATION = 2
    const val BOTH = 3

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun style(p: SharedPreferences) = p.getInt(STYLE, FLOATING)
    fun setStyle(p: SharedPreferences, v: Int) = p.edit().putInt(STYLE, v).apply()

    fun awake(p: SharedPreferences) = p.getBoolean(AWAKE, false)
    fun setAwake(p: SharedPreferences, v: Boolean) = p.edit().putBoolean(AWAKE, v).apply()
    fun toggleAwake(p: SharedPreferences) = setAwake(p, !awake(p))

    fun unlockVolume(p: SharedPreferences) = p.getBoolean(UNLOCK_VOLUME, true)
    fun setUnlockVolume(p: SharedPreferences, v: Boolean) = p.edit().putBoolean(UNLOCK_VOLUME, v).apply()

    fun unlockTriple(p: SharedPreferences) = p.getBoolean(UNLOCK_TRIPLE, true)
    fun setUnlockTriple(p: SharedPreferences, v: Boolean) = p.edit().putBoolean(UNLOCK_TRIPLE, v).apply()
}
