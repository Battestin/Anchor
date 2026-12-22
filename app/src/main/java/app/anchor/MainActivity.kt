package app.anchor

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var cfg: SharedPreferences
    private lateinit var serviceStatus: TextView
    private lateinit var awakeSwitch: Switch
    private lateinit var volumeSwitch: Switch
    private lateinit var tripleSwitch: Switch
    private lateinit var appsCount: TextView
    private val styleChecks = LinkedHashMap<Int, TextView>()
    private var binding = false

    // Keeps the switches right when the floating button or notification changes a setting.
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refreshUi() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config.prefs(this)

        val label = getColor(R.color.label)
        val secondary = getColor(R.color.secondary)
        val accent = getColor(R.color.accent)
        val side = Ui.dp(this, 16)
        val (scroll, col) = Ui.scrollPage(this)

        // Title
        col.addView(Ui.text(this, "Anchor", 34f, label, true).apply {
            setPadding(side, Ui.dp(this@MainActivity, 12), side, 0)
        })
        col.addView(Ui.text(this, "Orientation, screen and touch, in your hands.", 15f, secondary).apply {
            setPadding(side, Ui.dp(this@MainActivity, 4), side, Ui.dp(this@MainActivity, 12))
        })

        // Service status
        serviceStatus = Ui.text(this, "", 17f, secondary)
        col.addView(
            Ui.card(
                this,
                listOf(
                    Ui.row(
                        this, "Accessibility service", "Required for every feature", serviceStatus,
                        icon = R.drawable.ic_anchor, iconTint = accent
                    ) {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                )
            )
        )
        col.addView(
            Ui.footer(
                this,
                "Turn on Anchor under Installed apps. If it is greyed out, open Anchor's App info, " +
                    "tap the ⋮ menu and choose Allow restricted settings."
            )
        )

        // Quick controls
        col.addView(Ui.header(this, "Quick controls"))
        awakeSwitch = makeSwitch { Config.setAwake(cfg, it) }
        val lockLabel = Ui.text(this, "Lock", 17f, accent, true)
        col.addView(
            Ui.card(
                this,
                listOf(
                    Ui.row(
                        this, "Keep screen on", "On: never sleeps. Off: follows your system timeout", awakeSwitch,
                        icon = R.drawable.ic_sun, iconTint = accent
                    ) { awakeSwitch.toggle() },
                    Ui.row(
                        this, "Lock touch", "Ignore all touches, e.g. to draw over the screen", lockLabel,
                        icon = R.drawable.ic_lock, iconTint = accent
                    ) { lockNow() }
                )
            )
        )

        // Quick access style
        col.addView(Ui.header(this, "Quick access"))
        val styles = listOf(
            Triple("Floating button", "A small draggable button over any app", Config.FLOATING),
            Triple("Notification", "Shortcuts in the notification shade", Config.NOTIFICATION),
            Triple("Both", "Floating button and notification", Config.BOTH),
            Triple("Off", "Use only this app", Config.STYLE_OFF)
        )
        val styleRows = styles.map { (title, sub, value) ->
            val check = Ui.text(this, "✓", 20f, accent, true)
            styleChecks[value] = check
            Ui.row(this, title, sub, check) { chooseStyle(value) }
        }
        col.addView(Ui.card(this, styleRows))

        // Touch lock options
        col.addView(Ui.header(this, "Unlock touch with"))
        volumeSwitch = makeSwitch { on ->
            if (!on && !Config.unlockTriple(cfg)) warnUnlock() else Config.setUnlockVolume(cfg, on)
            refreshUi()
        }
        tripleSwitch = makeSwitch { on ->
            if (!on && !Config.unlockVolume(cfg)) warnUnlock() else Config.setUnlockTriple(cfg, on)
            refreshUi()
        }
        col.addView(
            Ui.card(
                this,
                listOf(
                    Ui.row(this, "Volume buttons", "Press Volume Up or Down", volumeSwitch) { volumeSwitch.toggle() },
                    Ui.row(this, "Triple tap", "Three quick taps anywhere", tripleSwitch) { tripleSwitch.toggle() }
                )
            )
        )
        col.addView(Ui.footer(this, "At least one unlock method always stays on, and touch lock releases itself if the screen turns off."))

        // Orientation
        col.addView(Ui.header(this, "Orientation"))
        appsCount = Ui.text(this, "", 17f, secondary)
        col.addView(
            Ui.card(
                this,
                listOf(
                    Ui.row(
                        this, "Orientation per app", "Always landscape or portrait for chosen apps", appsCount
                    ) { startActivity(Intent(this, AppsActivity::class.java)) }
                )
            )
        )
        col.addView(
            Ui.footer(
                this,
                "Anchor only reads the name of the app in front. It has no internet access, " +
                    "so nothing ever leaves your device."
            )
        )

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        cfg.registerOnSharedPreferenceChangeListener(prefListener)
        refreshUi()
    }

    override fun onPause() {
        cfg.unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        AnchorService.instance?.refresh()
    }

    private fun makeSwitch(onChange: (Boolean) -> Unit): Switch {
        val sw = Switch(this)
        Ui.styleSwitch(sw, getColor(R.color.accent))
        sw.setOnCheckedChangeListener { _, checked -> if (!binding) onChange(checked) }
        return sw
    }

    private fun warnUnlock() {
        Toast.makeText(this, "Keep at least one unlock method on.", Toast.LENGTH_SHORT).show()
    }

    private fun lockNow() {
        val s = AnchorService.instance
        if (s == null) {
            Toast.makeText(this, "Turn on the Anchor accessibility service first.", Toast.LENGTH_LONG).show()
        } else {
            s.lockTouch()
        }
    }

    private fun chooseStyle(value: Int) {
        Config.setStyle(cfg, value)
        val wantsNotification = value == Config.NOTIFICATION || value == Config.BOTH
        if (wantsNotification && android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        refreshUi()
    }

    private fun refreshUi() {
        binding = true
        val on = serviceEnabled()
        serviceStatus.text = if (on) "On" else "Off"
        serviceStatus.setTextColor(Color.parseColor(if (on) "#34C759" else "#FF3B30"))

        awakeSwitch.isChecked = Config.awake(cfg)
        volumeSwitch.isChecked = Config.unlockVolume(cfg)
        tripleSwitch.isChecked = Config.unlockTriple(cfg)

        val style = Config.style(cfg)
        for ((value, check) in styleChecks) {
            check.visibility = if (value == style) View.VISIBLE else View.INVISIBLE
        }

        val n = getSharedPreferences(Prefs.NAME, MODE_PRIVATE).all.size
        appsCount.text = if (n == 0) "None  ›" else "$n  ›"
        binding = false
    }

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(this, AnchorService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}
