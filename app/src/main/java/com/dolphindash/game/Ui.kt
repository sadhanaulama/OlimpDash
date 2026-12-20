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
        const val BG = 0xff0d0d10.toInt()
        const val PANEL = 0xff18171c.toInt()
        const val PANEL_ALT = 0xff211e24.toInt()
        const val INK = 0xfff6f1f1.toInt()
        const val MUTED = 0xffb5aaad.toInt()
        const val RED = 0xffff444c.toInt()
        const val LINE = 0xff322c33.toInt()
        const val RED_DARK = 0xffa51b29.toInt()
    }
}
