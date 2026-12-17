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
| Home feed (activity of people and repositories you follow) | ❌ | | Everything |
| Notifications | ✅ | Inbox with "needs you" first, filters, swipe for done and read, undo, snooze, offline cache, background checks with system notifications | Multi-select, muting a thread from the inbox, push via UnifiedPush |
| Issues | ✅ | Lists with GitHub's query syntax, triage queue, issue forms and templates, comments, reactions, labels, assignees, milestone, issue type, close as not planned or duplicate, lock, pin, transfer, delete, hide comments, subscribe | Sub-issues, edit history, managing labels and milestones themselves |
| Pull requests | ✅ | Header with branches, checks and reviewers, diff with viewed files, file filter, whitespace, side by side when wide; line and multi-line comments, suggestions, reviews, resolving threads, merge, auto-merge, update branch, draft and ready, request reviewers, create from a branch or compare | Expanding context in the diff, dismissing reviews, committing suggestions |
| Code | ✅ | Repository browser, branches and tags, highlighting, history, edit and create files, delete files, upload | Renaming or moving files, blame, SVG files in the viewer; upload makes one commit per file |
| Repositories | ✅ | Overview with README, star, watch, fork, create (also from a template), settings and features, topics, collaborators, delete | Branch rules, webhooks, Pages and secrets open the web page (on purpose, rarely used) |
| Releases | 🟡 | List and detail with notes and assets | Creating and editing releases |
| Actions | ✅ | Runs with GitHub's filter text, jobs, logs with ANSI colours and groups, annotations, artifacts, re-run (all, failed, one job, with debug logging), cancel, approve deployments, delete logs and runs, workflows, enable and disable, start with inputs | Environments, variables and secrets (web) |
| Search | 🟡 | Repositories, issues and pull requests, code, users | Commits, discussions |
| Discussions | ✅ | List, read, comment, reply, mark answer, vote, start a discussion, poll results | |
| Gists | 🟡 | List, read, create, edit, star, fork, revisions | Comments on gists |
| Profiles and organisations | ✅ | Profile with README, pinned and popular repositories, contribution graph, followers, following, organisations and members, follow, edit your profile, status | Achievements, sponsoring |
| Wiki | 🌐 | | Reading and editing ([146 votes](https://github.com/orgs/community/discussions/9566)) |
| Projects | 🟡 | Project and status shown on issues and pull requests | Boards and tables themselves |
| Explore, Trending, Topics | 🟡 | Explore tab with search and your repositories | Trending, topics, collections |
| Security (Dependabot, code scanning, advisories) | ❌ | | Everything |
| Insights (traffic, contributors over time) | ❌ | Contributors list | Graphs |
| Packages, Sponsors, Marketplace, Codespaces, Copilot | ❌ | | Not planned for now; Copilot stays out on purpose |
| Accounts | 🟡 | One github.com account, token or browser sign-in | Several accounts, GitHub Enterprise Server, later Forgejo and GitLab |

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
- ✅ Demo mode without an account, German translation

## Known gaps in what is there

- Sign-in asks for `notifications repo read:org read:user` only. Creating, editing and starring
  gists needs `gist`, editing your profile `user`, following `user:follow`, editing files under
  `.github/workflows` `workflow`, and deleting a repository `delete_repo`. These fail today.
- "Ask before sending" and "density" do not apply on every screen yet
- Images in READMEs of private repositories do not load; light and dark image variants are ignored
- Widget sizes other than the graph may be too tight at their smallest
- The transition from a list row into a thread stutters on the emulator
- Not tested yet: everything that writes to GitHub with a real account, widgets on a real home
  screen, the light theme, German on a device, TalkBack
- Surviving being closed in the background (current screen, pending sign-in) is not verified
- Two panes on tablets and foldables exist only in the diff

## Next

1. Home feed
2. Test every write with a real account and fix what breaks
3. Gist comments, expanding diff context, renaming and moving files, one commit for an upload
4. Inbox multi-select and mute
5. Wiki, Trending, creating releases
6. Several accounts and GitHub Enterprise Server
7. Projects boards, security alerts
8. UnifiedPush with a self-hostable relay

## Before a first release

- App icon and visual identity
- Signing key, store texts and screenshots
- Check the licence of the formula library
- OAuth client ID for browser sign-in in official builds

## Principles

- Native for daily work, the real web page (in your browser) for rare and complex settings
- Nothing you did not ask for in the navigation
- No tracking

## Not possible through GitHub's public API

Instant push straight from GitHub, attaching files to issues, reading job summaries, approving
GitHub sign-ins, and voting in discussion polls. Tentako cannot offer these as long as there is no API.
