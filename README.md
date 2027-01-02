# Notely

A note-taking app for Android tablets, built for the Samsung Galaxy Tab S9 FE and its S Pen. It runs on phones too. The package and repository keep the name "notes", so that updates go on working.

**Taking over the work, as a person or a coding agent? Start with [AGENTS.md](AGENTS.md).** It leads to where things stand, how to build and test, what was decided and why, the server, releases and the look.

This page says what the app does and which part of the code does it. The code is in `app/src/main/java/io/github/pwpp08/notes`, and paths below start there.

## What there is

Steps 1 and 2: Home (with New Folder), spaces with pictures, nested folders with custom colors and icons, pins, starred documents, Quick note and Quick record shortcuts, search, rename, move, trash and restore, light and dark. Holding a document chooses it: several can be moved, starred or thrown away together from a bar at the bottom, and one has everything else under More (`Selecting.kt`).

Step 3: pages with pen, highlighter, eraser, lasso, undo and redo, and three presets each for pen and highlighter.

Step 4: notebooks with many pages, upright or on their side, paper styles and templates, paper colors, designed covers and desk colors; a canvas without edges, with deep zoom and a small map; pictures, kept in `filesDir/images`; documents placed on a canvas that open full screen; a toolbar that docks to any edge; while the header of a document is hidden, a back arrow stays in the corner.

Step 6: widgets that float over a page or dock in the side panel: timer, to-do, calculator, browser, YouTube, document, graph and flashcards. They live in `ui/widgets`; `data/Widgets.kt` saves them. Wolfram Alpha is left out because its terms forbid showing it inside another app, and the graph is our own because Desmos charges for apps with other users. On a tablet they behave like floating windows: dragged over a side they become a tab there, pulled below their least size they become a mini picture that a tap enlarges, and a thin handle at the side pulls out a strip with all of them (`WidgetEdges.kt`). A side with the toolbar has no tabs, since the toolbar has a button for every widget.

Step 7: flashcards in `cards/`. Daily review, streak, activity grid, decks, Anki import and export, and cards from circled ink, and sides written with the pen (`HandwritingPad.kt`). Only decks, cards and one row per grade are saved; `Study` works out due dates, the streak and today's queue from those rows with `Fsrs`, so reviews from two tablets add up. `CardStore` is the only way in and out, and `ReviewPane` is the review itself, at any size. A deck can be inside another (`decks.parentId`): looking at a deck means it and its subdecks, and a deck with subdecks holds them all to its own number of new cards a day. `DeckTree.kt` draws the list of decks and the ticks that choose which ones a quiz asks from. `cards/fsrs.csv` in the test resources was made with py-fsrs, and the two `.apkg` files with Anki 26.11.

Several people can write on one canvas or notebook at once: whoever shares it gets a code, others enter it under Join a shared page, and all of them keep a copy. `together/Boards.kt` sends and fetches the changes, `SharedRows.kt` finds them.

On top of the review lie quizzes: flashcards, multiple choice, true or false, typing, ordering, matching pairs, or a mix, over the cards that are due, all or starred, and a practice test that tells nothing until its end. A card can be written for one of these kinds by hand, and the tutor can be asked for one kind or a mix (`Kinds.kt`). `Answers.kt` finds what a card asks for and judges what was typed, `Questions.kt` turns cards into questions or leaves them flashcards, `Quiz` is one that is under way, and `StudyScreen.kt` and `QuizPane.kt` show them. All of it works offline.

Settings, in `settings/`: which page the app starts on (Home, AI Tutors, Flashcards or a space), how dark the dark theme is, white paper, gestures, customizable default toolbar and flick-up tool wheel (with per-folder and per-document overrides), the stylus button (working with any Android stylus as well as S Pen, and any document can have its own choice for it in its Paper menu) and pressure, and the app that plays YouTube videos. Notes hands a video to Morphe or YouTube when one is installed; it brings neither along.

