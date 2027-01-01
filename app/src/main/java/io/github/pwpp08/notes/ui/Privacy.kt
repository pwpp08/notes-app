package io.github.pwpp08.notes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/**
 * What people are told about where their notes go. It has to stay true: whoever sends something
 * new, or sends it elsewhere, changes it here too. docs/SERVER.md says where each line comes from.
 */
internal val privacy get() = listOf(
    tr("On this device") to
        tr("Your notes, PDFs, recordings and flashcards are kept here. You can use them without an account. Handwriting is read here too, not online. " +
        "If you use Android's own backup, it can keep a copy in your Google account while your notes take up less than 25 MB."),
    tr("When you sign in") to
        tr("Your notes, pictures, PDFs, recordings, flashcards and chats with the tutor are copied to the app's server in Frankfurt, so that your other devices get them. " +
        "Your name and email address are kept there too. The person who runs the server could open them. " +
        "Backup and sync has a button that deletes your account and everything in it from the server."),
    tr("When you write together") to
        tr("A page you share goes to the server with all that is written and placed on it, except recordings, other documents and where a snapshot is from. " +
        "Whoever has its code and an account can read it, change it and keep a copy, and sees the name you use in the app. " +
        "Stop sharing deletes it from there. So do 30 days in which nobody writes on it."),
    tr("When you ask the tutor") to
        tr("What you circled or typed goes to Google's Gemini by way of the server. So do the pages around it, the name of the document, the conversation, " +
        "the files you gave the tutor and what it learned about how you study. With Send whole page off, only what is inside your ring goes, without the pages, the name and the conversation. ") +
        tr("When you make a table or chart digital, that picture and the words in it go there. " +
        "Where you turned on automatic flashcards, the pages you write go there by themselves."),
    tr("When you scan paper") to
        tr("Photos of paper are turned into ink on this device. Only if you choose your handwriting for a scan while you are signed in, " +
        "the photo goes to Gemini by way of the server, to be read. Without an account it is read on this device. " +
        "Your handwriting is learned from your notes on this device and never leaves it for that."),
    tr("When you transcribe") to
        tr("The recording goes to Gemini, but only after you tap Transcribe. The sound is deleted there once the text is ready. " +
        "To correct misheard words, the text then goes there once more, with the name of the document, your handwriting as text " +
        "and the print on the PDF pages you wrote on while recording."),
    tr("If you use your own Gemini key") to
        tr("The key is kept encrypted on this device and is in no backup. It goes to Google by way of the server with each question and recording, " +
        "and the server does not keep it. What you ask then counts as yours at Google, under your own Google account. Signing out removes the key."),
    tr("If you try NVIDIA") to
        tr("Only where you entered an NVIDIA key and left it switched on. What the tutor would send to Gemini then goes to NVIDIA by way of the server, together with your NVIDIA key, which the server does not keep. " +
        "NVIDIA records it and may use it to improve its products. Leave out names and anything private."),
    tr("What Google does with it") to
        tr("Google keeps questions and answers for up to 55 days to look for misuse, and files for two days. It does not train its AI with them when the app is used in the EU. " +
        "Leave out anything private."),
    tr("What else goes out") to
        tr("The app asks GitHub for new versions. Web pages and videos load from their own sites, as in a browser. " +
        "Google's handwriting reader and paper scanner report how well they work, but not what you write or scan. " +
        "There are no ads and nobody follows what you do. A crash report goes out only when you share it."),
)

@Composable
fun PrivacyDialog(onClose: () -> Unit) = NotesDialog(tr("What is stored and shared"), onClose) {
    for ((title, text) in privacy) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Txt(title, Modifier.semantics { heading() }, NotesType.bodyStrong)
        Txt(text, color = colors.ink2, maxLines = 20)
    }
    WideButton(tr("OK"), onClose)
}
