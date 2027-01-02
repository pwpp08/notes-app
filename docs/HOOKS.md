# Where to hook in

For anyone adding a feature on a branch. `main` always builds. Start with [AGENTS.md](../AGENTS.md) if you are new here, and add to this page whatever the next one has to know.

## Words

The app speaks five languages. Every text a person sees or hears read out is written in English inside `tr("…")`, and has a line in `app/src/main/resources/words.tsv`: English, Hungarian, German, Spanish, French, with a tab between them. `WordsTest` fails when a line is missing, is no longer used or has other holes.

- What changes goes in holes: `tr("Page {0}", n)`, never `"Page $n"` or two pieces put together. Other languages put it elsewhere, and add endings to words, so keep names apart from the rest ("Törlöd: {0}?").
- One and many are two texts. `counted(n, "card")` in `ReviewPane.kt` says both.
- **Never keep a translated text** in a top-level `val`, an enum or a `remember`, or it stays in the old language. Write `val … get() = tr(…)`; an enum keeps `english("…")` and says it in `label`.
- Where one English word is two elsewhere, tell them apart after a `#`, which is never shown: `tr("Back#card")`.
- Inside a sentence use `inSentence()`, not `lowercase()`: German keeps its capitals.
- Compare and save names of constants, never texts. Prompts, logs and messages for developers stay English without `tr`.
- Tests run in English. Look at a new screen in German too, which is the longest; `LanguageTest` takes pictures.

## Database

- The model lives in `data/Library.kt` (spaces, folders, docs) and `data/Ink.kt` (pages, strokes, placed items).
- Ids come from `newId()`. New columns are nullable or have a default. Links between rows are plain ids without foreign keys, one fact per column, because step 9 merges column by column.
- **Do not add a name to an enum that is saved in a synced table, such as `ItemKind`.** Room throws when it reads a name it does not know, so a device with an older version would crash once the row is synced to it. Use a new nullable column on an existing kind, and check what the older version shows then.
- A new table of your own: add the entity and a DAO, raise `version` by one and add an `AutoMigration`. Two branches will pick the same number; whoever merges second renumbers. The build publishes the new layout as `<n>.json`; check it in under `app/schemas`. After a run on a branch it lies on `shots-<your-branch>`, and a build on your own machine writes it there by itself. Add a test to `UpgradeTest` that fills the last version people were given and opens it. Prefix tables that can be rebuilt or stay on the tablet with `local_`.
- Deleting removes children by their parent's id. Never "whatever has no parent".
- `Spare` keeps 16 MB aside and gives them back when the device is about to be full; `InkStore` then tries again until the ink is saved. `InkStore.full` says so to the screen. A new writer of something that cannot be made again should do the same (`isFull()`).
- Files go in a named folder under `filesDir`, are named by `newId()` and are never rewritten. There are `images`, `pdfs`, `pictures` (of spaces), `card-pictures`, `widgets`, `context` (of tutors) and `recordings`. What belongs to one device, such as the sign-in, goes in `noBackupFilesDir`; what can be made again goes in `cacheDir`.

## Files from outside

A name that a person reads goes through `composed` and a text file through `textOf`, and names are put in order with `byName` (all in `words/Names.kt`). Comparing names by their characters puts Á and É after Z.

What another app opens or shares arrives in `extractFiles` (`MainActivity.kt`) and goes through `importFiles`, which tells files apart by their content. A batch runs in `Imports` on the app's own scope, one file after another; a screen only shows `at` and takes `finished`.

## Decks inside decks

- `decks.parentId` names the deck around one. Never follow it by hand: `Study.parent`, `chain` and `subtree` treat a missing parent, and decks that two tablets put into each other, as decks of their own.
- A `deckId` given to `Study.todo`, `next`, `waiting` or `inScope` means that deck with its subdecks. `cardsIn` is the deck alone, `cardsUnder` with subdecks.
- It is not in `Synced.links`: a subdeck made on another tablet must not vanish because its deck was deleted here. It shows by itself instead.

