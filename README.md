<div align="center">

<img src="assets/yuro-banner.svg" alt="YURO OTAKU Studio — Discover. Watch. Read." width="100%">

<h1>YURO OTAKU Studio</h1>

An Android-first destination for anime, manga and your personal media collection.

<a href="https://github.com/krishn4w/YURO-ANDROID/releases"><img src="https://img.shields.io/badge/RELEASES-Explore-171717?style=for-the-badge&amp;logo=github&amp;logoColor=white" alt="Releases"></a>
<a href="https://github.com/krishn4w/YURO-ANDROID/actions"><img src="https://img.shields.io/badge/BUILDS-Actions-171717?style=for-the-badge&amp;logo=githubactions&amp;logoColor=white" alt="Build workflows"></a>
<a href="https://github.com/krishn4w/YURO-ANDROID/issues"><img src="https://img.shields.io/badge/SUPPORT-Issues-171717?style=for-the-badge&amp;logo=github&amp;logoColor=white" alt="Issues"></a>

[Experience](#experience) · [Get YURO](#get-yuro) · [Engineering](#engineering) · [Contribute](#contribute)

</div>

## Experience

<img src="assets/experience.svg" alt="Discover, Watch, Read, Calendar, Library, Offline" width="100%">

| | Studio capabilities |
| :--- | :--- |
| **Discovery** | Cinematic spotlight, portrait posters, Top 10, trending titles and genre filters. |
| **Playback** | Episode navigation, supported sub/dub options, fullscreen and theater controls, direct links and local files. |
| **Reading** | Manga, manhwa and manhua catalogues, chapter browsing and reading progress. |
| **Airing calendar** | Date-based episode schedules in local time. |
| **Personal library** | Watchlist, favorites, history and resume progress. |
| **Offline reading** | Saved eligible chapters and local CBZ/ZIP import. |

The interface pairs black-and-white typography, translucent controls and a floating navigation capsule with artwork-led discovery.

## Get YURO

| Distribution | Status |
| :--- | :--- |
| **Studio v1.0.4** | APK prepared; public release asset not yet attached. |
| **Native preview** | Separate experimental Android project, API 29+ (Android 10+). |

**[View releases](https://github.com/krishn4w/YURO-ANDROID/releases)** · **[View build workflows](https://github.com/krishn4w/YURO-ANDROID/actions)**

When a release APK is available, download it from the release assets and open it on an Android device. Only install packages from sources you trust. Debug builds and differently signed APKs may not update an existing installation.

## Engineering

<img src="assets/technology.svg" alt="Native preview: Kotlin, C++17/JNI, Android SDK 35, Media3, Gradle and GitHub Actions" width="100%">

The repository contains two earlier development tracks. The latest Studio APK is not currently reproducible from these checked-in sources.

| Track | Implementation | Build |
| :--- | :--- | :--- |
| Android project archive | Earlier WebView-based application | [Android APK workflow](.github/workflows/build.yml) |
| Native preview | Kotlin Android Views, C++17/JNI, native playback for supported direct media | [Native APK workflow](.github/workflows/native.yml) |

The native preview uses Java 17, Kotlin 2.0.21, Android SDK 35, NDK 27.2.12479018 and CMake 3.22.1. Third-party embedded playback may use a dedicated WebView. See [native development notes](native/README.md) for build requirements and limitations.

```text
YURO-ANDROID/
├── assets/                       Product documentation graphics
├── native/                       Kotlin / C++ preview project
├── .github/workflows/            Android build pipelines
└── YURO_OTAKU_Android_Project.zip  Earlier Android project
```

## Contribute

Report reproducible issues with the app version, Android version, device model and steps to reproduce. Avoid sharing credentials or private information.

[Report an issue](https://github.com/krishn4w/YURO-ANDROID/issues/new) · [Browse source](https://github.com/krishn4w/YURO-ANDROID/tree/main/native)

## Third-party content

YURO is an independent application. Online metadata, artwork, reading and playback can depend on third-party services; availability varies. Media remains the property of its respective rights holders. Only access content you are authorized to use. Applicable third-party licenses and attribution requirements remain in effect.

---

<div align="center">

<strong>YURO OTAKU Studio</strong><br>
Designed for the experience.<br>
<a href="https://github.com/krishn4w">krishn4w</a>

</div>
