# OnlyTube

OnlyTube is an Android browser for the mobile YouTube site. It includes uBlock Origin, keeps you signed in between sessions, and supports background audio with silent lock-screen media controls.

## Download and install

**[Download OnlyTube for Android](https://github.com/gatofile/OnlyTube/releases/latest)** · Android 8.0+

1. Download the APK to your Android device and open it.
2. If Android asks for permission, enable **Allow from this source** for the app that opened the APK.
3. Tap **Install**, then open OnlyTube.

If you used OnlyTube 1.6.1 or TubeTest, install the current version manually and sign in
once. It can sit alongside either older app. Starting in 1.7.2, OnlyTube downloads updates inside the app, verifies the APK checksum, package, version and signer, then opens Android’s installer. Open **You → Settings → OnlyTube settings → Check for updates** or long-press the launcher icon and choose **Settings**. Under **Automatic updates**, choose automatic downloads on unmetered networks or the default ask-first behavior. Android still requires your approval to install. Install over 1.7.1 to preserve sign-in.

## Settings

Open **You → Settings → OnlyTube settings** on the YouTube site, or long-press the launcher icon and choose **Settings**.

- **Sleep timer:** up to 24 hours or until the video ends. The sound fades over the last 30 seconds.
- **Appearance:** black theme, accent color, menu animations and 32 languages. OnlyTube follows YouTube's language unless you choose one.
- **Video:** default quality for Wi-Fi and mobile data, playback speed, brightness and volume swipes, hold for 2x speed, how far a double tap skips, the mini player and its corner, original titles instead of translated ones, like and dislike counts, audio only and hiding Shorts.
- **Updates:** automatic checks, automatic downloads on unmetered networks, beta versions, and What's new for every version. A dot on **You** means that an update is ready. Interrupted downloads continue where they stopped.
- **Help:** reload the player, free up space, report a problem or restore the default settings. Freeing space and restoring defaults keep you signed in. The log for a report stays on your device until you share it.

If the browser closes unexpectedly, OnlyTube starts it again.

### Beta versions

Betas are published as [pre-releases](https://github.com/gatofile/OnlyTube/releases). Version 1.7.4 and older only find stable versions, so install your first beta manually over the current app. Then turn on **Beta updates** in OnlyTube settings to get the next ones.

## Open shared YouTube links

Starting in 1.7.4, a one-time **Enable links** popup takes you directly to Android's Open by default screen unless all four domains are already enabled. Choose Later to dismiss it permanently; the setting remains available any time.

Starting in 1.7.3, OnlyTube handles YouTube watch, Shorts, live, channel, playlist and youtu.be links. Open **You → Settings → OnlyTube settings → Open YouTube links by default**. In Android's settings, enable **Open supported links** and select youtube.com, www.youtube.com, m.youtube.com and youtu.be. If the official YouTube app already owns these domains, turn off its supported links first. Android requires the user's approval because OnlyTube is an independent app and cannot verify YouTube's domains. You can also use Android's share menu to send a YouTube link to OnlyTube.

On Home, tap the YouTube logo or pull down from the top of the feed to refresh.

See [GitHub Releases](https://github.com/gatofile/OnlyTube/releases) for the APK and its SHA-256 checksum.

## Technical details

| Component | Technology |
| --- | --- |
| App code | Java 17 |
| Bundled dependencies | Kotlin standard library |
| Browser engine | Mozilla GeckoView 160 |
| Content blocker | uBlock Origin 1.76.0 WebExtension |
| Build system | Gradle 9.6.0, Android Gradle Plugin 9.4.0, Android SDK 37.2 |
| Android package | `app.onlytube` |

## Build from source

Install JDK 17 or later, Android SDK Platform 37.2 and Android Build Tools
36.0.0. Set `ANDROID_HOME` to your SDK directory and run the Gradle wrapper
from the repository root.

```sh
./gradlew :app:assembleDebug
```

On Windows, run `gradlew.bat :app:assembleDebug`. Gradle writes the APK to
`app/build/outputs/apk/debug/`. See the [app notes](README.txt) for release
signing and device tests. GitHub release signing is documented in [RELEASING.md](RELEASING.md).

## License

The application source is licensed under the [GNU GPL v3](LICENSE).
See [Third-party notices](THIRD_PARTY_NOTICES.txt) for bundled components and
their licenses.

## About

OnlyTube is an independent app, unaffiliated with YouTube or OnlyFans.
