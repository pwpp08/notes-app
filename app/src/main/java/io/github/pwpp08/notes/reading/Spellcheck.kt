package io.github.pwpp08.notes.reading

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.abs

/** On-device spelling checker for recognized handwritten words. */
object InkSpellcheck {
    private val englishWords: Set<String> = setOf(
        // Common study, academic & everyday English words (US + UK)
        "able", "about", "above", "absorbs", "accept", "access", "account", "acid", "across", "action",
        "active", "actual", "actually", "added", "addition", "address", "after", "again", "against", "agree",
        "ahead", "algebra", "alive", "allow", "almost", "alone", "along", "already", "also", "always",
        "among", "amount", "analysis", "analyze", "analyse", "angle", "animal", "animals", "anode", "another",
        "answer", "answers", "appear", "apple", "apples", "apply", "approach", "area", "areas", "argue",
        "around", "arrive", "article", "aside", "asked", "assume", "atom", "atoms", "atomic", "attack",
        "attempt", "attention", "audio", "author", "auto", "available", "average", "avoid", "away", "axis",
        "baby", "back", "badly", "balance", "ball", "band", "bank", "base", "based", "basic",
        "basis", "battery", "bear", "beat", "beautiful", "became", "because", "become", "been", "before",
        "began", "begin", "behind", "being", "believe", "below", "best", "better", "between", "beyond",
        "bill", "billion", "biology", "bird", "black", "block", "blood", "blue", "board", "boat",
        "body", "bond", "bonds", "bone", "bones", "book", "books", "born", "both", "bottom",
        "brain", "branch", "break", "bring", "broad", "brother", "brown", "build", "building", "built",
        "business", "busy", "calc", "calculus", "call", "called", "came", "camera", "cancel", "cannot",
        "capital", "carbon", "card", "care", "carry", "case", "cases", "catch", "cathode", "cause",
        "causes", "cell", "cells", "center", "centre", "central", "century", "certain", "chair", "chance",
        "change", "changed", "changes", "chapter", "character", "charge", "charged", "chart", "cheap", "check",
        "chemical", "chemistry", "child", "children", "choice", "choose", "circle", "circuit", "city", "claim",
        "class", "clean", "clear", "clearly", "climb", "clock", "close", "closed", "cloud", "club",
        "code", "coffee", "cold", "collect", "college", "color", "colour", "column", "columns", "come",
        "comes", "coming", "common", "community", "company", "compare", "complete", "complex", "compound", "computer",
        "concept", "concern", "conclusion", "condition", "connect", "consider", "constant", "contain", "contains", "content",
        "context", "continue", "control", "convert", "cool", "copy", "core", "corner", "correct", "cost",
        "could", "count", "country", "couple", "course", "court", "cover", "create", "created", "cross",
        "culture", "current", "curve", "custom", "cycle", "daily", "damage", "danger", "dark", "data",
        "date", "daughter", "days", "dead", "deal", "dear", "death", "debate", "decade", "decide",
        "decision", "deep", "default", "define", "defined", "degree", "degrees", "delete", "demand", "density",
        "depends", "depth", "derivative", "describe", "design", "desk", "detail", "details", "determine", "develop",
        "device", "diagram", "diagrams", "difference", "different", "difficult", "digital", "direct", "direction", "discover",
        "discuss", "disease", "display", "distance", "divide", "divided", "doctor", "document", "does", "done",
        "door", "double", "doubt", "down", "draft", "draw", "drawing", "drawn", "dream", "dress",
        "drink", "drive", "drop", "during", "dust", "duty", "each", "early", "earth", "easily",
        "east", "easy", "economic", "edge", "edit", "education", "effect", "effects", "effort", "eight",
        "either", "electric", "electron", "electrons", "element", "elements", "else", "empty", "enable", "energy",
        "engine", "english", "enjoy", "enough", "enter", "entire", "equal", "equals", "equation", "equations",
        "error", "errors", "especially", "essential", "even", "evening", "event", "ever", "every", "everyone",
        "everything", "evidence", "exact", "exactly", "exam", "example", "examples", "exist", "exists", "expect",
        "experience", "expert", "explain", "export", "express", "extra", "face", "fact", "factor", "factors",
        "fail", "fair", "fall", "false", "family", "famous", "farm", "fast", "father", "fault",
        "fear", "feature", "feel", "feeling", "feet", "fell", "felt", "field", "fields", "fifth",
        "fifty", "fight", "figure", "file", "fill", "film", "final", "finally", "financial", "find",
        "finds", "fine", "finger", "finish", "fire", "firm", "first", "fish", "five", "flat",
        "floor", "flow", "flower", "fluid", "focus", "folder", "follow", "follows", "food", "foot",
        "force", "forces", "foreign", "forest", "forget", "form", "formal", "format", "formula", "forty",
        "forward", "found", "four", "fourth", "fraction", "frame", "free", "frequency", "fresh", "friend",
        "friends", "from", "front", "fruit", "full", "fully", "function", "functions", "fund", "future",
        "gain", "gains", "game", "garden", "gate", "gave", "gene", "genes", "general", "generally",
        "generation", "gentle", "german", "getting", "girl", "give", "given", "gives", "gland", "glands",
        "glass", "global", "glucose", "goal", "goes", "going", "gold", "gone", "good", "government",
        "grade", "graph", "graphs", "grass", "gravity", "gray", "great", "green", "grey", "ground",
        "group", "groups", "grow", "growing", "grown", "growth", "guess", "guide", "hair", "half",
        "hall", "hand", "hands", "happen", "happy", "hard", "harm", "have", "head", "health",
        "hear", "heard", "heart", "heat", "heavy", "height", "held", "hello", "help", "helpful",
        "here", "high", "higher", "highly", "hill", "history", "hold", "hole", "home", "hope",
        "hormone", "hormones", "horse", "hospital", "hotel", "hour", "hours", "house", "hover", "however",
        "huge", "human", "hundred", "hungarian", "hurt", "hydrogen", "idea", "ideas", "identify", "ignore",
        "image", "images", "imagine", "impact", "import", "important", "improve", "include", "includes", "including",
        "income", "increase", "indeed", "index", "indicate", "individual", "industry", "info", "information", "inner",
        "input", "inside", "instead", "integral", "interest", "interesting", "internal", "into", "introduce", "invite",
        "ionic", "ions", "iron", "island", "issue", "issues", "item", "items", "itself", "join",
        "joint", "journey", "judge", "jump", "just", "keep", "keeps", "kept", "kids", "kill",
        "kind", "kinds", "kinetic", "king", "kitchen", "knee", "knew", "know", "knowledge", "known",
        "label", "labels", "lack", "lady", "lake", "land", "language", "large", "larger", "largest",
        "last", "late", "later", "laugh", "laws", "layer", "layers", "lead", "leader", "learn",
        "learning", "least", "leave", "left", "legal", "length", "less", "lesson", "letter", "letters",
        "level", "levels", "library", "life", "lift", "light", "like", "likely", "limit", "limits",
        "line", "linear", "lines", "link", "liquid", "list", "listen", "little", "live", "living",
        "load", "local", "lock", "long", "longer", "look", "looking", "looks", "loop", "loose",
        "lord", "lose", "loss", "lost", "loud", "love", "lower", "luck", "lunch", "lungs",
        "machine", "made", "magic", "mail", "main", "mainly", "maintain", "major", "make", "makes",
        "making", "male", "manage", "many", "mark", "market", "marks", "mass", "match", "material",
        "math", "matrix", "matter", "maybe", "mean", "meaning", "means", "meant", "measure", "media",
        "medical", "medium", "meet", "meeting", "member", "membrane", "memory", "mental", "mention", "menu",
        "message", "metal", "method", "methods", "middle", "might", "mile", "milk", "million", "mind",
        "mine", "minor", "minus", "minute", "minutes", "mirror", "miss", "mistake", "mixed", "mobile",
        "mode", "model", "models", "modern", "mole", "molecule", "molecules", "moment", "money", "month",
        "months", "moon", "more", "morning", "most", "mostly", "mother", "motion", "motor", "mountain",
        "mouse", "mouth", "move", "moved", "movement", "moves", "moving", "much", "muscle", "muscles",
        "music", "must", "name", "named", "names", "narrow", "nation", "national", "native", "natural",
        "nature", "near", "nearly", "necessary", "neck", "need", "needed", "needs", "negative", "neither",
        "nerve", "nerves", "network", "neuron", "neurons", "neutral", "neutron", "neutrons", "never", "news",
        "next", "nice", "night", "nine", "nobody", "node", "noise", "none", "normal", "normally",
        "north", "nose", "note", "notebook", "notes", "nothing", "notice", "novel", "nucleus", "number",
        "numbers", "object", "objects", "observe", "obtain", "occur", "ocean", "offer", "office", "often",
        "okay", "once", "only", "onto", "open", "opened", "opens", "operate", "opinion", "option",
        "options", "orange", "order", "organ", "organs", "origin", "other", "others", "ought", "ours",
        "outside", "output", "over", "overall", "owner", "oxide", "oxygen", "pace", "pack", "page",
        "pages", "paid", "pain", "paint", "pair", "panel", "paper", "parent", "park", "part",
        "particle", "particular", "parts", "party", "pass", "passed", "past", "path", "patient", "pattern",
        "pause", "peace", "pencil", "people", "percent", "perfect", "perform", "perhaps", "period", "person",
        "personal", "phase", "phone", "photo", "physical", "physics", "pick", "picture", "piece", "pipe",
        "place", "placed", "plain", "plan", "plane", "planet", "plant", "plants", "plasma", "plastic",
        "plate", "play", "played", "player", "please", "plenty", "plot", "plus", "pocket", "poem",
        "point", "points", "polar", "police", "policy", "poor", "popular", "position", "positive", "possible",
        "possibly", "post", "potential", "pound", "power", "powerful", "practice", "prefer", "prepare", "present",
        "press", "pressure", "pretty", "prevent", "price", "primary", "print", "prior", "private", "probably",
        "problem", "problems", "process", "produce", "produces", "product", "program", "project", "proof", "proper",
        "properly", "property", "protect", "protein", "proteins", "proton", "protons", "prove", "provide", "public",
        "pull", "pulse", "pure", "purpose", "push", "quality", "quarter", "question", "questions", "quick",
        "quickly", "quiet", "quite", "quote", "race", "radio", "rain", "raise", "random", "range",
        "rapid", "rare", "rate", "rates", "rather", "ratio", "reach", "react", "reaction", "reactions",
        "read", "reader", "reading", "ready", "real", "reality", "realize", "realise", "really", "reason",
        "reasons", "recall", "receive", "recent", "recognise", "recognize", "record", "records", "reduce", "refer",
        "reflect", "region", "regular", "related", "relation", "release", "releases", "remain", "remember", "remove",
        "repeat", "replace", "reply", "report", "request", "require", "research", "reset", "resist", "resistance",
        "resize", "resource", "respect", "respond", "response", "rest", "result", "results", "return", "review",
        "rich", "ride", "right", "ring", "rise", "risk", "river", "road", "rock", "role",
        "roll", "roof", "room", "root", "roots", "rose", "rough", "round", "route", "rule",
        "rules", "running", "safe", "said", "salt", "same", "sample", "sand", "save", "saved",
        "says", "scale", "scene", "school", "science", "score", "screen", "search", "season", "seat",
        "second", "secret", "section", "security", "seed", "seek", "seem", "seems", "seen", "select",
        "selected", "self", "sell", "send", "sense", "sent", "sentence", "separate", "series", "serious",
        "serve", "service", "session", "setting", "settings", "seven", "several", "shadow", "shape", "shapes",
        "share", "sharp", "sheet", "shell", "shift", "shine", "ship", "shoe", "shop", "short",
        "shot", "should", "shoulder", "show", "shown", "shows", "shut", "side", "sides", "sight",
        "sign", "signal", "signed", "silent", "silver", "similar", "simple", "simply", "since", "sine",
        "sing", "single", "sister", "site", "size", "skill", "skin", "sleep", "slide", "slight",
        "slip", "slope", "slow", "slowly", "small", "smaller", "smart", "smell", "smile", "smoke",
        "smooth", "snow", "social", "soft", "soil", "solid", "solution", "solve", "some", "somebody",
        "someone", "something", "sometimes", "song", "soon", "sorry", "sort", "soul", "sound", "sounds",
        "source", "south", "space", "speak", "special", "specific", "speech", "speed", "spell", "spelling",
        "spend", "spent", "spin", "spirit", "split", "spot", "spread", "spring", "square", "stage",
        "stand", "standard", "star", "start", "started", "state", "statement", "static", "station", "stay",
        "step", "steps", "stick", "still", "stock", "stone", "stood", "stop", "store", "storm",
        "story", "straight", "strange", "stream", "street", "strength", "stress", "stretch", "strike", "string",
        "stroke", "strokes", "strong", "structure", "student", "students", "study", "stuff", "style", "stylus",
        "subject", "substance", "success", "such", "sudden", "sugar", "suggest", "summer", "sunday", "super",
        "supply", "support", "sure", "surface", "surprise", "sweet", "swim", "switch", "symbol", "symbols",
        "system", "systems", "table", "tables", "tablet", "take", "taken", "takes", "taking", "talk",
        "tall", "tangent", "tape", "target", "task", "taste", "teach", "teacher", "team", "tech",
        "tell", "temp", "temperature", "term", "terms", "test", "tests", "text", "than", "thank",
        "that", "their", "them", "theme", "then", "theory", "there", "therefore", "these", "they",
        "thick", "thin", "thing", "things", "think", "third", "this", "those", "though", "thought",
        "thousand", "three", "through", "throw", "thus", "ticket", "tide", "tight", "till", "time",
        "times", "tiny", "title", "today", "together", "told", "tomorrow", "tone", "tool", "tools",
        "tooth", "topic", "total", "touch", "toward", "tower", "town", "track", "trade", "train",
        "transfer", "transform", "travel", "tree", "trees", "trend", "trial", "trip", "trouble", "true",
        "trust", "truth", "turn", "turned", "turns", "twelve", "twenty", "twice", "type", "typeface",
        "types", "typical", "ugly", "unable", "under", "understand", "undo", "unit", "units", "unknown",
        "unless", "until", "upon", "upper", "urban", "used", "useful", "user", "using", "usual",
        "usually", "value", "values", "variable", "various", "vector", "vectors", "velocity", "version", "very",
        "video", "view", "village", "visit", "voice", "volt", "voltage", "volume", "wait", "wake",
        "walk", "wall", "want", "wanted", "wants", "warm", "wash", "watch", "water", "wave",
        "waves", "ways", "weak", "wealth", "wear", "weather", "week", "weeks", "weight", "well",
        "went", "were", "west", "western", "what", "wheel", "when", "where", "whether", "which",
        "while", "white", "whole", "whom", "whose", "wide", "wife", "wild", "will", "wind",
        "window", "wine", "wing", "winter", "wire", "wise", "wish", "with", "within", "without",
        "woman", "women", "wonder", "wood", "word", "words", "work", "worked", "working", "works",
        "world", "worry", "worse", "worst", "worth", "would", "write", "writer", "writes", "writing",
        "written", "wrong", "wrote", "yard", "year", "years", "yellow", "yesterday", "young", "your",
        "yourself", "zero", "zone",
    )

