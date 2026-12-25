package io.github.pwpp08.notes.ai

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

/** What the tutor can do with something that was circled. The names are what the server expects, in capitals. */
enum class Action(private val said: String, private val asks: String, @DrawableRes val icon: Int) {
    Next(english("Next#tutor"), english("Plan the next steps from here."), R.drawable.ic_skip_forward),
    Find(english("Find"), english("Look for videos and papers on this."), R.drawable.ic_search),
    Explain(english("Explain"), english("Explain this step by step."), R.drawable.ic_lightbulb),
    Check(english("Check"), english("Check this for mistakes."), R.drawable.ic_square_check);
    val label get() = tr(said)
    val ask get() = tr(asks)

    val tint: Color @Composable get() = when (this) {
        Next -> colors.green
        Find -> colors.orange
        Explain -> colors.blue
        Check -> colors.red
    }

    val soft: Color @Composable get() = when (this) {
        Next -> colors.greenSoft
        Find -> colors.orangeSoft
        Explain -> colors.blueSoft
        Check -> colors.pinkSoft
    }
}
