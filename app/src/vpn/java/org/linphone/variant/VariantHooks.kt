/*
 * miPhone VPN application ("vpn" flavor): connection modes Standard / TLS / VPN
 * (VPN = TLS + embedded WireGuard split tunnel to the PBX).
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.app.Activity
import android.content.Context
import android.content.Intent
import org.linphone.core.Core
import org.linphone.vpn.VpnActivity
import org.linphone.vpn.VpnController

object VariantHooks {
    const val NAME = "vpn"
    const val HAS_VPN = true
    const val DEFAULT_MODE = ConnectionMode.TLS

    fun beforeCoreStart(context: Context, core: Core) = ConnectionMode.beforeCoreStart(context, core)

    fun onCoreStarted(core: Core) = ConnectionMode.onCoreStarted(core)

    fun vpnHasProfile(context: Context): Boolean = VpnController.hasProfile(context)

    /**
     * Called on the Core thread, also when the app is woken up by an FCM push: in VPN mode the tunnel
     * is brought up before the Core sends REGISTER.
     */
    fun vpnBeforeStart(context: Context, active: Boolean) {
        VpnController.init(context)
        VpnController.store.enabled = active
        if (active) {
            VpnController.ensureUpBlocking()
        } else if (VpnController.isUp()) {
            VpnController.setEnabled(false)
        }
    }

    fun vpnApplyRoute(core: Core) = VpnController.applySipRoute(core)

    fun vpnSetActive(active: Boolean) = VpnController.setEnabled(active)

    fun vpnConsentIntent(context: Context): Intent? {
        VpnController.init(context)
        return VpnController.consentIntent(context)
    }

    fun openVpnScreen(activity: Activity) {
        activity.startActivity(Intent(activity, VpnActivity::class.java))
    }
}