    private val hungarianWords: Set<String> = setOf(
        "adat", "adja", "ahol", "akkor", "alatt", "alig", "alma", "almafa", "almát", "almák",
        "amely", "amiért", "amikor", "amint", "annak", "arra", "attól", "autó", "azaz", "azon",
        "azért", "azok", "azonban", "azzal", "barát", "belül", "benne", "bárki", "csak", "család",
        "csoport", "darab", "dolgozik", "ebben", "egész", "egyet", "egyetem", "egyik", "egymás", "egyszer",
        "együtt", "ehhez", "elég", "elem", "elesik", "első", "elött", "előtt", "ember", "emberek",
        "energia", "ennek", "eredmény", "erős", "eset", "este", "ezek", "ezen", "ezért", "ezzel",
        "feladat", "fele", "felfelé", "fény", "fokos", "fontos", "forma", "függ", "fűszer", "gyerek",
        "gyors", "három", "használ", "hely", "helyes", "helyett", "hiszen", "hogy", "hogyan", "holnap",
        "hosszú", "időben", "igen", "ilyen", "inkább", "iskola", "isten", "itt", "jegy", "jegyzet",
        "jelen", "jövő", "kapcsolat", "kérdés", "keres", "később", "kevés", "kicsi", "kisebb", "könyv",
        "közel", "között", "küld", "külön", "lakás", "látja", "lehet", "lehetőség", "lenne", "lenni",
        "lesz", "magas", "magyar", "majd", "marad", "másik", "megy", "meleg", "mellett", "mely",
        "mert", "mielőtt", "miért", "mikor", "minden", "mindig", "mint", "miután", "mond", "mondja",
        "most", "munka", "mutat", "nagy", "nagyobb", "nagyon", "napig", "négy", "néha", "neked",
        "nekem", "neki", "néhány", "nézi", "nincs", "nulla", "nyelv", "nyolc", "oldal", "olvas",
        "olyan", "óra", "össze", "ország", "osztály", "otthon", "példa", "perc", "piros", "pont",
        "próba", "rajz", "rend", "rész", "régi", "rossz", "saját", "segít", "semmi", "sokan",
        "sokat", "során", "súly", "szám", "száz", "szép", "szeret", "szint", "szóval", "szükség",
        "szülő", "talán", "tanár", "tanul", "tábla", "teljes", "termel", "természetes", "több", "tudja",
        "tudom", "túl", "ugyan", "úgy", "utca", "után", "utolsó", "város", "vagy", "vagyok",
        "valaki", "valami", "való", "van", "várakozás", "végül", "vesz", "világ", "vissza", "vizsga",
        "volt", "zöld", "évben", "éves", "évvel", "élet", "érték", "érthető", "így", "írás",
    )

