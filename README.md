# Notes

A note-taking app for Android tablets, built for the Samsung Galaxy Tab S9 FE and its S Pen. "Notes" is a placeholder name.

- [10-step plan](https://claude.ai/artifact/LhoYmTU4cSE69pYVGbVFJC)
- [Design system](https://claude.ai/artifact/4uTPEWcQPp7Rzyxw9V1TQt). Colors live in `ui/theme/NotesTheme.kt` and come from its `tokens.json`; change them there first.

## Where it stands

Steps 1 and 2: Home, spaces with pictures, nested folders, pins, search, rename, move, trash and restore, light and dark.

Step 3: pages with pen, highlighter, eraser, lasso, undo and redo, and three presets each for pen and highlighter.

Step 8: circle something and ask for the next step, videos, an explanation or a check; a chat beside the page; own tutors and course files; accounts with a monthly limit.

The library is a Room database. `data/Library.kt` holds the rules for what is where, `data/LibraryStore.kt` is the only way in and out. Ink goes through `data/InkStore.kt`, which writes changes in the order they were made. Any change to the tables needs a new version number and a migration; the layouts so far are in `app/schemas`.

`ui/page/PageView.kt` turns pen and finger into ink with Android's Ink library. A line being written lives in a separate fast layer and moves to the page a moment later, so everything that leaves a page calls `Tools.finishWriting()` first. Strokes are saved as what the pen did, plus where they were moved to. Ink is a preview version (1.1.0-alpha14) because 1.0.0 crashes when a page closes right after writing; move to 1.1.0 once it is final.

## Build

`./gradlew assembleDebug` needs JDK 17 or newer and the Android SDK. Every push to `main` runs the tests and publishes an install file under Releases, along with screenshots of the main screens.

`app/test-builds.keystore` signs test builds only, so that each one installs over the last. The key for the version friends get must never be committed.

## AI

`supabase/functions/ask` calls Gemini. The API key is a secret on the server, never in this repository or in the app. See its README. `supabase/functions/join` makes an account for whoever has an invite code; codes are rows in the `invites` table.

In the app, everything is in the `ai` package. `Tutor` keeps the conversations, the tutors and their files, and goes on answering when the panel or the page is closed. `TutorServer` is the way to the server; tests put a stand-in there. `Account` holds the sign-in, in a file that Android never backs up. `RichText` shows Markdown with equations, also outside the chat.
