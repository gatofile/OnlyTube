# OnlyTube

OnlyTube is an Android browser for the mobile YouTube site. It includes uBlock Origin, keeps you signed in between sessions, and supports background audio with silent lock-screen media controls.

## Download and install

**[Download OnlyTube v1.6.1 for Android](https://github.com/gatofile/OnlyTube/releases/download/OnlyTube-1.6.1/OnlyTube-1.6.1.apk)** · Android 8.0+ · 257 MB

1. Download the APK to your Android device and open it.
2. If Android asks for permission, enable **Allow from this source** for the app that opened the APK.
3. Tap **Install**, then open OnlyTube.

See [GitHub Releases](https://github.com/gatofile/OnlyTube/releases) for the APK and its SHA-256 checksum.

## Technical details

| Component | Technology |
| --- | --- |
| App code | Java 17 |
| Bundled dependencies | Kotlin standard library |
| Browser engine | Mozilla GeckoView 160 |
| Content blocker | uBlock Origin 1.76.0 WebExtension |
| Build system | Gradle 9.3.1, Android Gradle Plugin 9.1.1, Android SDK 37 |
| Android package | `app.tubeonly` |

## Build from source

Install JDK 17 or later, Android SDK Platform 37 and Android Build Tools
36.0.0. Set `ANDROID_HOME` to your SDK directory and run the Gradle wrapper
from the repository root.

```sh
./gradlew :app:assembleDebug
```

On Windows, run `gradlew.bat :app:assembleDebug`. Gradle writes the APK to
`app/build/outputs/apk/debug/`. See the [app notes](README.txt) for release
signing and device tests.

## License

The application source is licensed under the [GNU GPL v3](LICENSE).
See [Third-party notices](THIRD_PARTY_NOTICES.txt) for bundled components and
their licenses.

## About

OnlyTube is an independent app, unaffiliated with YouTube or OnlyFans.
