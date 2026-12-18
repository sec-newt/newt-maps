package io.github.secnewt.maps.nav

import android.app.Notification
import android.content.Intent
import io.github.secnewt.maps.ui.Guidance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DrivingNoteTest {

    private val guidance = Guidance(
        turn = Turn.RIGHT, distance = "0.3 mi", road = "Broadway Boulevard",
        spoken = "Turn right onto Broadway Boulevard", then = null, timeLeft = "9 min", distanceLeft = "3.8 mi",
        arrival = "3:45 PM", muted = false, rerouting = false, practice = false,
    )

    @Test fun nextTurnOnTopTripUnderIt() {
        val note = DrivingNote.from(guidance)
        assertEquals("0.3 mi · Broadway Boulevard", note.title)
        assertEquals("Turn right onto Broadway Boulevard.\nArrive 3:45 PM · 9 min · 3.8 mi", note.text)
    }

    @Test fun exitNumberComesFirst() =
        assertEquals("1 mi · Exit 12 · Elm Street", DrivingNote.from(guidance.copy(distance = "1 mi", exit = "Exit 12", road = "Elm Street")).title)

    @Test fun reroutingSaysSo() =
        assertEquals("Finding a new route…", DrivingNote.from(guidance.copy(rerouting = true)).title)

    @Test fun serviceShowsTheTurnInItsNotification() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        DrivingService.start(context)
        // The turn can arrive before the service has started; it must still be the one shown.
        DrivingService.update(context, DrivingNote.from(guidance))
        val service = Robolectric.buildService(DrivingService::class.java, Intent()).create().startCommand(0, 1).get()
        val shown = shadowOf(service).lastForegroundNotification
        assertEquals("0.3 mi · Broadway Boulevard", shown.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(shown.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.CATEGORY_NAVIGATION, shown.category)
        DrivingService.stop(context)
    }

    @Test fun stopGoesThroughTheServiceAndNoLateTurnComesBack() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        DrivingService.start(context)
        DrivingService.stop(context)
        val stopIntent = shadowOf(context).nextStartedService.let { shadowOf(context).nextStartedService ?: it }
        assertEquals("io.github.secnewt.maps.STOP_DRIVING", stopIntent.action)
        val service = Robolectric.buildService(DrivingService::class.java, stopIntent).create().startCommand(0, 1).get()
        assertTrue(shadowOf(service).isStoppedBySelf)
        // A turn that lands after the trip ended doesn't put the notification back.
        DrivingService.update(context, DrivingNote.from(guidance))
        val notes = shadowOf(context.getSystemService(android.app.NotificationManager::class.java)).allNotifications
        assertTrue(notes.none { it.extras.getString(Notification.EXTRA_TITLE) == "0.3 mi · Broadway Boulevard" })
    }
}
