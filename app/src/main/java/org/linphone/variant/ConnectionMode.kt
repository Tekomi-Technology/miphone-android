/*
 * Runtime connection mode, shared by the miPhone ("standard" | "tls") and miPhone VPN
 * ("standard" | "tls" | "vpn") applications. Stored in SharedPreferences "miphone_variant" / "connection_mode".
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.content.Context
import org.linphone.LinphoneApplication.Companion.coreContext
import org.linphone.core.Core
import org.linphone.core.tools.Log

object ConnectionMode {
    private const val TAG = "[miPhone ConnectionMode]"
    const val STANDARD = "standard"
    const val TLS = "tls"
    const val VPN = "vpn"

    private const val PREFS = "miphone_variant"
    private const val KEY = "connection_mode"

    fun get(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return when {
            saved == VPN && VariantHooks.HAS_VPN && VariantHooks.vpnHasProfile(context) -> VPN
            saved == VPN -> TLS // no VPN support / profile removed
            saved == STANDARD || saved == TLS -> saved
            else -> VariantHooks.DEFAULT_MODE
        }
    }

    fun isSecure(mode: String) = mode != STANDARD

    /** Core thread, right before Core.start() (also on a push wake-up). */
    fun beforeCoreStart(context: Context, core: Core) {
        val mode = get(context)
        if (isSecure(mode)) SecureSip.applyCoreSettings(core)
        VariantHooks.vpnBeforeStart(context, mode == VPN)
    }

    /** Core thread, Core is On. */
    fun onCoreStarted(core: Core) {
        val mode = get(coreContext.context)
        VariantHooks.vpnApplyRoute(core)
        if (isSecure(mode)) SecureSip.migrateAccounts(core)
    }

    /** Applies [newMode] immediately (settings + re-register), no restart needed. */
    fun switchTo(context: Context, newMode: String) {
        val old = get(context)
        if (newMode == old) return
        Log.i("$TAG Switching connection mode [$old] -> [$newMode]")
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, newMode).apply()
        coreContext.postOnCoreThread { core ->
            if (newMode == STANDARD) {
                if (isSecure(old)) SecureSip.resetToStandard(core)
            } else {
                SecureSip.applyCoreSettings(core)
                SecureSip.migrateAccounts(core)
            }
            // VPN on/off: the tunnel change re-applies the SIP route and refreshes the registrations.
            VariantHooks.vpnSetActive(newMode == VPN)
            core.refreshRegisters()
        }
    }
}
