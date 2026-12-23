# Roadmap

## Goal

Everything you do on github.com, on a phone, without switching to the browser and turning it
sideways: create a repository, edit a file, review and merge, re-run a workflow. GitHub's own app
covers a fraction of that. Tentako aims for all of it, with the known problems fixed, and lets you
shape the app the way you work.

Vote counts are from
[GitHub Community, category Mobile](https://github.com/community/community/discussions/categories/mobile),
as of December 2026.

## What github.com offers, and how much of it Tentako has

As of December 2026. ✅ native in the app · 🟡 partly · 🌐 opens the web page · ❌ missing

| Area on github.com | State | In the app | Missing |
|---|---|---|---|
| Home feed (activity of people and repositories you follow) | ✅ | Feed of followed people and repositories, as an optional tab | Filters by event type |
| Notifications | ✅ | Inbox with "needs you" first, filters, swipe for done and read, multi-select, mute, undo, snooze, offline cache, background checks with system notifications and reply for every signed-in account, one inbox for all accounts | Push via UnifiedPush |
| Issues | ✅ | Lists with GitHub's query syntax, triage queue, issue forms and templates, comments, reactions, labels, assignees, milestone, issue type, creating and editing labels and milestones, saved drafts, close as not planned or duplicate, lock, pin, transfer, delete, hide comments, subscribe, sub-issues, blocked by and blocking | Edit history |
| Pull requests | ✅ | Header with branches, checks and reviewers, diff with viewed files, file filter, whitespace, side by side when wide; line and multi-line comments, suggestions, reviews, resolving threads, merge, auto-merge, update branch, draft and ready, request reviewers, create from a branch or compare, merge queue, revert, filter files by type | Dismissing reviews, committing suggestions |
| Code | ✅ | Repository browser, branches and tags, highlighting, history, edit, create, rename, move and delete files, upload several files in one commit, blame, download as ZIP, bookmarks for files and folders |  |
| Repositories | ✅ | Overview with README, star, watch, fork, create (also from a template), settings and features, topics, collaborators | Branch rules, webhooks, Pages, secrets and deleting open the web page (on purpose) |
| Releases | ✅ | List and detail with notes and assets, create a release (generated notes, draft, pre-release), download assets, notifications for starred or chosen repositories | Editing releases, uploading assets |
| Actions | ✅ | Runs with GitHub's filter text, jobs, logs with ANSI colours and groups, annotations, artifacts, re-run (all, failed, one job, with debug logging), cancel, approve deployments, delete logs and runs, workflows, enable and disable, start with inputs | Environments, variables and secrets (web) |
| Search | ✅ | Repositories, issues and pull requests, code, commits, discussions, users | Saved searches across devices |
| Discussions | ✅ | List, read, comment, reply, mark answer, vote, start a discussion, poll results, labels | |
| Gists | ✅ | List, read, create, edit, star, fork, revisions, comments | |
| Profiles and organisations | ✅ | Profile with README, pinned and popular repositories, contribution graph, followers, following, organisations and members, follow, edit your profile, status | Achievements, sponsoring |
| Wiki | 🟡 | Read pages with links between them and the sidebar ([146 votes](https://github.com/orgs/community/discussions/9566)) | Editing (no API; opens the web page) |
| Projects | ✅ | Your projects and those of a repository, organization or person, as boards and tables with their fields, long press a card to move it; project and status on issues and pull requests | Roadmap view |
| Explore, Trending, Topics | 🟡 | Explore tab with search, your repositories, your stars with search, star lists you can create and fill, new and rising repositories by language | GitHub's own trending list (no API), collections |
| Security (Dependabot, code scanning, advisories) | ✅ | Dependabot, code scanning and secret scanning alerts per repository | Dismissing alerts, advisories |
| Insights (traffic, contributors over time) | ✅ | Commit activity, views and clones, top contributors | Dependency graph, network |
| Copilot | 🟡 | Off by default. When on: assign an issue to the Copilot agent, request a Copilot review, open Copilot chat, list the agent's pull requests; never a tab | Following the agent's session live (no API) |
| Packages, Sponsors, Marketplace, Codespaces | ❌ | | Not planned for now |
| Accounts | ✅ | Several github.com accounts, switch at the top, combined inbox; token or browser sign-in | GitHub Enterprise Server, later Forgejo and GitLab |

### Beyond github.com

- ✅ Layouts: default, maintainer (dashboard across your repositories) and minimal; choose and
  order the tabs, bottom bar, rail, top tabs or drawer
- ✅ Settings with search, previews and grouped cards; backup and restore
- ✅ Widgets with a builder: contribution graph (several users), inbox, reviews, pull requests,
  CI status, a search as a list, Actions, badge counts
- ✅ Markdown with SVG images, Mermaid and LaTeX
  ([57 votes](https://github.com/orgs/community/discussions/41372))
- ✅ Exact dates ([232 votes](https://github.com/orgs/community/discussions/5972)), choose which
  links open in the app ([109 votes](https://github.com/orgs/community/discussions/10108)), no AI tab
  ([140 votes](https://github.com/orgs/community/discussions/189689))
- ✅ Every change goes through an outbox: undo, survives closing the app, never sent twice
- ✅ App lock with fingerprint, face or screen lock
- ✅ Demo mode without an account, German and Simplified Chinese translations, language picker

## Known gaps in what is there

- Accounts signed in with 1.0 lack the `security_events` and `project` permissions, and accounts
  signed in before 1.0 also `user`, `gist` and `workflow`; sign in again for security alerts,
  projects, gists, profile edits, following and workflow files
- "Ask before sending" and "density" do not apply on every screen yet
- Images in READMEs of private repositories do not load; light and dark image variants are ignored
- Widget sizes other than the graph may be too tight at their smallest
- Not tested yet with real accounts: most writes, Copilot assignment, several accounts, browser
  sign-in with the official client ID
- Not tested on a real device: widgets on a home screen, TalkBack, surviving being closed in the
  background (current screen, pending sign-in)
- Two panes on tablets and foldables exist for lists with their thread and in the diff, not everywhere yet

## Next

1. Test every write with a real account and fix the bugs that turn up
2. GitHub Enterprise Server
3. UnifiedPush with a self-hostable relay
4. Two panes on tablets and foldables
5. Saved replies, comment edit history, dismissing reviews

## Before a release

- Signing key (kept by the maintainer) and the release workflow's secrets
- OAuth client ID for browser sign-in in official builds
- Store texts and screenshots are in `fastlane/metadata/android`; screenshots come from the
  screenshot tests

## Principles

- Native for daily work, the real web page (in your browser) for rare and complex settings
- Nothing you did not ask for in the navigation, Copilot included
- No tracking

## Not possible through GitHub's public API

Instant push straight from GitHub, attaching files to issues, reading job summaries, approving
GitHub sign-ins, and voting in discussion polls. Tentako cannot offer these as long as there is no API.
