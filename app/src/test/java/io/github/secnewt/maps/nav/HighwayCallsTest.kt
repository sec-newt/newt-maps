package io.github.secnewt.maps.nav

import io.github.secnewt.maps.nav.Steps.route
import io.github.secnewt.maps.nav.Steps.step
import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType

class HighwayCallsTest {

    // On I 99 for about 5½ miles, then exit 12 toward Elm Street, as Valhalla says it.
    private val lbj = step(
        "Example Freeway", 8781.0, ManeuverType.OFF_RAMP, ManeuverModifier.SLIGHT_RIGHT,
        calls = listOf(
            8771.0 to "Continue for 5 miles.",
            952.0 to "In 1 mile, Take exit 12 on the right.",
            272.0 to "Take exit 12 on the right toward Elm Street.",
        ),
    )

    @Test
    fun `getting on the highway says how long and where to leave it`() {
        val calls = HighwayCalls.addTo(route(lbj)).steps[0].spokenInstructions.map { it.text }
        assertEquals(
            listOf(
                "Continue on Example Freeway for 5 miles, then take exit 12 on the right toward Elm Street.",
                "In 2 miles, take exit 12 on the right toward Elm Street.",
                "In 1 mile, Take exit 12 on the right.",
                "Take exit 12 on the right toward Elm Street.",
            ),
            calls,
        )
    }

    @Test
    fun `the 2-mile call comes at 2 miles`() {
        val calls = HighwayCalls.addTo(route(lbj)).steps[0].spokenInstructions
        assertEquals(HighwayCalls.TWO_MILES, calls[1].triggerDistanceBeforeManeuver, 0.01)
    }

    @Test
    fun `no 2-mile call on a short stretch or before a plain turn`() {
        val short = lbj.copy(distance = 3500.0)
        assertEquals(3, HighwayCalls.addTo(route(short)).steps[0].spokenInstructions.size)
        val street = step(
            "Elm Street", 6000.0, ManeuverType.TURN, ManeuverModifier.RIGHT,
            calls = listOf(5990.0 to "Continue for 4 miles.", 448.0 to "In a half mile, Turn right onto Hillsdale Lane.", 108.0 to "Turn right onto Hillsdale Lane. Then Turn left onto Greentree Lane."),
        )
        val calls = HighwayCalls.addTo(route(street)).steps[0].spokenInstructions.map { it.text }
        assertEquals(
            listOf(
                // Only the move itself, not Valhalla's "Then ..." about the one after.
                "Continue on Elm Street for 4 miles, then turn right onto Hillsdale Lane.",
                "In a half mile, Turn right onto Hillsdale Lane.",
                "Turn right onto Hillsdale Lane. Then Turn left onto Greentree Lane.",
            ),
            calls,
        )
    }

    @Test
    fun `the last road doesn't say then your destination`() {
        val last = step(
            "Elm Street", 4000.0, ManeuverType.ARRIVE, ManeuverModifier.LEFT,
            calls = listOf(3990.0 to "Continue for 2 miles.", 40.0 to "Your destination is on the left."),
        )
        assertEquals("Continue on Elm Street for 2 miles.", HighwayCalls.addTo(route(last)).steps[0].spokenInstructions[0].text)
    }

    @Test
    fun `words read naturally`() {
        assertEquals("1 mile", HighwayCalls.spokenMiles(1700.0))
        assertEquals("5 miles", HighwayCalls.spokenMiles(8771.0))
        assertEquals("a half mile", HighwayCalls.spokenMiles(900.0))
        assertEquals("Continue for 3 miles.", HighwayCalls.opening(null, 4800.0, null))
        assertEquals("Take exit 12 on the right.", HighwayCalls.move("Take exit 12 on the right"))
    }
}
