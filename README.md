# Tentako

The free and open source alternative to the GitHub mobile app: fast, no forced Copilot tab, no
tracking, and the things people have asked GitHub for over the years.

**Status: 1.1.** Writing to GitHub has had little testing with real accounts so
far, so please report what breaks.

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
  CI status, any search

  <img src="docs/screenshots/widgets.png" width="300" alt="Contribution graph, inbox and shortcut widgets">
- **Inbox:** "needs you" first, swipe for done or read, long press to select several, mute,
  filters, undo, snooze, works offline, system notifications with reply and actions
- **Several accounts:** switch at the top of the You tab, and one inbox for all of them
- **Home feed:** activity of the people and repositories you follow, as its own optional tab
- **Issues:** lists with GitHub's search syntax, a triage queue, issue forms, comments, reactions,
  labels, assignees, milestones, sub-issues and blocking, close, lock, pin, transfer
- **Pull requests:** diff with viewed files, side by side view and expandable context, line
  comments and suggestions, reviews, merge, auto-merge and merge queue, revert, draft and ready, create a pull request
- **Code and repositories:** browse, edit, rename, move and upload files (several in one commit),
  branches, tags, history, blame, download as ZIP, create releases, star, watch, fork, create a repository, settings
- **Search:** repositories, issues and pull requests, code, commits, discussions and people
- **Actions:** runs, logs, re-run, cancel, approve deployments, start workflows with inputs
- **Discussions, gists, profiles:** read and write discussions, create and edit gists and comment
  on them, edit your profile, follow people
- **Wiki, projects, security, insights:** read wikis, move cards on project boards, see
  Dependabot, code scanning and secret alerts, commit activity and traffic
- **Stars:** your stars and star lists, new and rising repositories by language
- **App lock** with fingerprint, face or screen lock
- **Copilot, only if you want it:** off by default; when on, hand an issue to the Copilot agent,
  ask Copilot for a review, open Copilot chat, see its pull requests. It never gets a tab
- **Markdown** with SVG images, Mermaid and LaTeX; relative or exact dates
- **Links:** github.com links open in the app (share them or allow Tentako under "Open by default")
- **Demo mode**, so you can look around without an account

Everything that changes something on GitHub can be undone for a few seconds and is sent once,
even if you close the app.
See the [roadmap](docs/ROADMAP.md) for what is missing compared to github.com.

## Install

- **GitHub:** download the APK from [Releases](https://github.com/ProfessorEngineergit/tentako/releases)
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

Screenshots of every screen in demo mode, dark, light, German, tablet and large text, without a
device: `./gradlew :app:testFdroidDebugUnitTest -Pscreenshots` (they land in
`app/build/outputs/roborazzi`). CI also runs the minified release build on an emulator.

There are two flavors: `fdroid` stays free of proprietary libraries, `play` is for Google Play.

## Plans

See the [roadmap](docs/ROADMAP.md).

## Contributing

Issues and pull requests are welcome. For larger changes, please open an issue first.

## License

[GPL-3.0](LICENSE). Tentako is an independent project and is not affiliated with or endorsed by GitHub.
