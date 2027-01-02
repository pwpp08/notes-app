# Decisions

What was chosen and why. **Owner** means that the owner said so: ask before changing it. **Agent** means that whoever built it chose and the owner has not objected; change it if you have a better reason, and write that here.

## The app as a whole

| Decision | By | Why |
| --- | --- | --- |
| For friends, not for the Play Store | Owner | |
| Settings chooses the page the app opens on | Owner | 2 January 2027. The choices are Home, AI Tutors (not on a phone), Flashcards and each space; Home if nobody chose, or if the space is gone. Agent: Home stays behind the page, so Back leads there, and an update or a crash report is still offered only on Home |
| The app is called Notely and its icon is the owner's picture of two pages and a spark | Owner | 25 December 2026. The application id, repository, package and `notes.apk` keep the old name: an installed app only takes an update with the same id, and finds it by that file name |
| Built for the Galaxy Tab S9 FE with its S Pen | Owner | The tablet it is tested on: 10.9 inches, 2304 x 1440, 90 Hz |
| The look of a reference app that the owner picked, without its name, logo or AI symbol | Owner, agent | See [DESIGN.md](DESIGN.md) |
| A phone is for viewing notes and documents and for flashcards | Owner | A first version with everything on the phone was turned down |
| Every layout works lying down and upright | Owner | |
| No version for Windows or Mac for now | Owner | Changed their mind on 25 December 2026, see [STATUS.md](STATUS.md) |
| This repository is public | Owner | Builds on GitHub are free for public code |
| AI is Gemini, latest Flash and Flash-Lite, on the owner's key | Owner | Has a free tier. The key stays on the server, or friends could take it out of the app |
| Everybody can enter a Gemini key of their own, for the tutor and transcribing | Owner | Each then has their own free limit |
| 1,000 questions and 40 hours of transcribing a month for each person | Owner | 10 hours were too few for lectures |
| One person's key never fills in for another's, and an own key never gives way to the server's | Agent | Google's API terms, 2d, forbid getting around a limit |
| An own key stays on the device it was entered on and goes with signing out | Agent | A secret copied by sync or a backup could be read by whoever runs the server or finds the file |
| Kotlin, Compose with own components, Room, Supabase | Agent | The look is not Material. Room saves stroke by stroke, so a crash loses at most the one being written |

## Writing and pages

| Decision | By | Why |
| --- | --- | --- |
| Android's Ink library in a preview version (1.1.0-alpha14) | Agent | 1.0.0 crashes when a page closes right after writing. Move to 1.1.0 when it is final |
| Pressure changes what the pen reports, not the brush | Agent | Old ink is drawn again with the brush and would change |
| Scribbling over words, lines and shapes deletes them. On by default | Owner | It takes 5 passes, or 4 that go straight back and forth, over older pen ink that the passes cross. A line or shape goes when at least half of the passes cross it near its middle, and only for a scribble no longer than 2.2 of its passes, since joined letters run on further (agent) |
| Holding the pen still at the end makes a clean shape. On by default | Owner | Half a second within 5dp. Undo once brings back what the hand drew. The times are guesses until tried with a real pen |
| The highlighter's icon is black like the others, not the color it marks in | Owner | The pen's icon still shows its color |
| Pen button: own choice for each notebook, else the one in the settings | Owner | The list of choices is the agent's |
| Two presses of the pen's button do nothing until chosen | Agent | Easily pressed by accident. The pen of this tablet has no Bluetooth, so presses only count while it hovers over the page |
| A new picture can be cropped at once. The file stays whole | Owner, agent | |
| PDFs attached to a notebook are tabs over the page | Owner | A button to switch was the wish. That they float at the top is the agent's |
| Holding a PDF's tab offers Hide and Detach; the quick look stays on holding the Notes tab | Owner, agent | The owner asked for the popup on long press, which the quick look had taken on PDF tabs |
| Hidden tabs are kept on each device, not synced | Agent | Needs no database change, and the PDF stays attached |
| The split screen button shows notes and PDF as two full pages that are both written on, with one toolbar | Owner, agent | The owner asked for a real split instead of the side panel. One toolbar for both, and the halves, are the agent's |
| One PDF can be in several notebooks, and stays in the library when taken off | Agent | |
| The page a document was left at is kept on each device, not synced | Agent | |
| A handwritten sentence is found by the shape of its marks (a dot on the line), blank lines and wide gaps, not by reading the text | Agent | Works at once, offline, in any language and without the downloaded handwriting model |
| Reading mode puts away everything that writes, the widgets too. Finding words stays, and what only opens or uncovers still answers a tap. Each document remembers it on its device | Owner asked for the mode, agent chose the rest | "No pens or anything". Remembered, so that a resting hand cannot write after coming back |

