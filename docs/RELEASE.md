# Releases and updates

## Two apps

| | Version for people | Test build |
| --- | --- | --- |
| Built by | `assembleRelease` | `assembleDebug` |
| App id | `io.github.pwpp08.notes` | `io.github.pwpp08.notes.test` |
| Signed with | `app/friends.keystore`, locked with `SIGNING_PASSWORD` | `app/test-builds.keystore`, whose password is public |
| Shrunk | Yes, by R8 with `app/keep.pro` | No |
| Found at | [notes-updates](https://github.com/pwpp08/notes-updates/releases/latest/download/notes.apk) | This repository's releases, `test-<n>` |

Android sees two separate apps. Notes move from one to the other by backup file or sync. Do not hand test builds to people: anybody could sign an update for them.

## What a green `main` does

1. `build.yml` runs all tests, or only those named in `only`.
2. It makes the release `test-<run number>` here, with screenshots.
3. It builds the version for people and puts it on the public repository `pwpp08/notes-updates`, with `.github/publish-update.sh`. Only the install file, `version.json` and the text of `whats-new.txt` go there.
4. The app looks there when it opens and offers the new version on Home.

The run number is the version (`versionCode`), so it only ever grows. **There is no way back to an older version:** Android refuses it. Undo the change on `main` and let a new build go out.

## Secrets in this repository's settings

| Name | For | If it is lost |
| --- | --- | --- |
| `SIGNING_PASSWORD` | Opens `app/friends.keystore`. The owner keeps a copy | Nobody who has the app can get another update. They would have to back up, remove the app and install a new one |
| `UPDATES_TOKEN` | Writes to `pwpp08/notes-updates` only | Make a new token with write access to that repository |

The signing certificate's SHA-256 starts with `D8:7A:9B:E6`. Check an install file with `apksigner verify --print-certs notes.apk`.

## Joining branches

1. Join the finished branches on one branch, such as `next`, and merge `main` into it. Push with `[skip ci]` until all are in.
2. Give database versions their final numbers there, one for each change, in the order of joining.
3. Start `build.yml` on it by hand without `only`, or in groups with `only` side by side, lying and with `upright`. Fix what fails and run only that again.
4. Move `main` to it. The run on `main` publishes when it is green, so one that has `[skip ci]` needs starting by hand.

A newer push to `main` cancels the run under way, unless its commit says `[skip ci]`.

## Before joining to `main`

- `whats-new.txt` says what changed, for people who use the app.
- The new database layout is checked in under `app/schemas`.
- Run "Friends version check" if a library changed.
- The documents are up to date, see [AGENTS.md](../AGENTS.md).

## On the tablet

- The person allows Notes to install apps once. Samsung's Auto Blocker stops updates while it is on.
- Updates are fetched by themselves over Wi-Fi; on mobile data the app asks. "Later" lasts a day. Nothing comes up during a recording.
- The app closes when it is replaced and cannot open itself again.

## Google's rules from 2027

Google is bringing in developer verification for apps installed outside the Play Store. A limited distribution account is free and covers up to 50 devices, each allowed by a code or link. As of 24 December 2026 the owner has not signed up. Check [Google's page](https://support.google.com/android-developer-console/answer/17131204) for the current dates and terms.
