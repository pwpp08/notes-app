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
| 6 | Widgets | Done, except snapshots of a widget |
| 7 | Flashcards | Done |
| 8 | Circle to ask, tutors | Done |
| 9 | Backup and sync | Done |
| 10 | Polish and sharing with friends | Done as far as it can be without a real tablet; see what waits for the owner |

Added since, at the owner's wish: recordings tied to handwriting, reading and searching handwriting, scribble to delete, import from Samsung Notes and Gizmo, updates inside the app, settings, the phone version, cropping, and widgets like floating windows.

The first release is 1.0: build 300, made from commit `1965dd7`, database version 13. The newest build checked when this was written is 1.0.316, database version 14. The [public page](https://github.com/pwpp08/notes-updates/releases) shows the newest build.

## The next release

It waits for all four of these and then goes out once: recordings as players on the page (pull request 22), scanning paper notes, pieces of PDFs with digital tables (pull request 25), and a Gemini key of your own in the settings with higher monthly limits. They are collected on `next`. In so far: the players (22), scanning (23), the own Gemini key (24) and the fix for flashcard grades that were taken back (21). The server functions are deployed once, from the joined code, with the owner's go-ahead.

## Chosen and not started

The owner chose 17 tools on 25 December 2026: fountain and brush pen, pencil, dashed and dotted lines, any color, steadier lines, a straight highlighter, erasing part of a stroke, erasing only highlighter, tape, solving a written sum, sticky notes, text boxes, tables, a ruler, handwriting to text, bookmarks and links. **[CHOSEN-TOOLS.md](CHOSEN-TOOLS.md) has a drawing and a plan for each, the order, and what other branches already bring.** No code exists for any of them, and nobody is on them yet. Whoever starts one writes the branch here.

## Database versions

12 brought the table `attachments`, 13 the column `docs.penButton`, 14 the columns `cards.starredAt` and `cards.wrong`, 15 the column `items.recording`. 16 brings the column `items.data` for digital tables (pull request 25). Scanned paper needed none, so **the next free database version is 17.** Whoever takes it writes here which branch has it. Whoever joins out of this order swaps numbers, since `main` may not skip one.

## Never tried

All of this passed on virtual devices or was never run at all. Nobody has reported back from a real tablet yet.

- **A real S Pen:** the feel and delay of writing, pressure levels, its button and the double press, whether shapes snap too early (`STILL` and `near` in `ui/page/Rest.kt`), whether ordinary shading sets off the scribble (`PASSES` in `reading/Scribble.kt`). Pen feel is the app's biggest risk.
- **Speed at 90 Hz** on the Tab S9 FE, very large books and very large photos.
- **Real handwriting:** the reader was tested on letters drawn by a computer.
- **Scanning paper:** Google's document scanner (the virtual tablet has none, so tests bring their own photo), the `scan` action of `ask` against the real Gemini, and how well real handwriting from a real S Pen is learned. Tracing was tried by hand on a few photos of real notes and learning on letters of the [UJI Pen Characters](https://archive.ics.uci.edu/dataset/177/uji+pen+characters+version+2) collection; neither is in this repository.
- **Recording** with a real microphone in a lecture room.
- **A player on a page in an older version of the app** that receives it through sync. It should draw nothing there.
- **Two real devices** in sync. Sync against the real server was tried with a throwaway account, and worked.
- **The tutor from the app** against the live server. The function itself was tried with every action.
- **An own Gemini key from the app** against the live server, and one that is really used up or taken back. Google's answers to made-up keys were looked at.
- **Android's own windows:** file and photo pickers, dragging in from other apps, split screen, videos handed to YouTube or Morphe.
- **A crash report from a real crash in C++ or from the app not answering.** Those from Kotlin are tested.
- **Updating** on a real tablet. One build replacing the other works on a virtual one.
- **Samsung notes** with a PDF inside, typed text or shapes. One real note with ink and photos was read in full.
- **The viewing-only layout on a real phone.**
- **Quizzes** with real decks, with a real keyboard, and with handwriting into the field for typed answers.
- **Dragging pieces over** with a real finger or pen: how long to hold, and whether the box is easy to pull. Finding the edges was looked at on two scientific papers, not on scanned books.
- **"Make digital" against the real Gemini.** The tests use a stand-in, so how well it reads charts is not known.

## Known gaps

- Quizzes: wrong options are checked for kind, length, unit and way of asking, not for meaning. In a deck about several subjects one can come from another subject. Writing options on the card avoids it.
- Quizzes: answers longer than 60 letters or of several lines are not typed. One that is under way is forgotten when Android closes the app; its grades are saved.
- Scans: very small writing can close up, a pale pen on a printed line of the same color can lose pieces, and dots of a printed pattern can stay as ink. Up to 10 sheets at once.
- Scans: rewriting knows letters, accents, digits and plain punctuation, not formulas. Without an account the device reads the sheet, and misreads more.
- Stars and written wrong options do not go along to Anki.
- Snapshots cannot be taken of a widget, though `PlacedItem.sourceUrl` is ready for a link back.
- The list of cards in a deck shows formulas as plain text; the review draws them.
- The tutor does not use the recognised handwriting yet. `Readings.textOf` would give it; formulas are unreliable there, so keep sending the pictures.
- The timer rings only while the app is alive.
- Upright, with the panel open beside the page, the toolbar covers a narrow strip of it.
- PDFs with a password cannot be opened.
- "Make digital" needs the action `figure` of the function `ask`, which is **not deployed yet**. Until then the app says that it did not work.
- A piece is a picture: its words cannot be searched or copied as text.
- Of a printed Gizmo deck, cards that Gizmo prints without an answer are listed but not saved.
- A crash report about C++ code names only the signal, not the place. Android has the place in a format of its own (`traceInputStream` from Android 12).

## Waiting for the owner

- **Deploying `ask` and `transcribe`** from the joined code, before the app goes out: the actions `scan` and `figure`, own Gemini keys and the higher limits. Until then a signed-in person gets an error when choosing "My handwriting" and can go on with "Read on this device".
- A name for the app. "Notes" is a placeholder.
- Everybody's own Gemini key entered in the app, and then the server's deleted, or else billing for the server's key before friends join, and turning off its logs then, see [SERVER.md](SERVER.md).
- Google's limited distribution account, see [RELEASE.md](RELEASE.md).
- Trying the app on the tablet.

## Branches

Work happens on a branch with a pull request and is joined to `main` after the full test run. `claude/project-thread-*` were one branch for each feature; those whose pull request is closed are finished. `shots-*` and `screenshots` hold only pictures and are overwritten by every run. `join*`, `step4-*` and the like are left over from joining.
