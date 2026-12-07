/*
 * VPN screen of the miPhone "vpn" variant: on/off switch, QR / code enrollment, manual .conf import.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.vpn

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.wireguard.crypto.KeyPair
import java.util.concurrent.Executors
import org.linphone.R
import org.linphone.variant.ConnectionMode

class VpnActivity : AppCompatActivity() {
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var statusView: TextView
    private lateinit var profileView: TextView
    private lateinit var toggle: SwitchCompat
    private lateinit var urlInput: EditText
    private lateinit var codeInput: EditText
    private lateinit var confInput: EditText
    private lateinit var sipHostInput: EditText
    private lateinit var sipTransportInput: EditText
    private var pendingEnable = false

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (VpnController.consentIntent(this) == null && pendingEnable) {
            ConnectionMode.switchTo(this, ConnectionMode.VPN)
        } else {
            toggle.isChecked = false
            toast(getString(R.string.vpn_consent_denied))
        }
        pendingEnable = false
    }

    private val scanLauncher = registerForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@registerForActivityResult
        try {
            val (url, code) = EnrollClient.parseQr(text)
            urlInput.setText(url)
            codeInput.setText(code)
            enroll()
        } catch (e: Exception) {
            toast(getString(R.string.vpn_qr_invalid))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VpnController.init(this)
        title = getString(R.string.vpn_title)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        fun label(textRes: Int, size: Float = 14f) = TextView(this).apply {
            setText(textRes)
            textSize = size
            setPadding(0, pad, 0, pad / 4)
        }.also { root.addView(it) }

        fun input(hint: Int, multi: Boolean = false) = EditText(this).apply {
            setHint(hint)
            if (multi) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                minLines = 4
                gravity = Gravity.TOP
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 12f
            } else {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
        }.also { root.addView(it) }

        fun button(textRes: Int, onClick: () -> Unit) = Button(this).apply {
            setText(textRes)
            setOnClickListener { onClick() }
        }.also { root.addView(it) }

        TextView(this).apply {
            setText(R.string.vpn_title)
            textSize = 22f
        }.also { root.addView(it) }
        statusView = TextView(this).also { root.addView(it) }
        profileView = TextView(this).apply { textSize = 12f }.also { root.addView(it) }
        toggle = SwitchCompat(this).apply {
            setText(R.string.vpn_toggle)
            setOnCheckedChangeListener { _, checked -> if (isPressed) onToggle(checked) }
        }.also { root.addView(it) }

        label(R.string.vpn_enroll_section, 16f)
        button(R.string.vpn_scan_qr) {
            scanLauncher.launch(
                ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt(getString(R.string.vpn_scan_prompt))
                    .setBeepEnabled(false)
                    .setOrientationLocked(false)
            )
        }
        urlInput = input(R.string.vpn_url_hint).apply { setText(EnrollClient.DEFAULT_URL) }
        codeInput = input(R.string.vpn_code_hint)
        button(R.string.vpn_enroll) { enroll() }

        label(R.string.vpn_manual_section, 16f)
        confInput = input(R.string.vpn_conf_hint, multi = true)
        sipHostInput = input(R.string.vpn_sip_host_hint)
        sipTransportInput = input(R.string.vpn_sip_transport_hint)
        button(R.string.vpn_import_conf) { importConf() }

        label(R.string.vpn_tips_section, 16f)
        TextView(this).apply { setText(R.string.vpn_always_on_tip) }.also { root.addView(it) }
        button(R.string.vpn_open_settings) {
            try { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } catch (e: Exception) { }
        }
        button(R.string.vpn_remove) {
            VpnController.removeProfile()
            refresh()
        }
        button(R.string.connection_title) {
            startActivity(Intent(this, org.linphone.variant.ConnectionModeActivity::class.java))
        }

        TextView(this).apply {
            text = "WireGuard® (wireguard-android, Apache 2.0; wireguard-go, MIT). QR: ZXing (Apache 2.0). " +
                "miPhone: GNU GPLv3, https://github.com/Tekomi-Technology/miphone-android"
            textSize = 11f
            setPadding(0, pad, 0, 0)
        }.also { root.addView(it) }

        val scroll = ScrollView(this).apply { addView(root) }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(scroll)
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !night
        VpnController.status.observe(this) { refresh() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val profile = VpnController.store.load()
        val st = VpnController.status.value ?: "down"
        statusView.text = getString(
            R.string.vpn_status,
            when {
                VpnController.isUp() -> getString(R.string.vpn_state_up)
                st == "connecting" -> getString(R.string.vpn_state_connecting)
                st.startsWith("error") -> st
                else -> getString(R.string.vpn_state_down)
            }
        )
        profileView.text = if (profile == null) {
            getString(R.string.vpn_no_profile)
        } else {
            val peer = profile.config.peers.firstOrNull()
            "Endpoint: ${peer?.endpoint?.orElse(null) ?: "-"}\n" +
                "IP: ${profile.config.`interface`.addresses.joinToString()}\n" +
                "Routes: ${peer?.allowedIps?.joinToString() ?: "-"}\n" +
                "SIP: ${profile.sipHost} (${profile.sipTransport})"
        }
        toggle.isEnabled = profile != null
        toggle.isChecked = ConnectionMode.get(this) == ConnectionMode.VPN
    }

    private fun onToggle(checked: Boolean) {
        if (checked) {
            val consent = VpnController.consentIntent(this)
            if (consent != null) {
                pendingEnable = true
                consentLauncher.launch(consent)
                return
            }
        }
        // The switch IS the connection mode: VPN on = "vpn" mode, off = back to "tls".
        ConnectionMode.switchTo(this, if (checked) ConnectionMode.VPN else ConnectionMode.TLS)
    }

    private fun enroll() {
        val url = urlInput.text.toString().trim().ifEmpty { EnrollClient.DEFAULT_URL }
        val code = codeInput.text.toString().trim()
        if (code.isEmpty()) {
            toast(getString(R.string.vpn_code_missing))
            return
        }
        statusView.text = getString(R.string.vpn_enrolling)
        io.execute {
            try {
                val keyPair = KeyPair()
                VpnController.store.pendingPrivateKey = keyPair.privateKey.toBase64()
                val profile = EnrollClient.enroll(url, code, keyPair)
                VpnController.saveProfile(profile)
                runOnUiThread {
                    toast(getString(R.string.vpn_enroll_ok))
                    refresh()
                }
            } catch (e: Exception) {
                val reason = when ((e as? EnrollClient.EnrollException)?.code) {
                    "code_not_found" -> getString(R.string.vpn_err_not_found)
                    "code_expired" -> getString(R.string.vpn_err_expired)
                    "code_already_used" -> getString(R.string.vpn_err_used)
                    "vpn_disabled_for_tenant" -> getString(R.string.vpn_err_disabled)
                    "vpn_quota_reached" -> getString(R.string.vpn_err_quota)
                    "rate_limited", "http_429" -> getString(R.string.vpn_err_rate)
                    "http_410" -> getString(R.string.vpn_err_expired)
                    "http_404" -> getString(R.string.vpn_err_not_found)
                    else -> e.message ?: e.javaClass.simpleName
                }
                runOnUiThread {
                    toast(getString(R.string.vpn_enroll_failed, reason))
                    refresh()
                }
            }
        }
    }

    private fun importConf() {
        try {
            val profile = EnrollClient.profileFromConf(
                confInput.text.toString(),
                sipHostInput.text.toString(),
                sipTransportInput.text.toString()
            )
            VpnController.saveProfile(profile)
            confInput.setText("")
            toast(getString(R.string.vpn_import_ok))
            refresh()
        } catch (e: Exception) {
            toast(getString(R.string.vpn_import_failed, e.message ?: e.javaClass.simpleName))
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
