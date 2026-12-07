# miPhone build variants (Android)

Two product flavors (dimension `variant`) are built from the same sources. The **connection mode**
is chosen at runtime in the app ("Kết nối" / "Connection"), so there are only two store listings
and the VPN permission/declaration never touches the main one.

| Flavor | Application id | Connection modes (runtime) | Default | VPN code / permission |
|---|---|---|---|---|
| `std` (app "miPhone") | `vn.tekomi.miphone` | Standard, TLS | Standard | none |
| `vpn` (app "miPhone VPN") | `vn.tekomi.miphone.vpn` | Standard, TLS, VPN | TLS | WireGuard (`VpnService`, `BIND_VPN_SERVICE`) |

Modes (stored in SharedPreferences `miphone_variant` / `connection_mode` = `standard` | `tls` | `vpn`):

- **standard**: as the original build: UDP/TCP 5060 (login default TCP), SRTP optional.
- **tls**: TLS 5061 with server certificate + CN verification, SRTP (SDES) **mandatory**, Tekomi
  accounts moved to TLS. Leaving it (back to standard) resets media encryption to none / not mandatory.
- **vpn**: tls + WireGuard split tunnel to the PBX; REGISTER goes to the SIP address inside the
  VPN. Selectable only once a VPN profile has been enrolled; removing the profile falls back to tls.

Switching applies immediately (settings + re-register), no restart. The screen is reachable from
the drawer menu ("Kết nối") **and before login** (floating "Kết nối: <mode>" button on the welcome
and assistant screens; in the VPN app it leads to the VPN enrollment too).

## Source layout

```
app/src/main      common code; org.linphone.variant.{ConnectionMode, SecureSip, ConnectionModeActivity,
                  ConnectionModeButton}; calls VariantHooks
app/src/std       VariantHooks (HAS_VPN=false, VPN hooks are no-ops)
app/src/vpn       VariantHooks + org.linphone.vpn.* (WireGuard tunnel, enrollment, VPN screen),
                  AndroidManifest.xml (VpnService), strings
app/src/vpnDebug  debug only: VPN screen exported so `adb shell am start` can open it
```

Only the `vpn` flavor depends on `com.wireguard.android:tunnel` and
`com.journeyapps:zxing-android-embedded` (`vpnImplementation`), so `std` APKs contain no
WireGuard classes, native library, service or permission (checked with `aapt2 dump`).

## Building

```bash
./gradlew assembleStdRelease      # or bundleStdRelease for Play
./gradlew assembleVpnRelease
./gradlew assembleStdDebug        # emulator (x86_64 included in debug)
```

Firebase: `app/google-services.json` must contain a client for `vn.tekomi.miphone`; the `vpn`
flavor additionally needs a client for `vn.tekomi.miphone.vpn` (put a file in
`app/src/vpn/google-services.json` or add the client to the main file). Neither file is committed.

## TLS + SRTP (modes `tls` and `vpn`)

- The login screen default transport follows the mode (standard TCP, tls/vpn TLS);
  the mode sets `media_encryption=srtp`, `media_encryption_mandatory=1`, `verify_server_certs=1`,
  `verify_server_cn=1`.
- Existing Tekomi accounts (`@td1.tekomi.vn`) on UDP/TCP are moved to TLS at start-up
  (`SecureSip.migrateAccounts`), port 5060 is dropped so TLS uses 5061.
- Requires the PBX to listen on TLS 5061 with a certificate valid for `td1.tekomi.vn` and to
  accept SDES-SRTP. Calls to peers without SRTP fail (mandatory encryption).

## VPN (mode `vpn`, flavor `vpn`)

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
