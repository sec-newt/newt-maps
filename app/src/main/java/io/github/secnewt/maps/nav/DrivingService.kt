package io.github.secnewt.maps.nav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import io.github.secnewt.maps.MainActivity
import io.github.secnewt.maps.R
import io.github.secnewt.maps.ui.Guidance

/**
 * Keeps a trip going when Newt Maps isn't on screen: another app on top, or the screen off.
 * Android stops location for apps in the background unless they show a notification, so
 * this shows one with the next turn, and spoken turns carry on. Nothing here talks to the
 * internet; the trip itself still runs in [Navigator].
 */
class DrivingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            // The newest turn, in case it came in before this ran.
            startForeground(ID, notification(this, latest), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: IllegalStateException) {
            return refused(e)
        } catch (e: SecurityException) {
            return refused(e)
        }
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            // Only if no new trip has been started since.
            stopSelf(startId)
        }
        // If Android ends the app, the trip is gone too: don't come back on our own.
        return START_NOT_STICKY
    }

    /**
     * Android only allows this with the phone's map or the car's screen showing. Without it the
     * trip still runs for as long as one of them is connected, so carry on without the notification.
     */
    private fun refused(why: Exception): Int {
        Log.w("DrivingService", "no driving notification", why)
        active = false
        stopSelf()
        return START_NOT_STICKY
    }

    // Swiping the app away ends the trip with it.
    override fun onTaskRemoved(rootIntent: Intent?) {
        Trips.end(applicationContext)
        stopSelf()
    }

    companion object {
        private const val ID = 1
        private const val CHANNEL = "driving"
        private const val ACTION_STOP = "io.github.secnewt.maps.STOP_DRIVING"

        // Only touched on the main thread: the app's calls and the service's own.
        private var latest = DrivingNote.STARTING
        private var active = false

        /** Start showing the trip. Call with the phone's map or the car's screen showing (Android requires it). */
        fun start(context: Context) {
            channel(context)
            latest = DrivingNote.STARTING
            active = true
            // Not startForegroundService: that one ends the app if Android then refuses the
            // notification, which could happen from the car.
            try {
                context.startService(Intent(context, DrivingService::class.java))
            } catch (e: IllegalStateException) {
                Log.w("DrivingService", "no driving notification", e)
                active = false
            }
        }

        /** Show the next turn. Works from the background, since it only replaces the notification. */
        fun update(context: Context, words: DrivingNote) {
            if (!active) return
            latest = words
            context.getSystemService(NotificationManager::class.java).notify(ID, notification(context, words))
        }

        /**
         * Take the notification down. Goes through the service rather than stopping it outright,
         * so a trip ended right after it started can't stop it before it has shown itself.
         */
        fun stop(context: Context) {
            if (!active) return
            active = false
            // The app counts as in use while its notification shows, so this is allowed.
            context.startService(Intent(context, DrivingService::class.java).setAction(ACTION_STOP))
        }

        private fun channel(context: Context) {
            // Low importance: no sound or buzz of its own; the spoken turns are the sound.
            val channel = NotificationChannel(CHANNEL, "Directions while driving", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "The next turn, while a trip is under way." }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        private fun notification(context: Context, words: DrivingNote): Notification {
            // Tapping it brings the trip back on screen, as it was.
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_drive)
                .setContentTitle(words.title)
                .setContentText(words.text)
                .setStyle(Notification.BigTextStyle().bigText(words.text))
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(open)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}

/** What the driving notification says: the next turn up top, the rest of the trip under it. */
data class DrivingNote(val title: String, val text: String) {
    companion object {
        val STARTING = DrivingNote("Directions are on", "Starting the trip…")

        fun from(guidance: Guidance): DrivingNote {
            val where = listOfNotNull(guidance.exit, guidance.road.ifBlank { null }).joinToString(" · ")
            val title = if (guidance.rerouting) "Finding a new route…" else listOf(guidance.distance, where).filter { it.isNotBlank() }.joinToString(" · ")
            val sentence = guidance.spoken.trim().let { if (it.isEmpty() || it.endsWith('.')) it else "$it." }
            val trip = "Arrive ${guidance.arrival} · ${guidance.timeLeft} · ${guidance.distanceLeft}"
            return DrivingNote(title, listOf(sentence, trip).filter { it.isNotBlank() }.joinToString("\n"))
        }
    }
}
