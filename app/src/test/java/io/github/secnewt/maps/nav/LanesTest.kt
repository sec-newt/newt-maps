package io.github.secnewt.maps.nav

import io.github.secnewt.maps.nav.Steps.route
import io.github.secnewt.maps.nav.Steps.step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.ferrostar.LaneInfo
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.VisualInstruction
import uniffi.ferrostar.VisualInstructionContent

class LanesTest {

    @Test
    fun `lanes in words`() {
        assertEquals("Use the right lane", Lanes.words(listOf(false, false, false, true)))
        assertEquals("Use the right 2 lanes", Lanes.words(listOf(false, false, true, true)))
        assertEquals("Use the left lane", Lanes.words(listOf(true, false, false)))
        assertEquals("Use the left 2 lanes", Lanes.words(listOf(true, true, false)))
        assertEquals("Use the middle lane", Lanes.words(listOf(false, true, false)))
        assertEquals("Use the middle 2 lanes", Lanes.words(listOf(false, true, true, false)))
        // Off to one side of the middle: counted, not called "middle".
        assertEquals("Use lane 2 from the left", Lanes.words(listOf(false, true, false, false, false)))
        assertEquals("Use lanes 2 and 3 from the left", Lanes.words(listOf(false, true, true, false, false, false)))
        assertEquals("Use the middle lane", Lanes.words(listOf(false, false, true, false, false)))
        assertEquals("Use lanes 1 and 3 from the left", Lanes.words(listOf(true, false, true)))
        assertEquals("Use lanes 1, 3 and 4 from the left", Lanes.words(listOf(true, false, true, true, false)))
    }

    @Test
    fun `nothing to say when every lane works or none is marked`() {
        assertNull(Lanes.words(listOf(true, true, true)))
        assertNull(Lanes.words(listOf(false, false)))
        assertNull(Lanes.words(emptyList()))
    }

    @Test
    fun `a lane shows the way it's used, or its first arrow`() {
        assertEquals(LaneArrow(Turn.SLIGHT_RIGHT, true), Lanes.arrow(LaneInfo(true, listOf("straight", "slight right"), "slight right")))
        assertEquals(LaneArrow(Turn.STRAIGHT, false), Lanes.arrow(LaneInfo(false, listOf("straight", "slight right"), null)))
        // Valhalla didn't say which arrow: the one matching the move.
        assertEquals(LaneArrow(Turn.SLIGHT_RIGHT, true), Lanes.arrow(LaneInfo(true, listOf("straight", "slight right"), null), "slight right"))
        assertEquals(Turn.LEFT, Lanes.direction("left"))
        assertEquals(Turn.STRAIGHT, Lanes.direction("merge to left"))
    }

    @Test
    fun `the lanes go into the call`() {
        assertEquals(
            "In 1 mile, use the right lane to take exit 12 on the right.",
            Lanes.withLanes("In 1 mile, Take exit 12 on the right.", "Use the right lane"),
        )
        assertEquals(
            "Use the left 2 lanes to turn left onto Elm Street.",
            Lanes.withLanes("Turn left onto Elm Street.", "Use the left 2 lanes"),
        )
    }

    // Five lanes; only the right one goes to exit 12, as Valhalla sends it 400 m out.
    private val exitStep = step(
        "Example Freeway",
        8781.0,
        ManeuverType.OFF_RAMP,
        ManeuverModifier.SLIGHT_RIGHT,
        calls = listOf(
            3218.0 to "In 2 miles, take exit 12 on the right.",
            952.0 to "In 1 mile, Take exit 12 on the right.",
            272.0 to "Take exit 12 on the right toward Elm Street.",
        ),
    ).let { s ->
        val lanes = List(4) { LaneInfo(false, listOf("straight"), null) } + LaneInfo(true, listOf("slight right"), "slight right")
        s.copy(
            visualInstructions = s.visualInstructions + VisualInstruction(
                s.visualInstructions[0].primaryContent,
                null,
                VisualInstructionContent("", null, null, null, lanes, emptyList()),
                400.0,
            ),
        )
    }

    @Test
    fun `lanes are found on any sign in the step`() {
        assertEquals(5, Lanes.of(exitStep).size)
        assertEquals(listOf(false, false, false, false, true), Lanes.of(exitStep).map { it.usable })
    }

