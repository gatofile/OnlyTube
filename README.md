# OnlyTube

OnlyTube is an Android browser for the mobile YouTube site. It includes uBlock Origin and SponsorBlock, keeps you signed in between sessions, and plays on in the background with silent lock-screen media controls.

- **Mini player:** pull a video down, or go back, and it plays on in the corner. Swipe it out at its side or down to close it, up or a tap opens it again.
- **Picture-in-picture** when you leave the app while a video plays.
- **Brightness and volume:** in fullscreen, swipe up or down on the left or right side of the video. The middle and the outer edges leave fullscreen.
- **Zoom:** in fullscreen, two fingers make the video larger, up to five times, and one finger moves the picture.
- **Comments:** like, dislike and reply below a comment act at once, without a menu. The box for a reply stays right above the keyboard.
- **Double tap to skip** 5 to 60 seconds, as far as you choose.
- **Your place is kept:** Home, searches and the videos below a video stay as they were when you come back.
- **Sleep timer, audio only, default quality, black theme** and more, all in the settings.

## Download and install

**[Download OnlyTube for Android](https://github.com/gatofile/OnlyTube/releases/latest)** · Android 8.0+

1. Download the APK to your Android device and open it.
2. If Android asks for permission, enable **Allow from this source** for the app that opened the APK.
3. Tap **Install**, then open OnlyTube.

Install a new version over the current one to stay signed in.

### Updates

OnlyTube looks for a new version when it opens and downloads it inside the app. It checks the checksum, package, version and signer, then opens Android's installer. Android always asks you before it installs. To look yourself, open **You → Settings → OnlyTube settings → More settings → Check for updates**.

- **From 1.7.2 or later, and from every beta:** the app finds the newest version by itself.
- **From 1.7.0 or 1.7.1:** install the newest version by hand, over the current one.
- **From 1.6.1 or TubeTest:** install the newest version by hand and sign in once. It can sit alongside either older app.

## Settings

Open **You → Settings → OnlyTube settings** on the YouTube site, or long-press the launcher icon and choose **Settings**.

- **Sleep timer:** up to 24 hours or until the video ends. The sound fades over the last 30 seconds.
- **Appearance:** black theme, accent color, menu animations and 32 languages. OnlyTube follows YouTube's language unless you choose one.
- **Video:** default quality for Wi-Fi and mobile data, playback speed, brightness and volume swipes, hold for 2x speed, how far a double tap skips, the mini player and its corner, original titles instead of translated ones, like and dislike counts, audio only and hiding Shorts.
- **Updates:** automatic checks, automatic downloads on unmetered networks, beta versions, and What's new for every version. A dot on **You** means that an update is ready. Interrupted downloads continue where they stopped.
- **Help:** reload the player, free up space, report a problem or restore the default settings. Freeing space and restoring defaults keep you signed in.

If the browser closes unexpectedly, OnlyTube starts it again.

### Report a problem

**OnlyTube settings → Report a problem** collects the app version, phone model, settings, recent crashes and a log of what OnlyTube did. Tap **What is in the report** to read it. The log stays on your phone and holds no names of videos or lists, searches, links or accounts. Nothing is sent until you choose where:

- **Save to Downloads** puts the report with the whole log in a `.txt` file in the Downloads folder. On Android 8 and 9 you choose the folder.
- **Share** sends the report with another app, with the newest part of the log.
- **Open GitHub** opens a new issue with the report filled in. Issues are public and need a free GitHub account. Very long logs are cut to the newest part.

### Beta versions

Turn on **Beta updates** in OnlyTube settings to get new things early, as [pre-releases](https://github.com/gatofile/OnlyTube/releases). When the stable version that follows is out, the app offers you that one. Turn the switch off to get only stable versions from then on. Versions 1.7.2 to 1.7.4 find only stable versions.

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
