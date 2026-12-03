/*
 * miPhone "vpn" variant: "tls" behaviour + embedded WireGuard split tunnel to the PBX.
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
    const val HAS_VPN_SCREEN = true

    fun beforeCoreStart(context: Context, core: Core) {
        SecureSip.applyCoreSettings(core)
        VpnController.init(context)
        // Called on the Core thread, also when the app is woken up by an FCM push:
        // bring the tunnel up (if enabled) before the Core sends REGISTER.
        VpnController.ensureUpBlocking()
    }

    fun onCoreStarted(core: Core) {
        VpnController.applySipRoute(core)
        SecureSip.migrateAccounts(core)
    }

    fun openVpnScreen(activity: Activity) {
        activity.startActivity(Intent(activity, VpnActivity::class.java))
    }
}
