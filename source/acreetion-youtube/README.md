# Acreetion YouTube 2.0 (org.acreetionos.apps.youtube)

Native, ad-free YouTube client for AcreetionOS. Replaces the old WebView web
wrapper.

- Discovery and metadata use the official YouTube Data API v3 with the user's
  own API key (Search, Popular, channel uploads, video metadata).
- Optional account connection uses Google's OAuth 2.0 TV / limited-input device
  flow with read-only `youtube.readonly` scope to load the user's real
  subscription list. No Google Play Services, no SDK, no embedded keys.
- Playback resolves video/audio streams with NewPipeExtractor and plays them
  with bundled mpv/FFmpeg. Player features: double-tap seek, swipe seek/volume/
  brightness, aspect/zoom, 0.25x-3x speed, rotate, sleep timer, resume position
  and SponsorBlock skipping.
- Native Material 3 UI, no ads, no analytics.

## Build

`./build.sh` needs Android SDK 36 `android.jar`, `aapt2`, `javac`, `d8`,
`apksigner`, the jars in `libs/`, mpv/FFmpeg native libraries in
`lib/arm64-v8a` (same mpv-android libraries as the Acreetion player source), and
the Acreetion Web Apps signing key in the maintainer Termux environment.

## Package

`org.acreetionos.apps.youtube` — version 2.0 (versionCode 2).

## Licence

GPL-3.0-or-later. NewPipeExtractor and mpv/FFmpeg keep their upstream licences.
This is an unofficial personal client, not affiliated with or endorsed by
YouTube or Google.
