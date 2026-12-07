/*
 * miPhone application ("std" flavor): connection modes Standard / TLS, no VPN code or permission.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.app.Activity
import android.content.Context
import android.content.Intent
import org.linphone.core.Core

object VariantHooks {
    const val NAME = "std"
    const val HAS_VPN = false
    const val DEFAULT_MODE = ConnectionMode.STANDARD

    fun beforeCoreStart(context: Context, core: Core) = ConnectionMode.beforeCoreStart(context, core)

    fun onCoreStarted(core: Core) = ConnectionMode.onCoreStarted(core)

    // VPN hooks: no-ops in this application.
    fun vpnHasProfile(context: Context) = false

    fun vpnBeforeStart(context: Context, active: Boolean) {}

    fun vpnApplyRoute(core: Core) {}

    fun vpnSetActive(active: Boolean) {}

    fun vpnConsentIntent(context: Context): Intent? = null

    fun openVpnScreen(activity: Activity) {}
}
