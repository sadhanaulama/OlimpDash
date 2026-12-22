package com.dolphindash.game

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class Ui(val context: Context) {
    fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()

    fun rounded(fill: Int, radius: Int = 16, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }

    fun text(value: String, size: Float, color: Int = INK, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
        }

    fun column(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun row(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun rotatePrompt(): LinearLayout = column().apply {
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(24), dp(24), dp(24))
        addView(text("Rotate to portrait", 25f, INK, true))
        addView(text("Turn your device upright to continue.", 15f, MUTED).apply {
            setPadding(0, dp(10), 0, 0)
        })
    }

    companion object {
        const val BG = 0xffffffff.toInt()
        const val PANEL = 0xfff6f6f7.toInt()
        const val PANEL_ALT = 0xffededf0.toInt()
        const val INK = 0xff17171a.toInt()
        const val MUTED = 0xff55545f.toInt()
        const val RED = 0xffb71b33.toInt()
        const val LINE = 0xffd9d8de.toInt()
        const val RED_DARK = 0xffa51b29.toInt()
    }
}