The app speaks English, Hungarian, German, Spanish and French: as the device does, or as chosen in Settings. The English stands in the code inside `tr(…)`, the others in `app/src/main/resources/words.tsv`; `words/Words.kt` puts them together.

Pens, in `ui/page/Brushes.kt`: an ordinary pen, fountain pen, brush, pencil, and dashed and dotted lines, in any color. They are picked from drawings of them, with a thickness slider that steps from dot to dot, and a star keeps a pen or highlighter as a favorite (`PenPicker.kt`, `PenMenu.kt`). The toolbar is arranged by dragging, on a screen that shows how it will look (`ToolbarCustomizer.kt`). Three color dots on it recolor the pen or highlighter in hand (`ColorDots.kt`). `Guides.kt` steadies lines, keeps highlights level and `Ruler.kt` leads them along a ruler, before they become ink. The eraser takes whole strokes or, with `Cutting.kt`, only what it touches (including a precision mode), can limit itself to highlighter or tape, clear the current page, and auto-deselect back to the previous tool. The lasso selects freehand or by rectangle, filters by handwriting, images, text boxes, and notes & tape, and reflows selected handwriting into a narrower or wider column via side handles, with a bottom handle for the gap between its lines (`ui/page/Reflow.kt`). With it, two taps on a handwritten word select the word and three its sentence (`ui/page/Sentences.kt`).

"Attach" on the toolbar, and in More tools, is one menu for everything that goes into a document (`ui/page/Attach.kt`): a PDF, a voice recording, a picture, a photo from the camera, a scan placed as a picture, an audio file (kept as a recording with a player on the page, 50 MB at most), a drawing, a sticky note and a table.

A drawing is made in a suite over the whole screen (`ui/draw/`): eight tools, colors, a thickness scale, an eraser, undo and redo, on white paper in both themes. Done puts it on the page as a picture that can be opened and drawn on again.

Things on a page, in `data/Extras.kt`: text boxes (`Typing.kt`, `TextPainter.kt`), sticky notes that carry their ink and fold away, tape that hides what is under it until it is tapped, and links to pages, documents and websites (`Links.kt`). Tables can be made by hand too. All but links are behind "More tools" (`MoreTools.kt`); links are made from what the lasso caught. Pages of notebooks and PDFs can have a bookmark with a name and a color.

