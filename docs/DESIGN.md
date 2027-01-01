# The look

The app follows the look of a reference app that the owner picked. Sizes and light colors were measured from a recording and pictures of it; ask the owner for those if you need the original. Its name, logo and AI symbol are deliberately not used, the app has its own: it is called Notely, and `drawable/ic_launcher.xml` shows the owner's black drawing on white, also as the shape for themed icons. The drawing is `drawable-xxxhdpi/ic_launcher_art.png`, kept inside the circle of 66dp that no launcher cuts into.

[design/tokens.json](design/tokens.json) holds every color (light and dark), text style, space, radius and size, each with a note on what it is for. `ui/theme/NotesTheme.kt` has the same values by hand, so change both, the JSON first. On 24 December 2026 all colors in the two were compared and equal. The text styles in use are in `Type.kt`. `Darkness.kt` works out the lighter and blacker dark themes from the one in the JSON.

## How far to trust the numbers

- **Home, folders, sidebar and light colors:** measured.
- **Toolbar, side panel and widgets:** close, scaled from smaller pictures.
- **Dark theme:** Home is measured, everything else is an estimate.
- **Not in the original material:** settings, sign-in, search results, pen and color menus, export, errors, snapshots. These are our own.

## Principles

- **Hairline edges.** Library cards and the sidebar have a `line` border and no shadow. Only what floats over a page has a shadow.
- **Color says what a thing is, never what to press.** Blue is a canvas, green a notebook, orange a PDF, everywhere. Next is green, Find orange, Explain blue, Check red. The main button is black, and there is one on a screen.
- **One typeface,** Space Grotesk: regular for body text, medium for titles. Bold is rare. Long answers of the tutor use the system's font.
- **Round by size,** from 6dp on a calculator key to 20dp on a panel.
- **The document sets the mood.** Sky and Amber color the desk, the panel and the toolbar's tray. Pages, buttons and widgets stay as they are.
- **Dark turns the paper too,** and black ink shows as white. "White paper" in the settings undoes that for the page alone.

## Pieces

- **Icon button:** 44dp in the toolbar, 36dp in a panel's header, with a touch area of 48dp. Chosen means an `ink2` outline, never a filled square. The button of an open widget has that widget's color.
- **Text button:** black for the one main action, otherwise `surface` with a `line` border. One or two words, starting with a verb.
- **Toolbar:** four groups, namely widgets, tools, undo and redo, panel. The pen's icon shows its color; the highlighter's is `ink` like all others, and its color shows in its presets. It docks to any edge.
- **Pen picker:** pens drawn in the app's own flat shapes, standing behind a hairline with the chosen one pulled out and a wave from its tip. Barrels are `key` gray and only tip and band have the pen's color.
- **Side panel:** floats 12dp from the edge. Tutor, pages, files and the rest are tabs in the same frame.
- **Widgets:** a 2dp border in one accent and the soft version of it for the header. Neighbours get different colors. Writing goes on while they are open.
- **More tools:** Text, Sticky note, Tape, Table, Ruler and Image share one button with a tray, so that the toolbar fits a small tablet. A chosen one stays chosen until another tool is picked.
- **Sticky note:** flat, in one of five `note-*` colors, with a folded corner at the top right that puts it away. **Tape** has the same colors.
- **Table or chart made digital:** a card with a `line` border and round corners. A bar or slice has a 2dp border in its color and the soft version of it inside, like a widget. Numbers stand on the bars instead of along an axis where they fit; other grids are dotted like the canvas. A table has a tinted head and hairlines between rows, none between columns. Selected, it has a handle on each side for its width.
- **Folder:** filled, flat and in its own color, which returns in the sidebar and the path. All other icons are outlines: [Lucide](https://lucide.dev) (ISC license), 20dp, a 1.75 stroke, one drawable each.
- **Path above a folder:** earlier steps are `ink3` and can be tapped. The chosen tab has a 2dp line under it.
- **Flashcard grades:** Again, Hard, Good, Easy from left to right. The color is on the border and the dot, the words are `ink`.
- **Switch:** green when on, `key` gray when off.

## Changed on purpose

Grade names, disabled buttons, chat bubbles and the initials' circle are darker than in the original, which was too faint to read. Text keeps a contrast of at least 4.5 to 1. Touch areas are 48dp around the same visible sizes.

## If the app ever goes public

The app is for friends. A wider release needs a look of its own first.
