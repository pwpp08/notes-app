# For whoever works on this next

Notely is a note-taking app for Android tablets with a pen, written in Kotlin with Compose. This repository is meant to be enough to carry on with: nothing you need should live only in a chat, in an agent's memory or in somebody's head.

## Read first

| File | What it tells |
| --- | --- |
| [README.md](README.md) | What the app does and which package does it |
| [docs/STATUS.md](docs/STATUS.md) | What is finished, what is under way, what was never tried, what the owner still has to decide |
| [docs/HOOKS.md](docs/HOOKS.md) | How to add to the code without breaking undo, sync or saving. Read it before changing any code |
| [docs/DECISIONS.md](docs/DECISIONS.md) | What was decided, by whom and why |
| [docs/BUILD-AND-TEST.md](docs/BUILD-AND-TEST.md) | Building from nothing, tests, GitHub's builds and their traps |
| [docs/RELEASE.md](docs/RELEASE.md) | Signing, install files, how updates reach people |
| [docs/SERVER.md](docs/SERVER.md) | Accounts, sync, the tutor, limits, secrets |
| [docs/LIVE-QUIZ.md](docs/LIVE-QUIZ.md) | The plan for quizzes with friends, not built yet |
| [docs/CHOSEN-TOOLS.md](docs/CHOSEN-TOOLS.md) | The 17 tools the owner chose, all built: the drawing the owner saw, how each works and where it differs from that |
| [docs/TOOL-IDEAS.md](docs/TOOL-IDEAS.md) | Tools of other note apps that were not chosen |
| [docs/DESIGN.md](docs/DESIGN.md) | The look, with every color and size in [tokens.json](docs/design/tokens.json) |

## Rules

1. **Document with the change, not after it.** See the next section.
2. **This repository is public.** No keys, passwords, invite codes, personal details or anybody's own notes: not in code, tests, commits, pull requests or screenshots.
3. **Never replace `app/friends.keystore` or its password.** Every installed app would stop updating, for good.
4. **A push to `main` reaches people.** When its tests pass, the build is offered to everybody who has the app. Work on a branch.
5. **One request, one release.** The owner often asks for several things in one message, and several agents build them side by side. Finished parts wait for each other on the branch `next`; only when all are in does it go to `main`. On your own branch run only the tests you touched; **all tests run once, on the joined work**. [docs/RELEASE.md](docs/RELEASE.md) says how, [docs/STATUS.md](docs/STATUS.md) what the next release waits for.
6. **Never change a database layout that has been on `main`.** Add a version. `docs/HOOKS.md` says how, `docs/STATUS.md` which number is next.
7. **The tablet works without a connection.** Only sync, the tutor, writing out recordings, web widgets, updates and the one-time download of a handwriting language may need one.
8. **No stroke is ever lost.** Every one is saved as it is finished, and everything that leaves a page calls `Tools.finishWriting()` first.
9. **Say what was not tested.** The virtual tablet has no real pen. Put what only a real one can show in `docs/STATUS.md`.

## Keeping this up to date

A change is finished when somebody who sees only the repository could carry on from it. In the same pull request, update what applies:

| When you | Update |
| --- | --- |
| add, change or drop a feature | `README.md`, and `whats-new.txt`, which people read in the update popup |
| make something others will build on, or find a trap | `docs/HOOKS.md` |
| choose between ways of doing it, or the owner decides something | `docs/DECISIONS.md`: what, who, why |
| finish, start or leave something undone, or could not test it | `docs/STATUS.md` |
| add a table or column | the next database version in `docs/STATUS.md`, and the layout file in `app/schemas` |
| touch the server, a secret or a limit | `docs/SERVER.md` |
| touch the build, the tests or the workflows | `docs/BUILD-AND-TEST.md` or `docs/RELEASE.md` |
| change a color, size or piece of the look | `docs/design/tokens.json` first, then `NotesTheme.kt` |

Correct what is there rather than adding below it, and delete what is no longer true. If you stop halfway, push the branch and write in `docs/STATUS.md` what it holds and what is missing.

## Quick start

```sh
export ANDROID_HOME=~/android-sdk     # docs/BUILD-AND-TEST.md installs it from nothing
./gradlew testDebugUnitTest assembleDebug compileDebugAndroidTestKotlin
node --test supabase/functions/*/*.test.ts
```

## Style

- Names and comments are plain English and say why, not what. Look at the file you are in and write like it.
- Commit messages are one sentence about what changes for the app: "Keep a phone's widgets beside its buttons".
- Words in the app are short. Buttons start with a verb. No exclamation marks in errors.
- `[skip ci]` at the end of a commit message keeps GitHub from starting the 40 minute run. Use it for documents.