    @Test
    fun `the 1-mile warning says which lane`() {
        val calls = Lanes.addTo(route(exitStep)).steps[0].spokenInstructions.map { it.text }
        assertEquals(
            listOf(
                "In 2 miles, take exit 12 on the right.",
                "In 1 mile, use the right lane to take exit 12 on the right.",
                "Take exit 12 on the right toward Elm Street.",
            ),
            calls,
        )
    }

    @Test
    fun `with no early warning the lanes are only shown, not said too late`() {
        val short = exitStep.copy(spokenInstructions = exitStep.spokenInstructions.takeLast(1))
        assertEquals(
            "Take exit 12 on the right toward Elm Street.",
            Lanes.addTo(route(short)).steps[0].spokenInstructions.single().text,
        )
    }

    @Test
    fun `the card shows lanes from when the voice says them`() {
        val prepared = Lanes.addTo(route(exitStep)).steps[0]
        // The lane warning is the 1-mile call, at 952 m.
        assertEquals(952.0, Lanes.showFrom(prepared), 0.01)
        assertEquals(emptyList<LaneArrow>() to null, Lanes.forCard(prepared, 3000.0))
        val (lanes, words) = Lanes.forCard(prepared, 900.0)
        assertEquals(5, lanes.size)
        assertEquals("Use the right lane", words)
    }

    @Test
    fun `with no lane warning the card shows lanes from the lane sign`() {
        val short = exitStep.copy(spokenInstructions = exitStep.spokenInstructions.takeLast(1))
        assertEquals(400.0, Lanes.showFrom(short), 0.01)
        assertEquals(emptyList<LaneArrow>() to null, Lanes.forCard(short, 600.0))
        assertEquals(5, Lanes.forCard(short, 300.0).first.size)
    }

    @Test
    fun `an arrival call doesn't bring up the lanes, and a joined step's long sign is capped`() {
        // No lane warning was said; an "In ..." call about something else is there.
        val other = exitStep.copy(
            spokenInstructions = listOf(
                uniffi.ferrostar.SpokenInstruction("In 1 mile, your destination will be on the right.", null, 1609.0, java.util.UUID.randomUUID()),
            ),
            visualInstructions = listOf(exitStep.visualInstructions[1].copy(triggerDistanceBeforeManeuver = 15_000.0)),
        )
        assertEquals(804.672, Lanes.showFrom(other), 0.01)
    }

    @Test
    fun `a lane call nearer than the sign still sets when the arrows come`() {
        // A joined step: its lane sign was stretched to the whole step, the lane call is at 200 m.
        val joined = Lanes.addTo(
            route(exitStep.copy(spokenInstructions = listOf(uniffi.ferrostar.SpokenInstruction("In 200 feet, Take exit 12.", null, 200.0, java.util.UUID.randomUUID())))),
        ).steps[0].let { it.copy(visualInstructions = listOf(it.visualInstructions[1].copy(triggerDistanceBeforeManeuver = 5000.0))) }
        assertEquals(200.0, Lanes.showFrom(joined), 0.01)
    }

    @Test
    fun `nothing on the card when every lane works`() {
        val allWork = exitStep.copy(
            visualInstructions = exitStep.visualInstructions.map { sign ->
                sign.copy(subContent = sign.subContent?.copy(laneInfo = sign.subContent!!.laneInfo!!.map { it.copy(active = true) }))
            },
        )
        assertEquals(emptyList<LaneArrow>() to null, Lanes.forCard(allWork, 100.0))
        assertEquals(emptyList<LaneArrow>() to null, Lanes.forCard(null, 100.0))
    }

    @Test
    fun `road names keep their capitals`() {
        assertEquals("In 1 mile, use the right lane to I 30 West.", Lanes.withLanes("In 1 mile, I 30 West.", "Use the right lane"))
    }

    @Test
    fun `a step without lanes is left alone`() {
        val plain = step("Elm Street", 500.0, ManeuverType.TURN, ManeuverModifier.RIGHT, calls = listOf(40.0 to "Turn right onto Oak Street."))
        val route = route(plain)
        assertEquals(route, Lanes.addTo(route))
    }
}
