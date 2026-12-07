/*
 * Small floating "Connection" button on the welcome / assistant screens, so the mode (and, in the
 * miPhone VPN application, the VPN enrollment) is reachable BEFORE logging in (the drawer menu only
 * exists after login).
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import org.linphone.R

object ConnectionModeButton {
    fun label(activity: Activity): String {
        val mode = when (ConnectionMode.get(activity)) {
            ConnectionMode.TLS -> activity.getString(R.string.connection_mode_tls_short)
            ConnectionMode.VPN -> activity.getString(R.string.connection_mode_vpn_short)
            else -> activity.getString(R.string.connection_mode_standard_short)
        }
        return activity.getString(R.string.connection_button_label, mode)
    }

    /** Returns a function to call from onResume() to refresh the label. */
    fun attach(activity: Activity): () -> Unit {
        val d = activity.resources.displayMetrics.density
        val button = TextView(activity).apply {
            text = label(activity)
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), (4 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 40 * d
                setColor(Color.parseColor("#CC37474F"))
            }
            elevation = 8 * d
            setOnClickListener { activity.startActivity(Intent(activity, ConnectionModeActivity::class.java)) }
        }
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            val res = activity.resources
            val id = res.getIdentifier("status_bar_height", "dimen", "android")
            val statusBar = if (id > 0) res.getDimensionPixelSize(id) else 0
            topMargin = statusBar
        }
        activity.addContentView(button, lp)
        return { button.text = label(activity) }
    }
}