## Covers, note styles and page settings

| Decision | By | Why |
| --- | --- | --- |
| Covers that can be designed, paper grouped by what it is for, and page settings, as Samsung Notes has them | Owner | Chosen from pictures of that app |
| All covers and templates are drawn by the app, with its own art | Agent | The repository is public and Samsung's artwork is not ours |
| Cover titles are large, bold, on up to three lines, in a color at least 7 to 1 against white, on a label over pictures | Owner, agent | The owner could not read the first ones. The numbers are the agent's |
| Printed templates are a new column, not new values of `Paper` | Agent | An older app crashes on a paper name it does not know |
| Note style and page settings are one button and one screen, one above the other, saved together with Apply | Owner, agent | Two entries for one thing was one too many. Saving together is the agent's choice |
| Holding a document chooses it, with round marks, the count on top and a bar of actions at the bottom; the "…" on documents is gone | Owner, agent | The owner likes how Samsung Notes does it. Only what the app can do is offered, so no lock and no secure folder. Folders keep their menu |
| Documents in the library stand upright with no card around them, name and date below, notebooks and canvases alike | Owner, agent | The owner doubted that notebooks should lie on their side. One shape keeps the rows even |
| "2-page horizontal" puts two pages beside each other and one swipe turns the pair | Agent | As an open book |

## Attaching and drawing

| Decision | By | Why |
| --- | --- | --- |
| One attach menu with the entries of Samsung Notes, and a drawing suite that opens from it, in the app's own look and artwork | Owner | From photos of Samsung Notes |
| A drawing is a picture that carries its strokes inside its PNG | Agent | Stays editable without a new database version, and syncs, backs up and shows in older versions as it is |
| The suite's paper is white in both themes | Agent | The picture looks the same wherever it is put |
| Closing the suite with Android's back button keeps the drawing; throwing it away asks first | Agent | No stroke is ever lost |
| The suite is drawn in the app's own window, not in a dialog | Agent | The owner felt delay with a real S Pen, and the note page, which draws in the app's window, has none |
| A changed brush gets a new key, and old drawings keep the old brush | Agent | Drawings made before look the same when opened again |
| "Document scan" places the scan as a picture; "Scan paper" still turns sheets into ink pages | Agent | Samsung attaches the scan, and the ink version is for whole notes |

## PDFs

| Decision | By | Why |
| --- | --- | --- |
| Android's `PdfRenderer` draws, PdfBox reads words and exports. Not Jetpack PDF | Agent | Jetpack PDF only passes on to `PdfRenderer`, and its search needs Android 15 or a recent system update. PdfBox adds about 16 MB before shrinking |
| Four PDFs stay open off the screen with part of their pictures, and a notebook opens those on its tabs ahead | Agent | The owner found every switch loading again. Costs up to about 180 MB of memory, given back when the app is out of sight |
| PDFs with a password are refused with a message | Agent | Left for later |
| Pieces of a PDF are dragged into the note from a reader beside it | Owner | |
| The reader is a tab of the side panel, not a second full page | Agent | Left when the tablet lies, below when it stands, any size, with nothing new to learn. It only reads: to write in the PDF, switch tabs or split the screen |
| Hold to pick up, draw a box for the rest | Agent | One finger has to go on scrolling the reader |
| The edges of a piece are found from the empty space around it, on the tablet | Agent | Works offline, at once and in scans. A PDF does not say what is one chart |
| A piece is a picture that knows its source, like a snapshot | Agent | What it shows never changes when the PDF is written on or deleted |
| Making a chart digital goes through Gemini, and the values are shown beside the picture before anything is replaced | Agent | Values read from a drawn chart are estimates. The picture is kept and can be shown again |
| Digital charts look like the app, not like the book or an office program | Owner | "This chart style is ugly, make it prettier and fit our design system" |
| A dropped piece of a book offers "Make digital" in words, and never does it by itself | Agent | Each reading counts as one of the month's questions, and many pieces are no chart |
| A digital table is a picture with values (`items.data`), not a new `ItemKind` | Agent | Version 1.0 would crash on a kind it does not know. It shows the picture instead |
| No NVIDIA models | Agent | The terms of the free trial forbid production use and personal data |

