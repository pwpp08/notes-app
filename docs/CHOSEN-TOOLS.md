# The 17 tools the owner chose

On 25 December 2026 the owner chose these from a list of tools that other note apps have, each by its drawing and the sentence in *italics* below it. **All are built.** The text after that says how each works now. The ten that were not chosen are in [TOOL-IDEAS.md](TOOL-IDEAS.md).

What a real pen still has to show is in [STATUS.md](STATUS.md), why things are as they are in [DECISIONS.md](DECISIONS.md), and how to build on them in [HOOKS.md](HOOKS.md). The drawings are the agent's own and show the idea, not the finished look.

## Pens

### Fountain and brush pen

![Fountain and brush pen](tools/fountain.png)

*Lines swell and thin like a real nib or brush. The fountain pen suits writing, the brush titles.*

Under "Kind" in the pen's menu; each of the three presets remembers its own. The fountain pen has a flat nib at 45 degrees, the brush answers more to pressure. Without pressure, as from a finger, the fountain pen still swells by direction and the brush stays even.

### Pencil

![Pencil](tools/pencil.png)

*A grainy line that gets darker when you press, for sketches and shading.*

Under "Kind". Pressing makes it darker, leaning it far over makes it broad. The grain is drawn by our own code (`Grain.kt`). Shading does not count as scribbling to delete. In a PDF it comes out solid.

### Dashed and dotted lines

![Dashed and dotted lines](tools/dashed.png)

*For hidden edges, borders, arrows and boxes. A switch on the pen you already have.*

Under "Line", for the ordinary pen. Dashes are the library's own, by version, and dots a round tip with gaps. Clean shapes keep them. The eraser feels the gaps too.

### Any color, kept in your palette

![Any color](tools/colors.png)

*Pick any color, take one from a picture, and keep your favorites. Notes has 7 pen and 5 highlighter colors.*

A row "Your colors" in the menus of pen and highlighter, with a wheel, a field for a code and a dropper. Up to 12 are kept, and go along in backups. The first fixed color stays the automatic one, dark on light paper and light on dark; a picked black stays black.

### Steadier lines

![Steadier lines](tools/steady.png)

*A slider that smooths out a shaky hand while you write.*

A slider in the pen's menu, off at first. The ink follows the pen as if on a string (`Steady` in `Guides.kt`), measured on the screen, so it feels the same at every zoom, and runs on to the pen when that lifts.

### Straight highlighter

![Straight highlighter](tools/straight.png)

*Every highlight comes out level, without waiting for it to snap.*

"Keep level" in the highlighter's menu, off at first. The mark stays at the height where the pen came down (`Level` in `Guides.kt`). While it is on, nobody can mark along the margin from top to bottom.

## Erasing

### Erase part of a stroke

![Erase part of a stroke](tools/partial.png)

*Rubs out only what you touch, with a size you choose.*

In the eraser's menu: whole strokes or only what is touched, in three sizes. What remains are ordinary strokes that keep color, place in time and recording (`Cutting.kt`). One stroke of the eraser is one step to undo. A slanted highlighter has a slanted cut.

### Erase only highlighter

![Erase only highlighter](tools/only.png)

*Highlighter goes, the writing under it stays. The lasso could get the same choice.*

A switch in the eraser's menu, for both ways of erasing. The eraser on the toolbar then carries a small highlighter.

## Studying

### Tape

![Tape](tools/tape.png)

*Cover an answer with a strip, tap to peek, tap again to cover. One button covers all again.*

Behind "More tools". Draw along what should be hidden, and a level strip lies there. A finger's tap opens and covers it, "Cover all" covers every one. Writing on covered tape opens it first. Search that finds something under it opens it.

### Solve a written sum

![Solve a written sum](tools/sums.png)

*Write a sum that ends in = and the answer appears. Your tutor explains; this only fills in the result.*

Changed on 1 January 2027 from the drawing above: when a line written since the document was opened ends in `=`, or is an equation with one unknown, the answer or the steps to it show faintly in the person's own handwriting. A tap of the pen or a finger writes them as ink. The eraser takes that ink away, and it goes by itself when what it answers is rubbed out. Equations of the first and second degree are solved exactly; whatever is not plainly one gets no answer. Columns, roots in what is written and two unknowns are not part of this. The switch is "Solve written sums" in the settings.

## Things to put on a page

### Sticky notes

![Sticky notes](tools/sticky.png)

*Colored notes you write on, move about and fold away to a small mark.*

Behind "More tools". It lies in the middle of the view, and pen and text on it belong to it: they move, turn, grow, copy and go with it. The corner at the top right folds it to a small square, a tap opens it.

### Text boxes

![Text boxes](tools/text.png)

*Type on the page with a keyboard and put the box where you want it.*

Behind "More tools". A tap on the page starts one, a tap on it with Text in hand opens it again. Size, bold and color are for the whole box. The corners make the letters larger, the sides the box wider. Search in the document and on Home finds the words.

### Tables

![Tables](tools/table.png)

*Choose rows and columns, then write or type in them.*

Behind "More tools": a grid asks for the size. It is a digital table with a mark that keeps its empty cells. "Edit values" types in them, takes out rows and columns, and makes columns wider or narrower with buttons; the lines cannot be dragged.

### Links

![Links](tools/links.png)

*Turn a word into a link to another page, note or website.*

Circle a word, or an empty place over print in a PDF, and tap "Link": a page, a document or a website. A blue line shows below, a finger's tap goes there and back leads back. It moves with its word, and says so when its goal is gone.

## Tidying, drawing and getting about

### Ruler

![Ruler](tools/ruler.png)

*Lay it at any angle and draw along its edge. It shows degrees and length.*

Behind "More tools", and not part of the document. One finger moves it, two turn it, and it settles at every 15 degrees. A stroke that starts near an edge runs along it, with its length beside it. Lengths are right on an A4 sheet printed at full size.

### Handwriting to text

![Handwriting to text](tools/convert.png)

*Circle writing and turn it into typed text, to copy or to keep. Notes already reads your handwriting for search. Goes with text boxes.*

"To text" in the lasso's menu. What was read is shown to be corrected, with "Copy" and "Replace". Highlighter and drawings stay. Formulas are not read reliably.

### Bookmarks

![Bookmarks](tools/bookmark.png)

*Mark a page, give it a name and a color, and jump back to it.*

In the menu of a page in the pages panel: a name and one of five colors. A ribbon shows on the page and its thumbnail, and the panel can list only bookmarks. A canvas has none. Without a name it is called by its page.
