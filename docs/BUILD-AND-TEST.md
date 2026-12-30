# Building and testing

## From nothing, on Linux

Needs JDK 21 (17 also builds) and Node 22 for the server's tests. These steps were run in an empty container on 24 December 2026; the first build took under five minutes on four cores.

```sh
mkdir -p ~/android-sdk/cmdline-tools && cd ~/android-sdk
curl -fLO https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip
unzip -q commandlinetools-linux-*.zip && mv cmdline-tools latest && mkdir cmdline-tools && mv latest cmdline-tools/
yes | cmdline-tools/latest/bin/sdkmanager "platforms;android-37.1" "build-tools;36.0.0" platform-tools
export ANDROID_HOME=~/android-sdk
```

Then, in the repository:

```sh
./gradlew testDebugUnitTest assembleDebug compileDebugAndroidTestKotlin   # plain tests, install file, tablet tests compiled
./gradlew testDebugUnitTest --tests '*FsrsTest*'                          # one class
node --test supabase/functions/*/*.test.ts                                # server functions
```

The install file is `app/build/outputs/apk/debug/app-debug.apk`. `-PbuildNumber=<n>` sets its version.

## Try it on a virtual Galaxy Tab S9 FE

If you don't have a tablet at hand, the launcher scripts in `scripts/` create and boot an Android Emulator matching the Galaxy Tab S9 FE's exact screen (**10.9", 2304×1440, 249 dpi, landscape**) and install the newest compatible build automatically:

- **macOS / Linux:** `./scripts/tab-s9-fe.sh` (or pass a local `.apk`: `./scripts/tab-s9-fe.sh path/to/app.apk`)
- **Windows (PowerShell):** `.\scripts\tab-s9-fe.ps1` (or pass a local `.apk`: `.\scripts\tab-s9-fe.ps1 -Apk path\to\app.apk`)

On Apple Silicon / ARM hosts it fetches `notes.apk` from the latest release; on Intel/AMD (`x86_64`) hosts it fetches the newest `notes-test-*.apk`, which includes `x86_64` libraries for the Ink engine. An emulator still cannot reproduce real S Pen pressure, tilt, or latency — verify those on the physical tablet.

**Maven Central turns cloud machines away** with 429 or a 404 and a long wait. Google's mirror works. Put this in `~/.gradle/init.d/mirror.gradle` on your machine, never in the repository:

```groovy
def mirror = 'https://maven-central.storage-download.googleapis.com/maven2/'
beforeSettings { settings ->
    settings.pluginManagement.repositories { maven { url = mirror }; google(); gradlePluginPortal() }
    settings.dependencyResolutionManagement.repositories { maven { url = mirror } }
}
```

## Three kinds of tests

| Where | What | Runs on |
| --- | --- | --- |
| `app/src/test` | Rules without Android: library, sync, flashcards, reading files | Your machine, in the build above |
| `app/src/androidTest` | Screens, ink, PDFs, everything that needs Android | A virtual tablet or phone |
| `supabase` | Functions (`*.test.ts`) and the database (`tests/run.sh`, needs an empty Postgres) | Your machine |

`app/src/sharedTest` holds stand-ins used by the first two.

The virtual devices are described in `app/build.gradle.kts`: a Pixel Tablet and a Pixel 5, API 34. They need `/dev/kvm`, which most cloud containers lack. With it, `./gradlew tabletDebugAndroidTest` works locally as in `build.yml`. Without it, let GitHub run them:

```sh
gh api -X POST repos/pwpp08/notes-app/actions/workflows/build.yml/dispatches -f ref=<branch> -f 'inputs[only]=InkTest'
```

- `only` takes a class or `Class#test`; for more, write `PhoneTest,io.github.pwpp08.notes.PhoneWidgetsTest`. Empty runs everything. A name that starts with `Phone` runs on the phone.
- `inputs[upright]=true` runs them on a tablet that stands up.
- Runs with a different `only` or `upright` go side by side. The same choice again on the same branch cancels the earlier run.
- Screenshots land on the branch `shots-<your-branch>`, those of `main` on `screenshots`. Look at them; many faults show only there.

## What starts by itself

| Workflow | Starts | Does |
| --- | --- | --- |
| `build.yml` | push to `main`, any pull request, by hand | All tests; for a pull request only the build, the unit tests and the server tests. On `main` also a release and the update, see [RELEASE.md](RELEASE.md) |
| `friends.yml` | by hand, or a branch that touches libraries or `keep.pro` | Uses the shrunk app on a virtual tablet |
| `update.yml` | by hand, or a branch that touches the updater | Lets one build replace itself with the next |
| `signing-key.yml` | by hand, once, already done | Made the signing key |

A full run shards the tablet tests across 7 parallel virtual tablets plus a parallel phone job (about 10 to 15 minutes end to end), with `PicturesTest` split into two sets of four named tests. Once `publish` merges the screenshots and publishes the release, it deletes the temporary `shots-*` and `build-outputs` artifacts and leaves only `notely-release-apk`. **All tests run once, after every part of a request is finished and joined on `next`** (owner, 25 December 2026). On your own branch, start only the classes you touched, with `only`.

## Traps

- **Do not run the whole of `PicturesTest` alone.** It shut GitHub's machine down three times. Name single tests.
- Use Compose's `junit4.v2` rule only, by extending `TabletTest`. It builds the whole app on files of its own, with stand-ins for the tutor and the handwriting reader.
- The virtual tablet lies down again some seconds after being turned. `turnUpright()` draws the app upright; the `upright` input changes the screen itself.
- Upright, the sidebar shows pictures without words. `tap("Trash")` finds those too.
- A finger moves the page and a pen writes. Tests that write need stylus events.
- The scripts that use the app like a person tap "Start" on the welcome first. `TabletTest.show(first = true)` shows it too; without it, tests begin on Home.
- Set the answers of `FakeRecogniser` before the pen writes, and wait for the number of strokes, or test and app race.
- Every test may take 5 minutes. After 100 seconds the log says `STUCK in` and where.
- The virtual tablet's microphone sometimes gives no sound; the test then skips itself.
- The ordinary tests use the debug build. Only `friends.yml` sees what R8 cut away from the version people get. Run it after changing a library.
- After a fix that only touches a test: commit with `[skip ci]`, then start `build.yml` on `main` with `only`. If green, that publishes too.
