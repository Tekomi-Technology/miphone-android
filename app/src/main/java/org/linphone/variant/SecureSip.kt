/*
 * "TLS" connection mode (and the TLS part of the "VPN" mode): TLS signalling + mandatory SRTP (SDES).
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.variant

import org.linphone.core.Core
import org.linphone.core.MediaEncryption
import org.linphone.core.TransportType
import org.linphone.core.tools.Log

object SecureSip {
    private const val TAG = "[miPhone SecureSip]"
    const val TEKOMI_DOMAIN = "td1.tekomi.vn"

    /** Server addresses that are allowed to stay on a non-TLS transport (VPN-internal SIP host). */
    val exemptHosts = mutableSetOf<String>()

    fun applyCoreSettings(core: Core) {
        core.mediaEncryption = MediaEncryption.SRTP
        core.isMediaEncryptionMandatory = true
        core.verifyServerCertificates(true)
        core.verifyServerCn(true)
        Log.i("$TAG SRTP mandatory, server certificate verification on")
    }

    /** Leaving the TLS / VPN modes: media encryption goes back to "none", not mandatory. */
    fun resetToStandard(core: Core) {
        core.mediaEncryption = MediaEncryption.None
        core.isMediaEncryptionMandatory = false
        Log.i("$TAG Standard mode: media encryption none, not mandatory")
    }

    /** Moves Tekomi accounts still on UDP/TCP to TLS (default port 5061). */
    fun migrateAccounts(core: Core) {
        applyCoreSettings(core)
        for (account in core.accountList) {
            val params = account.params
            if (params.identityAddress?.domain != TEKOMI_DOMAIN) continue
            val server = params.serverAddress ?: continue
            if (server.domain in exemptHosts) continue
            if (server.transport == TransportType.Tls) continue
            val clone = params.clone()
            val newServer = server.clone()
            newServer.transport = TransportType.Tls
            if (newServer.port == 5060) newServer.port = -1
            clone.serverAddress = newServer
            clone.routesAddresses = params.routesAddresses.map { route ->
                if (route.domain in exemptHosts) return@map route
                route.clone().also {
                    it.transport = TransportType.Tls
                    if (it.port == 5060) it.port = -1
                }
            }.toTypedArray()
            account.params = clone
            Log.i("$TAG Account [${params.identityAddress?.asStringUriOnly()}] moved to TLS: ${newServer.asStringUriOnly()}")
        }
    }
}
