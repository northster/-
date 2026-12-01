package com.northster.pebblerelay

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Tiny helpers for building the (deliberately simple) UI in code. */
fun Context.dp(v: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

fun Context.vertical(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(16), dp(12), dp(16), dp(24))
}

fun LinearLayout.heading(text: CharSequence): TextView = TextView(context).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
    setTypeface(typeface, Typeface.BOLD)
    setPadding(0, context.dp(16), 0, context.dp(6))
}.also { addView(it) }

fun LinearLayout.label(text: CharSequence, sizeSp: Float = 15f): TextView = TextView(context).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextIsSelectable(false)
    setPadding(0, context.dp(4), 0, context.dp(4))
}.also { addView(it) }

fun LinearLayout.button(text: CharSequence, onClick: () -> Unit): Button = Button(context).apply {
    this.text = text
    isAllCaps = false
    setOnClickListener { onClick() }
}.also {
    addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
}

/** Wraps [content] in a ScrollView and sets it as the activity content, handling edge-to-edge insets. */
fun Activity.setScrollingContent(content: View) {
    val scroll = ScrollView(this)
    scroll.addView(content)
    setContentView(scroll)
    applySystemBarPadding(scroll)
}

/** Android 15+ draws apps edge-to-edge when targeting SDK 35+; pad the root so nothing hides under the bars. */
fun applySystemBarPadding(root: View) {
    if (Build.VERSION.SDK_INT < 35) return
    val base = intArrayOf(root.paddingLeft, root.paddingTop, root.paddingRight, root.paddingBottom)
    root.setOnApplyWindowInsetsListener { v, insets ->
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
        v.setPadding(base[0] + bars.left, base[1] + bars.top, base[2] + bars.right, base[3] + bars.bottom)
        insets
    }
}
