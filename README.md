# OnlyTube

OnlyTube is an Android browser for the mobile YouTube site. It includes uBlock Origin, keeps you signed in between sessions, and supports background audio with silent lock-screen media controls.

## Download and install

**[Download OnlyTube for Android](https://github.com/gatofile/OnlyTube/releases/latest)** · Android 8.0+

1. Download the APK to your Android device and open it.
2. If Android asks for permission, enable **Allow from this source** for the app that opened the APK.
3. Tap **Install**, then open OnlyTube.

If you used OnlyTube 1.6.1 or TubeTest, install the current version manually and sign in
once. It can sit alongside either older app. Starting in 1.7.2, OnlyTube downloads updates inside the app, verifies the APK checksum, package, version and signer, then opens Android’s installer. Open **You → Settings → OnlyTube settings → Check for updates** or long-press the launcher icon and choose **Settings**. Under **Automatic updates**, choose automatic downloads on unmetered networks or the default ask-first behavior. Android still requires your approval to install. Install over 1.7.1 to preserve sign-in.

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
