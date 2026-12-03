/*
 * Local storage for the WireGuard profile. The private key never leaves the device.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.vpn

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.wireguard.config.Config
import java.io.BufferedReader
import java.io.StringReader

data class VpnProfile(
    val config: Config,
    /** SIP host reachable inside the tunnel, e.g. 10.99.0.1 */
    val sipHost: String,
    /** udp | tcp | tls */
    val sipTransport: String,
    val sipPort: Int = -1,
    /** SIP domain of the enrolled extension (accounts with this domain or td1.tekomi.vn use the tunnel) */
    val sipDomain: String = "td1.tekomi.vn"
)

class VpnStore(context: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "miphone_vpn",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** Pending key pair generated during enrollment (private key, base64). */
    var pendingPrivateKey: String?
        get() = prefs.getString("pending_private_key", null)
        set(value) = prefs.edit().putString("pending_private_key", value).apply()

    fun load(): VpnProfile? {
        val text = prefs.getString("wg_quick", null) ?: return null
        return try {
            VpnProfile(
                Config.parse(BufferedReader(StringReader(text))),
                prefs.getString("sip_host", null) ?: DEFAULT_SIP_HOST,
                prefs.getString("sip_transport", null) ?: DEFAULT_SIP_TRANSPORT,
                prefs.getInt("sip_port", -1),
                prefs.getString("sip_domain", null) ?: "td1.tekomi.vn"
            )
        } catch (e: Exception) {
            null
        }
    }

    fun save(profile: VpnProfile) {
        prefs.edit()
            .putString("wg_quick", profile.config.toWgQuickString())
            .putString("sip_host", profile.sipHost)
            .putString("sip_transport", profile.sipTransport)
            .putInt("sip_port", profile.sipPort)
            .putString("sip_domain", profile.sipDomain)
            .remove("pending_private_key")
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val DEFAULT_SIP_HOST = "10.99.0.1"
        const val DEFAULT_SIP_TRANSPORT = "tcp"
    }
}
