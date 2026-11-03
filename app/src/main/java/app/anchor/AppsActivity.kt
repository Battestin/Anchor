package app.anchor

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView

class AppsActivity : Activity() {

    private class AppItem(val pkg: String, val label: String)

    private lateinit var prefs: SharedPreferences
    private lateinit var adapter: AppAdapter
    private var all: List<AppItem> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)

        val label = getColor(R.color.label)
        val secondary = getColor(R.color.secondary)
        val accent = getColor(R.color.accent)
        val side = Ui.dp(this, 16)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(getColor(R.color.bg))
            setOnApplyWindowInsetsListener { v, insets ->
                val s = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(s.left, s.top, s.right, s.bottom)
                insets
            }
        }
        val maxW = minOf(resources.displayMetrics.widthPixels, Ui.dp(this, 640))
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(side, Ui.dp(this@AppsActivity, 8), side, side)
        }
        root.addView(inner, LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.MATCH_PARENT))

        val back = Ui.text(this, "‹ Anchor", 17f, accent).apply {
            setPadding(0, Ui.dp(this@AppsActivity, 10), Ui.dp(this@AppsActivity, 16), Ui.dp(this@AppsActivity, 10))
            setOnClickListener { finish() }
        }
        inner.addView(back)
        inner.addView(Ui.text(this, "Orientation per app", 30f, label, true))
        inner.addView(
            Ui.text(
                this,
                "Pick the apps that should always open in landscape or portrait. " +
                    "Every other app follows auto-rotate as usual.",
                15f, secondary
            ).apply { setPadding(0, Ui.dp(this@AppsActivity, 4), 0, Ui.dp(this@AppsActivity, 12)) }
        )

        val search = EditText(this).apply {
            hint = "Search"
            isSingleLine = true
            textSize = 17f
            setTextColor(label)
            setHintTextColor(secondary)
            background = Ui.rounded(getColor(R.color.field), Ui.dp(this@AppsActivity, 12).toFloat())
            setPadding(
                Ui.dp(this@AppsActivity, 14), Ui.dp(this@AppsActivity, 10),
                Ui.dp(this@AppsActivity, 14), Ui.dp(this@AppsActivity, 10)
            )
        }
        inner.addView(search)

        val list = ListView(this).apply {
            divider = ColorDrawable(getColor(R.color.separator))
            dividerHeight = 1
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
        }
        adapter = AppAdapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> choose(adapter.getItem(pos)) }

        val card = FrameLayout(this).apply {
            background = Ui.rounded(getColor(R.color.card), Ui.dp(this@AppsActivity, 14).toFloat())
            clipToOutline = true
        }
        card.addView(
            list,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        inner.addView(
            card,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { topMargin = Ui.dp(this@AppsActivity, 12) }
        )

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                adapter.filter(s?.toString() ?: "")
            }
        })

        setContentView(root)

        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(intent, 0)
                .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
                .filter { it.pkg != packageName }
                .distinctBy { it.pkg }
                // Configured apps first, then alphabetical.
                .sortedWith(
                    compareByDescending<AppItem> { Prefs.get(prefs, it.pkg) != Prefs.AUTO }
                        .thenBy { it.label.lowercase() }
                )
            runOnUiThread {
                all = apps
                adapter.filter("")
            }
        }.start()
    }

    private fun choose(item: AppItem) {
        val options = arrayOf("Automatic (follow auto-rotate)", "Always landscape", "Always portrait")
        AlertDialog.Builder(this)
            .setTitle(item.label)
            .setSingleChoiceItems(options, Prefs.get(prefs, item.pkg)) { d, which ->
                Prefs.set(prefs, item.pkg, which)
                adapter.notifyDataSetChanged()
                d.dismiss()
            }
            .show()
    }

    private inner class AppAdapter : BaseAdapter() {
        private var shown: List<AppItem> = emptyList()

        fun filter(query: String) {
            val q = query.trim().lowercase()
            shown = if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) }
            notifyDataSetChanged()
        }

        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val ctx = this@AppsActivity
            val item = shown[position]
            val mode = Prefs.get(prefs, item.pkg)

            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 9), Ui.dp(ctx, 16), Ui.dp(ctx, 9))
            }
            val icon = ImageView(ctx).apply {
                setImageDrawable(runCatching { packageManager.getApplicationIcon(item.pkg) }.getOrNull())
            }
            row.addView(
                icon,
                LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40)).apply { marginEnd = Ui.dp(ctx, 14) }
            )
            row.addView(
                Ui.text(ctx, item.label, 17f, ctx.getColor(R.color.label)),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val state = when (mode) {
                Prefs.LANDSCAPE -> "Landscape"
                Prefs.PORTRAIT -> "Portrait"
                else -> "Auto"
            }
            row.addView(
                Ui.text(
                    ctx, state, 15f,
                    ctx.getColor(if (mode == Prefs.AUTO) R.color.secondary else R.color.accent),
                    mode != Prefs.AUTO
                )
            )
            return row
        }
    }
}