## Backup and sync

- A table with a single text key called `id` is backed up and synced without doing anything. `local_` tables are left out.
- Three things have to be told, each one line in `Synced` in `sync/Db.kt`: a column that names a file (`files`), a child table (`links`), and columns that only make sense as a set, such as x and y (`together`).
- A file may arrive after its row. `File.awaitHere()` waits for it; show it once it is there, and say so meanwhile where an empty space would puzzle.
- Never write to tables that start with `sync_`. Do not add `UNIQUE` columns: two tablets can each add a row, and one of them would not fit.
- A migration that uses `DROP COLUMN` by hand fails on the triggers. Room's own migrations are fine.
- `InkStore.arrived` goes up when pages, ink or items came from elsewhere; an open page takes them in with `PageEditor.takeOver`. `WidgetStore.arrived` does the same for widgets and to-dos, with `DocWidgets.reload`.
- Whatever holds rows in memory needs such a signal, or its next save puts old values over the other tablet's. Rows shown from a Room `Flow` need nothing.

## Writing together

`together/` shares one document between accounts. Nothing that draws, moves or undoes knows about it.

- `SharedRows` finds what to send by comparing `sync_rows.changed` with `sync_shared`, two of the tables `ChangeLog.setUp` makes. A new column on `pages`, `strokes` or `items` goes along by itself.
- **A new column that is private, or names another document or a recording, belongs in `SharedRows.private`.** A new kind of item needs something in `image` or `data`, or it counts as a card of the owner's own and stays behind.
- **What comes in is from another person's device.** `fits` turns down what would keep the page from opening: check a new column there if a wrong value could.
- `Boards.follow` runs while a page is on screen. The server's functions are in `supabase/migrations/20261225160000_boards.sql`. `FakeBoards` stands in for them, and `BoardTest` runs against both.

## The open document

`ui/page/PageEditor.kt` holds the open document and is the only way to change it. Everything goes through `commit(InkChange(...))`, which undoes, redraws and saves. Whatever is altered goes in both lists, before and after.

- `Leaf` is a page in the layout. Pages can differ in size (`Page.width`, `height`, `margin`); the pages of one document share a middle line.
- Ink and items are saved in the measure of their own page, from `Leaf.left` and `Leaf.top`. `Mark` and `boundsOf(item)` give the measure of the whole document. `PageView.viewport` turns that into pixels.
- `editor.version` goes up with every change; read it to draw again.
- The empty page with a plus below the last one is not a page yet. `PageView.nextPage` is its place.

## Clean shapes

- A stroke whose pen rests becomes a `Job.Shape` in `PageView` and is saved with `editor.addShape`, in two steps, so that one undo brings back what the hand drew. It never reaches `deleteScribbled`.
- **Undo and redo go through `tools.undo(editor)` and `tools.redo(editor)`**, never straight to the editor: they first bring the newest line to the page, or undo would take back the one before it.
- `finishWriting()` also saves a shape that the pen still holds, and ends that touch.
- `scribbledOut` leaves everything alone when the stroke is a curve around a straight line (`isAxisOf`), or drawing a sine would delete its axes. A scribble across a line is told from it by being lower than `CURVE_TALL` or closer together than `CURVE_APART`.
- `shapeOf` turns down whatever goes to and fro as often as a scribble (`PASSES`).
- A change to the scribble's rules has to pass `ScribbleTest`: made-up scribbles that must delete and joined writing that must not. Add a case there for each one a person reports.
- A short loopy word written right through a hand-drawn line can still take the line with it. Undo once brings it back.
- A new shape is a branch in `shapeOf` that returns a `Shape`. `Shape.inputs` draws it as the pen would, with a short wait at each corner, because Ink rounds corners off otherwise.

## Written answers

