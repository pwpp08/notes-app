# Notes

A note-taking app for Android tablets, built for the Samsung Galaxy Tab S9 FE and its S Pen. "Notes" is a placeholder name.

- [10-step plan](https://claude.ai/artifact/LhoYmTU4cSE69pYVGbVFJC)
- [Design system](https://claude.ai/artifact/4uTPEWcQPp7Rzyxw9V1TQt). Colors live in `ui/theme/NotesTheme.kt` and come from its `tokens.json`; change them there first.

## Where it stands

Steps 1 and 2: Home, spaces with pictures, nested folders, pins, search, rename, move, trash and restore, light and dark.

Step 3: pages with pen, highlighter, eraser, lasso, undo and redo, and three presets each for pen and highlighter.

The library is a Room database. `data/Library.kt` holds the rules for what is where, `data/LibraryStore.kt` is the only way in and out. Ink goes through `data/InkStore.kt`, which writes changes in the order they were made. Any change to the tables needs a new version number and a migration; the layouts so far are in `app/schemas`.

`ui/page/PageView.kt` turns pen and finger into ink with Android's Ink library. A line being written lives in a separate fast layer and moves to the page a moment later, so everything that leaves a page calls `Tools.finishWriting()` first. Strokes are saved as what the pen did, plus where they were moved to. Ink is a preview version (1.1.0-alpha14) because 1.0.0 crashes when a page closes right after writing; move to 1.1.0 once it is final.

Step 5, in `pdf/`: PDFs are documents of type `Pdf` whose pages point at the pages of one file (`Page.pdfPage`). The file is kept as it came; ink, margins and page order live in the database.

- `PdfPages` draws with Android's own `PdfRenderer`, in the background: a rough picture of each page, then sharp tiles for the zoom in use.
- `PdfText` reads the words with PdfBox and keeps them in the cache folder. Android's own text search needs a newer system than some tablets have, and so does Jetpack PDF, which passes on to it.
- `PdfExport` adds ink to the original pages as shapes, so text and links stay. `toPdf` holds the arithmetic for turned and cropped pages.

## Build

`./gradlew assembleDebug` needs JDK 17 or newer and the Android SDK. Every push to `main` runs the tests and publishes an install file under Releases, along with screenshots of the main screens.

`app/test-builds.keystore` signs test builds only, so that each one installs over the last. The key for the version friends get must never be committed.

## AI

`supabase/functions/ask` calls Gemini. The API key is a secret on the server, never in this repository or in the app. See its README.
