package io.github.pwpp08.notes.update

import android.content.SharedPreferences
import com.sun.net.httpserver.HttpServer
import io.github.pwpp08.notes.update.Updates.Step
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.InetSocketAddress

class UpdatesTest {
    @get:Rule val files = TemporaryFolder()
    private val folder by lazy { File(files.root, "updates") }
    private val source = FakeSource(101)
    private val installer = FakeInstaller()
    private val settings = settings()
    private var wifi = true
    private var now = 1_000_000_000_000L

    private fun app(version: Int) =
        Updates(version, "0.1.$version", folder, settings, source, installer, { wifi }, CoroutineScope(Dispatchers.Default), { now }, tryAgainAfter = 20)

    private fun Updates.wait(step: Step) = runBlocking { withTimeout(10_000) { state.first { it.step == step } } }

    /** Looks the way opening the app does, and waits until [step]. */
    private fun Updates.opened(step: Step) = also { lookNowAndThen() }.wait(step)

    @Test fun onWifiTheFileComesByItselfAndIsThenOffered() {
        val updates = app(100)
        assertTrue(updates.opened(Step.Ready).offer)
        assertEquals(listOf("101.apk"), folder.list()!!.toList())
        updates.install()
        runBlocking { withTimeout(10_000) { while (installer.handed.isEmpty()) delay(5) } }
        assertEquals(listOf("101.apk"), installer.handed)

        app(101).cleanUp()
        assertEquals(0, folder.list()!!.size)
    }

    @Test fun onMobileDataItAsksFirst() {
        wifi = false
        val updates = app(100)
        assertTrue(updates.opened(Step.Found).offer)
        assertEquals(0, source.fetched)
        updates.fetch()
        assertTrue(updates.wait(Step.Ready).offer)
    }

    @Test fun laterMeansTomorrow() {
        app(100).apply { opened(Step.Ready) }.later()
        assertFalse(app(100).opened(Step.Ready).offer)
        assertEquals("It is not fetched twice", 1, source.fetched)
        now += 25 * 3_600_000L
        assertTrue(app(100).opened(Step.Ready).offer)
        app(100).apply { opened(Step.Ready) }.later()
        source.version = 102
        assertTrue("A newer one is offered at once", app(100).opened(Step.Ready).offer)
        assertEquals(listOf("102.apk"), folder.list()!!.toList())
    }

    @Test fun aBrokenDownloadIsNeverInstalled() {
        source.halfway = { source.online = false }
        val updates = app(100)
        updates.lookNowAndThen()
        assertNotNull(updates.wait(Step.Found).message)
        source.online = true
        source.halfway = { source.file = ByteArray(source.file.size) }
        updates.fetch()
        runBlocking { withTimeout(10_000) { while (source.fetched < 2) delay(5) } }
        assertNotNull(updates.wait(Step.Found).message)
        assertFalse(folder.list()!!.any { it.endsWith(".apk") })
    }

    @Test fun itTriesAgainOnceTheTabletIsOnline() {
        source.online = false
        val updates = app(100)
        updates.lookNowAndThen()
        updates.wait(Step.Resting)
        source.online = true
        assertTrue(updates.wait(Step.Ready).offer)
    }

    @Test fun nothingNewIsOnlyToldToThoseWhoAsk() {
        for (version in listOf(null, 99, 100)) {
            source.version = version
            val updates = app(100)
            updates.look(asked = true)
            assertEquals("You have the newest version.", runBlocking { withTimeout(10_000) { updates.state.first { it.message != null } } }.message)
        }
        source.online = false
        val updates = app(100)
        updates.look(asked = true)
        assertTrue(runBlocking { withTimeout(10_000) { updates.state.first { it.message != null } } }.message!!.startsWith("Could not look"))
        assertEquals(0, source.fetched)
    }

    @Test fun gitHubIsReadWithoutAKey() {
        val file = ByteArray(200_000) { (it * 7).toByte() }
        var published = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            val path = call.requestURI.path
            val body = when {
                !published -> null
                path == "/latest/download/version.json" -> """{"version":101,"name":"0.1.101","size":${file.size},"sha256":"x","notes":"One\nTwo\n"}""".toByteArray()
                path == "/download/build-101/notes.apk" -> file
                else -> null
            }
            call.sendResponseHeaders(if (body == null) 404 else 200, body?.size?.toLong() ?: -1)
            body?.let(call.responseBody::write)
            call.close()
        }
        server.start()
        try {
            val releases = GitHubReleases("http://127.0.0.1:${server.address.port}")
            assertNull(releases.newest())
            published = true
            val newest = releases.newest()!!
            assertEquals(Update(101, "0.1.101", 200_000, "x", "One\nTwo"), newest)
            val to = files.newFile()
            var last = 0L
            releases.fetch(newest, to) { last = it }
            assertTrue(file.contentEquals(to.readBytes()))
            assertEquals(200_000L, last)
            assertThrows(IOException::class.java) { releases.fetch(newest.copy(version = 102), to) {} }
            assertThrows(IOException::class.java) { releases.fetch(newest.copy(size = 10), to) {} }
        } finally {
            server.stop(0)
        }
        assertThrows(IOException::class.java) { Update.of("<html>") }
    }

    /** Android's settings are empty in plain tests, so these are kept in a map. */
    private fun settings(): SharedPreferences {
        val kept = HashMap<String, Any?>()
        lateinit var editor: Any
        editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { _, method, args ->
            if (method.name.startsWith("put")) kept[args[0] as String] = args[1]
            if (method.name == "apply") null else if (method.name == "commit") true else editor
        }
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            if (method.name == "edit") editor else kept[args[0] as String] ?: args[1]
        } as SharedPreferences
    }
}
