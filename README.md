# miPhone for Android

miPhone is the softphone of the Tekomi PBX. It is a fork of
[Linphone Android](https://gitlab.linphone.org/BC/public/linphone-android) 6.2.11 by
Belledonne Communications, rebranded and preconfigured for `td1.tekomi.vn`.

The original Linphone README is kept in [README.linphone.md](README.linphone.md).

## License

miPhone is distributed under the **GNU General Public License v3.0**, the same license as
Linphone Android (see [LICENSE.txt](LICENSE.txt)). It links the Linphone SDK, which is
licensed under the GNU AGPLv3.

- Original work: Copyright © Belledonne Communications.
- Modifications: Copyright © Công ty TNHH Công nghệ và Dịch vụ Tekomi.

"Linphone" is a trademark of Belledonne Communications. miPhone is not affiliated with or
endorsed by Belledonne Communications.

## Changes from upstream

The full list is in the git history on top of tag `6.2.11`. In short:

- Application id `vn.tekomi.miphone`, name, launcher icon, splash and colors.
- Default configuration (`app/src/main/assets`): domain `td1.tekomi.vn`, TCP transport,
  STUN on the PBX, push notifications allowed for that domain, linphone.org account
  creation hidden, chat and meetings disabled, linphone.org servers removed.
- The assistant opens the SIP account login screen directly.
- Welcome screens and help links point to Tekomi.

## Build variants

There are two flavors: `std` (app miPhone: connection modes Standard / TLS) and `vpn` (app
miPhone VPN: Standard / TLS / VPN with embedded WireGuard). The mode is chosen in the app. See [VARIANTS.md](VARIANTS.md). Third-party licenses:
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Building

Requirements: JDK 17+, Android SDK with platform 37.

```bash
./gradlew assembleStdDebug    # or assembleVpnDebug
```

Push notifications need a Firebase `app/google-services.json` for `vn.tekomi.miphone`.
It is not part of this repository; without it the app builds with push disabled.

Release builds read their signing key from `keystore.properties` (not committed with values).

## Push notifications

The app registers with RFC 8599 parameters (`pn-provider`, `pn-prid`, `pn-param`) in its
Contact header. The PBX side keeps these tokens and sends an FCM data message to wake the
app before ringing it.
