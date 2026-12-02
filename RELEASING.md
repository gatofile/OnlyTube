# Publishing an OnlyTube update

1. Set a higher `versionCode` and update `versionName` in
   `app/build.gradle`. Keep the application ID `app.onlytube`.
2. Run `./gradlew :app:assembleRelease` without local signing credentials
   to build the unsigned APK. Create a draft GitHub release with a tag
   matching the version, such as `v1.7.1`, and attach the build as
   `OnlyTube-unsigned.apk`.
3. Run **Sign OnlyTube release** from the GitHub Actions tab on `main`
   and enter the draft's tag. The workflow uses the release signing key
   stored in GitHub Actions secrets and checks the resulting certificate.
   It attaches the signed APK and `update.json`.
4. Verify the draft contains those two assets, then publish it as the latest
   stable release. The app reads `/releases/latest/download/update.json`
   when checking for an update.

OnlyTube 1.7.0 introduced the current signing key and app ID. Install that
version or a later stable release manually when switching from 1.6.1 or
TubeTest.
