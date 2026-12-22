package com.dolphindash.game

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.ComponentActivity

class PolicyPaneActivity : ComponentActivity() {
    private lateinit var pane: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        val backButton = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_revert)
            contentDescription = "Back"
            setOnClickListener { finish() }
        }
        val backSize = (48 * resources.displayMetrics.density).toInt()
        layout.addView(backButton, backSize, backSize)

        val pageFrame = FrameLayout(this)
        layout.addView(pageFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        val indicator = ProgressBar(this)
        pane = WebView(this).apply {
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    indicator.visibility = View.GONE
                }
            }
        }
        pageFrame.addView(pane)
        pageFrame.addView(indicator, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setContentView(layout)
        pane.loadUrl(RemoteGateway.POLICY_LINK)
    }

    override fun onDestroy() {
        (pane.parent as FrameLayout).removeView(pane)
        pane.destroy()
        super.onDestroy()
    }
}