- `reading/MathHand.kt` writes an answer in the person's own signs: from the line itself, then the typeface studio, then `math_hand.json` (lines whose answer was kept), then numbers in their notes, then plain drawn lines.
- A stroke of an answer names the ink it answers in its id (`answerId`, `sourcesOf`), so no column was needed. `PageEditor.commit` takes it away with any of those strokes, in the same step to undo. Copies get ordinary ids and stay.
- `Readings.readMath` cuts a line at its powers (`atPowers`) and reads the stretches by themselves. A reading with fewer signs than the ink is thrown away (`saysAll`): it left something out.
- `SumLayer` remembers what was answered while the document is open, and writes the answer anew when that line changes.
- `PageView.onOffer` gets a still tap of the pen or a finger first. A faint offer takes no touches otherwise, so writing over it works.

## Things on a page

`PlacedItem` in `data/Ink.kt` is one row for anything placed on a page: a picture or another document (`shownDoc`, any type). `addItem`, `changeItem` and `removeItem` on the editor can be undone.

- `PageView.placeImage` in `ui/page/PlaceImage.kt` keeps a copy of a picture, places it in the middle of the view and selects it. Give a `SnapshotSource` when it was taken from a document or a web page.
- A picture's file stays whole; `PlacedItem.crop` says which part shows, and `x`, `y`, `width` and `height` are of that part. `wholeOf` in `Cropping.kt` gives the rest. `editor.startCropping` puts one in hand, which adding a picture does by itself.
- `Painter.item` draws items, one branch for each `ItemKind`: `ImagePainter` in `Pictures.kt` and `CardPainter` in `Cards.kt`. Whoever makes a `Painter` says what to draw again once a picture has been read from its file.
- A `Selection` holds ink and items together, by id. `editor.selectItem`, `itemAt`, `selectRect` and `place` work on both. `LassoTool` filters selections by `lassoInk`, `lassoImages`, `lassoText` and `lassoExtras`. When `selection.onlyInk` is true, `SelectionBox` shows left/right side handles (`Hold.Side`) that drag via `Job.Reflow`, and on several lines also a bottom handle (`Hold.Foot`) that sets the gap between them (`ReflowPlan.spread`) using `ui/page/Reflow.kt` (`ReflowPlan`; only letter bodies start a line or a word, and `marksApart` counts a long accent over a letter as a mark, however tall) and commit per-stroke moves in one undoable `InkChange` through `editor.reflow`. `writtenAt` in `ui/page/Sentences.kt` picks the word or sentence at a point from the same `ReflowPlan`, so a better grouping there improves both; a sentence ends at a dot on the line, a blank line or a wide gap. `editor.clearPage` removes all ink and items on one page in one undoable step.
- Database v18 adds `Folder.colorArgb`, `Folder.icon`, `Doc.cover`, `Doc.starred` (default 0) and `Page.paperTint` (`null`, `"white"`, `"cream"`, `"dark"`, validated in `SharedRows.fits("pages", ...)` and rendered by `PaperColors.tinted`).
- Drawn things (paper, PDF pages, pictures, ink) belong in `Painter`. Order: paper, PDF page, items, highlighter, pen. `Painter.page` draws all of it for a thumbnail. The open page draws `Painter.sheet` (paper, PDF page) in every frame and keeps the rest in `InkCache`.
- `InkCache` keeps pictures of what lies on the paper, in cells of 512 pixels. Items are drawn into them by its `drawItems`, for one cell at a time, so draw only what it asks for. Changes made through `commit` redraw the cells they touch. When something looks different without a change to the document, such as a picture that has finished loading, call `pageView.cache.touch(editor.reachOf(item))`.
- `Painter.pdf` is the PDF under an open document and `Face.print` the page of one on a card; both are a `Backdrop`. Highlighter on a PDF page lets the print through, so `PageView` keeps it in a cache of its own that multiplies. Not on a page with items, where it has to lie on top of them.
- `pictureOf(..., within = ring)` draws only what is inside a `Loop`: what it holds whole, everything else cut off at the ring. `circledPicture(alone = true)` uses it when "Send whole page" is off. **Whatever else goes along with a circled question has to ask `Tools.tellAround` first.**
- `snapshot()` in `ui/page/Snapshot.kt` copies a part of a page as an `Image` that knows its source. `tools.copy(copied, snapshot = true)` lets it be pasted with any tool in hand. `LocalGoToSource.current(item)` opens the document it came from at the very place, by way of `tools.goal`.
- What is being dragged goes through `cache.lift(ids)` and `cache.drop()`; ids may be of strokes and of items.
- Look things up by place with `editor.marksIn` and `itemsIn`, not by going through all `marks`: a canvas may hold tens of thousands. `Mark.bounds` and `Mark.stroke` work out the shape when first asked, `Mark.reach` and `Mark.path` do not.
- Widgets float over the screen and are not part of the document. They are composables in the `Box` of `Page` in `ui/page/PageScreen.kt`, between `PageView` and `Toolbar`. Pen input outside them must still reach `PageView`.
- **Go back with `back()` in `LoadedApp` (`ui/NotesApp.kt`)**, never by dropping from `trail` yourself: a second Back can come before the screen is drawn again, and an empty trail ends the app.
- While the header is hidden, `BackButton` (`ui/page/DocChrome.kt`) takes the upper left corner of the page, and moves beside a toolbar that reaches into it. Keep that corner free.
- `tools.toolbarAt` is where the toolbar lies, in pixels in that same `Box`; keep out of it. It can be on any edge (`tools.edge`).
- Over the page of a notebook with attached PDFs lie its tabs (`Switcher.kt`), `TABS` dp high below `tools.clearTop`. `tools.flip` goes from the notes to the PDF that was open last, or back; it does nothing on a split screen or when every tab is hidden, and is null without attached PDFs. `Actions.flip` goes to a certain one.
- On a split screen (`tools.splitPdf`) a notebook's `Page` has two `PageView`s. Inside it, `main` and `mainView` are the notes, while `editor` and `view` follow the half touched last (`PageView.onUsed`), which the toolbar and what opens over a page act on. Whatever belongs to the notes alone must use `main`. The second half has its own `tools.writingSplit`, which `finishWriting()` calls too. Sums, spelling and autocomplete, link rings and page search are on the notes only. Take an editor from `rememberEditor`, so that a document never has two.
- A document on a page is drawn from its `Face`, in `ui/page/Cards.kt`. `rememberFaces` reads faces and reads them again after `InkStore.saved` or a change in the library; `editor.faces` holds them. A face inside a face has a name only, so nothing shows itself without end.

