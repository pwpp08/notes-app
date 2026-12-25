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

The first release is 1.0: build 300, made from commit `1965dd7`, database version 13. The newest build checked when this was written is 1.0.362, database version 16. It brought recordings as players on the page, scanning of paper notes, pieces of PDFs with digital tables and charts, and a Gemini key of your own. The [public page](https://github.com/pwpp08/notes-updates/releases) shows the newest build.

## The next release

Waits on `next` for the other parts of the owner's request of 25 December 2026: the highlighter's icon is black, and transcripts are corrected (pull request 27), and the 17 tools of [CHOSEN-TOOLS.md](CHOSEN-TOOLS.md), from branch `claude/project-thread-xk43tw` with database version 17. The rest is one pull request: writing together, snapshots of widgets, import from Goodnotes, Notability and OneNote, and five languages. It contains the 17 tools already.

The server part of the correction is live already: **until the release, do not deploy `ask` from `main`**, which would take it away again. `next` has it. Live are `ask` version 8, from the NVIDIA branch (below), and `transcribe` version 4, from `4549b68`. They answer the questions of the versions before 1.0.362 too.

**The server part of writing together is live:** the owner applied `supabase/migrations/20261225160000_boards.sql` on 25 December 2026. Its functions are there and turn down whoever is not signed in; nobody has shared a page through it yet.

**The NVIDIA trial** (branch `claude/project-thread-dbzkbx`, pull request to `next`) has its server part live: `ask` version 8, deployed from this branch on 25 December 2026 with the owner's go-ahead. It answers, and turns down whoever is not signed in; no signed-in question was asked of it. **Until this is in `main`, deploy `ask` only from a branch that has it.** Not tried with a real key: whether each of the seven models takes the app's WebP pictures and several of them at once, how fast they are, and how well they read handwriting, in Hungarian too. The dialog was not looked at on a device.

## Put aside

**A version for Windows and Mac.** The owner chose it on 25 December 2026 and called it off the same day, for now. It was nearly done: commit `3c02357` holds it in `desktop/`, with library, pages, pen, eraser, undo, flashcards and sync, sharing its rules with the tablet's code, and a workflow for the installers. Its tests passed on Linux; it never ran on a real Windows or Mac computer. To take it up again, bring back `desktop/`, `.github/workflows/desktop.yml` and the changes to the Gradle files from there, and the one in `ai/Account.kt`, without which Windows cannot save the sign-in.

## Database versions

12 brought the table `attachments`, 13 the column `docs.penButton`, 14 the columns `cards.starredAt` and `cards.wrong`, 15 the column `items.recording`. 16 brings the column `items.data` for digital tables (pull request 25). 17 brings `strokes.look`, `strokes.onItem`, `pages.bookmark` and `pages.bookmarkName` for the 17 tools (branch `claude/project-thread-xk43tw`). **The next free database version is 18.** Whoever takes it writes here which branch has it. Whoever joins out of this order swaps numbers, since `main` may not skip one.

## Never tried

All of this passed on virtual devices or was never run at all. Nobody has reported back from a real tablet yet.

- **A real S Pen:** the feel and delay of writing, pressure levels, its button and the double press, whether shapes snap too early (`STILL` and `near` in `ui/page/Rest.kt`), whether ordinary shading sets off the scribble (`PASSES` in `reading/Scribble.kt`). Pen feel is the app's biggest risk.
- **What users of a similar app complained about** (December 2026), with a real pen: write and close the app at once, small fast handwriting, a very full canvas zoomed far out, and curves drawn over axes. The code was read for all of them and three faults were corrected.
- **The new pens with a real S Pen:** how the fountain pen, the brush and the pencil answer to pressure, whether the pencil gets broad when leaned over as a hand does it (`Brushes.kt`), the delay that steadier lines bring (`Steady.LONGEST`), and whether hand and ruler get in each other's way. All numbers are guesses. **How a line is drawn may not change once people have the release**, or their notes change with it, so judge these first.
- **Whether written sums are read well.** Google's reader is made for words. Tests bring their own reading. Write thirty sums by hand on a real tablet and count: if fewer than nine in ten are right, switch `solvesSums` off by default and ask the owner. The answer comes about three seconds after writing, because the reader waits for the hand to rest.
- **A page with thousands of pencil strokes:** how fast it scrolls.
- **Sticky notes, text and links in version 1.0 to 1.0.362** that receives them through sync. By its code it shows notes and tape as gray boxes under the ink, and pictures of text.
- **Speed at 90 Hz** on the Tab S9 FE, very large books and very large photos.
- **Real handwriting:** the reader was tested on letters drawn by a computer.
- **Scanning paper:** Google's document scanner (the virtual tablet has none, so tests bring their own photo), `scan` on real handwriting (the live server read typeset lines without a mistake), and how well real handwriting from a real S Pen is learned. Tracing was tried by hand on a few photos of real notes and learning on letters of the [UJI Pen Characters](https://archive.ics.uci.edu/dataset/177/uji+pen+characters+version+2) collection; neither is in this repository.
- **Recording** with a real microphone in a lecture room.
- **Correcting transcripts with the real Gemini:** how many misheard words it finds, and whether it changes right ones. The tests use a stand-in. The prompt is `transcript` in `ask/gemini.ts`; if Flash-Lite is not careful enough, change its `model` to `FLASH`.
- **A player on a page in an older version of the app** that receives it through sync. It should draw nothing there.
- **Two real devices** in sync. Sync against the real server was tried with a throwaway account, and worked.
- **The tutor from the app** against the live server. The function itself was tried with every action.
- **An own Gemini key from the app** against the live server, and one that is really used up or taken back. Google's answers to made-up keys were looked at.
- **Android's own windows:** file and photo pickers, dragging in from other apps, split screen, videos handed to YouTube or Morphe.
- **A crash report from a real crash in C++ or from the app not answering.** Those from Kotlin are tested.
- **Updating** on a real tablet. One build replacing the other works on a virtual one.
- **Samsung notes** with a PDF inside, typed text or shapes. One real note with ink and photos was read in full.
- **Goodnotes and Notability files from the real apps.** Their readers follow what others found out, and were only tried on files that the tests write the same way. Try one of each first: ink, a highlighter, a PDF underneath and a picture. OneNote was tried on 13 real sections, from Windows, the web and the phone.
- **The words in Hungarian, German, Spanish and French.** An agent translated them, and nobody who grew up with the languages has read them. The names of Samsung's and Android's own settings in them are from memory. Corrections go in `words.tsv`.
- **Writing together against the live server**, and by two real people. It was tried with two tablets of the tests against a local Postgres with the same functions.
- **A snapshot of a video or of a website** as a widget. One of the graph was tried.
- **The viewing-only layout on a real phone.**
- **Quizzes** with real decks, with a real keyboard, and with handwriting into the field for typed answers.
- **Dragging pieces over** with a real finger or pen: how long to hold, and whether the box is easy to pull. Finding the edges was looked at on two scientific papers, not on scanned books.
- **"Make digital" with real charts.** The live server read one made-up bar chart with all values right. How well it does with those in books is not known.

## Known gaps

- "What is new", a few messages from the server and the name under the icon are in English in every language.
- Pencil strokes come out solid in a PDF, without their grain, and typed words as a picture that cannot be searched there.
- Ink over a table does not belong to it: catch both with the lasso to move them. It does not follow its cell when a row is taken out.
- A text box on a sticky note lies above all notes, also above another note that covers its own.
- Typed text of imported Samsung notes is still a picture, not a text box.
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
- A name for the app. "Notes" is a placeholder.
- Everybody's own Gemini key entered in the app, and then the server's deleted, or else billing for the server's key before friends join, and turning off its logs then, see [SERVER.md](SERVER.md).
- Google's limited distribution account, see [RELEASE.md](RELEASE.md).
- Trying the app on the tablet.

## Branches

Work happens on a branch with a pull request and is joined to `main` after the full test run. `claude/project-thread-*` were one branch for each feature; those whose pull request is closed are finished. `shots-*` and `screenshots` hold only pictures and are overwritten by every run. `join*`, `step4-*` and the like are left over from joining.
