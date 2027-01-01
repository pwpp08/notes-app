package io.github.pwpp08.notes

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.imports.MadeUpNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Notes shared from another app's share sheet, such as a batch from Samsung Notes. */
@RunWith(AndroidJUnit4::class)
class ShareInTest : TabletTest() {
    private fun note(name: String) = MadeUpNote(name, "Typed in $name").page(1000, 1414) {
        ink(List(60) { 150.0 + 8 * it to 400.0 }, 0xFF000000.toInt(), 10f)
    }.writeTo(File(files.root, "$name.sdocx"))

    @Test fun notelyIsOfferedForOneFileAndForMany() {
        // Samsung does not say which type it gives its files, so any has to be taken.
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) for (type in listOf("application/sdocx", "application/octet-stream", "*/*")) {
            val offered = context.packageManager.queryIntentActivities(Intent(action).setType(type), PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue("$action $type", offered.any { it.activityInfo.packageName == context.packageName })
        }
        val two = arrayListOf(Uri.parse("content://a/1"), Uri.parse("content://a/2"))
        assertEquals(two, extractFiles(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, two)))
        assertEquals(two.take(1), extractFiles(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, two.first())))
    }

    @Test fun aSharedBatchGoesWhereThePersonSays() {
        shared = listOf("Homework", "Biology", "History").map { Uri.fromFile(note(it)) }
        val store = show(sample())
        await("+ 2 more files")
        shot("share-batch")
        tap("Import 3 files")
        await("3 files imported.")
        assertEquals(listOf("Biology", "History", "Homework"), store.ready().docs.map { it.name }.filter { it in setOf("Homework", "Biology", "History") }.sorted())
        shot("share-batch-done")
    }
}