## Covers, templates and where pages lie

- `docs.cover` is a `CoverDesign` written as JSON (`style/Cover.kt`). Older values are plain color keys, and both are read by `CoverDesign.of`. A new layout or picture is a new enum entry; an app that does not know it falls back.
- A printed page is `pages.template`, the key of a `Template`, over an ordinary `Paper`. **Add new prints to `Template`, never to `Paper`,** which Room reads by name. `prints()` describes a template as lines, shades and words, which the screen (`Painter.template`) and the PDF export both draw.
- Paper colors are `PaperTint`. A tinted page decides the color of "auto" ink: ask `editor.inkFor(pageId)`, not the theme.
- `docs.layout` is a `PageFlow`. Pages may lie side by side, so find them with `editor.leafNear(x, y)` and use `Leaf.left` or `across`, never the height alone.

## Drawings and what can be attached

- A drawing is an ordinary picture item whose file ends in `.drawing.png` and holds the strokes in a PNG chunk of its own (`ui/draw/DrawingData.kt`). So sync, backup, duplicating and older versions need nothing. Anything that rewrites picture files or re-encodes them would lose the strokes.
- A picture's file is never rewritten: editing makes a new file, and `redrawn` keeps the ink where it was on the page.
- `DrawTool` in `ui/draw/DrawTools.kt` is saved by `key`. As for the pens, **never change what a key draws** once people have it: a drawing is shaped anew when it is opened. To change a brush, give the tool a new key (`brush2`) and leave the old drawing of it in `brushOf`.
- The picture is rendered with `HardwareRenderer` (`pictureOfDrawing`): on a software canvas Ink draws no grain, and pencil and crayon would come out smooth.
- Each line is written to a draft in `noBackupFilesDir` (`Draft`) until the picture is on the page or thrown away.
- The suite is drawn in the app's own window, through `Tools.cover`, and hides the `PageView` meanwhile. **Do not draw ink in a dialog**: in a window of its own it trailed the pen on a real tablet.
- The pad keeps older lines as a picture on the graphics chip (`RenderNode`), so that a full drawing does not hold up the next stroke.
- What else should be attachable goes into `Attaching` and `AttachList` in `ui/page/Attach.kt`. Whatever goes through another app is launched in `rememberBringing`, which stays composed after the menu has closed.

