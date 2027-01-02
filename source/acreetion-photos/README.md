# Acreetion Photos

Acreetion Photos is AcreetionOS's native, Material 3 photo gallery for Android.
It replaces the old GeckoView web-wrapper version with a small native app built
directly on the Android SDK.

## What it does

- **On this device** — reads photos and videos from Android MediaStore, grouped
  into a timeline with day sections and into albums by folder. Thumbnails are
  loaded off the main thread with an in-memory LRU cache. The full-screen viewer
  supports pinch zoom, pan, double-tap zoom, swipe navigation, native video
  playback, share, edit hand-off and info.
- **Immich cloud library** — talks directly to your own Immich server with its
  REST API (API key, `x-api-key`). Browse the timeline with pagination, browse
  Immich albums, open full images and videos, upload from the device, and share
  or view details. The API key is encrypted at rest with Android Keystore
  (AES-256-GCM). The server address and key can also be picked up from an
  Immich provider configured in AcreetionServices.
- **Material 3 UI** — four bottom-navigation destinations (Photos, Albums,
  Cloud, Settings), Material 3 colour roles with Material You dynamic colour on
  Android 12+ (with an off switch), light/dark/system theme setting, tonal
  cards, pill navigation, extended FAB and edge-to-edge layout with safe insets.

## No Google, no web view

There is no Google Mobile Services, no Google sign-in, no Google Photos
integration, no WebView, and no GeckoView bundled in this app. The APK is about
82 KB. Permissions are limited to network access and reading the device's photos
and videos.

## Build

The repository is self-contained: pure Java against the Android platform SDK,
with vector drawables and no third-party libraries.

```sh
./build.sh
```

`build.sh` uses the Android 36 `android.jar`, `aapt2`, `javac`, `d8`,
`apksigner` and the Acreetion Web Apps signing key from the maintainer's Termux
environment. Override the paths at the top of the script for other machines.

## Source

The source tree is published with the AcreetionOS website at
`source/acreetion-photos` in `AcreetionOS-Code/acreetionos-code.github.io`.

## Package

`org.acreetionos.photos` — version 1.7 (versionCode 8).

## License

MIT © 2027 AcreetionOS
