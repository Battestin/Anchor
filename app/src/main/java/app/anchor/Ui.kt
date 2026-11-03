package app.anchor

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** Small view-building helpers that give the app its grouped, iOS-style look. */
object Ui {

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(color: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
        }

    fun text(ctx: Context, s: CharSequence, sp: Float, color: Int, medium: Boolean = false): TextView =
        TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            setTextColor(color)
            typeface = Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        }

    fun styleSwitch(sw: Switch, accent: Int) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.trackTintList = ColorStateList(states, intArrayOf(accent, Color.argb(110, 128, 128, 128)))
        sw.thumbTintList = ColorStateList.valueOf(Color.WHITE)
    }

    fun header(ctx: Context, s: String): TextView =
        text(ctx, s.uppercase(), 13f, ctx.getColor(R.color.secondary)).apply {
            setPadding(dp(ctx, 16), dp(ctx, 24), dp(ctx, 16), dp(ctx, 6))
        }

    fun footer(ctx: Context, s: String): TextView =
        text(ctx, s, 13f, ctx.getColor(R.color.secondary)).apply {
            setPadding(dp(ctx, 16), dp(ctx, 6), dp(ctx, 16), 0)
        }

    /** One list row: optional icon, title, optional subtitle, optional trailing view. */
    fun row(
        ctx: Context,
        title: CharSequence,
        subtitle: CharSequence? = null,
        trailing: View? = null,
        icon: Int = 0,
        iconTint: Int = 0,
        onClick: (() -> Unit)? = null
    ): LinearLayout {
        val label = ctx.getColor(R.color.label)
        val secondary = ctx.getColor(R.color.secondary)
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ctx, 54)
            setPadding(dp(ctx, 16), dp(ctx, 8), dp(ctx, 16), dp(ctx, 8))
        }
        if (icon != 0) {
            val iv = ImageView(ctx).apply {
                setImageResource(icon)
                setColorFilter(iconTint)
            }
            row.addView(
                iv,
                LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26)).apply { marginEnd = dp(ctx, 14) }
            )
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(ctx, title, 17f, label))
        if (subtitle != null) {
            col.addView(text(ctx, subtitle, 13f, secondary).apply { setPadding(0, dp(ctx, 1), 0, 0) })
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) {
            row.addView(
                trailing,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dp(ctx, 12) }
            )
        }
        if (onClick != null) {
            val tv = TypedValue()
            ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            row.setBackgroundResource(tv.resourceId)
            row.setOnClickListener { onClick() }
        }
        return row
    }

    /** Rounded group container with hairline separators between rows. */
    fun card(ctx: Context, rows: List<View>): LinearLayout {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ctx.getColor(R.color.card), dp(ctx, 14).toFloat())
            clipToOutline = true
        }
        rows.forEachIndexed { i, r ->
            if (i > 0) {
                val sep = View(ctx).apply { setBackgroundColor(ctx.getColor(R.color.separator)) }
                c.addView(
                    sep,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                        .apply { marginStart = dp(ctx, 16) }
                )
            }
            c.addView(
                r,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        return c
    }

    /** Edge-to-edge scrolling page, centered and capped at 640dp wide for tablets. */
    fun scrollPage(a: Activity): Pair<ScrollView, LinearLayout> {
        val scroll = ScrollView(a).apply {
            setBackgroundColor(a.getColor(R.color.bg))
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                val s = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(s.left, s.top, s.right, s.bottom + dp(a, 16))
                insets
            }
        }
        val maxW = minOf(a.resources.displayMetrics.widthPixels, dp(a, 640))
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 24))
        }
        scroll.addView(
            col,
            FrameLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)
        )
        return Pair(scroll, col)
    }
}