## Pens and what moves them

- `brush()` in `ui/page/Brushes.kt` makes every pen from `StrokeKind`, color, size and `Look`. **Never change a family there once people have it:** ink is shaped anew each time it is drawn, so old notes would change. Add a `Look` instead. A name that is not known reads as null, the ordinary pen.
- A column on strokes has to be passed on by hand in `StrokeRow.copy` and compared in `StrokeRow.same`, since `StrokeRow` is no data class.
- `Mark.reach` says where a stroke is drawn again. A pen that gets more than twice as thick as chosen needs its own `Look.widest`, or it leaves crumbs.
- The pencil's grain is a texture that every renderer and the wet layer are given (`Grain.kt`); without it the line is smooth and nothing says why. Below Android 14 the library draws tiled textures only.
- To move the points of the pen, write a `Guide` (`Guides.kt`). It gets each point once and in order. Set `foresees` to false when guessed points would confuse it. `Rest` sees the points as the hand made them.
- Whoever makes new strokes of old ones passes on `look`, `onItem`, the recording and its moment, as `StrokeInputBatch.part` in `Cutting.kt` and `PageEditor.rub` do.

- The pen drawings, `PenRow`, `PenTip` and `ThicknessSlider` in `ui/page/PenPicker.kt` know nothing of `Tools` or a page, so other places that draw can use them. Thickness there is in millimeters; strokes are in page units, `MILLIMETER` of them to one. The dots of the slider are `penStops` and `highlighterStops` in `Thickness.kt`.
- A favorite is a `SavedPenPreset`. A highlighter has `"highlighter"` where a pen has its look. Older versions list it among their saved pen presets and use it as a pen.
- A tool added after people arranged their toolbar does not reach them by itself; the color dots are put in once by `Settings.offerColorDots`.
- A new `ToolbarTool` shows on the "Customize toolbar" screen by itself; give it a label and an `icon()`.

## Text, notes, tape and links

- `Extra` in `data/Extras.kt` is what an item of kind `Image` is when its `data` says so: `Words`, `Sticky`, `Tape` or `Link`. Ask with `item.extra`. `Digital.of` answers null for all of them. A new one is a class there, a `layer`, a branch in `Painter` and one in `PdfExport`.
- Layers from below: paper, items of layer 0, ink of the page, sticky notes each with its own ink and links, words on notes, tape. `Layers` sorts them; `PageView`, `Painter.page`, `pictureOf` and `PdfExport` all go by it. `PageView.above` is the cache for what lies over the ink.

  ![Order of the layers](tools/order.png)

- Ink on a note names it in `StrokeRow.onItem`, and words and links on it in `on`. Move, copy and delete them in the same step; `editor.thingsOn(id)` and `inkOn(id)` find them. **When the note is not there, draw them as part of the page.** The link is left out of `Synced.links` on purpose, which would clear the ink of a note deleted elsewhere.
- `editor.isAway(...)` says that something lies on a folded note, where nobody can see or touch it.
- `editor.open` holds the tape that was tapped. Pictures for the tutor, cards and exports leave tape out; thumbnails show it. Search calls `editor.uncover(area)`.
- `Typing` saves again and again without a step to undo and makes one step at the end (`editor.making`, `made`). `Tools.finishWriting()` saves it too. Undo and redo go through `tools.undo(editor)` and `tools.redo(editor)`, which ask what is being typed first.
- Text is laid out in page units by `TextPainter`, so it breaks at the same words at every zoom and in the PDF.
- Older versions need a picture in `items.image`. `drawForOlder` makes it once, when a change is done.
- `Digital.blank` marks a table made by hand, whose empty rows and columns stay.

