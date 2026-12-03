/*
 * miPhone "tls" variant: SIP over TLS (5061) with mandatory SRTP. No VPN code.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.app.Activity
import android.content.Context
import org.linphone.core.Core

object VariantHooks {
    const val NAME = "tls"
    const val HAS_VPN_SCREEN = false

    fun beforeCoreStart(context: Context, core: Core) {
        SecureSip.applyCoreSettings(core)
    }

    fun onCoreStarted(core: Core) {
        SecureSip.migrateAccounts(core)
    }

    fun openVpnScreen(activity: Activity) {}
}
