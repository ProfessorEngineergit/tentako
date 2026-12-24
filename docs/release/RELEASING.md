# Releasing

## Once

1. **Signing key.** Make one and keep it safe (a password manager and an offline copy). Losing it
   means people have to uninstall to get updates from GitHub releases.

   ```bash
   keytool -genkeypair -v -keystore tentako-release.jks -alias tentako -keyalg RSA -keysize 4096 -validity 10000
   ```

2. **Repository secrets** (Settings → Secrets and variables → Actions):
   `SIGNING_KEYSTORE` (the output of `base64 -w0 tentako-release.jks`), `SIGNING_STORE_PASSWORD`,
   `SIGNING_KEY_ALIAS` (`tentako`), `SIGNING_KEY_PASSWORD`.

3. **Browser sign-in.** Register an OAuth app (Settings → Developer settings → OAuth Apps), any
   homepage and callback URL, tick "Enable Device Flow". Its client ID is public: put it in
   `gradle.properties` as `tentako.githubClientId=...` so F-Droid builds have it too.

## Each release

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (and `de-DE`, `zh-CN`), at most 500 characters.
3. Merge to `main`, then tag: `git tag v1.0.0 && git push origin v1.0.0`.
   The Release workflow builds, signs and publishes the APK with a checksum.

## F-Droid

F-Droid builds the tag itself and compares the result with `tentako-v<version>.fdroid` from the GitHub
release. If both are the same, it ships that file with my signature, so people can switch between
GitHub and F-Droid without uninstalling. If they differ, F-Droid skips the version.

1. Make sure the tag exists and builds (`./gradlew :app:assembleFdroidRelease`).
2. Fork https://gitlab.com/fdroid/fdroiddata, copy
   `docs/fdroid/io.github.professorengineergit.tentako.yml` to `metadata/`, check it with `fdroid lint` and
   `fdroid build -v -l io.github.professorengineergit.tentako` if you have fdroidserver, and open a
   merge request. Reviews usually take days to weeks.
3. Name, descriptions, screenshots, icon and changelogs come from `fastlane/metadata/android`.
   Refresh the screenshots with `./gradlew :app:testFdroidDebugUnitTest -Pscreenshots`.
4. After that, new tags are picked up on their own (`UpdateCheckMode: Tags`).