## Beside the page

- An open PDF (`PdfPages`) is not closed when it leaves the screen. Take one with `pdfs.take(name) ?: pdfs.open(name)` and give it back with `pdfs.keep`, as `pdfOf` does. Only one view at a time has each, since it draws for one zoom and tells one view. `pdfs.warm` opens one ahead and draws it sharp at the size `PageView.opening` would give it, so keep the two in step. `pdfOf` has a kept one on the view in the first frame: a value that arrives a frame later means composing the whole page screen twice. Android short of memory, or the app out of sight, closes those kept.
- A PDF is warmed at import and again when `go` leads to it, before its screen is made; a second opener waits with `awaitWarm`, or the same pages are drawn twice. A picture of the page each was left at lies in `cacheDir/pdf-pages` and stands in for the rough picture (`PdfPages.stand`), also after a restart. It is written only when nothing on screen is waiting to be drawn, because Android draws one PDF page at a time in the whole app.

- `tools.readBeside(host, doc)` opens a document in the side panel; `BesidePane` shows it. The reader is a `PageView` with a `Grab`: it does not write, and its editor must not be changed.
- `Carry` holds the piece on its way. `Carry.spotOf` says where on the page it would land, `putDown` saves it as an `Image` item with a `SnapshotSource`, in one step to undo. `CarryLayer` draws it above everything, so it is in the `Box` of `PageScreen`, not in the panel.
- `Stencil` finds pieces and knows nothing of Android. It joins what is close, then the rows between ruled lines, then single words beside those. Its limits (`ASIDE`, `BELOW`, `ROW`, `NAMES`) were set by looking at two scientific papers and `charts.pdf`; the caption of a figure is left out, which the box can put right. `PieceTest` holds the cases.
- `PlacedItem.data` makes a picture a digital table or chart; `Digital` reads and writes it, `DigitalPainter` draws it. **Read it with `Digital.of`, which returns null for what it does not understand, and show the picture then.** A new kind of chart goes in `DigitalKind`, `Digital.kinds` and `DigitalPainter`, and an older version shows its picture.
- How tables and charts look is in [DESIGN.md](DESIGN.md). To see a change in `DigitalPainter` within seconds, draw it to a PNG in a plain test with Robolectric: add `org.robolectric:robolectric` and `isIncludeAndroidResources` for the moment, run with `@GraphicsMode(NATIVE)`, and do not commit that.
- Digital items are never cropped, and `PdfExport` draws them as a picture.
- A single selected table has side handles (`Selection.rewraps`, `Job.Rewrap` in `PageView`). `DigitalPainter.rewrapped` works out new column widths, which are saved in `widths`; `PlacedItem.resized` keeps the other side where it was. A table without `widths` is laid out from its text, as before.

## Recordings

- `voice/Voice.kt` records and keeps recordings, in the app's own scope; `LocalVoice` has it. `voice.moment()` is the point in the recording that something made now belongs to, or null.
- A stroke knows its moment (`StrokeRow.recording`, `recordedAt`, in milliseconds without the pauses). It is set when the pen goes down and never changes; whoever replaces strokes with others should pass it on, or a tap on them no longer leads anywhere.
- `Listening` ties the player to the ink: `jump` for a tap, `boxNow` for what is marked while it plays. `wordOf` in `Written.kt` decides which strokes are one word.
- A small player on the page is a `PlacedItem` with `recording` set. Its look is a `Face` under the recording's id (`PlacedItem.shown`), drawn by `CardPainter.player`, so it is also in thumbnails and exported pictures. `PagePlayers` lies over it with the button and whatever moves. `Listening.place` puts one beside the first word written during the recording.
- Deleting a recording leaves its players, which then say so; deleting a player leaves the recording.
- The list shows the recordings of a notebook and of the PDFs attached to it together.
- `voice.words(recordingId)` gives what was said, with times. `Transcriber` is the one thing to replace for another way of getting it.
- A stretch is saved as it was heard first, then `Corrector` goes over it and it is saved again. `Word.heard` is what stood there before, the fourth value in the row's JSON, which older versions pass over. A `Word` can hold several words once it was corrected.
- `corrected` takes a correction only when the words it quotes stand in that line, once. Keep it that strict: the AI miscounts and misquotes.

