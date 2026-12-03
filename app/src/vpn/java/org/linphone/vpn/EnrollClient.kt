/*
 * Client for the PBX VPN enrollment endpoint: POST {url}/api/vpn/enroll {code, public_key}.
 * The key pair is generated on the device; only the public key is sent.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.linphone.vpn

import com.wireguard.config.Config
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import java.io.BufferedReader
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

object EnrollClient {
    const val DEFAULT_URL = "https://td1.tekomi.vn/pbx-admin/api/vpn/enroll"

    class EnrollException(val status: Int, val code: String) : Exception("$code (HTTP $status)")

    /** The QR "url" is the full enroll endpoint; a bare host/base URL is completed. */
    fun endpointUrl(input: String): String {
        var u = input.trim().trimEnd('/')
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        return when {
            u.endsWith("/vpn/enroll") -> u
            u.endsWith("/pbx-admin") -> "$u/api/vpn/enroll"
            else -> "$u/pbx-admin/api/vpn/enroll"
        }
    }

    /** QR payload: {"url": "...", "code": "..."}; a bare code is accepted too. */
    fun parseQr(text: String): Pair<String, String> {
        val t = text.trim()
        if (t.startsWith("{")) {
            val o = JSONObject(t)
            return Pair(o.optString("url", DEFAULT_URL), o.getString("code"))
        }
        return Pair(DEFAULT_URL, t)
    }

    /** Blocking; call off the UI thread. */
    fun enroll(baseUrl: String, code: String, keyPair: KeyPair): VpnProfile {
        val url = URL(endpointUrl(baseUrl))
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("X-Device-Name", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".take(64))
        val body = JSONObject()
            .put("code", code.trim())
            .put("public_key", keyPair.publicKey.toBase64())
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val status = conn.responseCode
        val text = (if (status in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (status !in 200..299) {
            val code = try { JSONObject(text).optString("error", "") } catch (e: Exception) { "" }
            throw EnrollException(status, code.ifEmpty { "http_$status" })
        }
        return profileFromResponse(JSONObject(text), keyPair)
    }

    /**
     * Expected response (to be confirmed by docs/vpn-enroll-api.md), with fallbacks:
     * {server_public_key, endpoint, allowed_ips, address, persistent_keepalive,
     *  sip_host|sip_address, sip_transport, sip_port, domain, ext}
     * A full "config" (wg-quick text, without PrivateKey) is also accepted.
     */
    fun profileFromResponse(o: JSONObject, keyPair: KeyPair): VpnProfile {
        val wg = o.optJSONObject("wireguard") ?: o
        val sip = o.optJSONObject("sip") ?: o
        val config = if (wg.has("config")) {
            val text = wg.getString("config").replace(
                Regex("(?m)^\\s*PrivateKey\\s*=.*$"),
                ""
            ).replace("[Interface]", "[Interface]\nPrivateKey = ${keyPair.privateKey.toBase64()}")
            Config.parse(BufferedReader(StringReader(text)))
        } else {
            val iface = Interface.Builder()
                .setKeyPair(keyPair)
                .addAddress(InetNetwork.parse(first(wg, "address", "client_ip", "client_address")))
                .build()
            val keepalive = wg.optInt("persistent_keepalive", 25)
            val peer = Peer.Builder()
                .setPublicKey(Key.fromBase64(first(wg, "server_public_key", "public_key")))
                .parseEndpoint(first(wg, "endpoint", "server_endpoint"))
                .parseAllowedIPs(allowedIps(wg))
                .setPersistentKeepalive(keepalive)
                .build()
            Config.Builder().setInterface(iface).addPeer(peer).build()
        }
        val sipHost = sip.optString("sip_host", sip.optString("sip_address", sip.optString("host", VpnStore.DEFAULT_SIP_HOST)))
            .substringBefore(':').ifEmpty { VpnStore.DEFAULT_SIP_HOST }
        return VpnProfile(
            config,
            sipHost,
            sip.optString("sip_transport", sip.optString("transport", VpnStore.DEFAULT_SIP_TRANSPORT)).lowercase(),
            sip.optInt("sip_port", sip.optInt("port", -1)),
            sip.optString("sip_domain", sip.optString("domain", o.optString("domain", "td1.tekomi.vn"))).ifEmpty { "td1.tekomi.vn" }
        )
    }

    private fun allowedIps(o: JSONObject): String {
        val v = o.opt("allowed_ips") ?: return "${VpnStore.DEFAULT_SIP_HOST}/32"
        return if (v is JSONArray) (0 until v.length()).joinToString(",") { v.getString(it) } else v.toString()
    }

    private fun first(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = o.optString(k, "")
            if (v.isNotEmpty()) return if (k == "address" && !v.contains('/')) "$v/32" else v
        }
        throw IllegalStateException("missing field ${keys.first()}")
    }

    /** Manual fallback: a wg-quick .conf pasted by the user. */
    fun profileFromConf(text: String, sipHost: String?, sipTransport: String?): VpnProfile {
        val config = Config.parse(BufferedReader(StringReader(text)))
        val host = sipHost?.takeIf { it.isNotBlank() }
            ?: config.peers.firstOrNull()?.allowedIps?.firstOrNull()?.address?.hostAddress
            ?: VpnStore.DEFAULT_SIP_HOST
        return VpnProfile(
            config, host.trim(),
            sipTransport?.takeIf {
            it.isNotBlank()
        }?.lowercase() ?: VpnStore.DEFAULT_SIP_TRANSPORT
        )
    }
}
