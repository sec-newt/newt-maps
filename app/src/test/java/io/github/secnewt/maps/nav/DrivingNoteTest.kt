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
        val words = DrivingNote.from(guidance)
        val intent = Intent().putExtra("title", words.title).putExtra("text", words.text)
        val service = Robolectric.buildService(DrivingService::class.java, intent).create().startCommand(0, 1).get()
        val shown = shadowOf(service).lastForegroundNotification
        assertEquals("0.3 mi · Broadway Boulevard", shown.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(shown.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.CATEGORY_NAVIGATION, shown.category)
    }
}
