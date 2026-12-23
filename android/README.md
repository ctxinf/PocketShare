# Android Client (`com.app.pshare`)

Native Kotlin + Jetpack Compose Android client for bidirectional sharing:

- **Any App -> Share into it**: Registers `ACTION_SEND`, `ACTION_SEND_MULTIPLE` (`*/*`), and `ACTION_PROCESS_TEXT` (`text/plain`) via `ShareReceiverActivity`. Share text, links, images, or multiple files from any Android app directly to your server in a floating bottom sheet (supports optional one-tap auto-upload & auto-copy Share Key).
- **Share to Any App**: From the Receive or List tab, tap **Share** on any text or file item to download (if needed) and open the Android system share sheet (`FileProvider` `content://` URI with `FLAG_GRANT_READ_URI_PERMISSION`) to send directly to any installed app, plus **Open With**, **Save to Downloads**, and **Temporary Download Link** (`/link/:key`).
- **Generic Package Name**: `com.app.pshare`, display name `pshare`.

## Build

Requires JDK 17 and Android SDK (API 35).

```bash
cd android
./gradlew assembleDebug
```

Output APK: `android/app/build/outputs/apk/debug/app-debug.apk`

## Install & Test on Waydroid

```bash
waydroid session start &
waydroid app install android/app/build/outputs/apk/debug/app-debug.apk
waydroid app launch com.app.pshare
```

Or via ADB (after authorizing USB debugging in Waydroid):

```bash
waydroid adb connect
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
