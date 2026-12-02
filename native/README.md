# YURO Native preview
Separate Android application ID: com.yuro.nativeapp. Original WebView APK and workflow are unchanged.

Kotlin native Android Views implement home, catalogue, search, genre and sorting controls, details, airing schedule, local watchlist/history, settings, and a native paged manga reader. The floating black capsule has five destinations and custom-drawn icons. C++17/JNI calculates adaptive poster-badge contrast. Media3 plays direct HTTPS MP4/HLS links; the original four embedded sources use a restricted dedicated WebView because their servers expose browser players rather than native video URLs. The rest of the UI is not WebView-based.

AniList and WeebCentral are retained. Native requests contact providers directly, so network restrictions or changed provider HTML may prevent results. The original site's relay/proxy fallback, download queue, account synchronization, backup/import, background artwork settings, logo resolver, and all legacy settings have not yet been ported. There is no automatic migration of old local data. This is a preview, not a verified complete replacement.

Build via Actions > Build YURO Native APK > Run workflow (main). Requires Java 17, Gradle 8.9, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1. The workflow produces a debug-signed APK. Runtime and network tests on Android devices are still required.
