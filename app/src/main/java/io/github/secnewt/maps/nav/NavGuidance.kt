package io.github.secnewt.maps.nav

import com.stadiamaps.ferrostar.core.NavigationState
import io.github.secnewt.maps.ui.Guidance
import io.github.secnewt.maps.ui.RoutePreview
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.TripState
import java.time.LocalTime

/** Ferrostar's trip state, turned into what the screen shows. */
object NavGuidance {

    /** Null unless a trip is under way. */
    fun from(state: NavigationState, muted: Boolean, practice: Boolean, now: LocalTime = LocalTime.now()): Guidance? {
        val trip = state.tripState as? TripState.Navigating ?: return null
        val content = trip.visualInstruction?.primaryContent
        val step = trip.remainingSteps.firstOrNull()
        val sign = NavText.sign(
            primary = content?.text,
            secondary = trip.visualInstruction?.secondaryContent?.text,
            exitNumbers = content?.exitNumbers.orEmpty(),
            onRoad = step?.roadName,
            fallback = step?.roadName ?: step?.instruction.orEmpty(),
        )
        val (lanes, laneWords) = Lanes.forCard(step, trip.progress.distanceToNextManeuver)
        return Guidance(
            turn = NavText.turn(content?.maneuverType, content?.maneuverModifier),
            distance = NavText.distance(trip.progress.distanceToNextManeuver),
            road = sign.road,
            exit = sign.exit,
            toward = sign.toward,
            lanes = lanes,
            laneWords = laneWords,
            // The step's own instruction is about how it started; the call at the move is
            // about the move ahead, which is what the card shows.
            spoken = step?.spokenInstructions?.let(HighwayCalls::atMove)
                ?: listOfNotNull(sign.exit, sign.road, sign.toward?.let { "toward $it" }).joinToString(", "),
            // Worth showing only when the next turn comes right after this one.
            then = rightAfter(trip.remainingSteps)?.let { n ->
                n.visualInstructions.firstOrNull()?.primaryContent?.text?.let { "Then $it" }
            },
            timeLeft = NavText.duration(trip.progress.durationRemaining),
            distanceLeft = NavText.distance(trip.progress.distanceRemaining),
            arrival = NavText.arrival(trip.progress.durationRemaining, now),
            muted = muted,
            rerouting = state.isCalculatingNewRoute,
            practice = practice,
            // Off the route, the route's limit is for a road I'm not on: hide it until the new route.
            speedLimit = SpeedLimit.mph(trip.annotationJson)
                .takeUnless { state.isCalculatingNewRoute || trip.deviation is uniffi.ferrostar.RouteDeviation.Deviation },
            speed = SpeedLimit.mphFromMetersPerSecond(trip.userLocation.speed?.value),
        )
    }

    /** Two moves closer together than this are shown together. */
    private const val RIGHT_AFTER = 400.0

    /**
     * The step leading to the move after the next one, when the two moves are close together.
     * A step's sign is about the move at its end, so the gap between the two moves is the length
     * of the second step, not of the one I'm on.
     */
    fun rightAfter(steps: List<RouteStep>): RouteStep? = steps.getOrNull(1)?.takeIf { it.distance < RIGHT_AFTER }

    /** Whether the trip just finished. */
    fun arrived(state: NavigationState): Boolean = state.tripState is TripState.Complete

    fun preview(route: Route, placeName: String, avoidTolls: Boolean, practice: Boolean, now: LocalTime = LocalTime.now()): RoutePreview {
        val seconds = route.steps.sumOf { it.duration }
        return RoutePreview(
            placeName = placeName,
            duration = NavText.duration(seconds),
            distance = NavText.distance(route.distance),
            arrival = NavText.arrival(seconds, now),
            avoidTolls = avoidTolls,
            practice = practice,
        )
    }
}
