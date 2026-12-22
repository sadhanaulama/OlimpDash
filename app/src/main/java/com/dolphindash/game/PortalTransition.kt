package com.dolphindash.game

import android.app.Activity
import android.content.Intent
import android.os.Build

internal fun Activity.openPortal(address: String) {
    val portalIntent = Intent(this, PortalActivity::class.java).apply {
        putExtra(PortalActivity.EXTRA_PORTAL_LINK, address)
    }
    startActivity(portalIntent)
    applyPortalFade(this, closing = false)
    finish()
    applyPortalFade(this, closing = true)
}

@Suppress("DEPRECATION")
private fun applyPortalFade(activity: Activity, closing: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val type = if (closing) {
            Activity.OVERRIDE_TRANSITION_CLOSE
        } else {
            Activity.OVERRIDE_TRANSITION_OPEN
        }
        activity.overrideActivityTransition(
            type,
            R.anim.portal_fade_in,
            R.anim.portal_fade_out
        )
    } else {
        activity.overridePendingTransition(R.anim.portal_fade_in, R.anim.portal_fade_out)
    }
}
