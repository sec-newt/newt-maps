package io.github.secnewt.maps.nav

import io.github.secnewt.maps.nav.Steps.route
import io.github.secnewt.maps.nav.Steps.step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType

class NameChangesTest {

    // US 75 becomes I 45 (a name change, going straight), then exit 284A on I 45.
    private val us75 = step(
        "North Central Expressway",
        15_590.0,
        ManeuverType.NEW_NAME,
        sign = "Julius Schepps Freeway",
        calls = listOf(15_580.0 to "Continue for 10 miles.", 952.0 to "In 1 mile, Continue on I 45.", 272.0 to "Continue on I 45, Julius Schepps Freeway."),
        points = 5,
    )
    private val i45 = step(
        "Julius Schepps Freeway",
        1174.0,
        ManeuverType.OFF_RAMP,
        ManeuverModifier.SLIGHT_RIGHT,
        sign = "Take exit 284A on the right.",
        calls = listOf(952.0 to "In 1 mile, Take exit 284A on the right.", 272.0 to "Take exit 284A on the right."),
        points = 3,
    )
    private val ramp = step("", 815.0, ManeuverType.FORK, ManeuverModifier.SLIGHT_RIGHT, sign = "I 30 West")

    @Test
    fun `only a straight-on name change is left out`() {
        assertTrue(NameChanges.endsInNameChange(ManeuverType.NEW_NAME, ManeuverModifier.STRAIGHT))
        assertTrue(NameChanges.endsInNameChange(ManeuverType.NEW_NAME, null))
        assertFalse(NameChanges.endsInNameChange(ManeuverType.NEW_NAME, ManeuverModifier.SLIGHT_LEFT))
        assertFalse(NameChanges.endsInNameChange(ManeuverType.OFF_RAMP, ManeuverModifier.STRAIGHT))
    }

    @Test
    fun `the card goes straight to the exit after a name change`() {
        val merged = NameChanges.merge(route(us75, i45, ramp))
        assertEquals(2, merged.steps.size)
        val first = merged.steps[0]
        assertEquals("Take exit 284A on the right.", first.visualInstructions.single().primaryContent.text)
        // Shown from the start of the joined step, not only from where the name changes.
        assertEquals(15_590.0 + 1174.0, first.visualInstructions.single().triggerDistanceBeforeManeuver, 0.01)
        assertEquals(15_590.0 + 1174.0, first.distance, 0.01)
        assertEquals("North Central Expressway", first.roadName)
        // The shared point where the two met is kept once.
        assertEquals(5 + 3 - 1, first.geometry.size)
    }

    @Test
    fun `the voice skips the name change and keeps the exit calls`() {
        val calls = NameChanges.merge(route(us75, i45, ramp)).steps[0].spokenInstructions
        assertEquals(
            listOf("Continue for 10 miles.", "In 1 mile, Take exit 284A on the right.", "Take exit 284A on the right."),
            calls.map { it.text },
        )
        // The opening call still comes where the stretch starts.
        assertEquals(15_580.0 + 1174.0, calls[0].triggerDistanceBeforeManeuver, 0.01)
    }

    @Test
    fun `two name changes in a row both go`() {
        val middle = step("Julius Schepps Freeway", 500.0, ManeuverType.NEW_NAME, sign = "Other Freeway")
        val merged = NameChanges.merge(route(us75, middle, i45, ramp))
        assertEquals(2, merged.steps.size)
        assertEquals("Take exit 284A on the right.", merged.steps[0].visualInstructions.single().primaryContent.text)
    }

    @Test
    fun `a route with no name changes is left alone`() {
        val route = route(i45, ramp)
        assertSame(route, NameChanges.merge(route))
    }
}
