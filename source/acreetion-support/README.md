# Acreetion Support 2.0

Native Material 3 Android client for https://support.acreetionos.org/.

This replaces the old 92 MB GeckoView web wrapper (org.acreetionos.mobile.support
1.1) with a 46 KB native app built directly on the Android SDK. The package id
stays org.acreetionos.mobile.support so existing installs update in place.

## Features

- **Report:** loads `/api/public/config` (announcements, expectations, categories,
  Discord URL), then files a report via `POST /api/reports` with name, reply email,
  category, edition, version/ISO date, installed/live mode, title, description and
  optional announcements opt-in. Shows the returned ticket number, cubicle path
  and note, and can jump straight to Follow up.
- **Follow up:** `POST /api/followup/request` to exchange ticket number + email
  for a token, then `GET /api/followup/{ticket}?token=...` to show ticket status,
  cubicle, messages and reply form. Sending a reply uses
  `POST /api/followup/{ticket}/message`; resolved tickets can be confirmed or
  reopened via `POST /api/followup/{ticket}/resolution`.
- **Help:** loads `/api/public/help` and shows published help articles.
- **About:** app info, Material 3 System/Light/Dark theme, Material You dynamic
  colour on Android 12+, support site/Discord/source links.
- Material 3 light/dark/dynamic colour UI, edge-to-edge safe areas, bottom
  navigation, no WebView, no GeckoView, no Google services, no analytics, no ads.
- Network access is limited to `https://support.acreetionos.org`; manifest only
  requests INTERNET and ACCESS_NETWORK_STATE.

## Build

`./build.sh` uses Android SDK 36 `android.jar`, `aapt2`, `javac`, `d8`,
`apksigner`, and the Acreetion Web Apps signing key in the maintainer Termux
environment. Adjust the paths in `build.sh` for other machines.

## Package

`org.acreetionos.mobile.support` — version 2.0 (versionCode 3), label
**Acreetion Support**.

## Licence

MIT © 2027 AcreetionOS.
