package io.github.secnewt.maps.car

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.car.app.AppManager
import androidx.car.app.model.Action
import androidx.car.app.model.Distance
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.testing.SessionController
import androidx.car.app.testing.TestAppManager
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.navigation.TestNavigationManager
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.stadiamaps.ferrostar.core.NavigationState
import io.github.secnewt.maps.nav.ActiveTrip
import io.github.secnewt.maps.nav.LaneArrow
import io.github.secnewt.maps.nav.RoundedDistance
import io.github.secnewt.maps.nav.SharedTrip
import io.github.secnewt.maps.nav.Steps
import io.github.secnewt.maps.nav.Turn
import io.github.secnewt.maps.saved.SavedPlace
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.LaneInfo
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.RouteDeviation
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.TripProgress
import uniffi.ferrostar.TripState
import uniffi.ferrostar.TripSummary
import uniffi.ferrostar.UserLocation
import uniffi.ferrostar.VisualInstructionContent
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date

/** The phone's trip on the car's screen. Made-up roads throughout. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CarTripTest {

    private val home = SavedPlace("Home", 32.95, -96.7)
    private val noon = ZonedDateTime.of(2026, 6, 1, 12, 0, 30, 0, ZoneId.of("America/Chicago"))
    private val here = UserLocation(GeographicCoordinate(32.9, -96.7), 5.0, null, Instant.EPOCH, null)
    private val summary = TripSummary(0.0, 0.0, Date(0), null)

    private val freeway = Steps.step("I 99", 9000.0, ManeuverType.OFF_RAMP, ManeuverModifier.SLIGHT_RIGHT, sign = "Elm Street")
    private val ramp = Steps.step("", 300.0, ManeuverType.TURN, ManeuverModifier.LEFT, sign = "Oak Avenue")
    private val oak = Steps.step("Oak Avenue", 2000.0, ManeuverType.ARRIVE, ManeuverModifier.RIGHT, sign = "Your destination is on the right.")

    private fun driving(steps: List<RouteStep>, toTurn: Double = 700.0, rerouting: Boolean = false) = NavigationState(
        TripState.Navigating(
            0uL, here, here, steps, emptyList(), TripProgress(distanceToNextManeuver = toTurn, distanceRemaining = 11_000.0, durationToNextManeuver = 28.0, durationRemaining = 900.0), summary,
            RouteDeviation.NoDeviation, steps.first().visualInstructions.first(), null, null,
        ),
        listOf(here.coordinates, GeographicCoordinate(32.91, -96.7)),
        rerouting,
    )

    private val car = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext<Context>())
    private val session = NewtCarSession()
    private val controller = SessionController(session, car, Intent())
    private val navigation get() = car.getCarService(NavigationManager::class.java) as TestNavigationManager

    private fun connect(): CarMapScreen {
        controller.moveToState(Lifecycle.State.RESUMED)
        settle()
        return car.getCarService(androidx.car.app.ScreenManager::class.java).top as CarMapScreen
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun NavigationTemplate.words() = actionStrip!!.actions.map { (it as Action).title.toString() }

    @After
    fun end() {
        SharedTrip.finish(arrived = false)
        settle()
    }

    @Test
    fun `a trip started on the phone shows its turn, totals and End on the car`() {
        val screen = connect()
        assertNull((screen.onGetTemplate() as NavigationTemplate).navigationInfo)
        SharedTrip.start(ActiveTrip(MutableStateFlow(driving(listOf(freeway, ramp, oak))), home))
        settle()

        val template = screen.onGetTemplate() as NavigationTemplate
        val card = template.navigationInfo as RoutingInfo
        assertEquals("Elm Street", card.currentStep!!.road.toString())
        assertEquals(Maneuver.TYPE_OFF_RAMP_SLIGHT_RIGHT, card.currentStep!!.maneuver!!.type)
        assertEquals(0.4, card.currentDistance!!.displayDistance, 0.0)
        assertEquals(Distance.UNIT_MILES_P1, card.currentDistance!!.displayUnit)
        assertEquals("300 m after the exit", "Oak Avenue", card.nextStep!!.road.toString())
        assertEquals(15 * 60L, template.destinationTravelEstimate!!.remainingTimeSeconds)
        assertEquals(listOf("End"), template.words())
        assertEquals(1, navigation.navigationStartedCount)
        val sent = navigation.tripsSent.last()
        assertEquals("Home", sent.destinations.single().name.toString())
        assertEquals("times the car's own voice", 25L, sent.stepTravelEstimates.single().remainingTimeSeconds)
    }

    @Test
    fun `a car plugged in mid-trip gets the trip too`() {
        SharedTrip.start(ActiveTrip(MutableStateFlow(driving(listOf(freeway, ramp, oak))), home))
        assertTrue((connect().onGetTemplate() as NavigationTemplate).navigationInfo is RoutingInfo)
    }

    @Test
    fun `stopping from the car ends the phone's trip once, and later updates don't crash`() {
        val state = MutableStateFlow(driving(listOf(freeway, ramp, oak)))
        val trip = ActiveTrip(state, home)
        connect()
        SharedTrip.start(trip)
        settle()
        navigation.navigationManagerCallback!!.onStopNavigation()
        state.value = driving(listOf(freeway, ramp, oak), toTurn = 200.0)
        settle()
        assertFalse("stopped early", trip.arrived)
        assertNull(SharedTrip.current.value)
        assertEquals(emptyList<CharSequence>(), (car.getCarService(AppManager::class.java) as TestAppManager).toastsShown)
    }

    @Test
    fun `losing the car leaves the trip running on the phone`() {
        connect()
        SharedTrip.start(ActiveTrip(MutableStateFlow(driving(listOf(freeway, ramp, oak))), home))
        settle()
        val stop = navigation.navigationManagerCallback!!
        controller.moveToState(Lifecycle.State.DESTROYED)
        // What the car library does by itself when a car is unplugged mid-trip.
        stop.onStopNavigation()
        settle()
        assertTrue(SharedTrip.current.value != null)
    }

    @Test
    fun `arriving says so and takes the cards down`() {
        val screen = connect()
        SharedTrip.start(ActiveTrip(MutableStateFlow(driving(listOf(oak))), home))
        settle()
        SharedTrip.finish(arrived = true)
        settle()
        assertEquals("You've arrived at Home.", (car.getCarService(AppManager::class.java) as TestAppManager).toastsShown.single().toString())
        val template = screen.onGetTemplate() as NavigationTemplate
        assertNull(template.navigationInfo)
        assertNull(template.destinationTravelEstimate)
        assertEquals(listOf(CarPlacesScreen.TITLE, CarMapScreen.WHERE_AM_I), template.words())
        assertEquals(1, navigation.navigationEndedCount)
    }

    @Test
    fun `going off the route shows the car's own finding-a-route card, not the old turn`() {
        val turn = CarTurn.from(driving(listOf(freeway, ramp, oak), rerouting = true), noon)!!
        assertTrue(CarCards.routing(turn).isLoading)
        val trip = CarCards.trip(turn, null)
        assertTrue(trip.isLoading)
        assertEquals(emptyList<Any>(), trip.steps)
    }

    @Test
    fun `the next move shows only when it follows closely, measured after this one`() {
        // The freeway before the exit is long; what counts is the 300 m ramp after it.
        assertEquals("Oak Avenue", CarTurn.then(listOf(freeway, ramp, oak))!!.road)
        // On the ramp, the next move is 2 km past the turn.
        assertNull(CarTurn.then(listOf(ramp, oak)))
        assertNull(CarTurn.then(listOf(oak)))
    }

    @Test
    fun `numbered exits lead with the number, and the sign says where they go`() {
        val sign = freeway.visualInstructions.first()
        val numbered = freeway.copy(
            visualInstructions = listOf(
                sign.copy(
                    primaryContent = VisualInstructionContent("I 99", ManeuverType.OFF_RAMP, ManeuverModifier.SLIGHT_RIGHT, null, null, listOf("12")),
                    secondaryContent = VisualInstructionContent("Elm Street", null, null, null, null, emptyList()),
                ),
            ),
        )
        assertEquals("Exit 12, Elm Street", CarTurn.from(driving(listOf(numbered, ramp)), noon)!!.move.road)
    }

    @Test
    fun `lanes go to the car left to right, the ones to use marked, with a picture`() {
        val lanes = listOf(LaneArrow(Turn.LEFT, false), LaneArrow(Turn.STRAIGHT, false), LaneArrow(Turn.SLIGHT_RIGHT, true))
        val turn = CarTurn.from(driving(listOf(freeway, ramp, oak)), noon)!!.copy(lanes = lanes)
        val step = CarCards.routing(turn).currentStep!!
        assertEquals(
            listOf(LaneDirection.SHAPE_NORMAL_LEFT to false, LaneDirection.SHAPE_STRAIGHT to false, LaneDirection.SHAPE_SLIGHT_RIGHT to true),
            step.lanes.map { it.directions.single().let { d -> d.shape to d.isRecommended } },
        )
        assertTrue(step.lanesImage != null)
    }

    @Test
    fun `lanes show from the voice's warning on, not miles ahead`() {
        val sign = freeway.visualInstructions.first()
        val withLanes = freeway.copy(
            visualInstructions = listOf(
                sign.copy(
                    subContent = VisualInstructionContent(
                        "",
                        null,
                        null,
                        null,
                        listOf(LaneInfo(false, listOf("straight"), null), LaneInfo(true, listOf("slight right"), "slight right")),
                        emptyList(),
                    ),
                    triggerDistanceBeforeManeuver = 400.0,
                ),
            ),
        )
        assertEquals(emptyList<LaneArrow>(), CarTurn.from(driving(listOf(withLanes, ramp), toTurn = 5000.0), noon)!!.lanes)
        assertEquals(listOf(false, true), CarTurn.from(driving(listOf(withLanes, ramp), toTurn = 300.0), noon)!!.lanes.map { it.usable })
    }

    @Test
    fun `the car is told something new only when what it shows changes`() {
        val steps = listOf(freeway, ramp, oak)
        assertEquals(CarTurn.from(driving(steps, toTurn = 700.0), noon), CarTurn.from(driving(steps, toTurn = 690.0), noon.plusSeconds(1)))
        assertEquals(RoundedDistance(500.0, feet = true), CarTurn.from(driving(steps, toTurn = 150.0), noon)!!.distance)
        assertNull(CarTurn.from(NavigationState(TripState.Complete(here, summary)), noon))
    }

    @Test
    fun `every kind of move reaches the car on the same side as the phone's arrow, and can be built`() {
        for (type in ManeuverType.entries) {
            for (modifier in ManeuverModifier.entries + null) {
                val step = Steps.step("Elm Street", 100.0, type, modifier)
                val turn = CarTurn.from(driving(listOf(step)), noon)!!
                CarCards.trip(turn, "Home")
                val kind = CarCards.routing(turn).currentStep!!.maneuver.toString() + Maneuver::class.java.fields.single { it.name.startsWith("TYPE_") && it.getInt(null) == turn.move.kind }.name
                val arrow = turn.move.turn.name
                if ("ROUNDABOUT" in arrow || "ROUNDABOUT" in kind) continue
                if ("LEFT" in arrow) assertTrue("$type $modifier: $arrow, $kind", "LEFT" in kind)
                if ("RIGHT" in arrow) assertTrue("$type $modifier: $arrow, $kind", "RIGHT" in kind)
            }
        }
    }

    @Test
    fun `a roundabout names its exit when the route knows it`() {
        val into = Steps.step("Elm Street", 200.0, ManeuverType.ROUNDABOUT, ManeuverModifier.RIGHT)
        val out = oak.copy(roundaboutExitNumber = 2u)
        val known = CarCards.routing(CarTurn.from(driving(listOf(into, out)), noon)!!).currentStep!!.maneuver!!
        assertEquals(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW to 2, known.type to known.roundaboutExitNumber)
        assertEquals(Maneuver.TYPE_ROUNDABOUT_ENTER_CCW, CarCards.routing(CarTurn.from(driving(listOf(into, oak)), noon)!!).currentStep!!.maneuver!!.type)
    }

    @Test
    fun `my arrow sits in the part the car leaves clear, low down`() {
        // 800 x 480 with cards over the left 300 and buttons over the right 80.
        val (left, top, right, bottom) = drivingPadding(300, 0, 720, 480, 800, 480).toList()
        assertEquals(510.0, (left + (800 - right)) / 2, 0.0)
        assertEquals(360.0, (top + (480 - bottom)) / 2, 0.0)
        assertArrayEquals(doubleArrayOf(0.0, 240.0, 0.0, 0.0), drivingPadding(0, 0, 800, 480, 800, 480), 0.0)
    }
}
