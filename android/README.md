# Android Client (`com.app.pshare`)

Native Kotlin + Jetpack Compose client for bidirectional sharing:

- **Share into it**: registers `ACTION_SEND`, `ACTION_SEND_MULTIPLE` (`*/*`), and `ACTION_PROCESS_TEXT` (`text/plain`). Share text, links, images, or multiple files from any app directly to your server.
- **Share out of it**: from the Receive or List tab, send any text or file to another app via the system share sheet, or open it with another app, save it to Downloads, or copy a temporary download link.

## Install

Download the APK from [Releases](https://github.com/ctxinf/PocketShare/releases/latest), install it, then enter your server address and API Key in the app settings.

## Build

Requires JDK 17 and Android SDK (API 35).

```bash
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release builds are signed when `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` are set (CI provides them from repository secrets); without them, CI publishes a debug-signed APK.
