# miPhone build variants (Android)

Three product flavors (dimension `variant`) are built from the same sources, so that a
different build can be submitted if a store rejects one of them.

| Flavor | Application id | SIP signalling | Media | VPN code / permission |
|---|---|---|---|---|
| `std` | `vn.tekomi.miphone` | UDP/TCP 5060 (default TCP), as before | SRTP optional (as before) | none |
| `tls` | `vn.tekomi.miphone` | TLS 5061, server certificate + CN verified | SRTP (SDES) **mandatory** | none |
| `vpn` | `vn.tekomi.miphone.vpn` | like `tls` on the public network; inside the tunnel the transport given by the PBX (default TCP to `10.99.0.1`) | SRTP mandatory | WireGuard (`VpnService`, `BIND_VPN_SERVICE`) |

`std` behaves exactly like the original build: its `VariantHooks` are empty and the VPN menu
entry stays hidden. `std` and `tls` share the application id, so they are the same Play
listing / App Store app; ship one or the other. `vpn` has its own id so that the VPN
declaration (Play) and the Network Extension entitlement (Apple) never touch the main listing.

## Source layout

```
app/src/main      common code (Linphone fork); calls org.linphone.variant.VariantHooks
app/src/std       VariantHooks: no-op
app/src/tls       VariantHooks: SecureSip only
app/src/secure    shared by tls + vpn: SecureSip.kt (TLS + mandatory SRTP, account migration),
                  assets/linphonerc_default + assistant_third_party_default_values (TLS/SRTP defaults)
app/src/vpn       VariantHooks + org.linphone.vpn.* (WireGuard tunnel, enrollment, VPN screen),
                  AndroidManifest.xml (VpnService), strings
app/src/vpnDebug  debug only: VPN screen exported so `adb shell am start` can open it
```

Only the `vpn` flavor depends on `com.wireguard.android:tunnel` and
`com.journeyapps:zxing-android-embedded` (`vpnImplementation`), so `std`/`tls` APKs contain no
WireGuard classes, native library, service or permission (checked with `aapt2 dump`).

## Building

```bash
./gradlew assembleStdRelease      # or bundleStdRelease for Play
./gradlew assembleTlsRelease
./gradlew assembleVpnRelease
./gradlew assembleStdDebug        # emulator (x86_64 included in debug)
```

Firebase: `app/google-services.json` must contain a client for `vn.tekomi.miphone`; the `vpn`
flavor additionally needs a client for `vn.tekomi.miphone.vpn` (put a file in
`app/src/vpn/google-services.json` or add the client to the main file). Neither file is committed.

## TLS + SRTP (`tls`, `vpn`)

- New installs: the login screen defaults to TLS; `media_encryption=srtp`,
  `media_encryption_mandatory=1`, `verify_server_certs=1`, `verify_server_cn=1`.
- Existing Tekomi accounts (`@td1.tekomi.vn`) on UDP/TCP are moved to TLS at start-up
  (`SecureSip.migrateAccounts`), port 5060 is dropped so TLS uses 5061.
- Requires the PBX to listen on TLS 5061 with a certificate valid for `td1.tekomi.vn` and to
  accept SDES-SRTP. Calls to peers without SRTP fail (mandatory encryption).

## VPN (`vpn`)

- Split tunnel: only the networks in `AllowedIPs` (normally `10.99.0.1/32`) go through
  WireGuard; the rest of the phone's traffic is untouched. `PersistentKeepalive = 25`.
- Profile setup (VPN screen, drawer menu entry "VPN"):
  1. Scan the QR from the PBX portal: JSON `{"url": "...", "code": "..."}`, or type URL + code.
     The app generates a WireGuard key pair on the device and calls
     `POST https://td1.tekomi.vn/pbx-admin/api/vpn/enroll {"code", "public_key"}` (the QR `url` is the full endpoint; header `X-Device-Name`); the private key never leaves the phone.
  2. Manual fallback: paste a wg-quick `.conf`, optionally the SIP host/transport inside the VPN.
  The profile is stored in `EncryptedSharedPreferences`.
- When the tunnel is up, Tekomi accounts get server address **and** route
  `sip:<sip_host>;transport=<t>` (liblinphone sends REGISTER to the server address only, routes
  are used for the other requests). The identity stays `@td1.tekomi.vn`. When the tunnel goes
  down the saved public server/routes are restored and the account re-registers.
- Incoming calls by push: when the app is started (also by an FCM push) and the VPN is enabled,
  the tunnel is brought up **before** the Core starts, so the first REGISTER already goes through it.
  This needs the one-time VPN consent given in the VPN screen. For reliable reception the
  user should also enable Android "Always-on VPN" for miPhone (button in the VPN screen); the
  app supports the always-on start (`GoBackend.setAlwaysOnCallback`).

## Verified (Pixel_9 emulator, Android 17, 2026-12-03)

- 3 flavors build; `std`/`tls` APKs have no WireGuard code, `.so`, service or permission.
- Login screen default transport: `std` TCP, `vpn` TLS (fixed an upstream race that could reset it to UDP).
- `vpn`: `.conf` import, VPN consent, tunnel up with only `10.99.0.1/32` + own /32 on `tun0`,
  tunnel down removes them.
- `vpn`: cold start with VPN enabled brings the tunnel up before the Core; the first REGISTER goes
  to `10.99.0.1`; turning the VPN off restores `sip:td1.tekomi.vn;transport=tls`.

Not verified yet: WireGuard handshake with the real server, enrollment against the real
`/api/vpn/enroll`, TLS 5061 registration (port closed on td1 as of 2026-12-03), calls and
push wake-up on a real phone.
