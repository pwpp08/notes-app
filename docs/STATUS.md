# Where things stand

As of 25 December 2026. Change this page with every pull request, and delete what is no longer true.

## Done

The ten steps the app was planned in. Each is described in the [README](../README.md).

| Step | | State |
| --- | --- | --- |
| 1 | App shell and design | Done |
| 2 | Library and saving | Done |
| 3 | Pen and ink | Done; the feel of the pen has not been judged on a real tablet |
| 4 | Canvas and notebooks | Done |
| 5 | PDFs | Done |
| 6 | Widgets | Done |
| 7 | Flashcards | Done |
| 8 | Circle to ask, tutors | Done |
| 9 | Backup and sync | Done |
| 10 | Polish and sharing with friends | Done as far as it can be without a real tablet; see what waits for the owner |

Added since, at the owner's wish: recordings tied to handwriting, reading and searching handwriting, scribble to delete, import from Samsung Notes, Goodnotes, Notability, OneNote and Gizmo, updates inside the app, settings, five languages, the phone version, cropping, and widgets like floating windows.

The first release is 1.0: build 300, made from commit `1965dd7`, database version 13. The newest build checked when this was written is 1.0.418, database version 17. It is the first called Notely, with its own icon, and brought the 17 tools, writing together, more imports, five languages, corrected transcripts and the NVIDIA trial. The [public page](https://github.com/pwpp08/notes-app/releases) shows the newest build.

## The next release

Waiting on branch `claude/project-thread-gp2gsm`: names with accents are sorted by the alphabet of the app's language, imported names are stored composed, and flashcard tables in an old code page are read with their accents. No database or server change. Not tried: on a tablet, and with a file really saved by Excel on Windows. Where the owner saw accents go wrong in PDF names is not known; ask for an example if it still happens.

Nothing waits. Pull request 60 (a PDF opens sooner the first time) was released on 2 January 2027, with no database change (still 19) and no server change. The live server (`fugpqrwsdqsvjrsskbpu`) has `ask` version 13, `transcribe` version 5, `join` version 3 and `delete-account` version 2, and the functions for writing together.
Waiting: subdecks and the tidier flashcard screens (branch `claude/project-thread-n7euat`, database 20, no server change). Writing cards by hand and accents in file names are on branches of their own.

Pull request 60 (a PDF opens sooner the first time) was released on 2 January 2027, with no database change (still 19) and no server change. The live server (`fugpqrwsdqsvjrsskbpu`) has `ask` version 13, `transcribe` version 5, `join` version 3 and `delete-account` version 2, and the functions for writing together.

Two tablet tests fail now and then and pass when run again: `ThingsOnPageTabletTest#anEmptyBoxLeavesNothing` and `TutorTest#whatIsNotCircledStaysOut`. The causes are not known.

Never tried:

- Making an account without a code from the app against the live server, Google's real refusal for a used-up quota, and the steps in the popup on AI Studio's current page.
- The new flashcard prompt against the real Gemini: how well it writes wrong options, steps and pairs.
- With a real S Pen or hand: reading mode, dragging the side of a table or the bottom of selected handwriting, split screen (also upright), the drawing suite's delay and brushes, and scribble to delete on real handwriting.
- Sharing from Samsung's own app, and locked notes.

## Put aside

**A version for Windows and Mac.** The owner chose it on 25 December 2026 and called it off the same day, for now. It was nearly done: commit `3c02357` holds it in `desktop/`, with library, pages, pen, eraser, undo, flashcards and sync, sharing its rules with the tablet's code, and a workflow for the installers. Its tests passed on Linux; it never ran on a real Windows or Mac computer. To take it up again, bring back `desktop/`, `.github/workflows/desktop.yml` and the changes to the Gradle files from there, and the one in `ai/Account.kt`, without which Windows cannot save the sign-in.

## Database versions

12 brought the table `attachments`, 13 the column `docs.penButton`, 14 the columns `cards.starredAt` and `cards.wrong`, 15 the column `items.recording`. 16 brings the column `items.data` for digital tables (pull request 25). 17 brings `strokes.look`, `strokes.onItem`, `pages.bookmark` and `pages.bookmarkName` for the 17 tools (branch `claude/project-thread-xk43tw`). 18 brings `folders.colorArgb`, `folders.icon`, `docs.starred`, `docs.cover` and `pages.paperTint` (branch `fix/audit-bugs`). 19 brings `pages.template` and `docs.layout` (branch `claude/project-thread-q1kmbr`). 20 brings `decks.parentId` for subdecks (branch `claude/project-thread-n7euat`). **The next free database version is 21.** Whoever takes it writes here which branch has it. Whoever joins out of this order swaps numbers, since `main` may not skip one.

## Never tried

All of this passed on virtual devices or was never run at all. Nobody has reported back from a real tablet yet.

- **Subdecks and the new flashcard screens** with the owner's own decks: how a large tree of decks reads, and the change of database on a tablet with years of reviews. Two tablets of which only one is updated were not tried with subdecks; by its code the older one shows every deck side by side.
- **Writing flashcards with a real S Pen:** the delay and the thickness of the pen on the card's paper, the hand resting on it, and turning the tablet while writing. A side holds handwriting or a photo, not both. In a quiz, a card whose answer is handwritten is always asked as a flashcard.
- **Opening and switching PDFs with large real books and scans:** timed on a virtual tablet with made-up files only, in a test build. A page with thousands of lines and words went from 3.1 s to under 1 s on its first open after import, because it is drawn ahead; other PDFs gained less, since most of their time is making the screen. After a restart the kept picture of the page shows first and the sharp one follows. Not tried: the owner's books, a real Tab, a PDF that arrived by sync (it has no picture until it was opened once), and importing many large files at once.
- **The split screen with a real S Pen and hand:** resting the hand on one half while writing on the other, the pen's button and tool wheel on the second half, and how it does with a large book.
- **The drawing suite with a real S Pen:** delay, how each of the eight tools feels (all sizes and strengths are guesses, and **may not change once people have them**), palm rejection, and a drawing with thousands of strokes.
- **The drawing suite with a real S Pen:** whether the delay the owner felt in 1.0.471 is gone (the likely causes are fixed, but a virtual tablet cannot show it), how each of the eight tools feels (all sizes and strengths are guesses, and **may not change once people have them**), palm rejection, and a drawing with thousands of strokes.
- **Camera, Document scan and Audio file** in the attach menu: the other apps' windows cannot be driven by the tests. Transcribing an imported M4A against the live server was not tried, and MP3 and the like cannot be transcribed.
- **A real S Pen (or another Android stylus):** the feel and delay of writing, pressure levels, its button and the double press, whether shapes snap too early (`STILL` and `near` in `ui/page/Rest.kt`), how scribbling to delete does with real scribbles and real Hungarian writing (it was tuned on made-up strokes in `ScribbleTest`; the limits are at the top of `reading/Scribble.kt`), and whether ordinary shading sets it off. Pen feel is the app's biggest risk.
- **What users of a similar app complained about** (December 2026), with a real pen: write and close the app at once, small fast handwriting, a very full canvas zoomed far out, and curves drawn over axes. The code was read for all of them and three faults were corrected.
- **The new pens with a real S Pen:** how the fountain pen, the brush and the pencil answer to pressure, whether the pencil gets broad when leaned over as a hand does it (`Brushes.kt`), the delay that steadier lines bring (`Steady.LONGEST`), and whether hand and ruler get in each other's way. All numbers are guesses. **How a line is drawn may not change once people have the release**, or their notes change with it, so judge these first.
- **Written answers with a real pen:** how fast they appear (the line is read 0.45 s after the pen rests; the model's own time on the Tab was not measured), whether digits are matched to the person's signs (only when each sign stands apart), and how the plain drawn signs look beside real writing.
- **Whether written sums are read well.** Google's reader is made for words. Tests bring their own reading. Write thirty sums by hand on a real tablet and count: if fewer than nine in ten are right, switch `solvesSums` off by default and ask the owner. The answer comes about three seconds after writing, because the reader waits for the hand to rest.
- **A page with thousands of pencil strokes:** how fast it scrolls.
- **Sticky notes, text and links in version 1.0 to 1.0.362** that receives them through sync. By its code it shows notes and tape as gray boxes under the ink, and pictures of text.
- **Pages that scroll sideways with a real finger and pen:** whether one swipe turns the page too easily or not enough, and whether pulling past the last page adds one by accident.
- **Designed covers from a newer app in an older one** that receives them through sync or a backup: by the code it shows a blue cover. In a shared page, an older app turns down pages with one of the new paper colors.
- **Speed at 90 Hz** on the Tab S9 FE, very large books and very large photos.
- **Real handwriting:** the reader was tested on letters drawn by a computer.
- **Scanning paper:** Google's document scanner (the virtual tablet has none, so tests bring their own photo), `scan` on real handwriting (the live server read typeset lines without a mistake), and how well real handwriting from a real S Pen is learned. Tracing was tried by hand on a few photos of real notes and learning on letters of the [UJI Pen Characters](https://archive.ics.uci.edu/dataset/177/uji+pen+characters+version+2) collection; neither is in this repository.
- **Recording** with a real microphone in a lecture room.
- **Correcting transcripts with the real Gemini:** how many misheard words it finds, and whether it changes right ones. The tests use a stand-in. The prompt is `transcript` in `ask/gemini.ts`; if Flash-Lite is not careful enough, change its `model` to `FLASH`.
- **A player on a page in an older version of the app** that receives it through sync. It should draw nothing there.
- **Two real devices** in sync. Sync against the real server was tried with a throwaway account, and worked.
- **The tutor from the app** against the live server. The function itself was tried with every action.
- **A ring on its own with the real Gemini** ("Send whole page" off): that the answer now keeps to what was circled. A tablet test looks at what is sent, not at what comes back.
- **NVIDIA with a real key**: whether each of the four models takes the app's WebP pictures and several of them at once, how fast they are, and how well they read handwriting, in Hungarian too. No signed-in question was asked of the server, and the dialog was not looked at on a device.
- **The icon on a real launcher**, with its own shape and Android's themed icons (only the black-and-white Classic icon remains; icon switching was removed).
- **Selective PDF export page picker**, **paper color propagation/whole-notebook selector**, and **pull-down auto-add without the empty rectangle** have unit/build checks only and have not been tapped on a real tablet yet.
- **Home/Library long-press drag-and-drop into folders**, **Android Open-in/Share PDF picker with optional notebook/canvas pairing**, and **manual multi-notebook tabs** (opened via a notebook/canvas card's menu → `Open in tabs`; spaces, folders and PDFs are excluded) have unit/compile checks only and have not been tried on a real tablet yet.
- **Visual toolbar & expanding rounded-rectangle tool-wheel editors, long-press flyout strips, distraction-free doc chrome, and 3-level local overrides** (App Settings → Folder override → Document override, stored locally in SharedPreferences, not synced): drag-and-drop reordering, Replace/Add toggle, live long-press drag reordering on the open wheel, dynamic arc expansion, and pen-button + single-tap trigger have unit/compile checks only and have not been tested on physical stylus hardware yet. On tablets where the edge widget strip exists (`WidgetEdges`), the toolbar `Widgets` button is hidden, `Show`/`Hide` rows were removed from the strip (long-press the handle or open grip to reposition it along or across edges), and docked widgets have tighter padding plus a Close button and `Window view` / `Close` menu options when tapping the widget name.
- **Settings back arrows, Toolbar position removal, & Light-mode cleanup**, plus **deliberate pull-to-add-page gesture** (380dp pull + 700ms hold before releasing adds a page): verified by compile and tests, not yet judged on a real tablet.
- **Smarter Make digital (ink diagrams + smooth curves), pen hover tooltips, To text selection OCR & line grouping, Spellcheck EN/HU + alt guesses, Personal typeface dot taps & square aspect ratio, lasso/reflow floating dots, wider Tool wheel + AI hover sub-options, & Eraser flyout filter chips**: shipped in Notely 1.0.441 with `ask` version 11 live, not yet judged with a real S Pen or real hand-drawn waves against `ask` version 11. Note: **Samsung S Pen button + double-tap Quick Notes** is intercepted by Samsung One UI at the OS level and cannot be blocked by Notely; turn off **Settings → Advanced features → S Pen → Quick notes** (or set **Pentastic → Double tap shortcut** to *Do nothing*).
- **Automatic handwriting language detection** (`detectBestLanguage`): ML Kit models are still per-language, so detection compares candidate readings across downloaded models using diacritics/stopword heuristics (ties favor the app/device language). When only one language model is downloaded, that model is used until another is ready.
- **Back arrow in the corner while the header is hidden, and the tool wheel's label placed beside both arcs** (1 January 2027): unit and virtual tablet tests only. With a real pen the hand may cover other places than the label assumes.
- **Calipers tool**, **Highlighter word-tap snap**, **pen-button + single-tap expanding tool wheel with hover sub-options**, and **Smart Ink layout alignment/spacing** have unit/compile checks only and have not been tried with a real pen yet.
- **Community features batch** (per-folder sort order, zoom lock, two-finger-only pan, configurable two-finger tap, thinner pens / mm input / saved presets, `.txt`/`.md`/`.png` export, connected sticky notes, active-recall masks, local layers in `filesDir/layers/`, and Reference lookup) have unit/compile checks only and have not been tested on a real tablet or pen yet. Layers are stored locally per document (not synced in Room DB).
- **Discord bug audit & multi-tablet/stylus hardening** (`SPen` multi-pointer scan + button unstick, `Pressure` non-finite guard, `SelectionBox` small-object dragging, `MiniMap` zero-span guard, `PageView` non-finite zoom guard + detach flush, atomic `LayerStore` writes, zoomed-out page number min height, and manifest `supports-screens` / `resizeableActivity` / optional touchscreen features) have unit/compile checks only. Non-Samsung tablets and styluses (Pixel Tablet / USI 2.0, Lenovo, Xiaomi, OnePlus, Huawei, Boox, foldables, ChromeOS) have not been tested on physical hardware yet.
- **PDF page/area flashcards** and **Personal Typeface Studio** have unit/compile checks only and have not been tried on a real tablet yet.
- **Spelling with the bundled dictionaries** has unit tests only: how long they take to load and how much memory they hold on a real tablet, and whether a real handwritten number still gets a line, were not looked at. Compounds and endings are checked more loosely than Hunspell does, so some slips go unmarked.
- **Auto-refine handwriting**, **handwriting spellcheck popover**, **Math Assist floating menu**, and **sentence autocomplete** have unit/compile checks only and have not been tried with a real pen yet.
- **Infographic restyler** (per-notebook style presets in the Paper menu) and **anatomy-style interactive SVG / 3D Three.js diagram studio** have unit/compile checks only and have not been tested against the live tutor server or on a real tablet yet.
- **Spec model routing** (`gemini-4-hydrogen`, `gemini-3.6-flash` fallback, `nvidia/nemotron-3.5-lightning-30b-a3b`, 60s NVIDIA timeout, `Think deeper` escalation, 2-step 3D fallback, midnight-PT quota counter) and **Phase 2 helpers/dialogs** (Logic Radar, Patch Gap, Feynman check, What-if sliders, Concept Graph & Exam Synthesizer, PDF anchors, Memory Heatmap) have unit/compile checks only and need live server deployment for `ask` and real-device testing.
- **An own Gemini key from the app** against the live server, and one that is really used up or taken back. Google's answers to made-up keys were looked at.
- **Android's own windows:** file and photo pickers, dragging in from other apps, split screen, videos handed to YouTube or Morphe.
- **A crash report from a real crash in C++ or from the app not answering.** Those from Kotlin are tested.
- **Updating** on a real tablet. One build replacing the other works on a virtual one.
- **Sharing from Samsung Notes** on a real tablet: that Notely is offered for a picked batch, and that all of it arrives. The tests share made-up notes, not through Samsung's own sheet. Locked notes were not looked at.
- **Samsung notes** with a PDF inside, typed text or shapes. One real note with ink and photos was read in full.
- **Goodnotes and Notability files from the real apps.** Their readers follow what others found out, and were only tried on files that the tests write the same way. Try one of each first: ink, a highlighter, a PDF underneath and a picture. OneNote was tried on 13 real sections, from Windows, the web and the phone.
- **The words in Hungarian, German, Spanish and French.** An agent translated them, and nobody who grew up with the languages has read them. The names of Samsung's and Android's own settings in them are from memory. Corrections go in `words.tsv`.
- **Writing together against the live server**, and by two real people. It was tried with two tablets of the tests against a local Postgres with the same functions.
- **A snapshot of a video or of a website** as a widget. One of the graph was tried.
- **The viewing-only layout on a real phone.**
- **Quizzes** with real decks, with a real keyboard, and with handwriting into the field for typed answers.
- **Dragging pieces over** with a real finger or pen: how long to hold, and whether the box is easy to pull. Finding the edges was looked at on two scientific papers, not on scanned books.
- **"Make digital" with real charts.** The live server read one made-up bar chart with all values right. How well it does with those in books is not known.
- **Handwriting reflow on real notes:** word grouping, line spacing and the feel of the side and bottom handles with a real S Pen (`ui/page/Reflow.kt`). The long accents of Hungarian are tested on boxes traced from a photo of the owner's writing, not on the strokes themselves: narrow the same sentence again.
- **Two and three taps on handwriting** with a real S Pen and real notes: the pause between taps (`TAPS_APART` in `PageView.kt`), and whether full stops, question and exclamation marks are told from commas. Sentences are found by the shape of the marks, not by reading the text, so a heading without a stop joins the sentence under it unless a blank line parts them.
- **Quick record** from the New menu with a real microphone and permission prompt, and **precision partial erasing / auto-deselect / rectangular lasso** with a real S Pen.

- **The drawn pen picker, thickness slider and "Customize toolbar"** were tried on a virtual tablet only: not with a real pen or finger, whose drag on the slider and on the list may feel different.

## Known gaps

- On a split screen, pictures, notes, tables and drawings added from the toolbar go to the half touched last, but sums, spelling, autocomplete, link rings and page search work on the notes only.
- "What is new", a few messages from the server and the name under the icon are in English in every language.
- Pencil strokes come out solid in a PDF, without their grain, and typed words as a picture that cannot be searched there.
- Ink over a table does not belong to it: catch both with the lasso to move them. It does not follow its cell when a row is taken out.
- A text box on a sticky note lies above all notes, also above another note that covers its own.
- Typed text of imported Samsung notes is still a picture, not a text box.
- Covers cannot be edited on a phone, and the dialog for a new notebook still offers plain colors only.
- Templates are printed on notebook pages, not on a canvas or over a PDF page.
- An exported PDF has no table of contents from the bookmarks, and links in it cannot be clicked.
- Quizzes: wrong options are checked for kind, length, unit and way of asking, not for meaning. In a deck about several subjects one can come from another subject. Writing options on the card avoids it.
- Quizzes: answers longer than 60 letters or of several lines are not typed. One that is under way is forgotten when Android closes the app; its grades are saved.
- Scans: very small writing can close up, a pale pen on a printed line of the same color can lose pieces, and dots of a printed pattern can stay as ink. Up to 10 sheets at once.
- Scans: rewriting knows letters, accents, digits and plain punctuation, not formulas. Without an account the device reads the sheet, and misreads more.
- When the storage is full, ink waits in memory until there is room, and a notice says so. Whatever else is saved at that moment, such as a new folder, can still end the app. Tried with a stand-in for the database, not on a device that is really full.
- A line or a rub of the eraser that Android breaks off, such as by a gesture at the edge of the screen, is dropped on purpose.
- Correcting a transcript knows the pages that were written on during the recording, not the rest of an attached PDF.
- Imported notes: drawn shapes, audio and tables of other apps come as lines, are left out, or become text. Older Goodnotes text boxes, and pictures in Notability's newer `.ntb`, are left out. The app counts what it left out.
- Stars and written wrong options do not go along to Anki.
- The list of cards in a deck shows formulas as plain text; the review draws them.
- The tutor does not use the recognised handwriting yet. `Readings.textOf` would give it; formulas are unreliable there, so keep sending the pictures.
- The timer rings only while the app is alive.
- Upright, with the panel open beside the page, the toolbar covers a narrow strip of it.
- PDFs with a password cannot be opened.
- A piece is a picture: its words cannot be searched or copied as text.
- Of a printed Gizmo deck, cards that Gizmo prints without an answer are listed but not saved.
- A crash report about C++ code names only the signal, not the place. Android has the place in a format of its own (`traceInputStream` from Android 12).

## Waiting for the owner

- Whether "Keep level" should be on from the start (now off), and whether tape should show in an exported PDF (now not).
- Everybody's own Gemini key entered in the app, and then the server's deleted, or else billing for the server's key before friends join, and turning off its logs then, see [SERVER.md](SERVER.md).
- Google's limited distribution account, see [RELEASE.md](RELEASE.md).
- Trying the app on the tablet.

## Branches

Work happens on a branch with a pull request and is joined to `main` after the full test run. `claude/project-thread-*` were one branch for each feature; those whose pull request is closed are finished. `shots-*` and `screenshots` hold only pictures and are overwritten by every run. `join*`, `step4-*` and the like are left over from joining.
