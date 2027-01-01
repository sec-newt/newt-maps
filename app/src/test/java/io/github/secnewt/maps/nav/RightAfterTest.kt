package io.github.secnewt.maps.nav

import com.stadiamaps.ferrostar.core.NavigationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.RouteDeviation
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.TripProgress
import uniffi.ferrostar.TripState
import uniffi.ferrostar.TripSummary
import uniffi.ferrostar.UserLocation
import java.time.Instant
import java.util.Date

/** The phone card's "Then ..." line. Made-up roads throughout. */
class RightAfterTest {

    private val freeway = Steps.step("I 99", 9000.0, ManeuverType.OFF_RAMP, ManeuverModifier.SLIGHT_RIGHT, sign = "Elm Street")
    private val ramp = Steps.step("", 300.0, ManeuverType.TURN, ManeuverModifier.LEFT, sign = "Oak Avenue")
    private val oak = Steps.step("Oak Avenue", 2000.0, ManeuverType.TURN, ManeuverModifier.RIGHT, sign = "Pine Street")
    private val pine = Steps.step("Pine Street", 500.0, ManeuverType.ARRIVE, sign = "Your destination")

    private fun then(vararg steps: RouteStep): String? {
        val here = UserLocation(GeographicCoordinate(32.9, -96.7), 5.0, null, Instant.EPOCH, null)
        val trip = TripState.Navigating(
            0uL, here, here, steps.toList(), emptyList(), TripProgress(distanceToNextManeuver = 250.0, distanceRemaining = 11_000.0, durationToNextManeuver = 10.0, durationRemaining = 900.0),
            TripSummary(0.0, 0.0, Date(0), null), RouteDeviation.NoDeviation, steps.first().visualInstructions.first(), null, null,
        )
        return NavGuidance.from(NavigationState(trip, listOf(here.coordinates), false), muted = false, practice = false)!!.then
    }

    @Test
    fun `a turn right after an exit shows, however long the freeway before it was`() = assertEquals("Then Oak Avenue", then(freeway, ramp, oak, pine))

    @Test
    fun `on a short ramp, a turn 2 km past the next one doesn't show`() = assertNull(then(ramp, oak, pine))

    @Test
    fun `nothing after the last move`() = assertNull(then(pine))
}
