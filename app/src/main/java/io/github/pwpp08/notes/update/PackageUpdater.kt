package io.github.pwpp08.notes.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import io.github.pwpp08.notes.NotesApplication
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Replaces this app with a newer version of itself. Android only accepts one with the same
 * signature and a higher number, and keeps all notes. From Android 12 on it may skip its own
 * question, since the person has already said yes in ours.
 */
class PackageUpdater(private val context: Context) : Updates.Installer {
    override fun allowed() = context.packageManager.canRequestPackageInstalls()

    override suspend fun install(file: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        // Whatever an earlier try left behind takes up as much room as the app.
        for (old in installer.mySessions) runCatching { installer.abandonSession(old.sessionId) }
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("notes.apk", 0, file.length()).use { to ->
                    file.inputStream().use { it.copyTo(to) }
                    session.fsync(to)
                }
                // Android fills in how it went, so the intent has to be open to change.
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val answer = Intent(context, UpdateReceiver::class.java).setAction(UpdateReceiver.ANSWER)
                session.commit(PendingIntent.getBroadcast(context, id, answer, PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    companion object {
        fun updates(context: Context, settings: SharedPreferences, scope: CoroutineScope): Updates {
            val own = context.packageManager.getPackageInfo(context.packageName, 0)
            val network = context.getSystemService(ConnectivityManager::class.java)
            return Updates(
                current = PackageInfoCompat.getLongVersionCode(own).toInt(),
                currentName = own.versionName.orEmpty(),
                folder = File(context.cacheDir, "updates"),
                settings = settings,
                source = GitHubReleases(),
                installer = PackageUpdater(context),
                freeNetwork = { !network.isActiveNetworkMetered },
                scope = scope,
            )
        }
    }
}

/** Hears from Android how an installation goes, and when this app has been replaced. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = (context.applicationContext as NotesApplication).updates
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> updates.cleanUp()
            ANSWER -> when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_SUCCESS -> Unit
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                    context.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                else -> {
                    Log.w("Updates", "Android answered $status: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                    updates.installed(problem(status))
                }
            }
        }
    }

    companion object {
        const val ANSWER = "io.github.pwpp08.notes.INSTALL_ANSWER"

        /** Null when the person said no themselves. */
        fun problem(status: Int): String? = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> null
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                tr("Android blocked the update. On a Samsung, turn off Auto Blocker in Settings, under Security and privacy, and try again.")
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr("There is not enough free space for the update.")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> tr("This update does not fit the version on this device.")
            else -> tr("The update could not be installed. Try again.")
        }
    }
}
