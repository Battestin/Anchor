package app.anchor

import android.accessibilityservice.AccessibilityService
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import kotlin.math.hypot
import kotlin.math.max

/**
 * The engine behind Anchor. It does four things, all through invisible
 * accessibility-overlay windows (no special permission needed):
 *
 *  1. Per-app orientation: when a configured app is in front, an overlay asks
 *     the system for landscape/portrait. For any other app the overlay is
 *     removed and the system follows auto-rotate as usual.
 *  2. Keep screen on: a 1px overlay with FLAG_KEEP_SCREEN_ON.
 *  3. Touch lock: a full-screen overlay that swallows every touch. It is
 *     released with the volume keys, a triple tap, or the notification.
 *  4. Quick access: a draggable floating button and/or an ongoing notification.
 */
class AnchorService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AnchorService? = null

        const val ACTION_TOGGLE_AWAKE = "app.anchor.TOGGLE_AWAKE"
        const val ACTION_LOCK = "app.anchor.LOCK"
        private const val CHANNEL_ID = "controls"
        private const val NOTIFICATION_ID = 1
        private const val PANEL_WIDTH_DP = 270
        private const val BUBBLE_SIZE_DP = 50
    }

    private lateinit var wm: WindowManager
    private lateinit var cfg: SharedPreferences
    private lateinit var orientationPrefs: SharedPreferences
    private val main = Handler(Looper.getMainLooper())

    // Orientation
    private var orientationOverlay: View? = null
    private var orientationCurrent = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    // Keep awake
    private var awakeOverlay: View? = null

    // Touch lock
    private var lockOverlay: View? = null
    private var swallowKeyUp = false
    private val taps = ArrayList<Long>()
    private var tapDownTime = 0L
    private var tapDownX = 0f
    private var tapDownY = 0f
    private var tapMulti = false
    private var screenOffReceiver: BroadcastReceiver? = null

    // Floating button + panel
    private var bubbleRoot: FrameLayout? = null
    private var bubbleIcon: View? = null
    private var panel: View? = null
    private var panelSwitch: Switch? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelOpen = false
    private var savedX = 0
    private var savedY = 0

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
    private val evaluateRunnable = Runnable { evaluateOrientation() }

    // ---------------------------------------------------------------- lifecycle

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        cfg = Config.prefs(this)
        orientationPrefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        // Keep-awake never survives a restart or reboot: the tablet starts out
        // following the system settings and only changes when you ask.
        Config.setAwake(cfg, false)
        cfg.registerOnSharedPreferenceChangeListener(prefListener)
        createChannel()
        refresh()
        evaluateOrientation()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        main.removeCallbacksAndMessages(null)
        unregisterScreenOff()
        if (!::wm.isInitialized) return
        cfg.unregisterOnSharedPreferenceChangeListener(prefListener)
        detach(orientationOverlay); orientationOverlay = null
        orientationCurrent = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        detach(awakeOverlay); awakeOverlay = null
        detach(lockOverlay); lockOverlay = null
        detach(bubbleRoot); bubbleRoot = null
        bubbleIcon = null; panel = null; panelSwitch = null; bubbleParams = null; panelOpen = false
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        if (instance === this) instance = null
    }

    private fun detach(v: View?) {
        if (v != null) runCatching { wm.removeView(v) }
    }

    private fun screen(): Rect = wm.currentWindowMetrics.bounds

    /** Re-syncs every overlay and the notification with the current settings. */
    fun refresh() {
        syncAwake()
        syncBubble()
        syncNotification()
    }

    // ---------------------------------------------------------------- orientation

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {}
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                val mask = AccessibilityEvent.WINDOWS_CHANGE_ADDED or
                    AccessibilityEvent.WINDOWS_CHANGE_REMOVED or
                    AccessibilityEvent.WINDOWS_CHANGE_ACTIVE or
                    AccessibilityEvent.WINDOWS_CHANGE_FOCUSED
                if ((event.windowChanges and mask) == 0) return
            }
            else -> return
        }
        main.removeCallbacks(evaluateRunnable)
        main.postDelayed(evaluateRunnable, 80)
    }

    private fun foregroundPackage(): String? {
        val all = windows ?: return null
        val apps = all.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        // Prefer the active/focused app window (matters in split screen).
        val top = apps.firstOrNull { it.isActive || it.isFocused } ?: apps.firstOrNull()
        return top?.root?.packageName?.toString()
    }

    private fun evaluateOrientation() {
        val pkg = foregroundPackage() ?: return
        val target = when (Prefs.get(orientationPrefs, pkg)) {
            Prefs.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            Prefs.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        applyOrientation(target)
    }

    private fun applyOrientation(orientation: Int) {
        if (orientation == orientationCurrent) return
        orientationCurrent = orientation

        if (orientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            detach(orientationOverlay)
            orientationOverlay = null
            return
        }

        val lp = WindowManager.LayoutParams(
            0, 0,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.screenOrientation = orientation

        val existing = orientationOverlay
        if (existing == null) {
            val v = View(this)
            wm.addView(v, lp)
            orientationOverlay = v
        } else {
            wm.updateViewLayout(existing, lp)
        }
    }

    // ---------------------------------------------------------------- keep awake

    private fun syncAwake() {
        val want = Config.awake(cfg)
        if (want && awakeOverlay == null) {
            val v = View(this)
            val lp = WindowManager.LayoutParams(
                1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            wm.addView(v, lp)
            awakeOverlay = v
        } else if (!want && awakeOverlay != null) {
            detach(awakeOverlay)
            awakeOverlay = null
        }
    }

    // ---------------------------------------------------------------- touch lock

    fun lockTouch() {
        if (lockOverlay != null) return
        if (panelOpen) closePanel()

        val themed = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        val root = FrameLayout(themed)
        val hint = Ui.text(themed, hintText(), 15f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = Ui.rounded(Color.argb(200, 20, 20, 22), Ui.dp(this@AnchorService, 18).toFloat())
            setPadding(
                Ui.dp(this@AnchorService, 22), Ui.dp(this@AnchorService, 14),
                Ui.dp(this@AnchorService, 22), Ui.dp(this@AnchorService, 14)
            )
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = Ui.dp(this@AnchorService, 72) }
        )
        hint.animate().alpha(0f).setStartDelay(3000).setDuration(500).start()

        root.setOnTouchListener { _, e ->
            handleLockTouch(e)
            true
        }

        // Touch lock only blocks touches. It never changes the screen timeout.
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        )
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        // By default Android lays windows out above the navigation bar, which would leave
        // Back, Home and Recents tappable by a resting palm. Cover the bars as well.
        lp.fitInsetsTypes = 0

        taps.clear()
        wm.addView(root, lp)
        lockOverlay = root
        registerScreenOff()
        syncBubble()
        syncNotification()
    }

    fun unlockTouch() {
        unregisterScreenOff()
        val v = lockOverlay ?: return
        detach(v)
        lockOverlay = null
        refresh()
    }

    // Never leave the user locked out: if the screen turns off (power button or
    // timeout), touch lock is released so the lock screen and PIN entry always work.
    private fun registerScreenOff() {
        if (screenOffReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                unlockTouch()
            }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(r, filter)
        }
        screenOffReceiver = r
    }

    private fun unregisterScreenOff() {
        screenOffReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenOffReceiver = null
    }

    private fun hintText(): String {
        val v = Config.unlockVolume(cfg)
        val t = Config.unlockTriple(cfg)
        val how = when {
            v && t -> "Press a volume button or triple-tap to unlock"
            v -> "Press a volume button to unlock"
            t -> "Triple-tap the screen to unlock"
            else -> "Turn the screen off and on to unlock"
        }
        return "Touch locked\n$how"
    }

    /** Three quick, short, single-finger taps unlock. Palms and strokes are ignored. */
    private fun handleLockTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tapDownTime = e.eventTime
                tapDownX = e.x
                tapDownY = e.y
                tapMulti = false
            }
            MotionEvent.ACTION_POINTER_DOWN -> tapMulti = true
            MotionEvent.ACTION_UP -> {
                val quick = e.eventTime - tapDownTime < 300 &&
                    hypot(e.x - tapDownX, e.y - tapDownY) < Ui.dp(this, 32)
                if (quick && !tapMulti && Config.unlockTriple(cfg)) {
                    taps.add(e.eventTime)
                    while (taps.size > 3) taps.removeAt(0)
                    if (taps.size == 3 && taps[2] - taps[0] < 1200) {
                        taps.clear()
                        main.post { unlockTouch() }
                    }
                } else {
                    taps.clear()
                }
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        // Swallow the rest of the press that unlocked us (repeats while held, then
        // the key-up), so unlocking never changes the volume.
        if (swallowKeyUp) {
            if (event.action == KeyEvent.ACTION_UP) {
                swallowKeyUp = false
                return true
            }
            if (event.repeatCount > 0) return true
        }
        if (lockOverlay == null || !Config.unlockVolume(cfg)) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            swallowKeyUp = true
            main.post { unlockTouch() }
        }
        return true
    }

    // ---------------------------------------------------------------- floating button

    private fun syncBubble() {
        val style = Config.style(cfg)
        val show = (style == Config.FLOATING || style == Config.BOTH) && lockOverlay == null
        if (show) {
            if (bubbleRoot == null) createBubble()
            panelSwitch?.isChecked = Config.awake(cfg)
        } else if (bubbleRoot != null) {
            detach(bubbleRoot)
            bubbleRoot = null
            bubbleIcon = null
            panel = null
            panelSwitch = null
            bubbleParams = null
            panelOpen = false
        }
    }

    private fun createBubble() {
        val themed = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        val size = Ui.dp(this, BUBBLE_SIZE_DP)
        val bounds = screen()
        val accent = Color.parseColor("#0A84FF")

        val icon = ImageView(themed).apply {
            setImageResource(R.drawable.ic_anchor)
            setColorFilter(Color.WHITE)
            val p = Ui.dp(this@AnchorService, 12)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E61C1C1E"))
                setStroke(Ui.dp(this@AnchorService, 1), Color.argb(70, 255, 255, 255))
            }
            alpha = 0.92f
        }
        val panelView = buildPanel(themed, accent)
        panelView.visibility = View.GONE

        val root = FrameLayout(themed)
        root.addView(icon, FrameLayout.LayoutParams(size, size))
        root.addView(
            panelView,
            FrameLayout.LayoutParams(Ui.dp(this, PANEL_WIDTH_DP), ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = cfg.getInt(Config.BX, bounds.width() - size)
        lp.y = cfg.getInt(Config.BY, bounds.height() / 3)

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop

        icon.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > slop) moved = true
                    if (moved) {
                        val b = screen()
                        lp.x = (startX + dx).toInt().coerceIn(0, max(0, b.width() - size))
                        lp.y = (startY + dy).toInt().coerceIn(0, max(0, b.height() - size))
                        runCatching { wm.updateViewLayout(root, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) snapToEdge(size) else openPanel()
            }
            true
        }

        // A tap outside the open panel closes it.
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE && panelOpen) closePanel()
            false
        }

        bubbleRoot = root
        bubbleIcon = icon
        panel = panelView
        bubbleParams = lp
        wm.addView(root, lp)
    }

    private fun buildPanel(ctx: Context, accent: Int): LinearLayout {
        val white = Color.WHITE
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(Color.parseColor("#F21C1C1E"), Ui.dp(ctx, 22).toFloat())
            setPadding(Ui.dp(ctx, 6), Ui.dp(ctx, 6), Ui.dp(ctx, 6), Ui.dp(ctx, 6))
        }

        fun row(iconRes: Int, title: String, trailing: View, onClick: () -> Unit): View {
            val r = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Ui.dp(ctx, 54)
                setPadding(Ui.dp(ctx, 12), 0, Ui.dp(ctx, 12), 0)
                setOnClickListener { onClick() }
            }
            val iv = ImageView(ctx).apply {
                setImageResource(iconRes)
                setColorFilter(white)
            }
            r.addView(
                iv,
                LinearLayout.LayoutParams(Ui.dp(ctx, 24), Ui.dp(ctx, 24)).apply { marginEnd = Ui.dp(ctx, 12) }
            )
            r.addView(
                Ui.text(ctx, title, 16f, white),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            r.addView(trailing)
            return r
        }

        val sw = Switch(ctx)
        Ui.styleSwitch(sw, accent)
        sw.isChecked = Config.awake(cfg)
        sw.setOnCheckedChangeListener { _, checked -> Config.setAwake(cfg, checked) }
        panelSwitch = sw
        box.addView(row(R.drawable.ic_sun, "Keep screen on", sw) { sw.toggle() })

        val lockLabel = Ui.text(ctx, "Lock", 16f, accent, true)
        box.addView(
            row(R.drawable.ic_lock, "Lock touch", lockLabel) {
                closePanel()
                main.postDelayed({ lockTouch() }, 220)
            }
        )
        return box
    }

    private fun openPanel() {
        val root = bubbleRoot ?: return
        val lp = bubbleParams ?: return
        val p = panel ?: return
        if (panelOpen) return
        panelOpen = true
        savedX = lp.x
        savedY = lp.y
        val b = screen()
        val pw = Ui.dp(this, PANEL_WIDTH_DP)
        p.measure(
            View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        lp.x = lp.x.coerceIn(0, max(0, b.width() - pw))
        lp.y = lp.y.coerceIn(0, max(0, b.height() - p.measuredHeight))
        bubbleIcon?.visibility = View.GONE
        p.visibility = View.VISIBLE
        runCatching { wm.updateViewLayout(root, lp) }
    }

    private fun closePanel() {
        val root = bubbleRoot ?: return
        val lp = bubbleParams ?: return
        val p = panel ?: return
        if (!panelOpen) return
        panelOpen = false
        lp.x = savedX
        lp.y = savedY
        p.visibility = View.GONE
        bubbleIcon?.visibility = View.VISIBLE
        runCatching { wm.updateViewLayout(root, lp) }
    }

    private fun snapToEdge(size: Int) {
        val root = bubbleRoot ?: return
        val lp = bubbleParams ?: return
        val b = screen()
        val target = if (lp.x + size / 2 < b.width() / 2) 0 else b.width() - size
        ValueAnimator.ofInt(lp.x, target).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                lp.x = it.animatedValue as Int
                runCatching { wm.updateViewLayout(root, lp) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    cfg.edit().putInt(Config.BX, lp.x).putInt(Config.BY, lp.y).apply()
                }
            })
            start()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val root = bubbleRoot ?: return
        val lp = bubbleParams ?: return
        val b = screen()
        val size = Ui.dp(this, BUBBLE_SIZE_DP)
        if (panelOpen) {
            val pw = Ui.dp(this, PANEL_WIDTH_DP)
            lp.x = lp.x.coerceIn(0, max(0, b.width() - pw))
            lp.y = lp.y.coerceIn(0, max(0, b.height() - size))
            runCatching { wm.updateViewLayout(root, lp) }
        } else {
            lp.y = lp.y.coerceIn(0, max(0, b.height() - size))
            snapToEdge(size)
        }
    }

    // ---------------------------------------------------------------- notification

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL_ID, "Quick controls", NotificationManager.IMPORTANCE_LOW)
        ch.description = "Keep-awake and touch-lock shortcuts"
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun broadcast(action: String): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            action.hashCode(),
            Intent(this, ActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun syncNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        val style = Config.style(cfg)
        if (style != Config.NOTIFICATION && style != Config.BOTH) {
            nm.cancel(NOTIFICATION_ID)
            return
        }
        val awake = Config.awake(cfg)
        val locked = lockOverlay != null
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val text = when {
            locked -> "Touch is locked"
            awake -> "Screen is staying on"
            else -> "Quick controls"
        }
        val awakeAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_sun),
            if (awake) "Allow sleep" else "Keep awake",
            broadcast(ACTION_TOGGLE_AWAKE)
        ).build()
        val lockAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_lock),
            "Lock touch",
            broadcast(ACTION_LOCK)
        ).build()

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_anchor)
            .setContentTitle("Anchor")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        // While touch is locked there are no actions: touch is off, so they could not be used.
        if (!locked) builder.addAction(awakeAction).addAction(lockAction)
        nm.notify(NOTIFICATION_ID, builder.build())
    }
}
