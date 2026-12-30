<p align="center">
  <img src="docs/screenshots/film.webp" width="800" alt="Tentako in action: a notification opens a pull request, a review, hold to merge, swiping the inbox, following a run live, arranging tabs, widgets and color themes">
</p>

<h1 align="center">Tentako</h1>

<p align="center">
  <b>Your GitHub inbox, reviews, code and Actions on Android.</b><br>
  Free and open source, no tracking.
</p>

<p align="center">
  <a href="https://github.com/ProfessorEngineergit/tentako/releases/latest"><img src="https://img.shields.io/github/v/release/ProfessorEngineergit/tentako?style=for-the-badge&label=Download%20APK&color=5b5bd6" alt="Download the latest APK"></a>
  <a href="https://f-droid.org/packages/io.github.professorengineergit.tentako/"><img src="https://img.shields.io/badge/Get%20it%20on-F--Droid-1976d2?style=for-the-badge&logo=fdroid&logoColor=white" alt="Get it on F-Droid"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/ProfessorEngineergit/tentako"><img src="https://img.shields.io/badge/Add%20to-Obtainium-2f8f5b?style=for-the-badge" alt="Add to Obtainium"></a>
</p>

> [!NOTE]
> **Help me get Tentako on Google Play!** Google wants 12 testers for 14 days first. [Join the group](https://groups.google.com/g/tentako-testers), then [join the test](https://play.google.com/apps/testing/io.github.professorengineergit.tentako). Questions go [here](https://github.com/ProfessorEngineergit/tentako/discussions/95).

<p align="center">
  <a href="#try-it-without-an-account">Try it without an account</a> ·
  <a href="#everything-it-can-do">All features</a> ·
  <a href="docs/ROADMAP.md">Roadmap</a> ·
  <a href="https://buymeacoffee.com/bahrian">Buy me a coffee</a>
</p>

## Why Tentako

I got fed up with GitHub's own app. Notifications sometimes never arrived, and there was too little I could change. So I built the one I wanted.

- **It tells you what needs you.** Review requests, mentions and assignments come first in the inbox. Swipe for done or read, snooze, mute, or reply right from the notification.
- **Real reviews.** Comment on lines, suggest changes, tick off files, pick up where you stopped reading. You hold the button to merge, so a stray tap does nothing.
- **Watch a run live.** Follow an Actions run in a notification, read the logs, run it again or approve a deployment.
- **Arrange it your way.** Drag tabs in and out, build your own widgets, pick a theme from GitHub's own colors to Catppuccin, Dracula and Nord.
- **It works offline.** What you opened before stays readable, and you can save whole repositories. Most changes can be undone for a few seconds, and they wait until you are back online.
- **It leaves you alone.** No ads, no analytics, no server of mine in between. Copilot is off until you turn it on, and it never gets a tab.

<p align="center">
  <img src="docs/screenshots/inbox.png" width="23%" alt="Inbox with the notifications that need you first">
  <img src="docs/screenshots/detail.png" width="23%" alt="Pull request with an SVG badge, task list, table and comments">
  <img src="docs/screenshots/diff.png" width="23%" alt="Files changed with a review conversation">
  <img src="docs/screenshots/widgets.png" width="23%" alt="Contribution graph, inbox and shortcut widgets">
</p>

## Install

You need Android 7 or newer. A new version comes out every Sunday at 13:00 UTC, really broken things get fixed sooner.

- **APK:** download it from the [latest release](https://github.com/ProfessorEngineergit/tentako/releases/latest). Tentako tells you when a new version is out and can update itself.
- **F-Droid:** [get it there](https://f-droid.org/packages/io.github.professorengineergit.tentako/) and F-Droid keeps it up to date. New versions arrive a few days later than here. It has the same signature as the APK, so one can update the other.
- **Obtainium:** [add Tentako](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium://add/https://github.com/ProfessorEngineergit/tentako) and let Obtainium handle the updates.
- **Google Play:** in closed testing. [Join the group](https://groups.google.com/g/tentako-testers), then [install it from Play](https://play.google.com/apps/testing/io.github.professorengineergit.tentako).

### Try it without an account

On the first screen, tap **Try the demo** to look around with made-up data. Nothing is sent to GitHub.

Or tap **Without account** to browse public repositories. GitHub allows 60 requests an hour that way.

### Sign in

Sign in with your browser, or paste a classic token. The token is encrypted on your phone and only sent to GitHub. [Which permissions Tentako asks for, and why](docs/SIGN-IN.md).

## Everything it can do

<details>
<summary><b>Show the full list</b></summary>

<br>

- **Simple or everything:** only here for the apps? The simple view shows new versions of the apps you follow, gets the right APK and helps you report a bug. It works without an account, and one tap at the top right brings everything back
- **Report a bug with a screenshot:** share it to Tentako, draw on it, black out what is nobody's business, send
- **Make it yours:** long press the tab bar and drag tabs around, pull new ones in or throw them out. Pick a default, maintainer or minimal layout, bottom bar, rail, top tabs or drawer
- **Themes:** light, dark or like the system, with the colors of your wallpaper, Tentako, GitHub (also dimmed, high contrast and colorblind) or an editor theme such as Catppuccin, Dracula, Gruvbox, Nord, Solarized or Tokyo Night
- **Widgets** you put together yourself: contribution graph, inbox, reviews, pull requests, CI status, any search. The settings list the ones on your home screen and add new ones
- **Inbox:** "needs you" first, swipe for done or read (the row crumbles into a colored grid you can tune), long press to select several, mute, filters, undo, snooze, works offline, system notifications with reply and actions. GitHub sends no push messages to other apps, so Tentako checks in the background, every 15 minutes unless you change it
- **Several accounts:** switch at the top of the You tab, and one inbox for all of them. GitHub Enterprise Server accounts work too (sign in with a token)
- **Home feed:** what is new since your last visit first, small things in one line, now and then a repository that fits your stars. Hold an entry to see less of it. The order is made on your phone and what you open never leaves it
- **Issues:** lists with GitHub's search syntax, a triage queue, issue forms, comments with photos and videos, reactions, statuses, labels and milestones (create and edit them too), assignees, sub-issues and blocking, close, lock, pin, transfer
- **Pull requests:** diff with viewed files, side by side view and expandable context, line comments and suggestions, saved replies, reviews, hold to merge, auto-merge and merge queue, revert, draft and ready, create a pull request. The diff opens where you stopped reading
- **Code and repositories:** browse, bookmark, edit, rename, move and upload files (several in one commit), branches, tags, history, blame, download as ZIP, create releases (and get the APK that fits your phone), star, watch, fork, create a repository, settings
- **Offline copies:** save a repository, then read and search all files of the branch without a connection
- **Search:** repositories, issues and pull requests, code, commits, discussions and people
- **Actions:** runs, logs, re-run, cancel, approve deployments, start workflows with inputs, follow a running run as a live notification (a Live Update on Android 16)
- **Discussions, gists, profiles:** read and write discussions, pinned ones right on the page of the repository, create and edit gists and comment on them, edit your profile, follow people
- **Wiki, projects, security, insights:** read wikis, find the projects of a repository or organization and move their cards, see Dependabot, code scanning and secret alerts, commit activity and traffic
- **Stars:** search your stars, make star lists and sort repos into them, rename and delete them, new and rising repositories by language, notifications about new releases of all your stars, chosen lists or single repositories
- **Translation:** turn issues, comments, discussions, releases and READMEs into your language. Off until you turn it on; with [Offline Translator](https://f-droid.org/packages/dev.davidv.translator/) the text never leaves your phone
- **Languages:** English, German, Simplified Chinese and Vietnamese (beta, thanks to [@WinterWolfVN](https://github.com/WinterWolfVN)), chosen in settings or per app on Android 13+. Translations live in `app/src/main/res/values-*/` and corrections are very welcome
- **App lock** with fingerprint, face or screen lock
- **Copilot, only if you want it:** off by default; when on, hand an issue to the Copilot agent, ask Copilot for a review, open Copilot chat, see its pull requests. It never gets a tab
- **Markdown** with SVG images, Mermaid and LaTeX; relative or exact dates
- **Links:** github.com and gist links open in the app (share them or allow Tentako under "Open by default")
- **Demo mode** with made-up data, and a **guest mode** for public repositories without an account (GitHub allows 60 requests an hour without one)

Most things that change something on GitHub can be undone for a few seconds. They are sent once, even if you close the app.

</details>

The [roadmap](docs/ROADMAP.md) compares Tentako with github.com, area by area, and says what is missing and what comes next.

## Help out

Something is broken? [Open an issue](https://github.com/ProfessorEngineergit/tentako/issues). Ideas and questions go into the [Discussions](https://github.com/ProfessorEngineergit/tentako/discussions). Pull requests are welcome too. For larger changes, please open an issue first. What is reported or merged by Sunday 08:00 UTC has a good chance to be in that day's release. [CONTRIBUTING.md](CONTRIBUTING.md) has the details.

If Tentako is useful to you, a star helps other people find it. And if you want to support my projects, you can [buy me a coffee](https://buymeacoffee.com/bahrian).

### Contributors

A big thank you to [lone-blank](https://github.com/lone-blank), who had 9 ideas, all of which I implemented, and found 4 bugs. Thanks also to [WinterWolfVN](https://github.com/WinterWolfVN) for Vietnamese and new icons, and to [PumpkinJui](https://github.com/PumpkinJui) for finding the missing emoji.

## Build

You need Android Studio (or JDK 21 and the Android SDK).

```bash
./gradlew :core:test :app:assembleFdroidDebug
```

<details>
<summary>Screenshots and flavors</summary>

<br>

Screenshots of every screen in demo mode, dark, light, German, Chinese, tablet and large text, without a device: `./gradlew :app:testFdroidDebugUnitTest -Pscreenshots` (they land in `app/build/outputs/roborazzi`). CI also runs the minified release build on an emulator.

There are three flavors. `fdroid` stays free of proprietary libraries, `github` is the same plus the built-in updater and is what you get from Releases, `play` is for Google Play.

</details>

## License

[GPL-3.0](LICENSE). Tentako is an independent project and is not affiliated with or endorsed by GitHub.