## Handwritten cards

- A side written with the pen is `frontPicture` or `backPicture`, named `<id>.ink.png`, with the strokes in the PNG as in a drawing. No column of its own. Anything that lists or shows a card has to show its pictures, since its text may be empty.
- Circled ink is `.ink.png` too but holds no strokes, so it cannot be written on again (`writtenIn`).
- The paper (`HandwritingSheet`) is drawn at the root in `NotesApp`, asked for through `CardStore.writing`, and the dialog steps aside meanwhile: in a dialog's window ink trails the pen.

## Quizzes

- `ReviewPane`, `Study` and `Fsrs` know nothing of quizzes. A `Quiz` goes through a fixed list of cards and calls `store.grade` for those that are due today; everything else is practice and leaves no trace.
- A new kind of question is an entry in `QuizMode`, a class of `Question`, a line in `fits` and one in `make` of `QuestionMaker`, and its input in `QuizPane`. **`make` returns null when anything is missing, and the card is then a flashcard.** Never show a question with a hole or a made-up filler.
- **Before `quiz.outcome` is set, the screen may show the front of the card and nothing else that tells the answer**, also not to TalkBack. `QuizTabletTest` goes through 312 mixed cards and looks at every text on the screen.
- Judge against `targetOf(card)`, never `card.back`: a card can ask for only a part of its back (a gap on the front, one bold part, or the bold one of several numbered questions). Null means that it cannot be told, so only a flashcard is left.
- Backs that are read as more than text: lines numbered from 1, or a chain with arrows, can be ordered (`stepsOf`); three to six lines with the same sign between two parts can be matched (`pairsOf`). One line that does not fit, and the whole back is plain text again.
- Wrong options come from `Card.wrong`, then from answers in the same deck that pass `Facts.couldBe`. Loosen that only with a test in `QuestionsTest`.
- Which kind a card was written for is not stored. `kindOf` in `Kinds.kt` reads it from the card (numbered back: ordering; pairs: matching; wrong options: multiple choice or true or false), and `missingFor` uses the quiz's own `fits`. The tutor is asked with `modes`, named as `QuizMode` in small letters (`CARD_MODES` in `ask/gemini.ts`). Keep the two lists alike.
- What is under way is in `store.quizzes` by place, scroll positions in `store.lists` and `store.scrolls`. They live as long as the app does, not longer.
- The same `seed` makes the same question, so undoing and changing the mode back shows it again.

## Settings

- A choice of the person's is one line in `settings/Settings.kt` and a row in `settings/SettingsScreen.kt`. It is kept in the preferences, redraws whoever reads it and goes along in backups. Read it with `LocalSettings.current`, or `tools.choices` outside Compose.
- What the pen's button does is a `PenButton`. A document's own choice (`Doc.penButton`) comes before the one in the settings; the PDFs attached to a notebook follow the notebook. A new one needs a label there, an icon in `ui/page/PenButtons.kt` and its work in `PageView.startJob`. `tools.flip` is what "Switch PDF" calls; it is offered only while that is set. Two quick presses above the page (`penButtonTwice`) are told by `SPen` from the hovering pen (handling both motion buttons in `watchButton` / `buttonHeld` and standard Android stylus key events via `SPen.readKey` wired in `MainActivity.dispatchKeyEvent`) and done by `PageView.pressedTwice`.
- Toolbar and flick-up toolwheel slots (`ToolbarSlots` / `ToolWheelSlots`) support 3-level inheritance via `resolveToolbar(docId, folderChain)` / `resolveWheel(docId, folderChain)`: document override (`toolbarDoc:<id>` / `wheelDoc:<id>`), nearest folder override (`toolbarFolder:<id>` / `wheelFolder:<id>`), then the app default (`toolbarTools` / `wheelTools`). Folder and document overrides live locally in SharedPreferences and trigger recomposition via `toolOverrideTick`.
- Links to YouTube go through `LocalUriHandler`, which opens them in the app chosen there.
- Paper and the ink on it can be light in a dark app: use `colors.canvas`, `colors.paper` and `colors.pageInk` for what is on a page, never `colors.page` or `colors.ink`.

