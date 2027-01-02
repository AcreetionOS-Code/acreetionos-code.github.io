# Acreetion Chat 2.0

Native Material 3 Matrix client replacing the old 97 MB GeckoView wrapper (org.acreetionos.mobile.chat).

- Password login to Acreetion's own Matrix homeserver at matrix.acreetionos.org.
- Native joined-room list with last message, timestamps, unread-aware previews and an encrypted-room indicator.
- Native room timeline, message sending, refresh, sign out.
- Honest limit: E2EE rooms are shown as encrypted placeholders (no Megolm decryption yet); use Element Web for those.
- No WebView/GeckoView, no Google services, no analytics; access token stored encrypted with Android Keystore.
- Source: https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-chat (MIT).
