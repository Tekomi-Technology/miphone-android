/*
 * Embedded WireGuard tunnel (split tunnel to the PBX only) and SIP routing through it.
 * Uses wireguard-android (Apache 2.0) GoBackend.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.vpn

import android.content.Context
import android.net.VpnService
import androidx.lifecycle.MutableLiveData
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import java.util.concurrent.Executors
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.core.Core
import org.linphone.core.Factory
import org.linphone.core.tools.Log
import org.linphone.variant.ConnectionMode
import org.linphone.variant.SecureSip

object VpnController {
    private const val TAG = "[miPhone VPN]"

    private lateinit var appContext: Context
    private lateinit var backend: GoBackend
    lateinit var store: VpnStore
        private set
    private val executor = Executors.newSingleThreadExecutor()

    /** UI-facing state: "down", "connecting", "up", or "error: ..." */
    val status = MutableLiveData("down")

    private val tunnel = object : Tunnel {
        override fun getName() = "miphone"

        override fun onStateChange(newState: Tunnel.State) {
            Log.i("$TAG Tunnel state [$newState]")
            status.postValue(if (newState == Tunnel.State.UP) "up" else "down")
            onTunnelChanged()
        }
    }

    @Synchronized
    fun init(context: Context) {
        if (::backend.isInitialized) return
        appContext = context.applicationContext
        store = VpnStore(appContext)
        backend = GoBackend(appContext)
        // Android "Always-on VPN": the system starts our VpnService, we bring the saved profile up.
        GoBackend.setAlwaysOnCallback {
            Log.i("$TAG Always-on start requested by the system")
            // Only in VPN mode: the user chooses the connection mode in the app.
            if (ConnectionMode.get(appContext) == ConnectionMode.VPN) {
                store.enabled = true
                executor.execute { ensureUpBlocking() }
            }
        }
        store.load()?.let { SecureSip.exemptHosts.add(it.sipHost) }
    }

    fun hasProfile(context: Context): Boolean {
        init(context)
        return store.load() != null
    }

    fun isUp(): Boolean = ::backend.isInitialized && backend.getState(tunnel) == Tunnel.State.UP

    /** Returns the consent intent if the user never allowed this app as a VPN, else null. */
    fun consentIntent(context: Context) = VpnService.prepare(context)

    /** Brings the tunnel up if enabled and configured. Blocking (≈ up to 2 s); not on the UI thread. */
    fun ensureUpBlocking(): Boolean {
        if (!::backend.isInitialized || !store.enabled) return false
        val profile = store.load() ?: return false
        if (isUp()) return true
        if (VpnService.prepare(appContext) != null) {
            Log.w("$TAG VPN consent missing, cannot start tunnel in background")
            status.postValue("error: consent")
            return false
        }
        return try {
            status.postValue("connecting")
            backend.setState(tunnel, Tunnel.State.UP, profile.config)
            SecureSip.exemptHosts.add(profile.sipHost)
            status.postValue("up")
            true
        } catch (e: Exception) {
            Log.e("$TAG Failed to bring tunnel up: $e")
            status.postValue("error: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    fun setEnabled(enabled: Boolean) {
        store.enabled = enabled
        executor.execute {
            if (enabled) {
                ensureUpBlocking()
            } else {
                try {
                    backend.setState(tunnel, Tunnel.State.DOWN, null)
                } catch (e: Exception) {
                    Log.e("$TAG Failed to bring tunnel down: $e")
                }
                status.postValue("down")
            }
            onTunnelChanged()
        }
    }

    fun saveProfile(profile: VpnProfile) {
        val wasUp = isUp()
        store.save(profile)
        SecureSip.exemptHosts.add(profile.sipHost)
        if (wasUp) {
            executor.execute {
                try {
                    backend.setState(tunnel, Tunnel.State.UP, profile.config)
                } catch (e: Exception) {
                    status.postValue("error: ${e.message}")
                }
                onTunnelChanged()
            }
        }
    }

    fun removeProfile() {
        if (::appContext.isInitialized && ConnectionMode.get(appContext) == ConnectionMode.VPN) {
            ConnectionMode.switchTo(appContext, ConnectionMode.TLS)
        }
        setEnabled(false)
        store.clear()
    }

    private fun onTunnelChanged() {
        coreContext.postOnCoreThread { core -> applySipRoute(core) }
    }

    private const val ORIG_SECTION = "miphone_vpn_orig"

    /**
     * Tunnel up: Tekomi accounts register and send all requests to the PBX inside the VPN
     * (server address + route = e.g. sip:10.99.0.1;transport=tcp; identity stays @td1.tekomi.vn).
     * liblinphone sends REGISTER to the server address only (routes are not used for REGISTER),
     * so both are switched. The original server/routes are saved and restored when the tunnel goes down.
     */
    fun applySipRoute(core: Core) {
        if (!::backend.isInitialized) return
        val profile = store.load()
        val up = profile != null && isUp()
        val config = core.config
        var changed = false
        for (account in core.accountList) {
            val params = account.params
            val identity = params.identityAddress ?: continue
            val domains = setOf(SecureSip.TEKOMI_DOMAIN, profile?.sipDomain ?: SecureSip.TEKOMI_DOMAIN)
            if (identity.domain !in domains) continue
            val key = identity.asStringUriOnly()
            val saved = config.getString(ORIG_SECTION, key, null)
            val clone = params.clone()
            if (up) {
                val port = if (profile!!.sipPort > 0) ":${profile.sipPort}" else ""
                val vpnUri = "sip:${profile.sipHost}$port;transport=${profile.sipTransport}"
                if (params.serverAddress?.asStringUriOnly() == vpnUri &&
                    params.routesAddresses.map { it.asStringUriOnly() } == listOf(vpnUri)
                ) {
                    continue
                }
                val vpnAddress = Factory.instance().createAddress(vpnUri) ?: continue
                if (saved == null) {
                    val orig = (params.serverAddress?.asString() ?: "") + "\n" +
                        params.routesAddresses.joinToString("\t") { it.asString() }
                    config.setString(ORIG_SECTION, key, orig)
                }
                clone.serverAddress = vpnAddress
                clone.routesAddresses = arrayOf(vpnAddress)
                Log.i("$TAG Account [$key] now uses the VPN: $vpnUri")
            } else {
                if (saved == null) continue
                val parts = saved.split("\n", limit = 2)
                val server = Factory.instance().createAddress(parts[0])
                    ?: Factory.instance().createAddress("sip:${SecureSip.TEKOMI_DOMAIN};transport=tls")
                clone.serverAddress = server
                clone.routesAddresses = parts.getOrNull(1).orEmpty().split("\t")
                    .filter { it.isNotBlank() }
                    .mapNotNull { Factory.instance().createAddress(it) }
                    .toTypedArray()
                config.cleanEntry(ORIG_SECTION, key)
                Log.i("$TAG Account [$key] back on the public address: ${server?.asStringUriOnly()}")
            }
            account.params = clone
            changed = true
        }
        if (changed) {
            config.sync()
            core.refreshRegisters()
        }
    }
}
