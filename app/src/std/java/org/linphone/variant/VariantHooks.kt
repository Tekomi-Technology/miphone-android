/*
 * miPhone "std" variant: no behaviour change compared to the original build.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import android.app.Activity
import android.content.Context
import org.linphone.core.Core

object VariantHooks {
    const val NAME = "std"
    const val HAS_VPN_SCREEN = false

    fun beforeCoreStart(context: Context, core: Core) {}

    fun onCoreStarted(core: Core) {}

    fun openVpnScreen(activity: Activity) {}
}
