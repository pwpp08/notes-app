# Notes

A note-taking app for Android tablets, built for the Samsung Galaxy Tab S9 FE and its S Pen. "Notes" is a placeholder name.

- [10-step plan](https://claude.ai/artifact/LhoYmTU4cSE69pYVGbVFJC)
- [Design system](https://claude.ai/artifact/4uTPEWcQPp7Rzyxw9V1TQt). Colors live in `ui/theme/NotesTheme.kt` and come from its `tokens.json`; change them there first.

## Where it stands

Steps 1 and 2: Home, spaces with pictures, nested folders, pins, search, rename, move, trash and restore, light and dark.

The library is a Room database. `data/Library.kt` holds the rules for what is where, `data/LibraryStore.kt` is the only way in and out. Tables for pages and strokes come with the pen in step 3. Any change to the tables needs a new version number and a migration; the layouts so far are in `app/schemas`.

## Build

`./gradlew assembleDebug` needs JDK 17 or newer and the Android SDK. Every push to `main` runs the tests and publishes an install file under Releases, along with screenshots of the main screens.

`app/test-builds.keystore` signs test builds only, so that each one installs over the last. The key for the version friends get must never be committed.

## AI

`supabase/functions/ask` calls Gemini. The API key is a secret on the server, never in this repository or in the app. See its README.
