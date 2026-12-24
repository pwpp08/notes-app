package io.github.pwpp08.notes.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.platform.UriHandler

/** Hands videos to an app that is already on the tablet. Notes brings none along. */
object Videos {
    const val MORPHE = "app.morphe.android.youtube"
    const val YOUTUBE = "com.google.android.youtube"

    private val site = Regex("""https?://((www|m)\.)?(youtube\.com|youtu\.be)([/?#].*)?""", RegexOption.IGNORE_CASE)
    private val video = Regex("""https?://(((www|m)\.)?youtube\.com/(watch\?|shorts/|live/).+|youtu\.be/[\w-]+.*)""", RegexOption.IGNORE_CASE)

    fun isYouTube(url: String) = site.matches(url)

    /** One video, and not a search or a channel. */
    fun isVideo(url: String) = video.matches(url)

    /** The app to open videos in, or null to play them in the widget. */
    fun appFor(choice: VideoApp, installed: (String) -> Boolean): String? = when (choice) {
        VideoApp.Automatic -> listOf(MORPHE, YOUTUBE)
        VideoApp.Morphe -> listOf(MORPHE)
        VideoApp.YouTube -> listOf(YOUTUBE)
        VideoApp.Notes -> emptyList()
    }.firstOrNull(installed)

    fun nameOf(app: String) = if (app == MORPHE) "Morphe" else "YouTube"

    /** Finds only apps that are named under "queries" in the manifest. Tests pretend that some are there. */
    @VisibleForTesting
    var installed: (Context, String) -> Boolean = { context, app ->
        try {
            context.packageManager.getApplicationInfo(app, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun appFor(context: Context, settings: Settings) = appFor(settings.videoApp) { installed(context, it) }

    /** True when another app has taken [url]. */
    fun open(context: Context, settings: Settings, url: String): Boolean {
        val app = appFor(context, settings) ?: return false
        val show = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Android 12L and later answer this with a split screen, if they can.
        if (settings.videoBeside) show.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        return try {
            context.startActivity(show)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

/** Opens links to YouTube in the chosen app and all others as before. */
class VideoLinks(private val context: Context, private val settings: Settings, private val others: UriHandler) : UriHandler {
    override fun openUri(uri: String) {
        if (!Videos.isYouTube(uri) || !Videos.open(context, settings, uri)) others.openUri(uri)
    }
}
