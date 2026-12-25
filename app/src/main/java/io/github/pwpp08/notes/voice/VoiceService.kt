package io.github.pwpp08.notes.voice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.pwpp08.notes.MainActivity
import io.github.pwpp08.notes.NotesApplication
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.words.tr

/** Does nothing itself. While it runs, Android lets the app go on recording with the screen off or another app in front. */
class VoiceService : Service() {
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            (application as NotesApplication).voice.stop()
            return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, tr("Recording"), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(this, 1, Intent(this, VoiceService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic).setContentTitle(tr("Recording")).setContentText(tr("Tap to go back to your notes."))
            .setOngoing(true).setUsesChronometer(true).setContentIntent(open).addAction(R.drawable.ic_square, tr("Stop"), stop).build()
        ServiceCompat.startForeground(this, 1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        if (awake == null) awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "notes:recording").apply { acquire(12 * 3_600_000L) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        awake?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "recording"
        private const val STOP = "stop"

        fun run(context: Context, on: Boolean) {
            val service = Intent(context, VoiceService::class.java)
            if (on) ContextCompat.startForegroundService(context, service) else context.stopService(service)
        }
    }
}
