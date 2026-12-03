# YURO Native preview

A separate experimental Android implementation with application ID `com.yuro.nativeapp`. The earlier Android project and build workflow remain independent.

## Architecture

- Kotlin Android Views: home, catalogue, search, filters, details, airing schedules, settings and local watchlist/history.
- Native paged comic reader and floating five-destination navigation capsule.
- C++17/JNI: adaptive poster-badge contrast.
- Media3: direct HTTPS MP4/HLS playback. Third-party embedded players use a restricted dedicated WebView; other screens are native.
- Catalogues and online content depend on third-party services. Network restrictions and provider changes may affect availability.

## Build

Requires Java 17, Gradle 8.9, Android SDK 35, NDK 27.2.12479018 and CMake 3.22.1.

Run the [Build YURO Native APK workflow](../.github/workflows/native.yml), or from this directory:

```sh
gradle --no-daemon :app:assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk` (debug signed).

## Preview limitations

This project does not yet include the earlier app's relay fallback, download queue, account synchronization, backup/import, background artwork settings, logo resolver or all legacy settings. There is no automatic migration of old local data. Device and live network testing remain necessary. This preview is not the source of Studio v1.0.4.
