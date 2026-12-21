# Insta Auto Reload

Lightweight Android app (Kotlin, minSdk 24, compileSdk 34) made only for Instagram links.
It opens an Instagram Reel/Video URL in a single WebView and reloads it every N seconds.
A foreground service keeps it going after you go to the home screen or the screen turns off.

## Features
- Dark cyberpunk UI with neon accents and glass cards
- Password lock screen with the Bypass Gaming YouTube profile photo (fetched from `og:image`)
- Strict Instagram-only URL check (the host must be `instagram.com`)
- Foreground service with notification (`Count: X` and a Stop button) and a partial WakeLock
- One WebView only, to stay light on 4 GB RAM phones

## Build
GitHub Actions builds the APKs on every push: open the **Actions** tab, then the latest run, then
the **InstaReload-apk** artifact (it holds the debug and the release APK).

Local build: `./gradlew assembleDebug` (JDK 17 and Android SDK 34).

## Notes
- Instagram often asks for a login. Log in once inside the WebView; cookies are kept.
- On Android 14+ a `dataSync` foreground service is limited by the system in length (about 6 hours on Android 15).
- For long runs on Realme/ColorOS, set the app's battery usage to "Unrestricted" and allow auto-start.
