# Contributing to Tentako

Thanks for helping. Small fixes are welcome straight away; for larger changes, please open an issue
first so we can agree on the approach before you spend time on it.

## Getting started

1. Install Android Studio (it brings a JDK and the Android SDK).
2. Clone the repository and open it in Android Studio, or build from a terminal:

   ```bash
   ./gradlew :core:test :app:assembleFdroidDebug
   ```

3. Install the app on a device or emulator and tap **Try with demo data**. Demo mode needs no
   account and never talks to GitHub, so it is the quickest way to work on the interface.

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains how the code is laid out and where a change
belongs.

## Before you open a pull request

- `./gradlew :core:test :app:testFdroidDebugUnitTest :app:assembleFdroidDebug :app:assemblePlayDebug :app:lintFdroidDebug` passes.
- New logic that does not need Android lives in `core` and has a test there.
- Every text a user can read is in `res/values/strings.xml` **and** has a German translation in
  `res/values-de/strings.xml`. If you cannot translate, leave the English text there and say so in
  the pull request; someone will help.
- Anything that changes data on GitHub goes through the `Outbox` (see the architecture notes), so
  it can be undone, survives the app being closed and is never sent twice.
- The `fdroid` flavor must stay free of proprietary libraries. Code that needs Google services goes
  into `app/src/play`.
- Screenshots in the pull request for visual changes, in light and dark.

## When it gets released

There is one release a week, on Sunday. The first one is January 10, 2027.

- **08:00 UTC:** cutoff. What is reported or merged by then has a good chance to make it in. Bigger
  things can take longer.
- **13:00 UTC:** release.

If something is really broken, the fix does not wait for Sunday. F-Droid has new versions a few days
later.

## Style

- Kotlin official style, four spaces, no wildcard imports.
- Names say what something is; comments say why, in plain sentences.
- Texts in the app are short and friendly. Say what happened and what the person can do, without
  jargon or blame. The German texts use "du".
- Material 3 components first. Colors come from the theme; GitHub's state colors are in
  `LocalStateColors`.

## Reporting problems

One sentence is enough to start, I ask if something is missing. For a crash, the steps to get there and
your Android version help most. Never post your access token, not even a part of it.

## License

By contributing you agree that your contribution is licensed under the
[GPL-3.0](LICENSE), like the rest of the project.
