<p align="center">
  <img src="docs/screenshots/showcase.webp" width="420" alt="Tentako in action: pull to refresh, swipe a notification away, arrange tabs, hold to merge">
</p>

# Tentako

The free and open source alternative to the GitHub mobile app: fast, no forced Copilot tab, no
tracking, and the things people have asked GitHub for over the years.

**Status: 1.6.** Writing to GitHub has had little testing with real accounts so
far, so please open an issue if you find a bug.

<p>
  <img src="docs/screenshots/arrange.gif" width="260" alt="Dragging tabs into and out of the tab bar">
  <img src="docs/screenshots/inbox.png" width="260" alt="Inbox with unread notifications">
  <img src="docs/screenshots/detail.png" width="260" alt="Pull request with an SVG badge, task list, table and comments">
  <img src="docs/screenshots/diff.png" width="260" alt="Files changed with a review conversation">
</p>

## What currently works

- **Make it yours:** long press the tab bar and drag tabs around, pull new ones in or throw
  them out. Pick a default, maintainer or minimal layout, bottom bar, rail or drawer
- **Widgets** you put together yourself: contribution graph, inbox, reviews, pull requests,
  CI status, any search. The settings list the ones on your home screen and add new ones

  <img src="docs/screenshots/widgets.png" width="300" alt="Contribution graph, inbox and shortcut widgets">
- **Inbox:** "needs you" first, swipe for done or read (the row crumbles into a coloured grid you
  can tune), long press to select several, mute, filters, undo, snooze, works offline, system
  notifications with reply and actions
- **Several accounts:** switch at the top of the You tab, and one inbox for all of them.
  GitHub Enterprise Server accounts work too (sign in with a token)
- **Home feed:** activity of the people and repositories you follow, as its own optional tab
- **Issues:** lists with GitHub's search syntax, a triage queue, issue forms, comments, reactions,
  labels and milestones (create and edit them too), assignees, sub-issues and blocking, close, lock, pin, transfer
- **Pull requests:** diff with viewed files, side by side view and expandable context, line
  comments and suggestions, saved replies, reviews, hold to merge, auto-merge and merge queue, revert, draft and
  ready, create a pull request. The diff opens where you stopped reading
- **Code and repositories:** browse, bookmark, edit, rename, move and upload files (several in one commit),
  branches, tags, history, blame, download as ZIP, create releases (and get the APK that fits your phone), star,
  watch, fork, create a repository, settings
- **Search:** repositories, issues and pull requests, code, commits, discussions and people
- **Actions:** runs, logs, re-run, cancel, approve deployments, start workflows with inputs, follow a
  running run as a live notification (a Live Update on Android 16)
- **Discussions, gists, profiles:** read and write discussions, create and edit gists and comment
  on them, edit your profile, follow people
- **Wiki, projects, security, insights:** read wikis, find the projects of a repository or organization and move their cards, see
  Dependabot, code scanning and secret alerts, commit activity and traffic
- **Stars:** search your stars, make star lists and sort repos into them, rename and delete them, new and rising repositories by language,
  notifications about new releases of all your stars, chosen lists or single repositories
- **Languages:** English, German and Simplified Chinese, chosen in settings or per app on Android 13+. Translations live in `app/src/main/res/values-*/` and corrections are very welcome
- **App lock** with fingerprint, face or screen lock
- **Copilot, only if you want it:** off by default; when on, hand an issue to the Copilot agent,
  ask Copilot for a review, open Copilot chat, see its pull requests. It never gets a tab
- **Markdown** with SVG images, Mermaid and LaTeX; relative or exact dates
- **Links:** github.com and gist links open in the app (share them or allow Tentako under "Open by default")
- **Demo mode** with made-up data, and a **guest mode** for public repositories without an account
  (GitHub allows 60 requests an hour without one)

Everything that changes something on GitHub can be undone for a few seconds and is sent once,
even if you close the app.
See the [roadmap](docs/ROADMAP.md) for what is missing compared to github.com.

## Install

- **GitHub:** download the APK from [Releases](https://github.com/ProfessorEngineergit/tentako/releases). It tells you when a new version is out and updates itself
- **F-Droid:** search for "Tentako" once it is listed

F-Droid signs its builds with its own key, so the two cannot update each other. Uninstall one
before installing the other (your data is not moved).

## Sign in

Sign in with your browser, or paste a classic personal access token with the `notifications`, `repo`, `read:org`, `user`, `gist`,
`workflow`, `security_events` and `project` scopes (`security_events` lets the Security screen list
alerts of private repositories, `project` lets you move cards on project boards). Tentako does not ask for `delete_repo`: deleting a repository opens GitHub's
settings page.
The token is encrypted with a key from the Android Keystore and sent to GitHub only.

Browser sign-in (OAuth device flow) is built in. The official builds use Tentako's own OAuth app
(its client ID is public and set in `gradle.properties`). To use your own, register an OAuth app on
GitHub with device flow turned on and change `tentako.githubClientId` there.

Note that Markdown images load from the hosts named in the text, so those hosts can see your IP address.

## Build

You need Android Studio (or JDK 21 and the Android SDK).

```bash
./gradlew :core:test :app:assembleFdroidDebug
```

Screenshots of every screen in demo mode, dark, light, German, Chinese, tablet and large text, without a
device: `./gradlew :app:testFdroidDebugUnitTest -Pscreenshots` (they land in
`app/build/outputs/roborazzi`). CI also runs the minified release build on an emulator.

There are two flavors: `fdroid` stays free of proprietary libraries, `play` is for Google Play.

## Plans

See the [roadmap](docs/ROADMAP.md).

## Contributing

Issues and pull requests are welcome. For larger changes, please open an issue first.

### Contributors

A big thank you to [lone-blank](https://github.com/lone-blank), who had 9 ideas, all of which I implemented, and found
4 bugs.

## License

[GPL-3.0](LICENSE). Tentako is an independent project and is not affiliated with or endorsed by GitHub.