## Widgets

| Decision | By | Why |
| --- | --- | --- |
| No Wolfram Alpha | Agent | Its terms forbid showing it inside another app (read December 2026) |
| An own graph instead of Desmos | Agent | Desmos charges from $100 a month for apps with other users (December 2026) |
| YouTube is its ordinary mobile site, unchanged | Agent | Ads stay. An embedded player would have to send the app's id, with nothing covering it |
| Videos open in Morphe or YouTube when installed, else in the widget | Owner | They are handed over, never brought along or patched. The page a widget opens with is never handed over, or opening a notebook would start another app |
| Tabs at the side, mini size and the pull-out strip are for tablets only | Owner | |

## Flashcards

| Decision | By | Why |
| --- | --- | --- |
| Only decks, cards and one row for each grade are saved | Agent | Due dates and the streak are worked out, so reviews from two tablets add up |
| FSRS-6 with its usual weights | Agent | Same four grades. Compared with py-fsrs |
| A study day turns at 4:00 | Agent | Studying past midnight still counts for the evening |
| Sounds of Anki decks are left out | Agent | |
| Quizzes are added on top of the review, which stays as it was | Owner | |
| No answer, and no grade to pick, before something was answered or turned over | Owner | Also changed the review on a phone, which showed the grades beside the question |
| A card that lacks something for a kind of question is an ordinary flashcard. Ordering and matching leave such cards out instead | Owner, agent | Otherwise a deck with five lists would be a quiz of three hundred flashcards |
| True or false is off in a mixed quiz until turned on | Agent | A true statement shows the answer, which the owner ruled out for mixed quizzes |
| Options stay hidden until asked for, except in a practice test | Agent | Thinking of the answer first is what trains. One switch |
| Only cards that are due get a grade from a quiz. Right by typing, ordering or matching is Good, right by picking or true/false is Hard, wrong is Again | Agent | Recognising is easier than knowing, so the card comes back sooner |
| Wrong options come from the same deck or are written by the person, not by the AI | Agent | Works offline and within the free limits of the key |
| Up to 2 wrong letters are forgiven in a typed answer, never in numbers, short words, or where they make another word such as hypo and hyper | Agent | The person can still say "I was right" |
| No live quizzes with friends for now | Owner | The solo quizzes come first. The plan is in [LIVE-QUIZ.md](LIVE-QUIZ.md) |
| How a quiz is going is one line at the top, every 5 cards, and can be turned off | Owner | Nothing may interrupt |

## Tools from other note apps

| Decision | By | Why |
| --- | --- | --- |
| 17 of 27 tools are built, listed in [CHOSEN-TOOLS.md](CHOSEN-TOOLS.md). The other ten are not | Owner | Chosen from a list with drawings, 25 December 2026 |
| How they look, work and are saved | Agent | The owner saw one sentence and one drawing for each |
| Fountain pen, brush, pencil, dashes and dots are a `look` of the ordinary pen in a new column, not new kinds of stroke | Agent | A tablet with an older version draws them as an ordinary line. It would crash on a new kind |
| Text, notes, tape and links are JSON in `items.data` | Agent | For the same reason. Older versions show a picture or a gray box |
| "Keep level", steadier lines and erasing parts start switched off | Agent | Nothing changes by itself. **Ask the owner about "Keep level"** |
| What tape hides shows in PDFs, pictures and to the tutor | Agent | Tape is for studying in the app. **Ask the owner about PDFs** |
| That tape is open is not saved. Everything is covered when the document is opened again | Agent | Looking makes no change, no step to undo and no sync |
| Five tools share the button "More tools", and Image moved in with them | Agent | A longer toolbar pushes the side panel's button out of sight on a tablet that lies |
| An answer is offered faintly in the person's handwriting and written on a tap; equations with x show their steps. The chip over the line and its menu (Insert graph, Ask AI, Copy LaTeX, Convert) are gone | Owner asked for own handwriting, no labels and a clever solution for x; agent chose the rest | The chip was one of the labels. Asking the tutor and turning ink to text stay on their own tools; Copy LaTeX is no longer anywhere |
| Sums are worked out on the tablet. Anything that is not plainly a sum gets no answer | Agent | A wrong answer that looks right is worse than none. So `1,000`, `200 + 10 %` and signs that were misread give nothing, and what was read stands below the answer |
| Only `http` and `https` can be linked to | Agent | Notes also come from backups and other tablets |
| While the header is hidden, a back arrow lies in the upper left corner, on top of the page | Owner, agent | The owner found no way back without zooming or opening More tools. The corner is the agent's choice. It goes Home when there is nothing to go back to, and is left out when the toolbar already has Back |
| The name of a tool on the wheel lies above the wheel, clear of both arcs | Agent | It lay under the buttons, and the hand with the pen covers what is below |

