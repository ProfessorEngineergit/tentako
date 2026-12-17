# Tentako

A free and open source Android client for GitHub, built for people who want to get real work done on a phone.

**Status: early development.** It runs, but it is not ready for daily use and there is no release yet.

<p>
  <img src="docs/screenshots/inbox.png" width="260" alt="Inbox with unread notifications">
  <img src="docs/screenshots/detail.png" width="260" alt="Pull request with an SVG badge, task list, table and comments">
</p>

## What works today

- **Inbox:** "needs you" first, swipe for done or read, filters, undo, snooze, works offline,
  system notifications with actions
- **Issues:** lists with GitHub's search syntax, a triage queue, issue forms, comments, reactions,
  labels, assignees, milestones, close, lock, pin, transfer
- **Pull requests:** diff with viewed files and side by side view, line comments and suggestions,
  reviews, merge and auto-merge, draft and ready, create a pull request
- **Code and repositories:** browse, edit and upload files, branches, tags, history, releases,
  star, watch, fork, create a repository, repository settings
- **Actions:** runs, logs, re-run, cancel, approve deployments, start workflows with inputs
- **Discussions, gists, profiles:** read and write discussions, create and edit gists, edit your
  profile, follow people
- **Markdown** with SVG images, Mermaid and LaTeX; relative or exact dates
- **Your layout:** default, maintainer or minimal layout, choose and order tabs, settings with search
- **Widgets:** contribution graph, inbox, reviews, pull requests, CI status, a search, with a builder
- **Links:** github.com links open in the app (share them or allow Tentako under "Open by default")
- **Demo mode**, so you can look around without an account

Everything that changes something on GitHub can be undone for a few seconds and is sent once,
even if you close the app. Writing to GitHub has not been tested much with real accounts yet.
See the [roadmap](docs/ROADMAP.md) for what is missing compared to github.com.

## Sign in

Paste a classic personal access token with the `notifications`, `repo`, `read:org`, `user`, `gist`
and `workflow` scopes. Tentako does not ask for `delete_repo`: deleting a repository opens GitHub's
settings page.
The token is encrypted with a key from the Android Keystore and sent to GitHub only.

Browser sign-in (OAuth device flow) is built in and needs a client ID. To enable it in your own
build, register an OAuth app on GitHub with device flow turned on and set
`tentako.githubClientId` in `gradle.properties`.

Note that Markdown images load from the hosts named in the text, so those hosts can see your IP address.

## Build

You need Android Studio (or JDK 21 and the Android SDK).

```bash
./gradlew :core:test :app:assembleFdroidDebug
```

There are two flavors: `fdroid` stays free of proprietary libraries, `play` is for Google Play.

## Plans

See the [roadmap](docs/ROADMAP.md).

## Contributing

Issues and pull requests are welcome. For larger changes, please open an issue first.

## License

[GPL-3.0](LICENSE). Tentako is an independent project and is not affiliated with or endorsed by GitHub.
