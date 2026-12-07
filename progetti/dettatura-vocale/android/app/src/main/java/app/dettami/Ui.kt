package app.dettami

import android.app.Activity
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** Piccoli aiuti per costruire le schermate senza file di layout. */
class Ui(private val a: Activity) {
    private val d = a.resources.displayMetrics.density
    fun dp(v: Int) = (v * d).toInt()

    val root = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(24), dp(20), dp(32))
    }
    val scroll = ScrollView(a).apply { addView(root); fitsSystemWindows = true }

    fun title(t: String) = text(t, 26f, bold = true).also { it.setTextColor(BubbleView.COLOR_IDLE) }
    fun section(t: String) = text(t, 18f, bold = true, top = 22)
    fun text(t: String, size: Float = 15f, bold: Boolean = false, top: Int = 6): TextView =
        TextView(a).apply {
            text = t; textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = lp(top)
        }.also { root.addView(it) }

    fun button(t: String, onClick: () -> Unit): Button = Button(a).apply {
        text = t; isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = lp(6)
    }.also { root.addView(it) }

    fun switch(t: String, checked: Boolean, onChange: (Boolean) -> Unit): Switch = Switch(a).apply {
        text = t; textSize = 16f; isChecked = checked
        setOnCheckedChangeListener { _, c -> onChange(c) }
        layoutParams = lp(10)
    }.also { root.addView(it) }

    fun add(v: View) = v.also { it.layoutParams = lp(6); root.addView(it) }

    private fun lp(top: Int) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }
}

fun ok(b: Boolean) = if (b) "SÌ" else "NO"