## Tutor

| Decision | By | Why |
| --- | --- | --- |
| Making an account needs no invite code | Owner | "We dont need it", 1 January 2027. Anybody can then make accounts, see [SERVER.md](SERVER.md) |
| When the free quota is used up, a popup tells how to make a Gemini key of one's own | Owner | 1 January 2027 |
| The monthly limits don't count for an own key | Agent | Or the popup would send somebody to make a key that does not get them further |
| A trial of NVIDIA's free models for the tutor. With a key from NVIDIA it is who answers, otherwise Gemini | Owner | To compare the answers. The agent had proposed to leave it switched off until turned on |
| Every free NVIDIA model that reads pictures can be chosen | Owner | The list was taken from the model cards on 25 December 2026. Models for one narrow job or about to be withdrawn are left out |
| The server turns the question into NVIDIA's shape, instead of the app calling NVIDIA itself | Agent | The prompts stay in one place, and the app reads both answers alike |
| Only the tutor's own questions; cards, scans, figures and transcribing stay with Gemini | Owner, agent | Recordings hold other people's voices, and those jobs need Gemini's fixed answer shapes |
| A question sends the whole page and the one before, not only what was circled | Owner, agent | In a live check the tutor found a mistake that it missed without the page. Can be switched off beside the question |
| With "Send whole page" off, only what is inside the ring goes: no surroundings in the picture, and no earlier conversation | Owner, agent | A check used a chart that was not circled. The picture was the box around the ring, and earlier questions and answers went along. The price is that such a question cannot refer to an earlier answer |
| Automatic flashcards are off until turned on in a document | Agent | Two minutes after writing rests, once a day for a document, 30 times a month. They wait as suggestions; nothing enters a deck by itself |
| What it learns about a person is sentences that can be read, changed and erased | Agent | Only those sentences go to the tutor |
| Transcribing sends sound to Gemini, only when asked | Agent | Speech recognition on the tablet was looked at: Parakeet TDT 0.6B v3 knows Hungarian but takes about 615 MB. `Transcriber` is the one thing to replace |
| After transcribing, the text is gone through and corrected to fit the context | Owner | Speech recognition gets terms and names wrong |
| The AI only lists misheard words and the app puts them in, instead of having the text rewritten | Agent | Times stay right, so a tap still plays the word, and nothing can be shortened or made up unseen. What was heard is kept |
| The handwriting and print of the pages written on while recording go along | Agent | They hold the terms, spelled right. People are told beside the button and in `ui/Privacy.kt` |

## Handwriting

| Decision | By | Why |
| --- | --- | --- |
| Google's ML Kit, on the tablet | Agent | Works offline and handwriting stays on the device. No maths, one language at a time, cannot be trained |
| Hungarian and English, set for each notebook | Owner | |
| What was read is kept apart in `reading.db`, not synced | Agent | It can be made again |
| Spelling is checked against whole Hunspell dictionaries that come with the app, read by our own `reading/Dictionary.kt` | Agent | A list of a few thousand words underlined correct ones such as "maradt". Hungarian needs stems and endings. The app needs no connection, and gets about 1 MB bigger |
| A word is not underlined when another reading of the line has a number there | Agent | Handwritten digits are read as letters. A real mistake in such a word goes unmarked |

## Scanned paper