## Scanned paper

- `trace(photo, across)` turns a photo into `TracedPage`; `rows` in `Scans.kt` makes strokes of it. Sizes in `Tracer.kt` are set for a sheet 2200 pixels high and scale with `unit`.
- **Ink that came off paper has `InputToolType.UNKNOWN` in its inputs.** `Readings.written()` skips it, or the app would learn the handwriting of whoever wrote the sheet, or its own copies. Whoever makes new strokes out of old ones passes the tool type on, as `Rest.kt` does; whoever makes ink that the person did not write uses UNKNOWN too.
- `Hand` is worked out anew for each scan, in under a second, and saved nowhere. It needs 12 letters; a capital counts once it was seen, any other letter after two times. `hand.write(text, seed)` gives strokes standing on 0 with small letters 1 high, or null when a letter is missing.
- `addScan` for an open notebook saves through `InkStore` and then calls `changedElsewhere()`, so that the open page takes the new pages over the way it does with those of another tablet.
- The scanner is `LocalPaperScanner`. Google's needs Play services; without them the photo picker opens. Tests put their own there, with a sheet from `MadeUpSheet`. Never use a photo of real notes.

## Privacy and crash reports

- **Whoever sends something new off the device, or sends it elsewhere, changes `ui/Privacy.kt` in the same pull request.** People are told that this page is complete. [SERVER.md](SERVER.md) says where its lines come from.
- `CrashReports.watch()` is the first thing the app does. What ends the app without an exception, such as a crash in C++ or not answering, is asked from Android at the next start (`lookBack`, from Android 11).
- The message of an exception ends up in a report. Do not put what people wrote into one. Errors from reading JSON quote it, so their messages are left out.
- What comes up on Home by itself takes turns in one `LaunchedEffect` in `ui/NotesApp.kt`: a crash report first, then an update.

## The rest

- Tools: the toolbar is in `Toolbar.kt`; add a `ToolButton` in the group passed as `more` in `PageScreen.kt`. Put a new one behind "More tools" or at the end: anywhere before "Side panel" pushes that out of sight on a tablet that lies, and `KeyboardTest` and `BackupSyncTest` then fail. Trays open with `Popup(towardsPage(), ...)`.
- Places in the app: `Place` and `Screen` in `ui/NotesApp.kt` and `ui/Screens.kt`. All moves go through `go`, which finishes the last stroke first. `Room.compact` (`!phone && width < 840.dp`) and `Room.wide` (`!phone && width >= 1100.dp`) tune card grids and `Home` rows, and `PageView.besidePaper` scales page margins and zoom (`1.5f * dp` max) across tablet sizes.
- Look: only colors, type and shapes from `ui/theme`. Icons are Lucide, 20dp, one drawable each. Touch areas are 48dp.
- Build minutes are limited, so compile on your own machine when you can. On GitHub, run only the tests you need: start the Build workflow on your branch with `only` set to a test class (the command is at the top of `.github/workflows/build.yml`). The full run comes when a branch is joined to `main`.
- Tests: extend `TabletTest` for screens, on the `junit4.v2` rule only. Give screenshots a name with `shot("name")`; look at them on the `screenshots` branch, or on `shots-<your-branch>`.
