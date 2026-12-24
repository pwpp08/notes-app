package io.github.pwpp08.notes.ai

/** Who answers: a ready-made tutor or one somebody built. */
data class Teacher(
    /** Null for the plain tutor, who follows the house style and nothing else. */
    val id: String?,
    val name: String,
    val face: String,
    val about: String,
    val blocks: List<TutorBlock> = emptyList(),
    val readyMade: Boolean = true,
) {
    companion object {
        val Plain = Teacher(null, "Tutor", "\uD83C\uDF93", "Clear and to the point")

        private fun ready(id: String, name: String, face: String, about: String, vararg blocks: Pair<BlockKind, Pair<String, String>>) =
            Teacher("ready-$id", name, face, about, blocks.mapIndexed { i, (kind, words) ->
                TutorBlock("ready-$id-$i", "ready-$id", kind, words.first, words.second, i, createdAt = 0)
            })

        val readyMade = listOf(
            Plain,
            ready(
                "guide", "Guide", "\uD83E\uDDED", "Asks questions until you find it yourself",
                BlockKind.Personality to ("Personality" to "Curious, patient and thoughtful"),
                BlockKind.Custom to ("Teach through questions" to "Lead me to the answer with one short question at a time. Give the answer only when I ask for it."),
                BlockKind.Outcome to ("Learning goals" to "I can reason it out on my own"),
            ),
            ready(
                "sprint", "Sprint", "\uD83D\uDE80", "The short version, for the night before",
                BlockKind.Personality to ("Personality" to "Quick and direct"),
                BlockKind.Custom to ("Summarise fast" to "Say the most useful thing in as few words as possible. Use short bullets."),
                BlockKind.Outcome to ("Learning goals" to "I grasp the core idea quickly"),
            ),
            ready(
                "deep", "Deep Dive", "\uD83D\uDD2C", "Builds it up from first principles",
                BlockKind.Personality to ("Personality" to "Calm, precise and thorough"),
                BlockKind.Custom to ("Explain step by step" to "Build the topic up from first principles. Name the rule behind every step."),
                BlockKind.Outcome to ("Learning goals" to "I understand why it works, not only how"),
            ),
        )

        /** The ready-made tutors, then the built ones. */
        fun all(rows: List<TutorRow>, blocks: List<TutorBlock>): List<Teacher> {
            val of = blocks.groupBy { it.tutorId }
            return readyMade + rows.map { row ->
                val own = of[row.id].orEmpty()
                val about = own.firstOrNull { it.text.isNotBlank() }?.text ?: "Not described yet"
                Teacher(row.id, row.name, row.face, about, own, readyMade = false)
            }
        }
    }
}
