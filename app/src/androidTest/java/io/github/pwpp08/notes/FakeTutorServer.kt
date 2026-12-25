package io.github.pwpp08.notes

import io.github.pwpp08.notes.ai.NvidiaModel
import io.github.pwpp08.notes.ai.Piece
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.ai.TutorServer
import io.github.pwpp08.notes.ai.Uploaded
import io.github.pwpp08.notes.ai.Usage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Answers like the real function, but always the same and without the internet. */
class FakeTutorServer : TutorServer {
    val asked = CopyOnWriteArrayList<JSONObject>()
    val uploaded = CopyOnWriteArrayList<String>()
    @Volatile var problem: TutorProblem? = null
    /** While true, an answer stops halfway. */
    val held = MutableStateFlow(false)

    override fun ask(question: JSONObject): Flow<Piece> = flow {
        asked += question
        problem?.let { throw it }
        val answer = answers.getValue(question.getString("action"))
        emit(Piece.Words(answer.take(answer.length / 2)))
        held.first { !it }
        emit(Piece.Words(answer.drop(answer.length / 2)))
        if (question.getString("action") == "find") emit(Piece.Sources(listOf(Piece.Sources.Page("khanacademy.org", "https://www.khanacademy.org")), null))
    }

    override suspend fun upload(file: File, mimeType: String): Uploaded {
        uploaded += file.readText()
        return Uploaded("https://files.example/${uploaded.size}", System.currentTimeMillis() + 172_800_000)
    }

    override suspend fun usage() = Usage(12, 1000)

    /** The only key it takes. */
    override suspend fun check(key: String) {
        if (key != GOOD_KEY) throw TutorProblem("Google does not accept this key. Copy it again, all of it.")
    }

    override suspend fun checkNvidia(key: String, model: NvidiaModel) = check(key)

    /** What is written on the sheet that is photographed. */
    @Volatile var paper = "[]"

    /** What is read off a picture of a table or chart. */
    @Volatile var figure = """{"kind":"Table","title":"Shares of three sources","unit":"%","columns":["Source","2020","2025"],"rows":[["Sun","12.5","31.0"],["Wind","22.1","27.4"],["Gas","48.0","29.3"]],"rough":false}"""

    /** What was misheard in a recording. */
    @Volatile var misheard = "[]"

    private val answers get() = mapOf(
        "transcript" to misheard,
        "scan" to paper,
        "next" to "You have a quadratic, so look for two numbers with product \$6\$ and sum \$5\$. **2 and 3** do both:\n\n$$\nx^2+5x+6=(x+2)(x+3)=0\n$$\n\nA product is zero when one of its factors is zero. What does that give for \$x\$?",
        "explain" to "**What it says**\n\nThe left side is a quadratic in standard form, \$ax^2+bx+c\$, with \$a=1\$, \$b=5\$ and \$c=6\$.\n\n1. The formula works for every quadratic:\n\n$$\nx=\\frac{-b\\pm\\sqrt{b^2-4ac}}{2a}\n$$\n\n2. Put the numbers in:\n\n$$\nx=\\frac{-5\\pm\\sqrt{25-24}}{2}=\\frac{-5\\pm 1}{2}\n$$\n\n3. So \$x=-2\$ or \$x=-3\$.",
        "find" to "**Videos**\n\n- [Solving quadratics by factoring](https://www.youtube.com/results?search_query=solving+quadratics+by+factoring): the method you are using\n",
        "cards" to """[{"front": "What does *factor* mean?", "back": "Write as a **product**."}, {"front": "Solve ${'$'}x^2+5x+6=0${'$'}", "back": "${'$'}x=-2${'$'} or ${'$'}x=-3${'$'}"}]""",
        "figure" to figure,
        "check" to "Everything up to here is right.",
        "chat" to "Yes. With \$x=-2\$ you get \$4-10+6=0\$.",
    )

    companion object {
        const val GOOD_KEY = "AQ.made-up-key-for-tests_0123456789"
    }
}
