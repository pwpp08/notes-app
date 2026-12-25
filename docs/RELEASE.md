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

The run number is the version for Android (`versionCode`), so it only ever grows. **There is no way back to an older version:** Android refuses it. Undo the change on `main` and let a new build go out.

## The name of a version

`version.txt` holds the name people see. The first green build of `main` with a new one is called just that, such as 1.0; those after it get their build number behind it, such as 1.0.312, until the file says something else (`.github/version-name.sh`). To release 1.1, change the file and `whats-new.txt`.

On the public page the title of a release has the name and its tag is `build-<n>`, which the app needs to find the file: leave the tags as they are. The download is `notes.apk` itself. GitHub adds two "Source code" archives to every release, which cannot be turned off, so `.github/release-notes.sh` says which file to tap.

## Secrets in this repository's settings

| Name | For | If it is lost |
| --- | --- | --- |
| `SIGNING_PASSWORD` | Opens `app/friends.keystore`. The owner keeps a copy | Nobody who has the app can get another update. They would have to back up, remove the app and install a new one |
| `UPDATES_TOKEN` | Writes to `pwpp08/notes-updates` only | Make a new token with write access to that repository |

The signing certificate's SHA-256 starts with `D8:7A:9B:E6`. Check an install file with `apksigner verify --print-certs notes.apk`.

## One release for one request

The owner often asks for several things at once, and they are built side by side. **They go out together: wait until every part is ready, then make one release** (owner, 25 December 2026). Finished parts are collected on the branch `next`, which publishes nothing. Only documents, with `[skip ci]`, go to `main` before that. [STATUS.md](STATUS.md) says what the next release waits for.

## Joining branches

1. Join the finished branches on one branch, such as `next`, and merge `main` into it. Push with `[skip ci]` until all are in.
2. Give database versions their final numbers there, one for each change, in the order of joining.
3. Run all tests, this one time for the whole request (owner, 25 December 2026): start `build.yml` on it by hand without `only`, or in groups with `only` side by side, and what is new with `upright` too. Fix what fails and run only that again.
4. Move `main` to it. With `[skip ci]` on the merge, start `build.yml` on `main` by hand with a few classes in `only`: it publishes when it is green, and the full test is not run a second time. Never do that with code that did not pass on `next`.

A newer push to `main` cancels the run under way, unless its commit says `[skip ci]`.

## Before joining to `main`

- `whats-new.txt` says what changed, for people who use the app.
- The new database layout is checked in under `app/schemas`.
- Run "Friends version check" if a library changed.
- The documents are up to date, see [AGENTS.md](../AGENTS.md).

## On the tablet

- The person allows Notely to install apps once. Samsung's Auto Blocker stops updates while it is on.
- Updates are fetched by themselves over Wi-Fi; on mobile data the app asks. "Later" lasts a day. Nothing comes up during a recording.
- The app closes when it is replaced and cannot open itself again.

## Google's rules from 2027

Google is bringing in developer verification for apps installed outside the Play Store. A limited distribution account is free and covers up to 50 devices, each allowed by a code or link. As of 24 December 2026 the owner has not signed up. Check [Google's page](https://support.google.com/android-developer-console/answer/17131204) for the current dates and terms.