| Decision | By | Why |
| --- | --- | --- |
| A scan keeps layout and colors, and can be written anew in the person's handwriting, learned from their notes in the app | Owner | |
| It becomes ink, not a picture. "As on paper" is the usual choice, "My handwriting" is one tap | Agent | Ink can be erased, moved, searched and recolored. Rewriting can misread a word |
| Letters are taken from the person's own strokes and joined. No trained model | Agent | Works offline and from about a page of notes. Nothing about the handwriting leaves the device |
| Words that cannot be written, drawings and formulas stay as on paper | Agent | A gap or a made-up letter would be worse |
| Gemini reads the sheet when signed in, one question for each | Agent | The reader on the device needs strokes in the order they were written, which paper does not have |
| Google's document scanner takes the photo | Agent | Finds the edges, straightens, needs no camera permission. It comes with Play services, so the app hardly grows |
| Not NVIDIA's free models | Agent | Their trial terms forbid production use and personal data (read December 2026) |

## Recordings

| Decision | By | Why |
| --- | --- | --- |
| Tapping a word opens the player at that moment, paused | Agent | Nothing plays aloud in class. With the player open, a tap plays |
| A recording can stay on the page as a small player, and all of a notebook's are in one list | Owner | It stays with the notes it belongs to |
| It is offered when a recording ends, and never put there by itself | Agent | The owner asked for it "if you want to" |
| 48 kbit/s, about 22 MB an hour | Agent | Files over 50 MB, about two hours, do not sync on the free plan |

## Backup and sync

| Decision | By | Why |
| --- | --- | --- |
| The later change wins, column by column. Deleted for good beats a later edit | Agent | Two tablets edited offline keep every stroke |
| A restore replaces everything and can be undone once | Agent | |
| Files leave the server a month after their last use | Agent | |

## Writing together

| Decision | By | Why |
| --- | --- | --- |
| Several people write on one canvas or notebook | Owner | |
| By a code of eight letters, for people with an account | Agent | No mail and no search for people is needed, and nobody can guess one |
| Everybody has a whole copy, writes offline too, and keeps it when sharing ends | Agent | No stroke is lost, whatever the connection or the other person does |
| Changes are fetched every second instead of by Supabase Realtime | Agent | One second is quick enough for handwriting, it goes through the calls the app has already, and the free plan's limits on connections do not matter. A stroke shows once it is finished |
| Whoever changes the same stroke last wins | Agent | |
| PDFs, recordings and cards of other documents are not shared | Agent | Books are too large and often not ours to pass on, and the rest is private |
| A board ends when its owner stops sharing, or after 30 days without a change | Agent | Nothing piles up on the free plan |

## Bringing things in

| Decision | By | Why |
| --- | --- | --- |
| Samsung Notes by its own file, `.sdocx` | Agent | It holds real strokes. Its PDF makes handwriting a flat picture |
| A note imported from another app gets a cover by itself, colored by its name | Owner asked for covers; the look is the agent's | Samsung's file does not hold the cover, as a real note with one showed |
| Samsung notes can be shared straight into Notely, many at once | Owner | From a photo of the share sheet with 16 notes picked |
| Notely takes any type from a share sheet, so it is also offered for photos and other things it cannot read | Agent | The type Samsung Notes gives its files is not known, and a filter cannot go by the ending of a shared file |
| Goodnotes, Notability and OneNote by their own files too | Owner | The ink stays ink. The readers are written from descriptions of the files, no code was taken |
| A OneNote section becomes one document, page after page | Agent | A section is one file, and people split it more easily than they join it |
| Gizmo by its printed PDF, a list or pasted text, never by share link | Agent | Its terms forbid automatic access |
| No code or files from GPL projects that read other apps' files | Agent | Only MIT-licensed work was drawn on |

## Languages

| Decision | By | Why |
| --- | --- | --- |
| Hungarian, German, Spanish and French beside English | Owner | Chosen from a drawing of the setting |
| As the device speaks, until one is chosen in Settings | Agent | Nobody has to look for it |
| One table of texts with the English as the key, not Android's `strings.xml` | Agent | The code stays readable, texts are also needed where there is no Android context, and the language changes without a restart |
| The informal "you" in every language | Agent | The English speaks that way, and the app is for friends |
| The app's name, the list of what is new and the server's own messages stay English | Agent | Few see them, and each would need a way of its own |

## Welcome, privacy and crash reports

| Decision | By | Why |
| --- | --- | --- |
| A crash report leaves the device only when the person shares it, with an app of their own | Agent | No server for it, nothing to consent to, and no service that follows people. It is shown in full first |
| No tour. One screen with three lines, a name that can stay empty, and the way to the privacy page | Agent | Tools explain themselves where they are |
| Who already has a name, a look or a document is not welcomed | Agent | People who update are not new |

