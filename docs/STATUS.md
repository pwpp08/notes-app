# Where things stand

As of 24 December 2026. Change this page with every pull request, and delete what is no longer true.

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
| 10 | Polish and sharing with friends | Under way |

Added since, at the owner's wish: recordings tied to handwriting, reading and searching handwriting, scribble to delete, import from Samsung Notes and Gizmo, updates inside the app, settings, the phone version, cropping, and widgets like floating windows.

The newest version that people were given is build 223, database version 11.

## Being joined

On the branch `next`, not yet on `main`. Delete this section once it is.

- Upright side panel that can be resized (pull request 13), pen button for each notebook (14), PDFs attached to a notebook (15), clean shapes (16), and scribbling across long lines and shapes.
- Database version 13: 12 brought the table `attachments`, 13 the column `docs.penButton`.
- Their pull requests say what was tested on each branch. The full run of all of them together is still to come.

**The next free database version is 14.** Whoever takes it writes here which branch has it.

## Never tried

All of this passed on virtual devices or was never run at all. Nobody has reported back from a real tablet yet.

- **A real S Pen:** the feel and delay of writing, pressure levels, its button and the double press, whether shapes snap too early (`STILL` and `near` in `ui/page/Rest.kt`), whether ordinary shading sets off the scribble (`PASSES` in `reading/Scribble.kt`). Pen feel is the app's biggest risk.
- **Speed at 90 Hz** on the Tab S9 FE, very large books and very large photos.
- **Real handwriting:** the reader was tested on letters drawn by a computer.
- **Recording** with a real microphone in a lecture room.
- **Two real devices** in sync. Sync against the real server was tried with a throwaway account, and worked.
- **The tutor from the app** against the live server. The function itself was tried with every action.
- **Android's own windows:** file and photo pickers, dragging in from other apps, split screen, videos handed to YouTube or Morphe.
- **Updating** on a real tablet. One build replacing the other works on a virtual one.
- **Samsung notes** with a PDF inside, typed text or shapes. One real note with ink and photos was read in full.
- **The viewing-only layout on a real phone.**

## Known gaps

- Snapshots cannot be taken of a widget, though `PlacedItem.sourceUrl` is ready for a link back.
- The list of cards in a deck shows formulas as plain text; the review draws them.
- The tutor does not use the recognised handwriting yet. `Readings.textOf` would give it; formulas are unreliable there, so keep sending the pictures.
- The timer rings only while the app is alive.
- Upright, with the panel open beside the page, the toolbar covers a narrow strip of it.
- PDFs with a password cannot be opened.
- Of a printed Gizmo deck, cards that Gizmo prints without an answer are listed but not saved.
- Planned for step 10 and not checked off: a short welcome, crash reports, and a plain note on what is stored online and what goes to the AI.

## Waiting for the owner

- A name for the app. "Notes" is a placeholder.
- Billing for the Gemini key before friends join, see [SERVER.md](SERVER.md).
- Google's limited distribution account, see [RELEASE.md](RELEASE.md).
- Trying the app on the tablet.

## Branches

Work happens on a branch with a pull request and is joined to `main` after the full test run. `claude/project-thread-*` were one branch for each feature; those whose pull request is closed are finished. `shots-*` and `screenshots` hold only pictures and are overwritten by every run. `join*`, `step4-*` and the like are left over from joining.
