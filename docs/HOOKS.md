# Where to hook in

For anyone adding a feature on a branch. `main` always builds; the page editor and the shared model belong to step 4.

## Database

- The model lives in `data/Library.kt` (spaces, folders, docs) and `data/Ink.kt` (pages, strokes, placed items).
- Ids come from `newId()`. New columns are nullable or have a default. Links between rows are plain ids without foreign keys, one fact per column, because step 9 merges column by column.
- A new table of your own: add the entity and a DAO, raise `version` by one and add an `AutoMigration`. Two branches will pick the same number; whoever merges second renumbers. The build publishes the new layout as `<n>.json`; check it in under `app/schemas`. Prefix tables that can be rebuilt or stay on the tablet with `local_`.
- Deleting removes children by their parent's id. Never "whatever has no parent".
- Files go in a named folder under `filesDir`, are named by `newId()` and are never rewritten.

## Backup and sync

- A table with a single text key called `id` is backed up and synced without doing anything. `local_` tables are left out.
- Three things have to be told, each one line in `Synced` in `sync/Db.kt`: a column that names a file (`files`), a child table (`links`), and columns that only make sense as a set, such as x and y (`together`).
- A file may arrive after its row. Show that it is still downloading.
- Never write to tables that start with `sync_`. Do not add `UNIQUE` columns: two tablets can each add a row, and one of them would not fit.
- A migration that uses `DROP COLUMN` by hand fails on the triggers. Room's own migrations are fine.
- `InkStore.arrived` says that pages, ink or items came from elsewhere; an open page takes them in with `PageEditor.takeOver`.

## The open document

`ui/page/PageEditor.kt` holds the open document and is the only way to change it. Everything goes through `commit(InkChange(...))`, which undoes, redraws and saves. Whatever is altered goes in both lists, before and after.

- `Leaf` is a page in the layout. Pages can differ in size (`Page.width`, `height`, `margin`); the pages of one document share a middle line.
- Ink and items are saved in the measure of their own page, from `Leaf.left` and `Leaf.top`. `Mark` and `boundsOf(item)` give the measure of the whole document. `PageView.viewport` turns that into pixels.
- `editor.version` goes up with every change; read it to draw again.

## Things on a page

`PlacedItem` in `data/Ink.kt` is one row for anything placed on a page: a picture or another document (`shownDoc`, any type). `addItem`, `changeItem` and `removeItem` on the editor can be undone.

- A snapshot is an `Image` with `sourceDoc`, `sourcePage` and `sourceArea`, or `sourceUrl`.
- Drawn things (paper, PDF pages, pictures, ink) belong in `Painter.page`, which draws the open page and its thumbnail. Order: paper, PDF page, items, highlighter, pen.
- Widgets float over the screen and are not part of the document. They are composables in the `Box` of `Page` in `ui/page/PageScreen.kt`, between `PageView` and `Toolbar`. Pen input outside them must still reach `PageView`.

## The rest

- Tools: the toolbar is in `PageScreen.kt`; add a `ToolButton` in the group passed as `more`.
- Places in the app: `Place` and `Screen` in `ui/NotesApp.kt` and `ui/Screens.kt`. All moves go through `go`, which finishes the last stroke first.
- Look: only colors, type and shapes from `ui/theme`. Icons are Lucide, 20dp, one drawable each. Touch areas are 48dp.
- Build minutes are limited, so compile on your own machine when you can. On GitHub, run only the tests you need: start the Build workflow on your branch with `only` set to a test class (the command is at the top of `.github/workflows/build.yml`). The full run comes when a branch is joined to `main`.
- Tests: extend `TabletTest` for screens, on the `junit4.v2` rule only. Give screenshots a name with `shot("name")`; look at them on the `screenshots` branch, or on `shots-<your-branch>`.