    private val allWords: Set<String> = englishWords + hungarianWords
    private val hungarianChars = setOf('á', 'é', 'í', 'ó', 'ö', 'ő', 'ú', 'ü', 'ű')

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }

    /** Whether [word] is definitely known in the built-in dictionaries or custom sets. */
    fun isKnown(word: String, extraWords: Set<String> = emptySet(), ignored: Set<String> = emptySet()): Boolean {
        val clean = word.trim { !it.isLetter() }
        if (clean.isEmpty()) return true
        val lower = clean.lowercase()
        return lower in allWords || lower in extraWords || lower in ignored
    }

    /** Returns up to 3 spelling suggestions if [word] looks misspelled, or empty if valid/skipped. */
    fun suggest(
        word: String,
        extraWords: Set<String> = emptySet(),
        ignored: Set<String> = emptySet(),
        language: String = "",
    ): List<String> {
        val clean = word.trim { !it.isLetter() }
        if (clean.length < 4) return emptyList()
        if (clean.any { !it.isLetter() }) return emptyList()
        if (clean.all { it.isUpperCase() }) return emptyList()
        val lower = clean.lowercase()
        if (lower in allWords || lower in extraWords || lower in ignored) return emptyList()
        val isHuWord = language.startsWith("hu") || lower.any { it in hungarianChars }
        val pool = if (isHuWord) hungarianWords + englishWords else englishWords
        // Avoid guessing on short words or agglutinated Hungarian words unless a single-letter typo matches.
        val maxDist = if (isHuWord || lower.length <= 6) 1 else 2
        val cap = clean.first().isUpperCase()
        return pool.mapNotNull { entry ->
            if (abs(entry.length - lower.length) > maxDist) return@mapNotNull null
            val d = editDistance(lower, entry)
            if (d in 1..maxDist) entry to d else null
        }.sortedWith(compareBy({ it.second }, { abs(it.first.length - lower.length) }, { it.first }))
            .take(3)
            .map { (w, _) -> if (cap) w.replaceFirstChar { it.uppercase() } else w }
    }
}

