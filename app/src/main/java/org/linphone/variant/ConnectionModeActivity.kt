/*
 * "Connection" screen: Standard / TLS (/ VPN in the miPhone VPN application).
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.linphone.R

class ConnectionModeActivity : AppCompatActivity() {
    private lateinit var group: RadioGroup
    private val buttons = mutableMapOf<String, RadioButton>()
    private lateinit var vpnHint: TextView
    private lateinit var vpnSetup: Button
    private var updating = false

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (VariantHooks.vpnConsentIntent(this) == null) {
            ConnectionMode.switchTo(this, ConnectionMode.VPN)
        }
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.connection_title)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        TextView(this).apply {
            setText(R.string.connection_title)
            textSize = 22f
        }.also { root.addView(it) }
        TextView(this).apply {
            setText(R.string.connection_intro)
            setPadding(0, pad / 2, 0, pad / 2)
        }.also { root.addView(it) }

        group = RadioGroup(this).also { root.addView(it) }

        fun option(mode: String, title: Int, desc: Int) {
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                setText(title)
                textSize = 17f
                setPadding(pad / 2, pad / 2, 0, 0)
            }
            group.addView(rb)
            buttons[mode] = rb
            TextView(this).apply {
                setText(desc)
                textSize = 13f
                setPadding(pad * 2, 0, 0, pad / 2)
            }.also { group.addView(it) }
        }
        option(ConnectionMode.STANDARD, R.string.connection_mode_standard, R.string.connection_mode_standard_desc)
        option(ConnectionMode.TLS, R.string.connection_mode_tls, R.string.connection_mode_tls_desc)
        vpnHint = TextView(this).apply { textSize = 13f }
        vpnSetup = Button(this).apply {
            setText(R.string.connection_setup_vpn)
            setOnClickListener { VariantHooks.openVpnScreen(this@ConnectionModeActivity) }
        }
        if (VariantHooks.HAS_VPN) {
            option(ConnectionMode.VPN, R.string.connection_mode_vpn, R.string.connection_mode_vpn_desc)
            root.addView(vpnHint)
            root.addView(vpnSetup)
        }

        group.setOnCheckedChangeListener { _, checkedId ->
            if (updating) return@setOnCheckedChangeListener
            val mode = buttons.entries.firstOrNull { it.value.id == checkedId }?.key ?: return@setOnCheckedChangeListener
            choose(mode)
        }

        val scroll = ScrollView(this).apply { addView(root) }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(scroll)
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !night
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun choose(mode: String) {
        if (mode == ConnectionMode.VPN) {
            val consent = VariantHooks.vpnConsentIntent(this)
            if (consent != null) {
                consentLauncher.launch(consent)
                refresh()
                return
            }
        }
        ConnectionMode.switchTo(this, mode)
        refresh()
    }

    private fun refresh() {
        updating = true
        val current = ConnectionMode.get(this)
        buttons.forEach { (mode, rb) -> rb.isChecked = mode == current }
        if (VariantHooks.HAS_VPN) {
            val ready = VariantHooks.vpnHasProfile(this)
            buttons[ConnectionMode.VPN]?.isEnabled = ready
            vpnHint.visibility = if (ready) View.GONE else View.VISIBLE
            vpnHint.setText(R.string.connection_vpn_needs_profile)
            vpnSetup.visibility = View.VISIBLE
            vpnSetup.setText(if (ready) R.string.connection_manage_vpn else R.string.connection_setup_vpn)
        }
        updating = false
    }
}
