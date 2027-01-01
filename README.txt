OnlyTube 1.8.20270101.001

A mobile YouTube browser for Android 8.0+ with uBlock Origin, SponsorBlock, saved login and background audio. ARM64, ARMv7 and x86-64 are included in the signed universal APK.

Leaving the app while a video plays opens it in picture-in-picture; closing that window pauses it. Screen lock keeps audio playing, and so does leaving the app when picture-in-picture is turned off for OnlyTube in Android's settings. Active playback uses a media foreground service and one silent MediaStyle notification linked to an Android MediaSession, enabling lock-screen and notification-shade controls, title, channel/artist, duration and artwork when provided by YouTube. Media-session notifications are exempt from Android 13's POST_NOTIFICATIONS runtime permission; this app does not request general notification permission. Paused controls remain available for resume until the session ends; stopping playback or dismissing the app from Recents removes the player. Lock-screen appearance follows the device's Android settings.

The launcher icon is cyan blue across both adaptive layers, with only a white play triangle. The dark loading screen shows that logo above an OnlyFans-style OnlyTube vector wordmark in light lettering and blue script. The wordmark uses OFL-licensed font artwork; no fonts are downloaded at runtime. OnlyTube is independent and not affiliated with YouTube, Google or OnlyFans.

Launch and page canvas are dark. Rendering begins once uBlock Origin and dark styling are ready; other extensions start in parallel. Installed extensions are reused, the engine and YouTube connections are warmed, visible/playing sessions receive high retention priority, and unused web-manifest downloads are disabled. Mozilla's normal cache and connection reuse remain enabled. The bundled uBlock Origin has one change: selfieDelayInSeconds in js/background.js is 6 instead of 53, so its prepared filters are saved soon after a start and the next start does not compile them again. No speed benchmark on a physical phone is claimed.

Sign-in stays in the existing non-private browser profile until app data is cleared, the app is uninstalled, the user signs out, or Google expires the session. Install new signed versions over the existing app to retain this data.

One-time link setup: on the first launch after installing or upgrading to 1.7.4, OnlyTube offers an Enable links button that opens Android's Open by default screen. It won't prompt again after dismissal, and skips the prompt if all four domains are already enabled on Android 12+.

YouTube link integration: enable the supported YouTube domains in Android's Open by default screen via the OnlyTube settings menu. Links are normalized to mobile YouTube and loaded after the browser is initialized; the share target also accepts text containing a YouTube link. No unrelated web domains are registered.

Refresh Home by tapping the YouTube logo or pulling down from the top of the feed.

Videos, pages and menus open and close with short animations. A tapped video grows into the player at once, above a sketch of its page, until YouTube has the page ready. They follow the Animations switch in OnlyTube settings and Android's own setting for reduced motion. The browser cache is emptied once a month, or on demand with Free up space.

Settings: open You → Settings → OnlyTube settings on the YouTube mobile site. Use Extensions for SponsorBlock and uBlock Origin options. Extension versions are bundled; uBlock filter lists update through uBlock. SponsorBlock retrieves skip segments from sponsor.ajay.app using video IDs. Dislike counts come from returnyoutubedislikeapi.com, which gets the ID of the opened video; the Dislike counts switch turns that off.

OnlyTube settings also has the sleep timer, which is in the settings menu of YouTube's player too, black theme, accent color, menu animations, languages, reload player, free up space, beta updates, What's new, report a problem and restore defaults. Under Video, each with its own switch: default quality for Wi-Fi and mobile data, remembered playback speed, swipes for brightness and volume on the sides of the video in fullscreen, hold for 2x speed, how far a double tap skips, the mini player and its corner, original titles, like and dislike counts, audio only and hiding Shorts. Report a problem can save the report with the whole log as a .txt file in Downloads, share it, or open GitHub with it filled in; nothing is sent before one of these is chosen. Translations are in app/src/main/assets/languages, with the English text as the key.

Checks GitHub for a newer release when opened, unless automatic checks are off. Pre-releases are offered only with Beta updates on. Downloads stay inside OnlyTube, with progress and SHA-256, package, version and signature verification. Automatic downloads on unmetered networks are optional; Android always confirms installation. An in-memory five-minute cooldown avoids repeated requests during quick app switching. Checks do not block playback. The release feed becomes active when the public GitHub release is published.

Build: JDK 17+, Android SDK Platform 37.2 and Build Tools 36.0.0. Set ANDROID_HOME, then run ./gradlew :app:assembleDebug. For release, set TUBEONLY_KEYSTORE and TUBEONLY_KEY_PASSWORD (alias tubeonly), then run ./gradlew :app:assembleRelease :app:lintRelease. The private signing key is not included in this source package.

Tests without a device: node tests/languages.cjs, node tests/page-scripts.cjs, tests/mini.cjs, tests/lists.cjs and tests/titles.cjs (require Playwright), and the Java tests in tests/, which need only a JDK.

Device integration tests: ./gradlew :app:connectedReleaseAndroidTest (requires a connected device and signing environment). The test checks dark launch, extension startup, local video playback, picture-in-picture, background audio, silent media notification, Android media-controller pause/resume and cleanup.