private data class MisspelledWord(
    val key: String,
    val raw: String,
    val suggestions: List<String>,
    val box: Bounds,
    val pageId: String,
    val strokes: Set<String>,
)

/** Red dotted underlines under misspelled handwritten words with a compact fix/ignore popover. */
@Composable
fun SpellcheckLayer(doc: Doc, editor: PageEditor, view: PageView) {
    val readings = LocalReadings.current ?: return
    val changes = readings.changes(doc.id)
    var ignored by remember(doc.id) { mutableStateOf(emptySet<String>()) }
    var activeKey by remember(doc.id) { mutableStateOf<String?>(null) }
    var expanded by remember(activeKey) { mutableStateOf(false) }

    val flagged by produceState(emptyList<MisspelledWord>(), changes, editor, ignored) {
        val pages = readings.textOf(doc.id)
        val out = ArrayList<MisspelledWord>()
        for (page in pages) {
            val leaf = editor.leaf(page.pageId) ?: continue
            for (line in page.lines) {
                val altTokens = line.guesses.drop(1).flatMap { g ->
                    g.split(' ').map { it.trim { ch -> !ch.isLetter() }.lowercase() }
                }.filter { it.isNotEmpty() }.toSet()
                for (word in line.words) {
                    val lower = word.text.trim { !it.isLetter() }.lowercase()
                    // Skip flagging if another ML Kit recognition candidate reads this word cleanly.
                    val backedByGuess = altTokens.any { alt ->
                        alt != lower && InkSpellcheck.isKnown(alt, ignored = ignored) &&
                            InkSpellcheck.editDistance(lower, alt) <= 2
                    }
                    if (backedByGuess) continue
                    val suggestions = InkSpellcheck.suggest(word.text, ignored = ignored, language = page.language)
                    if (suggestions.isEmpty()) continue
                    val box = word.box.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) }
                    val key = "${page.pageId}:${word.text}:${box.left.toInt()}:${box.top.toInt()}"
                    out += MisspelledWord(key, word.text, suggestions, box, page.pageId, word.strokes.toSet())
                }
            }
        }
        value = out
    }

    if (flagged.isEmpty() || view.busy) return
    val v = view.viewport
    val red = colors.red
    val density = LocalDensity.current
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    for (item in flagged) {
        val s = v.toScreen(item.box)
        val wDp = with(density) { (s.right - s.left).coerceAtLeast(24f).toDp() }
        val open = activeKey == item.key
        Box(
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.bottom - 2f).toInt()) }
            }.width(wDp).heightIn(min = 20.dp)
                .clickable(role = Role.Button) { activeKey = if (open) null else item.key }
                .semantics { contentDescription = tr("Spelling: {0}", item.raw) },
        ) {
            Canvas(Modifier.width(wDp).height(4.dp).align(Alignment.TopStart)) {
                drawLine(red, Offset(0f, 2f), Offset(size.width, 2f), strokeWidth = 2.5f, pathEffect = dash)
            }
        }
        AnimatedVisibility(
            open,
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.top - placed.height - 10f).coerceAtLeast(8f).toInt()) }
            },
        ) {
            val leaf = editor.leaf(item.pageId)
            val color = editor.marks.firstOrNull { it.row.id in item.strokes }?.row?.color ?: android.graphics.Color.BLACK
            val size = (item.box.tall.coerceAtLeast(16f) * 1.15f).coerceIn(22f, 96f)
            Column(
                Modifier.tray().clip(NotesShapes.control).background(colors.surface).border(1.dp, colors.line, NotesShapes.control),
            ) {
                Row(
                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val primary = item.suggestions.first()
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                if (leaf != null) {
                                    writeInHandOrTyped(
                                        view.context, editor, leaf, primary,
                                        item.box.left, item.box.bottom - item.box.tall * 0.12f,
                                        size, color, replaceStrokeIds = item.strokes,
                                    )
                                }
                                activeKey = null
                            }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Txt(primary, style = NotesType.bodyStrong, color = colors.ink) }
                    Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                ignored = ignored + item.raw.trim { !it.isLetter() }.lowercase()
                                activeKey = null
                            }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Txt(tr("Ignore"), style = NotesType.caption, color = colors.ink2) }
                    if (item.suggestions.size > 1) {
                        Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                        Box(
                            Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Txt(tr("More\u2026"), style = NotesType.caption, color = colors.ink3) }
                    }
                }
                if (expanded && item.suggestions.size > 1) {
                    Row(
                        Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (alt in item.suggestions.drop(1)) {
                            Box(
                                Modifier.heightIn(min = 36.dp).clip(NotesShapes.chip)
                                    .background(colors.panel)
                                    .border(1.dp, colors.line, NotesShapes.chip)
                                    .clickable(role = Role.Button) {
                                        if (leaf != null) {
                                            writeInHandOrTyped(
                                                view.context, editor, leaf, alt,
                                                item.box.left, item.box.bottom - item.box.tall * 0.12f,
                                                size, color, replaceStrokeIds = item.strokes,
                                            )
                                        }
                                        activeKey = null
                                    }.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Txt(alt, style = NotesType.caption, color = colors.ink) }
                        }
                    }
                }
            }
        }
    }
}
