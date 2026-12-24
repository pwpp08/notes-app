package io.github.pwpp08.notes.crash

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.concurrent.thread

class CrashReportsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aCrashIsKeptUntilItIsDeletedAndAndroidStillHears() {
        val usual = Thread.getDefaultUncaughtExceptionHandler()
        var heard: Throwable? = null
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, e -> heard = e }
            CrashReports(folder.root, "1").watch()
            thread { error("broken") }.join()
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(usual)
        }
        assertEquals("broken", heard?.message)

        // As after starting the app again.
        fun again() = CrashReports(folder.root, "1")
        assertTrue(again().report.value!!.offer)
        assertTrue("java.lang.IllegalStateException: broken\n  at " in again().report.value!!.text)
        again().markSeen()
        assertFalse(again().report.value!!.offer)
        again().delete()
        assertEquals(null, again().report.value)
        assertEquals(emptyList<File>(), folder.root.listFiles()!!.toList())
    }

    @Test fun theReportIsShortAndQuotesNoNotes() {
        val circle = IllegalStateException("a\nb")
        circle.initCause(JSONException("Unterminated string: my secret diary").initCause(circle))
        val text = describe(circle)
        assertTrue(text.startsWith("java.lang.IllegalStateException: a\n  at "))
        assertFalse("diary" in text)
        assertTrue(text.lines().size < 5 * 32)
    }

    @Test fun onlyTheScreensThreadIsTakenFromAndroidsList() {
        val all = "Cmd line: notes\n\n\"other\" prio=5\n  at x\n\n\"main\" prio=5\n  at a\n  at b\n\n\"last\"\n"
        assertEquals("\"main\" prio=5\n  at a\n  at b", mainThread(all.lineSequence()))
    }
}
