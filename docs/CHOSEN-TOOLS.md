# The 17 tools to build next

On 25 December 2026 the owner chose these from a list of tools that other note apps have. **None is started.** This page is for whoever builds them. The ten that were not chosen are in [TOOL-IDEAS.md](TOOL-IDEAS.md).

**What is the owner's and what is not.** The owner chose each tool from its drawing and the sentence in *italics* below it. Everything else here, such as names, sizes, what is saved and the order, is a suggestion by the agent who read the code. Change it where you find something better, and write that down in [DECISIONS.md](DECISIONS.md). Nothing here was tried in code. What to try first is marked **Try first**.

Read [HOOKS.md](HOOKS.md) before you start. Paths without a folder are under `app/src/main/java/io/github/pwpp08/notes`.

## Order

One pull request for each step. A step needs only what the last column says.

| Step | Tools | Work | Needs |
| --- | --- | --- | --- |
| 1 | [Any color](#any-color-kept-in-your-palette), [Erase only highlighter](#erase-only-highlighter), [Straight highlighter](#straight-highlighter) | Small | Nothing, no new database version |
| 2 | [Dashed and dotted lines](#dashed-and-dotted-lines), then [Fountain and brush pen](#fountain-and-brush-pen) | Medium | A new column on strokes |
| 3 | [Erase part of a stroke](#erase-part-of-a-stroke) | Medium | The eraser menu of step 1 |
| 4 | [Bookmarks](#bookmarks) | Small | New columns on pages |
| 5 | [Text boxes](#text-boxes) | Medium | `items.data` |
| 6 | [Tape](#tape), then [Sticky notes](#sticky-notes) | Medium | `items.data` and a layer above the ink |
| 7 | [Links](#links), [Handwriting to text](#handwriting-to-text) | Medium | `items.data`; the second needs text boxes |
| 8 | [Tables](#tables) | Large | Digital tables on `main` |
| 9 | [Steadier lines](#steadier-lines), [Ruler](#ruler), [Pencil](#pencil) | Medium | The way step 1 changes pen events; the pencil needs step 2 |
| 10 | [Solve a written sum](#solve-a-written-sum) | Large | Text boxes, to keep an answer |

## Do not build twice

Three branches were open when this was written. Look in [STATUS.md](STATUS.md) for whether they are on `main` by now.

| Branch | What it brings | What that means here |
| --- | --- | --- |
| `claude/project-thread-49awny` | Reading a PDF beside the notes, and "Make digital": a printed table or chart becomes a drawn one whose cells can be edited (`digital/Digital.kt`, `DigitalPainter.kt`, `DigitalDialog.kt`). Saved as an item of kind `Image` with its content as JSON in the new column `items.data` | Tables build on it. Text boxes, tape, sticky notes and links use the same column |
| `claude/project-thread-ob979n` | A recording as a small player on the page (`items.recording`) | Nothing here touches recordings |
| None yet: scanning paper notes | A photo of written paper becomes ink that can be edited, and text can be rewritten in the owner's own letters | Handwriting to text goes the other way, from ink to typed text. Leave the rest to it |

If `items.data` is not on `main` when you get to step 5, wait for that branch or ask the owner. Do not add a second column for the same thing.

## Rules for all of them

### Saving

1. **Never add a name to `StrokeKind`, `ItemKind` or `Paper`.** A tablet with an older version crashes when it reads a name it does not know. Every new thing below is a new nullable column, or JSON in `items.data`, on a kind that exists.
2. Take the next free database version from [STATUS.md](STATUS.md) and write there that you have it. It was 18 when this was written. HOOKS.md says how to add one.
3. Columns suggested here:

   | Column | Holds | For |
   | --- | --- | --- |
   | `strokes.look`, text | `fountain`, `brush`, `pencil`, `dashed`, `dotted`. Null is the pen of today. Read a name you do not know as null | Pens |
   | `strokes.onItem`, text | Id of the sticky note that the stroke was written on | Sticky notes |
   | `pages.bookmark`, whole number, and `pages.bookmarkName`, text | Color and name. Null color is no bookmark | Bookmarks |

4. `StrokeRow` is not a data class. A new column has to be passed on by hand in `StrokeRow.copy` in `data/Ink.kt`, and compared in `StrokeRow.same` inside `PageEditor.takeOver`. Otherwise moving a stroke forgets it, and a change from another tablet is not shown.
5. `items.data` starts with what it is: `{"kind":"text", …}`. The kinds suggested here are `text`, `tape`, `sticky` and `link`. `Digital.of` answers null for them because they have no `columns`; add a test that keeps it so. Read all of it leniently, since it can come from a newer version.
6. Version 1.0 draws an `Image` whose `image` is null as a **grey box**, and ignores `data`. So decide for each kind what an older tablet shows. It is said below.
7. `items.image` names a file that is never rewritten. A picture for older versions is made once, when the editing ends, not at every letter.

### Drawing

![Order of the layers](tools/order.png)

Violet is new. Everything placed lies **under** the ink today, so tape and sticky notes need a layer above it:

- `InkCache` has `takes` for strokes and `takesItems` for items. Turn `takesItems` into a question about one item, and add a third cache to `PageView` for what lies above, drawn after the ink. Its cells already draw items first and strokes after, which suits a note with ink on it.
- `Painter.page` draws thumbnails and cards on its own and needs the same order. So do `pictureOf` in `Snapshot.kt` and `PdfExport`.
- `PageView` calls both caches when something is lifted, dropped or touched. Find every place that names `under` and `cache`.
- `SelectionMenu` offers "Crop" for every item of kind `Image`. Hide it for the new kinds.
- `editor.itemAt` has to answer with what lies on top first.
- Keep the warning at the top of `InkCache` in mind: on Android 14 a drawn stroke that nothing holds on to crashes the app.

`Mark.reach` is the box that says where a stroke has to be redrawn. It reaches `size + 3` around the path. A pen that gets more than **twice** as thick as chosen draws outside it and leaves crumbs, unless you widen the box for that pen.

Very thin strokes, seen from far, are drawn by `Sketch` as plain lines. Dashes and grain are not seen there, which is fine.

### Pens and menus

![Menus](tools/menus.png)

- `PenMenu` and `SelectionMenu` are in `ui/page/PageScreen.kt`, the toolbar in `Toolbar.kt`. The eraser has no menu yet: build it like `PenTool`, where a second tap opens it.
- `Preset` is saved in the preferences as `color,size;color,size`. Reading takes the first two parts and ignores more, so a third part for the look is safe in both directions.
- "Line" is offered only for the ordinary pen, since a stroke has one `look`.
- A choice of the person's goes along in backups only when it is in `Tools.chosen()` and `Tools.restore()`, or in `settings/Settings.kt`.
- New buttons go in the toolbar's `more` group. Tape, Text and Sticky note are three more; look at whether they fit when the toolbar is upright on a small tablet, and put them behind one plus if not.
- `Tool` in `ui/page/Tools.kt` is not saved and may grow. New work for the pen is a new `Job` in `PageView`.

### Changing what the pen reports

Straight highlighter, steadier lines and the ruler all move the points before the ink library sees them. `ui/page/Pressure.kt` does that for pressure and is the pattern: a `MotionEvent` goes in, a changed one comes out, for all points between frames too. In `PageView` three calls need it: `wet.startStroke`, `wet.addToStroke` (**and its guess of the next points**) and the finishing of the stroke. Notes written before stay as they are, because what is saved is where the line went.

### Also for every tool

- One thing a person does is one step to undo. Go through `commit`.
- The phone shows everything and changes nothing. Tapping tape, folded notes and links works there.
- `whats-new.txt`, README and STATUS change in the same pull request, and what only a real pen can show goes under "Never tried".
- Look at every tool on white and on black paper.

## Pens

### Fountain and brush pen

![Fountain and brush pen](tools/fountain.png)

*Lines swell and thin like a real nib or brush. The fountain pen suits writing, the brush titles.*

**What the person does.** Opens the pen's menu and picks Fountain or Brush under "Kind". Each of the three presets remembers its own.

**How it draws.** In `ui/page/PageEditor.kt` beside `penFamily`, made the same way:

- Fountain: a flat tip held at an angle. `BrushTip` takes `scaleX`, `scaleY` and `rotationDegrees`; start with 1, 0.35 and 45 degrees, and pressure from 0.6 to 1.5 times.
- Brush: a round tip, pressure from 0.2 to 2 times. No more than that, see `Mark.reach` above.
- Without pressure, as from a finger, the fountain pen still swells by direction and the brush stays even.

`brush()` gets the look as a parameter. It is called for the finished stroke, twice in `Mark`, and for the wet one in `PageView`. All must agree, or the line jumps when the pen lifts.

**Take care.** Never change `penFamily`: all old notes are drawn with it. The same holds for the new ones once they are out.

**Older versions** draw them with the ordinary pen. **PDF export** works by itself, because it fills the outline.

**Done when** a stroke keeps its look after moving, copying, undo, closing and reopening, and sync. **Real pen:** the numbers above are a guess and have to be tuned by hand.

Seen in [Goodnotes, Notability, Noteshelf, CollaNote](https://support.goodnotes.com/hc/en-us/articles/7353756785679-Using-the-Pen-tool). Goodnotes gives the brush a stronger answer to pressure than the fountain pen.

### Pencil

![Pencil](tools/pencil.png)

*A grainy line that gets darker when you press, for sketches and shading.*

**What the person does.** Picks Pencil under "Kind". Pressing makes it darker rather than wider; leaning the pen makes it broad, for shading.

**How it draws.** The ink library has no ready pencil that is public. Make a `BrushPaint` with a `TilingTexture` of grain, and let pressure drive `OPACITY_MULTIPLIER` and tilt drive `SIZE_MULTIPLIER`. Draw the grain yourself, a grey PNG of 256 pixels whose edges meet, so that nobody else's license comes with it.

- The texture has to be handed to the renderer: `CanvasStrokeRenderer.create(textureStore)` in `Painter`, and `wet.textureBitmapStore`, which must be set before the wet layer is first used. Without it the line is smooth.
- Below Android 14 the library draws only **tiled** textures, not stamped ones. The app starts at Android 10.

**Take care.**

- Shading looks like scribbling to delete. `PageEditor.deleteScribbled` must leave pencil strokes alone, or shading erases the drawing under it.
- PDF export fills outlines with one color, so grain and darkness get lost. Put the pencil strokes of a page into the PDF as one see-through picture, or say in STATUS that they come out solid.

**Older versions** draw it with the ordinary pen. **Try first** how fast a page with some thousand pencil strokes scrolls. **Real pen:** tilt, and how dark is dark enough.

Seen in [Goodnotes, Notability, Samsung Notes, Noteshelf](https://www.sammyfans.com/2026/04/24/samsung-notes-update-tables-pencil-highlighter-fit-to-screen/).

### Dashed and dotted lines

![Dashed and dotted lines](tools/dashed.png)

*For hidden edges, borders, arrows and boxes. A switch on the pen you already have.*

**What the person does.** Picks a line under "Line": solid, dashed or dotted. Holding the pen still gives clean dashed boxes and arrows, as with the solid pen.

**How it draws.** A `BrushTip` with `particleGapDistanceScale` leaves gaps by distance. Dots are a round tip with a gap of about two sizes. For dashes the library has `StockBrushes.dashedLine(DashedLineVersion.V1)`. Name the version, so that an update of the library never changes old notes. No pressure on either.

**Try first** what that stock brush looks like at sizes 1.5 to 9, and whether `shape.getOutlineCount` gives one outline for each dash, which PDF export relies on. If not, make dashes from a long tip that turns with `DIRECTION_IN_RADIANS`.

**Take care.** `addShape` makes the clean shape from the drawn stroke and has to keep its look. The eraser of whole strokes only feels a dash, not a gap; ask for the path as well, or thin dotted lines are hard to hit.

**Older versions** draw a solid line.

**Done when** a dashed box made by holding still survives undo, saving and PDF export.

Seen in [Goodnotes, Notability, Samsung Notes, Noteshelf](https://www.sammyfans.com/2026/05/16/one-ui-9-beta-unlocks-2-advanced-tools-in-samsung-notes/).

### Any color, kept in your palette

![Any color](tools/colors.png)

*Pick any color, take one from a picture, and keep your favorites. Notes has 7 pen and 5 highlighter colors.*

**What the person does.** Below the fixed colors is a row "Your colors" with a plus. The plus opens a color wheel with a slider for brightness, a field for a code such as `#4D7EA8`, and a dropper. With the dropper, a tap on the page takes the color there. Holding a color offers to remove it. Up to 12 are kept, as in Goodnotes.

**How it works.** Colors are plain numbers in `StrokeRow.color` already, so nothing changes in the database. Keep the row in the preferences and in `Tools.chosen()`. Pen and highlighter have a row each; the highlighter keeps its see-through `0x66`. The dropper can use `pictureOf` in `ui/page/Snapshot.kt` for a tiny area. Offer the row in `SelectionMenu` for recoloring too.

**Take care.**

- `StrokeRow.AUTO` is 0 and means dark on light paper and light on dark. Only the first fixed color is that. A picked black stays black and disappears on black paper: when someone picks a color close to black or white, offer the automatic one.
- `colorNames` gives a name for TalkBack. For others say the code.

**Done when** a color picked in the wheel is in the menu after a restart and after restoring a backup.

Seen in [Goodnotes, Notability, Noteshelf, OneNote](https://paperlike.com/blogs/paperlikers-insights/app-review-goodnotes-vs-notability).

### Steadier lines

![Steadier lines](tools/steady.png)

*A slider that smooths out a shaky hand while you write.*

**What the person does.** Moves a slider in the pen's menu, from off to strong. Off is the default and is exactly the pen of today.

**How it works.** Change the points on their way in, see above. The simplest that feels right is a line pulled on a string: the ink follows the pen at a distance, and small shakes inside that distance do nothing. On lifting, the line runs on to where the pen is, so that letters are not cut short. Measure the distance in dp on the screen, not on the page, because a hand shakes the same at every zoom.

**Take care.**

- Do not do it in the brush. The library has an input model for that, but it would be part of the brush, and old notes would change with the slider.
- The guess of the next points works against it. Leave it out when the slider is up.
- Letters must stay readable to the handwriting reader even at the strongest. If they do not, make the strongest weaker.

**Done when** a test sends a zigzag of 2 dp along a line and gets a line that strays less than half of it, and one with the slider off gives the very same points as before. **Real pen:** the delay it brings.

Seen in [Goodnotes, Freenotes, CollaNote](https://www.goodnotes.com/blog/goodnotes-vs-freenotes).

### Straight highlighter

![Straight highlighter](tools/straight.png)

*Every highlight comes out level, without waiting for it to snap.*

**What the person does.** Turns on "Keep level" in the highlighter's menu. The mark then stays at the height where the pen came down, while it is being drawn.

**How it works.** The event that goes to the ink library gets the height of its first point. The guess of the next points gets it too. Keep the points that `Rest` sees unchanged, or turn holding still off for the highlighter while this is on, because there is nothing left to straighten.

**Take care.** With it on, nobody can mark along the margin from top to bottom. That is what the switch is for. Whether it should start switched on is the owner's to say; suggested is off, so that nothing changes by itself.

**Done when** a slanting drag gives a stroke whose points all have the same height, on a zoomed page too.

Seen in [Goodnotes, Noteshelf, Freenotes](https://paperlike.com/blogs/paperlikers-insights/noteshelf-review).

## Erasing

### Erase part of a stroke

![Erase part of a stroke](tools/partial.png)

*Rubs out only what you touch, with a size you choose.*

**What the person does.** Opens the eraser's menu and picks "What it touches" and a size. "Whole strokes" stays the default. The menu counts for the pen's button and for the eraser end of a pen as well.

**How it works.** `PageEditor.rub` finds the strokes along the eraser's way; `finishRubbing` commits. For this mode:

1. Bring the eraser's way into the stroke's own measure, by the inverse of `Mark.at`.
2. Leave out the part of the path that is closer to it than the eraser's radius plus half the line's thickness. The round ends of what remains then stop where the eraser was.
3. Put a new point, between its neighbors in place, pressure, tilt and time, at each cut. Points can lie far apart in fast writing, so do not only drop points.
4. Make a `StrokeRow` from every remaining piece: new id, the **same `z`**, `place`, color, size and `look`, inputs that start at time 0. Give it the same `recording`, and `recordedAt` plus the time at which the piece began, or tapping it no longer finds the right moment.
5. While the pen moves, show the pieces without saving. When it lifts, commit once: the old rows removed, the pieces added.

**Take care.**

- Drop pieces shorter than about half the line's thickness, or rubbing leaves dots.
- Rubbing across the same stroke again and again must cut the pieces, not the original.
- The eraser's radius is 9 dp now (`eraserRadius` in `PageView`). Suggested sizes are 5, 9 and 16 dp, and the circle on the screen shows it.
- Highlighter has a slanted tip, so its cut is not round. That is fine.

**Older versions** see ordinary strokes.

**Done when** unit tests cover a cut in the middle, at an end, twice in one stroke, through a turned and enlarged one, and over all of it; one undo brings everything back; and the sum of the pieces never reaches into what was rubbed.

Seen in [Samsung Notes, Goodnotes, Notability, OneNote](https://www.samsung.com/us/support/answer/ANS10003634).

### Erase only highlighter

![Erase only highlighter](tools/only.png)

*Highlighter goes, the writing under it stays. The lasso could get the same choice.*

**What the person does.** Turns on "Only highlighter" in the eraser's menu. It works with both ways of erasing. The eraser's icon shows that it is on, for instance in the color of the highlighter, so that nobody wonders why the pen stays.

**How it works.** `PageEditor.rub` leaves out strokes that are not `StrokeKind.Highlighter`. The lasso's choice is an extra: a row "Everything, only pen, only highlighter" when Lasso is tapped again, asked in `PageEditor.select`.

**Done when** rubbing over marked writing removes the mark only, and one undo brings it back.

Seen in [Samsung Notes, Goodnotes, Notability, Noteshelf](https://www.samsung.com/us/support/answer/ANS10003634).

## Studying

### Tape

![Tape](tools/tape.png)

*Cover an answer with a strip, tap to peek, tap again to cover. One button covers all again.*

**What the person does.** Picks Tape and draws along what should be hidden. A level strip appears, as high as chosen in its menu, in one of five colors. A tap with a finger opens it: only a dashed outline stays and the answer shows. Another tap covers it. When any strip on the page is open, a button "Cover all" shows.

**How it is saved.** An item of kind `Image` with `data` `{"kind":"tape","color":"pink"}`; place, size and turn are those of every item. Whether it is open is **not** saved: it is kept in memory while the document is open, and everything is covered when it is opened again. So peeking makes no change, no undo step and no sync.

**How it works.** It lies above the ink, see [Drawing](#drawing). A tap comes to `onTap` in `PageScreen.kt`; ask for tape before recordings and cards, in this order: tape, sticky note, link, recording, card. With the lasso in hand a tap selects, as with pictures, and the strip can be moved, made longer and deleted.

**Take care.**

- Writing on a covered strip would vanish under it when the pen lifts. When the pen comes down on one to write, open it first.
- The tutor, automatic flashcards, search and flashcards from the lasso work with what lies under the tape. All pictures for them come from `pictureOf`, so leave the tape out there. A find by search under a strip opens it.
- Thumbnails and cards show it covered.
- Exports leave it out, as Notability does. The PDF is made in `pdf/PdfExport.kt`, pictures in `pdf/PictureExport.kt` through the same `pictureOf`. Another good answer is to ask.
- To cover a picture or print works the same, as the strip knows nothing of what is under it.

**Older versions** show a grey strip that lies under the ink, so handwriting shows over it and a picture is covered for good. Nothing breaks.

**Done when** a peek and "Cover all" leave the document unchanged, the strip hides pen, highlighter, pictures and PDF print, and it works with a finger on the phone.

Seen in [Goodnotes, Notability, Samsung Notes, Freenotes](https://www.goodnotes.com/blog/tape-tool-tips-tricks).

### Solve a written sum

![Solve a written sum](tools/sums.png)

*Write a sum that ends in = and the answer appears. Your tutor explains; this only fills in the result.*

**What the person does.** Writes `12 × 8 + 4 =` and lifts the pen. Shortly after, `100` appears behind it in orange. Tapping it keeps it as a text box. Writing on makes it go away.

**Try first, before anything else.** The handwriting reader (`reading/Recogniser.kt`) is made for words in one language and knows no maths. Nobody has looked at how well it reads `12 × 8 + 4 =`. Write thirty sums by hand on a real tablet and count. If fewer than nine in ten are right, tell the owner before going on. The other way is to send a picture to the tutor's server, which costs, needs a connection and has to be said in `ui/Privacy.kt`.

**How it works.** `Readings` reads a page once writing has rested for 2.5 seconds and gives `ReadLine`s with several guesses. Take a line whose guess ends in `=` with nothing behind it:

1. Turn `x`, `X`, `·` and `*` between numbers into `×`, `:` into `÷`, and a comma into a point.
2. Go on only if nothing but numbers, brackets and `+ − × ÷ ^ %` is left, with at least one sign between two numbers.
3. `Formula.read` in `ui/widgets/Formula.kt` works it out, and `Calculator.write` in `Calculator.kt` writes it without the tail of 0.1 + 0.2. `Formula` takes the letter x for an unknown and does not know `%`, so step 1 has to come first and `%` needs a line of its own.

**Take care.** A wrong reading gives a wrong answer that looks right. Show in small letters below it what was read, and show nothing when in doubt, such as when dividing by zero. The answer is only drawn over the page and never saved unless it is tapped. Give it a switch in the settings. Written fractions, roots and sums in columns are not part of this.

**Done when** unit tests cover the turning into a sum, including lines of ordinary text ending in `=` that must give nothing.

Seen in [Samsung Notes, MyScript Notes](https://www.samsung.com/us/support/answer/ANS10001384/).

## Things to put on a page

### Sticky notes

![Sticky notes](tools/sticky.png)

*Colored notes you write on, move about and fold away to a small mark.*

**What the person does.** Taps Sticky note, and a yellow square appears in the middle of the view. The pen writes on it like on paper. With the lasso it is moved, made larger, turned, copied and given one of five colors. Its corner folds it away to a small square of the same color, and a tap opens it again.

**How it is saved.** An item of kind `Image` with `data` `{"kind":"sticky","color":"yellow","folded":false}`, about 200 by 200. Ink that starts on an open note gets the note's id in `strokes.onItem`. Its place is still measured from the page, like all ink, so an older version shows it where it belongs.

**How it works.** Notes lie above the page's ink and under the tape, each with its own ink. When one note partly covers another, the ink of the lower one must not show on the upper. So let the drawing of a note draw its strokes too, rather than all notes first and all ink after.

- Whatever is done to a note is done to its ink in the same step: move, turn, enlarge, copy, delete, and going to another page. A copy's ink gets the id of the copy.
- Ink of a folded note is left out of `marksIn`, or the lasso and the eraser touch what nobody sees.
- `linesOf` in `reading/Lines.kt` sorts strokes into lines. Give it each note's ink on its own, or it mixes with the page below. A find by search on a folded note opens it.

**Take care.** **No stroke may get lost.** When a stroke names a note that is not there, because another tablet deleted it meanwhile, draw it as ink of the page. For the same reason do not add this link to `Synced.links`, which clears what hangs on something deleted.

**PDF export** draws the note with its ink, folded ones as the small square. **Older versions** show a grey square under the ink.

**Done when** moving, folding, deleting and undoing keep note and ink together, also after sync between two databases, and a stroke without its note is still seen.

Seen in [Goodnotes, Notability, Samsung Notes, Noteshelf](https://jenlovestech.de/en/videos/samsung-notes-tips-guide/).

### Text boxes

![Text boxes](tools/text.png)

*Type on the page with a keyboard and put the box where you want it.*

**What the person does.** Picks Text and taps the page; a box with a cursor appears and the keyboard comes up. The sides change the width and the height follows the text. A tap outside ends it. A double tap, or Text in hand and one tap, opens it again. A small row offers size, bold and color.

**How it is saved.** An item of kind `Image` with `data` `{"kind":"text","text":"…","size":16,"bold":false,"color":0}`, where color 0 is dark or light by the paper, as with ink. One look for the whole box is enough for a start.

**How it works.** Lay the text out with Android's `StaticLayout` in the measure of the page, with the app's own typeface, and scale the canvas. Lines then break at the same word at every zoom, on every tablet and in the PDF. While typing, a Compose text field lies over the box at the same scale. Draw it in `Painter.item` like the digital tables, not in a second place.

**Take care.**

- **Nothing typed may get lost.** Save after two seconds of rest, at the end, and from `Tools.finishWriting()`, which everything that leaves a page calls first. An empty box is removed.
- The keyboard must not cover the box; move the page up.
- Undo in the toolbar while typing should undo typing.
- Search finds only handwriting and PDF print. Add typed text in `PageSearchBar` and in the search on Home, where it is quickest to look for the words in `items.data` and then read the JSON.
- The scaled corners make the letters larger, the sides only make the box wider.
- Typed text in imported Samsung notes becomes a picture today (`samsung/`). It could become text boxes. That is an extra.

**Older versions** need a picture in `items.image`, made when editing ends, as "Make digital" does. Without one they show a grey box. **PDF export** should write real text with the typeface inside, so that it can be searched; the picture is good enough at first.

**Done when** text survives turning the tablet and leaving in the middle of a word, is found by search, and breaks its lines the same at two zooms and in the PDF.

Seen in [Goodnotes, Notability, Samsung Notes, Squid](https://support.gingerlabs.com/en-us/articles/16300108-getting-started-with-notability).

### Tables

![Tables](tools/table.png)

*Choose rows and columns, then write or type in them.*

**Most of it is on the branch `claude/project-thread-49awny`**: a table drawn from text, saved in `items.data`, edited in a dialog with "Add row" and "Add column". Build on that and do not make a second kind of table.

**What the person does.** Picks Table, and a grid of small squares asks for rows and columns. The empty table appears in the middle of the view. A double tap opens the cells for typing. The pen writes over it anywhere.

**What is missing for that.**

1. An empty table. `Digital.tidy` takes out empty rows and columns, and `Digital.of` answers null for a table with nothing in it, so a new one would vanish. Give tables made by hand a mark in the JSON, such as `"blank": true`, that keeps them.
2. The picture in `items.image` for older versions. A digital table has one from the print it was made of; this one has to be drawn.
3. Taking out a row or column, and dragging a line to make a column wider. Widths need a new list in the JSON.
4. Ink that belongs to the table. As a start it only lies on top, as over a picture: moving both needs the lasso around both. Better is `strokes.onItem` of the sticky notes, with the table's id. The strokes then move along, but do not go with their cell when a row is added above. Say so in STATUS.

**Done when** an empty table of three by three survives closing and reopening, and typed cells appear in search if text boxes do.

Seen in [Samsung Notes](https://www.sammyfans.com/2026/04/24/samsung-notes-update-tables-pencil-highlighter-fit-to-screen/).

## Tidying and drawing

### Ruler

![Ruler](tools/ruler.png)

*Lay it at any angle and draw along its edge. It shows degrees and length.*

**What the person does.** Taps Ruler, and it lies on the page. One finger moves it, two turn it. The pen draws along whichever edge it starts near. The angle shows on the ruler, and the length beside the pen while drawing. Another tap on Ruler puts it away.

**How it works.** It is not part of the document: position and angle live in `PageView` and are not saved. A stroke that starts within 16 dp of an edge has all its points moved to the nearest place on that edge, on their way in, see [Changing what the pen reports](#changing-what-the-pen-reports). What is saved is an ordinary stroke. The angle settles at every 15 degrees; `settledTurn` in `ui/page/Placing.kt` does the same for quarter turns of the lasso.

An ordinary sheet is 840 wide and becomes A4 in the PDF, so 4 units are 1 mm. Lengths are right on paper printed at full size, not on the screen.

**Take care.**

- Fingers on the ruler move the ruler, others the page. A resting hand must not push it: ignore fingers while the pen is down.
- It should keep its size on the screen while the page is zoomed, but its marks have to follow the page.
- Holding still and scribble to delete are off for a stroke along the ruler.

**Done when** a shaky drag along an edge at 14 degrees gives points that lie on one line. **Real pen:** whether hand and ruler get in each other's way.

Seen in [Goodnotes, Notability, OneNote, Freenotes](https://paperlike.com/blogs/paperlikers-insights/app-review-goodnotes-vs-notability).

### Handwriting to text

![Handwriting to text](tools/convert.png)

*Circle writing and turn it into typed text, to copy or to keep. Notes already reads your handwriting for search. Goes with text boxes.*

**What the person does.** Circles writing with the lasso and taps "To text". A small window shows what was read, ready to be corrected, with "Copy" and "Replace". Replace puts a text box where the writing was.

**How it works.** The page has mostly been read already: `Readings.textOf(docId)` gives lines and words, and each word knows its strokes. Take the words whose strokes are selected, in order, with line breaks kept. When the page is not read yet, wait for it. The language is that of the notebook. `Readings.want` fetches a missing one, and `hurdle` in `reading/SearchBar.kt` has the words for what stands in the way.

Replace is one step to undo: the strokes removed and the text box added, in one `InkChange`. Its size follows the height of the written lines and its color that of the ink.

**Take care.** The text loses its tie to a recording; say nothing, but keep it in mind when both are used. Formulas are not read reliably. Highlighter and drawings inside the circle stay as they are.

**Done when** a test with `FakeRecogniser` replaces two lines and one undo brings the ink back. **Real handwriting** was never tried, see STATUS.

Seen in [Samsung Notes, Goodnotes, Notability, MyScript Notes](https://www.samsung.com/us/support/answer/ANS10003634).

## Getting about

### Bookmarks

![Bookmarks](tools/bookmark.png)

*Mark a page, give it a name and a color, and jump back to it.*

**What the person does.** Opens the menu of a page in the pages panel and taps "Bookmark", gives it a name and one of five colors. A small ribbon shows at the top of the page and on its thumbnail. The panel gets a switch "All pages, Bookmarks"; the second is a list of ribbons with names, and a tap goes there.

**How it is saved.** In `pages.bookmark` and `pages.bookmarkName`. Put both in `Synced.together`. No name means "Page 12", worked out when shown, since pages move.

**How it works.** The panel is `ui/page/PagesPanel.kt`. `Page` is a data class, so undo and changes from other tablets work by themselves. Write a change with `commit(InkChange(pagesRemoved = …, pagesAdded = …))`. The ribbon is drawn by the screen, not on the paper, so it is not in exports or pictures for the tutor.

**Take care.** Pages of a PDF can be marked too. A canvas has no pages, so leave it out there. An exported PDF could carry the bookmarks as its table of contents; that is an extra.

**Older versions** show nothing and keep it.

**Done when** a mark stays with its page after pages were moved, and after deleting the page and undoing.

Seen in [Goodnotes, Noteshelf](https://paperlike.com/blogs/paperlikers-insights/noteshelf-review).

### Links

![Links](tools/links.png)

*Turn a word into a link to another page, note or website.*

**What the person does.** Circles a word with the lasso, or draws around print in a PDF, and taps "Link". A window offers a page of this document, another document, or a web address. A blue line appears under the word; the ink keeps its color. A tap with a finger goes there, and the app's back button comes back.

**How it is saved.** An item of kind `Image` over the word with `data` `{"kind":"link"}`. Where it leads is in columns that exist for snapshots: `sourceDoc`, `sourcePage` and `sourceArea`, or `sourceUrl`. For a whole document take its first page, because `Goal.of` needs one.

**How it works.** `LocalGoToSource` already goes to such a place and back, and `LocalUriHandler` opens web addresses, YouTube in the app chosen in the settings.

**Take care.**

- A link has to move with its word. When the lasso catches all ink that a link lies on, let `PageEditor.select` take the link along.
- Open only addresses that start with `http://` or `https://`. Notes can come from backups and other tablets.
- When the document is gone there is a message already, worded for snapshots. When only the page is gone, `PageView.show` does nothing without a word; add a message.
- Links inside a PDF itself are something else and not part of this.

**Older versions:** give the item a tiny see-through picture as its `image`, or they cover the word with a grey box.

**Done when** a link leads to a page and back, moves with its word, and says so when its goal is gone.

Seen in [Samsung Notes, Freenotes, Flexcil](https://play.google.com/store/apps/details?id=com.flexcil.flexcilnote).

## Questions for the owner

None of them stops the work. Build what is suggested, and ask when showing it.

1. Should "Keep level" be on from the start? Suggested: off.
2. Should tape be in an exported PDF? Suggested: no.
3. Is an answer to a sum that comes about three seconds after writing soon enough? The reader waits 2.5 seconds for the hand to rest.

## The drawings

They are the agent's own, in `docs/tools`, 640 by 320 pixels, and show the idea, not the finished look. `menus.png` and `order.png` were made for this page and the owner has not seen them. For colors, sizes and type go by [DESIGN.md](DESIGN.md).