Clean shapes: keep the pen still at the end of a drawing and it becomes a line, circle, oval, rectangle, triangle, star or arrow; until the pen lifts it can still be pulled larger. `ui/page/Shapes.kt` finds the shape and knows nothing of Android, `Rest.kt` notices the resting pen, and the result is saved as an ordinary stroke. The limits in `shapeOf` were set with about 7,000 drawings from the [$1 recognizer](https://depts.washington.edu/acelab/proj/dollar/) and [Quick, Draw!](https://github.com/googlecreativelab/quickdraw-dataset) collections, which are not in this repository.

The library is a Room database. `data/Library.kt` holds the rules for what is where, `data/LibraryStore.kt` is the only way in and out. Ink goes through `data/InkStore.kt`, which writes changes in the order they were made. Any change to the tables needs a new version number and a migration; the layouts so far are in `app/schemas`.

`ui/page/PageView.kt` turns pen and finger into ink with Android's Ink library. A line being written lives in a separate fast layer and moves to the page a moment later, so everything that leaves a page calls `Tools.finishWriting()` first. Strokes are saved as what the pen did, plus where they were moved to. Finished ink is kept as pictures of small cells (`InkCache.kt`), so moving about costs the same however much is drawn. Ink is a preview version (1.1.0-alpha14) because 1.0.0 crashes when a page closes right after writing; move to 1.1.0 once it is final.

Step 8: circle something and ask for the next step, videos, an explanation or a check; a chat beside the page; own tutors and course files; accounts with a monthly limit; a Gemini key of one's own in the settings; on trial, a key from NVIDIA that lets one of its free models answer the tutor instead.

Step 9: backup to one file and restore, and sync between tablets. `sync/ChangeLog.kt` notes when every row and column last changed, with triggers, for every table that has a text `id`. `sync/RowState.kt` merges two versions of a row, `sync/Changes.kt` works them into the database, `sync/Repair.kt` puts right what clashes afterwards, and `sync/Sync.kt` decides when. `backup/Backup.kt` describes the backup file. It starts once somebody signs in.

Covers, note styles and page settings, in `style/`: "Edit cover" in a document's menu gives it a layout, a pattern or picture, a color, a sticker, and a title whose lettering, size, place and backing can be chosen (`Cover.kt`). Titles are large and always darkened or backed enough to read. "Note style", in the Paper menu and the document's menu, also offers printed paper for study, planning and journals (`Templates.kt`) and, below under Page settings, the paper's color and whether pages scroll downwards, sideways one at a time or two beside each other. `StyleDialogs.kt` is the dialog. In the library documents stand upright, and a cover is 0.78 as wide as it is high (`COVER_RATIO`). Covers and prints are drawn by the app; no picture files.

Step 5, in `pdf/`: PDFs are documents of type `Pdf` whose pages point at the pages of one file (`Page.pdfPage`). The file is kept as it came; ink, margins and page order live in the database.

- `PdfPages` draws with Android's own `PdfRenderer`, in the background: a rough picture of each page, then sharp tiles for the zoom in use.
- `PdfText` reads the words with PdfBox and keeps them in the cache folder. Android's own text search needs a newer system than some tablets have, and so does Jetpack PDF, which passes on to it.
- `PdfExport` adds ink to the original pages as shapes, so text and links stay. `toPdf` holds the arithmetic for turned and cropped pages.

PDFs can be attached to notebooks and canvases (`Attachment`, a row for each pair, so one book can be in several). `ui/page/Switcher.kt` shows them as tabs over the page; `Library.homeOf` says whether a PDF was opened from the notebook it is attached to, and only then does it have tabs. The editors of open tabs are kept, so switching reads nothing anew. The PDFs themselves stay open too, up to four with their pictures, and those on a notebook's tabs are opened ahead. Holding a PDF's tab hides it (on this device; the list behind the plus shows it again) or detaches it; holding the Notes tab from a PDF is a quick look at the notes. On a tablet, the two columns beside the tabs split the screen: the notes and a PDF, both written on, one above the other on an upright tablet, with a line between them to drag. The toolbar works on the half touched last.

A PDF or another document can also be read beside the note, in the side panel (`ui/page/Beside.kt`). Holding a picture, chart, table or paragraph there picks it up (`Piece.kt` finds its edges), a pen or finger can mark any other piece, and dragging it over leaves a copy on the page that knows its source.

Digital tables and charts, in `digital/`: "Make digital" on a picture has Gemini read the values once. They are shown beside the picture to be checked, and can be changed and drawn as a table, bars, lines or a pie, offline from then on. A selected table, made digital or by hand, has a handle on each side that makes it wider or narrower, its words going on in new lines. A new table is sized on a grid, shown as it will be, and put on the page with Add. It stays a picture on the page, with its values in `PlacedItem.data`.

Handwriting, in `reading/`: Google's ML Kit reads it on the tablet, one language at a time (`docs.language`), after a download of about 20 MB for each.

- `Lines.kt` sorts strokes into lines and finds the place of each word; the recogniser returns only text. `Readings` reads a page once the pen has rested, only the lines that changed, and answers searches. `textOf` and `settled` are for whoever needs the text of notes.
- What was read is in `reading.db`, apart from the notes: it can be made again and is neither synced nor backed up.
- `ToText.kt` turns circled handwriting into a text box, after it was shown for checking. `Sums.kt` shows, faintly and in the person's own handwriting, the answer of a written sum that ends in `=` and the steps to x of a written equation (`Equations.kt`); a tap writes it as ink, which the eraser takes away and which goes when what it answers is rubbed out. The switch is `Settings.solvesSums`. Both work offline.
- `Scribble.kt` decides whether a stroke crosses out what lies under it. The switch is `Settings.scribbleDeletes`.
- Spelling (`Spellcheck.kt`, switched in Settings) puts a dotted line under a misspelled handwritten word, with a fix and Ignore. The words are Hunspell dictionaries in `assets/dictionaries`, each with its licence beside it (Hungarian: Magyar Ispell, used under the MPL; English: from SCOWL), read by `Dictionary.kt`. Both languages are accepted everywhere, and numbers are left alone.
- The recogniser cannot be trained. The handwriting test (`WritingTest.kt`) measures it, and teaches search which letters get mixed up.

Paper notes, in `scan/`: "Scan paper" on Home, in the New menu and inside More tools of a notebook turns photos of sheets into pages of ordinary, editable ink.

- `Tracer.kt` works offline and without Android: it evens out the light, takes highlighter and printed lines away (they become highlighter strokes and the page's paper), thins what is left to the path of the pen (`Paths.kt`) and finds the colors of the pens. Places, colors and thickness stay; dark ink becomes the color that follows the theme.
- "My handwriting" writes the words anew the way the person writes in the app. `Letters.kt` cuts their own notes into letters with the help of the text that was read from them, `Hand.kt` keeps the best examples and joins them to new words, `PaperText.kt` puts those where the old words stood. Drawings, formulas and words that cannot be written stay as on paper.
- What the sheet says comes from Gemini (action `scan`) when signed in, else from the handwriting reader on the device.

Recordings, in `voice/`: record while writing, tap a word to hear the moment it was written, and have what was said written out. Misheard words are then corrected to fit what the recording is about (`Corrector.kt`); what was heard first stays one tap away. A recording can stay on the page as a small player (`PagePlayers.kt`). The side panel lists all recordings of a notebook and of the PDFs attached to it.

The first start, in `ui/Welcome.kt`: three lines about the app and a question for a name, shown while `LibraryStore.isNew`. `ui/Privacy.kt` says what is stored online and what goes to the AI; it opens from the welcome, from Settings and when joining.

Crash reports, in `crash/`: `CrashReports` writes down what ended the app and offers it on Home at the next start. The report is shown in full and leaves the device only when the person shares it with an app of their own.

Reading mode, under More tools, is for going through notes without changing them: the toolbar, widgets, selection and writing helpers go, pen and finger only move and zoom the page, and tape, notes, links and recordings still answer a tap. Search stays, beside the button that brings the pens back. Each document remembers it on this device (`Tools.readingMode`, `PageView.readOnly`).

## On a phone

A phone is for viewing, organizing and studying; notes are written on a tablet. `Tools.phone` and `Room.viewer` go by the device and leave out the toolbar, new notebooks and canvases, recordings, the tutor and the larger widgets. A document fills the screen and one finger moves it, with the buttons of `PhoneTray` in the corner: widgets, and the side panel (`PhonePanel`), which slides over the page.

`Room.phone` says that the window is small, below 600dp on its short side: the sidebar is a drawer and folders are one column. A narrow window on a tablet gets that layout too, and keeps every tool. `Room.compact` (`< 840dp`) and `Room.wide` (`>= 1100dp`) adapt card grids and `PageView` beside-paper sizing from 8-inch tablets up to large screens. `PhoneTest` runs on a virtual phone and is skipped on a tablet.

## Build

`./gradlew assembleDebug` needs JDK 17 or newer and the Android SDK; [docs/BUILD-AND-TEST.md](docs/BUILD-AND-TEST.md) sets both up from nothing. Every push to `main` runs the tests and publishes an install file under Releases, along with screenshots of the main screens.

`app/test-builds.keystore` signs test builds only, so that each one installs over the last. Friends get the release build, which has its unused code cut away (`app/keep.pro`); the workflow "Friends version check" uses it on a virtual tablet. Its key, `app/friends.keystore`, is made once by the workflow "Make the signing key" and is locked with the secret `SIGNING_PASSWORD`. Never commit that password or replace the key: updates would end. Once the key is there, every green build of `main` offers the friends version as the update instead of the test build.

`data/Leftovers.kt` deletes files that no row has mentioned for a month.

## AI

`supabase/functions/ask` calls Gemini. The app's API key is a secret on the server, never in this repository or in the app. People can bring their own, which only passes through; when the free quota is used up, the app shows how to make one. With a key from NVIDIA the tutor asks a model there instead (`ai/Nvidia.kt`, `ask/nvidia.ts`). See its README. `supabase/functions/transcribe` has Gemini turn recordings into text, with a monthly limit in minutes of its own. `supabase/functions/join` makes an account for anybody who asks; no code is needed.

In the app, everything is in the `ai` package. `Tutor` keeps the conversations, the tutors and their files, and goes on answering when the panel or the page is closed. `TutorServer` is the way to the server; tests put a stand-in there. `Account` holds the sign-in, in a file that Android never backs up. `RichText` shows Markdown with equations, also outside the chat.

## Updates

`update/` looks for a newer version when the app opens, fetches it over Wi-Fi, offers it on Home and hands it to Android. Every green build of `main` publishes `build-<number>` on this repository's releases (`pwpp08/notes-app/releases`) with `.github/publish-update.sh`, using the built-in `github.token`. While the old `pwpp08/notes-updates` repository still exists for the transition, it is mirrored there too when `UPDATES_TOKEN` is set. What people read in the popup is `whats-new.txt`; change it with every feature. The workflow "Update check" lets one build replace itself with the next. Updates only work between builds with the same signature and the same app id.

## Sync server

`supabase/migrations/*_sync.sql` holds rows without knowing the app's tables, so new tables need no change there. `supabase/functions/delete-account` removes a person with all their files. `supabase/tests/run.sh` tests the database part on a local Postgres and then runs the app's own sync tests against it.

## Bringing things in

- `imports/`: "Import file" takes PDFs and the files of Samsung Notes (`.sdocx`), Goodnotes (`.goodnotes`), Notability (`.note`, `.ntb`) and OneNote (`.one`), told apart by their content (`Kinds.kt`). A zip with several of them gives a document for each. The same files, one or many, can be shared to Notely from another app, such as a whole selection in Samsung Notes: each note from another app gets a cover with its name; it asks once where they go (`MainActivity`, `Imports.kt`). Each app has a reader without any Android classes that gives an `OtherNote`; `sheets` cuts long pages where the pages of a PDF end, and `NoteImport` saves the result as one document. Ink, pictures, PDF pages and paper stay what they are; typed text becomes a picture. Whatever is not understood is counted and reported.
- None of these apps but Microsoft has published how its files are laid out. Each reader names the people whose findings it follows; no code was taken from them. OneNote was tried on 13 real sections, Samsung on real notes. **Goodnotes and Notability were only tried on files that the tests make**, see `docs/STATUS.md`.
- `cards/CardLists.kt` makes cards of a printed deck, a table or plain text, and `GizmoImport.kt` shows them for checking before they are saved. Gizmo itself only offers printing: `cardsFromGizmo` follows the layout of a real deck of 344 cards. Some kinds of cards are printed without their answer; those are listed but not saved. `cardsFromPrint` is for lists from elsewhere.
- The `deck-*.pdf` files of the tests were printed with Chromium and are not from Gizmo; `deck-gizmo.pdf` copies its layout. `ThisIsTheTitle_251009_042302.sdocx` comes from github.com/bxff/samsung-notes-format (MIT License, Copyright (c) 2025 bxff). `MadeUpNote`, `MadeUpGoodnotes`, `MadeUpNotability` and `MadeUpOneNote` write further test notes the way the readers understand them.