## Updates

| Decision | By | Why |
| --- | --- | --- |
| The first release is 1.0, and the download is the APK itself, not a zip | Owner | |
| What was asked for in one message goes out in one release, once all of it is ready | Owner | Several agents work side by side, and one update is easier to follow than many |
| Only the first build of a number is called just that, later ones 1.0.312 and so on | Agent | Every green build goes out, and two of them need different names |
| A separate public page with only the install files, no sign-in | Owner | |
| Fetched on Wi-Fi by itself, offered on Home only | Agent | |

## Flashcards by quiz mode

| Decision | By | Why |
| --- | --- | --- |
| A card can be made for any kind the quiz asks, or a mix | Owner | Several modes found hardly any card that fitted |
| The kind is not saved on the card, it is read from what is on it | Agent | No database or sync change, and older versions show the same card |
| Flashcards made by themselves stay plain question and answer | Agent | A waiting suggestion has nowhere to keep wrong options; that needs a database version |

## Handwritten flashcards (2 January 2027)

| Decision | By | Why |
| --- | --- | --- |
| The sides of a card can be written with the pen | Owner | |
| They stay handwriting, on a paper of their own, and are not turned into typed text | Agent | Formulas and sketches survive, and a misread word cannot make a card wrong |
| Saved as the side's picture with the strokes inside | Agent | No database or sync change, Anki export works, and older versions show the card |

## Pen picker and toolbar

| Decision | By | Why |
| --- | --- | --- |
| Three color dots on the toolbar recolor the pen or highlighter in hand, one tap | Owner | Sent as a picture |
| Each of the two keeps three colors of its own, changed by tapping the dot in use or holding one. With another tool in hand, a dot goes back to writing. A toolbar arranged before gets the dots once | Agent | One tap has to be enough, and nobody should have to find the dots in a list |
| A toolbar nobody arranged is: pen, highlighter, eraser, lasso; color dots; Attach, More tools; Snapshot; side panel, Paper, More. One that was arranged stays | Owner | Sent as a picture. That an arranged one stays is the agent's choice |
| The pen picker, the thickness slider and the arranging of the toolbar follow Samsung Notes | Owner | Sent as pictures |
| Our own drawings, not Samsung's | Agent | The app has its own look, and the repository is public |
| The three presets and the line styles stay beside the drawn pens | Agent | The pen's button and the tool wheel go by the presets |
| A star on the pen in hand instead of "Save preset" with a name; a name can be given by holding a favorite | Agent | One tap, as in the pictures. Earlier saved presets show as favorites |
| The toolbar is arranged on a screen of its own, also from the handle of the toolbar and from Paper | Agent | The small preview in Settings was hard to drag on, and a long list is not |

## Accented names (2 January 2027)

| Decision | By | Why |
| --- | --- | --- |
| A table or text file that is not UTF-8 is read as Windows-1250 when the app or the device speaks a Central European language, else as Windows-1252 | Agent | The file does not say its code page. An English device importing a Hungarian table shows õ and û for ő and ű |

## Tables (1 January 2027)

| Decision | By | Why |
| --- | --- | --- |
| A table is made wider or narrower with a handle on each side, and its words go on in new lines, as handwriting does | Owner asked for the effect, agent chose the handles | The same gesture as for handwriting |
| A new table is picked on the grid, previewed, and placed with Add | Owner | A tap on the grid placed it at once |
| A resized table keeps its column widths in `widths`, and no database change | Agent | It is part of the table's JSON already. An app older than this draws such a table squeezed into its new box until it updates |

## Flashcards and quizzes (2 January 2027)

| Decision | By | Why |
| --- | --- | --- |
| Decks can hold subdecks, and a quiz asks from whichever decks and subdecks are ticked | Owner | |
| Subdecks are a column `decks.parentId`, not names like "A / B" | Agent | A renamed deck changes one row, which two tablets merge well |
| Anki decks that came in earlier as "A / B" are put inside each other | Agent | They were subdecks in Anki |
| As in Anki: a deck is studied with its subdecks, and its new cards a day cap them all | Agent | What people coming from Anki expect |
| One button starts a quiz or a test, fixed at the bottom; its settings are folded away | Agent | The owner asked for it straightforward and clean |
