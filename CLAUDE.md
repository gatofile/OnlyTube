# OnlyTube: rules and things to know

OnlyTube is an Android app that shows YouTube (`m.youtube.com`) in GeckoView, with built-in extensions. The repository is **public**.

## How to work

- All work goes straight into `main`. No pull requests and no other branches, also when the session's own setup names one.
- Read the request, do it completely, and look for the real cause of a fault instead of hiding it. Say plainly what could not be checked.
- Texts for the owner are short and in plain words. When a version is published, give the link and a list of what to test.
- Add a test for every fault that is fixed, where that is possible.
- Never commit a signing key, password, email address or other private detail.

## Wishes of the owner that must stay true

- Home never refreshes by itself, also not when a video is left. Only pulling it down or tapping Home does that.
- A video opened again from the mini player has the same page: the same videos below it, at the same place.
- The mini player is in the right corner by default, and there is a setting for the left. Thrown out to its own side or down, it closes. Up or a tap opens the video.
- Brightness and volume swipes work only in fullscreen (either kind), on the sides of the video, and never move the video as if to close it. The outer 10 % on the left and right are like the middle, so that leaving fullscreen is easy. Without fullscreen a swipe down anywhere on the video pulls it down.
- In fullscreen two fingers make the video larger and one finger moves it then, but brightness and volume stay on the sides.
- Like, dislike and reply below a comment act at once, without YouTube's menu.
- Battery matters: no timers or observers that work while nothing happens, and none while the app is not seen.
- No Android Auto.
- Buttons and dialogs look like those of the owner's other app, OnlyFy (`gatofile/onlyfy`): 14 dp for buttons, 24 dp for dialogs.

## Where things are

- `app/src/main/java/app/tubeonly/`: the app. `MainActivity` (screens and settings), `PhoneUiBridge` (messages to and from the page), `VideoSwipes` (brightness and volume), `VideoChoices`, `TubeDialog`, `SettingsList`, `Update*` (updates from GitHub releases).
- `app/src/main/assets/appearance/`: our scripts on YouTube's page.
  - `player-hook.js` and `lists.js` run in the page's own world, before YouTube. `lists.js` keeps Home, searches and the pages of videos as they were.
  - The others are content scripts and share `globalThis.onlytubePage`: `mini.js` (mini player, pulling a video down, back gesture), `motion.js` (movement, `page.fullscreen()`, `page.onSide()`), `video.js` (quality, speed, swipes), `zoom.js` (larger video in fullscreen), `comments.js` (like, dislike and reply below a comment; the looks of the box for a reply are in `look.css`), `home-refresh.js`, `titles.js`, `settings.js`, `theme.js`.
- `app/src/main/assets/languages/`: every new text of the app needs a translation in all of them. `tests/languages.cjs` checks it.
- `ublock/`, `sponsorblock/` and `background/` in the assets are other people's extensions. Do not change them without need.

When the keyboard opens, the page keeps its height and only `visualViewport` gets smaller: what is fixed to the bottom is then behind the keyboard.

Good to know about YouTube's page: the page of a video comes from `/watch?...&pbj=1` as JSON with one part per line, and YouTube reads it line by line. More videos come from `youtubei/v1/next`. Besides real fullscreen it has a fullscreen of its own (`faux-fullscreen` on the body).

## Versions

- Names are `1.8.YYYYMMDD.NNNb`. The `b` means pre-release: it is published with `--prerelease --latest=false`, and the latest stable release stays the latest.
- Without the `b` it is a stable release and becomes the latest: the workflow sees that from the name, and `update-history.py` needs `--stable`. Its notes tell everything since the last stable release, in at most 1500 characters. Users of a beta get it because its `versionCode` is higher.
- The owner wants only 1.8.20261226.007 and what came later on the releases page, with the tags of the older ones kept. A cloud session is not allowed to delete releases, so the owner does that. `whats-new.json` keeps the notes of deleted versions, except 1.6.1.
- The owner says which number comes next. Otherwise it is the next one (`.005b`, `.006b`).

## Tests

Run all of them before publishing. They are independent, so run them at the same time:

- `node tests/<name>.cjs` for `lists`, `mini`, `page-scripts`, `languages` and `titles` (Playwright with Chromium)
- `tests/UpdateInfoTest.java`, `UpdateDownloadTest.java` and `YouTubeLinkTest.java`: compile them with `UpdateInfo`, `UpdateDownload` and `YouTubeLink` from the app, then run each class
- Three emulated phones, on GitHub (below)

Where it matters, also look at the real `m.youtube.com`: the copies of it in the tests are small.

## Publishing a version

1. Raise `versionCode` and `versionName` in `app/build.gradle`, and `version` in `app/src/main/assets/appearance/manifest.json` if a script there changed.
2. Write `release-notes/<version>.txt` (lines that begin with `• `, no full stop at the end), then run `python3 scripts/update-history.py <version>`, which puts it into `whats-new.json`.
3. Bring back the three phones: `git show b28e675:.github/workflows/device-lab.yml | sed 's/one, two, three, four, five, six/one, three, six/; s/on six devices/on three devices/' > .github/workflows/device-lab.yml`. One and six (a slower one) also do the menus. The owner wants three, not six: fewer phones run into download limits. Commit it with the work and push. The push starts them.
4. In a second commit, remove `device-lab.yml` again, rename `.github/workflows/build-release-<old version>.yml` to the new version, and replace the old version everywhere in it. Pushing that starts the build, the signing and the update tests. It publishes nothing yet.
5. Look at both runs every minute. If something fails, find the cause, fix it and run it again. Never skip or weaken a test to get through.
6. When the three phones and the `release` and `upgrade` jobs are all green, put `<run id of the build> yes` in `release-notes/go-ahead.txt`, commit and push. The run waits for that for 80 minutes, then publishes.
7. Check that the release is there, is a pre-release (or the latest one, for a stable version), and has its APK. Then remove `go-ahead.txt` and push.

If anything in the app changes after step 4, the phones and the build must run again on the new state.

## Signing key

GitHub signs the app by itself. The key is in the encrypted Actions secrets `ONLYTUBE_RELEASE_KEYSTORE_B64` and `ONLYTUBE_RELEASE_KEYSTORE_PASSWORD`, and the workflow checks the certificate. Secrets cannot be read back from GitHub, so the owner needs a backup of the key elsewhere: without it no update can be installed over the app. It must never be a file in this repository.
