package io.github.secnewt.maps.car

import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import com.stadiamaps.ferrostar.core.NavigationState
import io.github.secnewt.maps.nav.LaneArrow
import io.github.secnewt.maps.nav.Lanes
import io.github.secnewt.maps.nav.NavText
import io.github.secnewt.maps.nav.RoundedDistance
import io.github.secnewt.maps.nav.Turn
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.TripState
import uniffi.ferrostar.VisualInstructionContent
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** One move: what kind (for the car's own arrow and voice), my arrow for it, and the road it leads to. */
data class CarMove(
    /** One of the car library's [Maneuver] types. */
    val kind: Int,
    val turn: Turn,
    /** "Elm Street", or "Exit 12, Elm Street" for a numbered exit. */
    val road: String,
    /** Where it leads, when the sign says more than the road: "Fort Worth". */
    val toward: String? = null,
    val roundaboutExit: Int? = null,
)

/**
 * What the car shows during a trip, rounded the way it's shown, so the car is told something new
 * only when something on its screen changes.
 */
data class CarTurn(
    val move: CarMove,
    val distance: RoundedDistance,
    /** Time to the move, in 5s: not shown, but it's how the car times its own spoken turns. */
    val secondsToMove: Long,
    val lanes: List<LaneArrow>,
    /** The move after this one, when it comes right after. */
    val then: CarMove?,
    val rerouting: Boolean,
    val minutesLeft: Long,
    val distanceLeft: RoundedDistance,
    /** To the minute. The car writes it in the phone's own clock style, 24-hour included. */
    val arrival: ZonedDateTime,
) {
    companion object {
        /** Two moves closer together than this are shown together. */
        private const val RIGHT_AFTER = 400.0

        /** Null unless a trip is under way. */
        fun from(state: NavigationState, now: ZonedDateTime = ZonedDateTime.now()): CarTurn? {
            val trip = state.tripState as? TripState.Navigating ?: return null
            val step = trip.remainingSteps.firstOrNull()
            val sign = trip.visualInstruction
            val (lanes, _) = Lanes.forCard(step, trip.progress.distanceToNextManeuver)
            return CarTurn(
                move = move(sign?.primaryContent, sign?.secondaryContent?.text, step, trip.remainingSteps.getOrNull(1)),
                distance = NavText.rounded(trip.progress.distanceToNextManeuver),
                secondsToMove = (trip.progress.durationToNextManeuver / 5).toLong().coerceAtLeast(0) * 5,
                lanes = lanes,
                then = then(trip.remainingSteps),
                rerouting = state.isCalculatingNewRoute,
                minutesLeft = NavText.minutes(trip.progress.durationRemaining),
                distanceLeft = NavText.rounded(trip.progress.distanceRemaining),
                arrival = now.plusSeconds(trip.progress.durationRemaining.toLong()).truncatedTo(ChronoUnit.MINUTES),
            )
        }

        /**
         * The move after the next one, when they're close together. A step's sign is about the
         * move at its end, so the gap between the two moves is the length of the second step.
         */
        internal fun then(steps: List<RouteStep>): CarMove? {
            val next = steps.getOrNull(1)?.takeIf { it.distance < RIGHT_AFTER } ?: return null
            val sign = next.visualInstructions.firstOrNull() ?: return null
            return move(sign.primaryContent, sign.secondaryContent?.text, next, steps.getOrNull(2))
        }

        /** [onto]: the step the move leads onto, which is the one that knows its roundabout exit. */
        private fun move(content: VisualInstructionContent?, secondary: String?, step: RouteStep?, onto: RouteStep?): CarMove {
            val sign = NavText.sign(
                primary = content?.text,
                secondary = secondary,
                exitNumbers = content?.exitNumbers.orEmpty(),
                onRoad = step?.roadName,
                fallback = step?.roadName ?: step?.instruction.orEmpty(),
            )
            val exit = onto?.roundaboutExitNumber?.toInt()?.takeIf { it > 0 }
            return CarMove(
                kind = kind(content?.maneuverType, content?.maneuverModifier, exit),
                turn = NavText.turn(content?.maneuverType, content?.maneuverModifier),
                road = listOfNotNull(sign.exit, sign.road.ifBlank { null }).joinToString(", "),
                toward = sign.toward,
                roundaboutExit = exit,
            )
        }

        /**
         * The car library's name for a move. The car draws its arrow, speaks the turn and fills
         * in the display behind the wheel from this, so it has to be as exact as the arrow.
         */
        internal fun kind(type: ManeuverType?, modifier: ManeuverModifier?, roundaboutExit: Int? = null): Int {
            val side = Side.of(modifier)
            return when (type) {
                ManeuverType.ARRIVE -> side.pick(Maneuver.TYPE_DESTINATION_LEFT, Maneuver.TYPE_DESTINATION_RIGHT, Maneuver.TYPE_DESTINATION)
                ManeuverType.MERGE -> side.pick(Maneuver.TYPE_MERGE_LEFT, Maneuver.TYPE_MERGE_RIGHT, Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED)
                // The same side as the arrow when there's none given, like NavText.turn.
                ManeuverType.FORK -> side.pick(Maneuver.TYPE_FORK_LEFT, Maneuver.TYPE_FORK_RIGHT, Maneuver.TYPE_FORK_RIGHT)
                // US roundabouts go counterclockwise.
                ManeuverType.ROUNDABOUT, ManeuverType.ROTARY, ManeuverType.ROUNDABOUT_TURN ->
                    if (roundaboutExit != null) Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW else Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
                ManeuverType.EXIT_ROUNDABOUT, ManeuverType.EXIT_ROTARY -> Maneuver.TYPE_ROUNDABOUT_EXIT_CCW
                ManeuverType.ON_RAMP -> when (modifier) {
                    ManeuverModifier.SLIGHT_LEFT -> Maneuver.TYPE_ON_RAMP_SLIGHT_LEFT
                    ManeuverModifier.LEFT -> Maneuver.TYPE_ON_RAMP_NORMAL_LEFT
                    ManeuverModifier.SHARP_LEFT -> Maneuver.TYPE_ON_RAMP_SHARP_LEFT
                    ManeuverModifier.SLIGHT_RIGHT -> Maneuver.TYPE_ON_RAMP_SLIGHT_RIGHT
                    ManeuverModifier.RIGHT -> Maneuver.TYPE_ON_RAMP_NORMAL_RIGHT
                    ManeuverModifier.SHARP_RIGHT -> Maneuver.TYPE_ON_RAMP_SHARP_RIGHT
                    else -> byModifier(modifier)
                }
                // The library has no sharp exits; a normal one is the nearest.
                ManeuverType.OFF_RAMP -> when (modifier) {
                    ManeuverModifier.SLIGHT_LEFT -> Maneuver.TYPE_OFF_RAMP_SLIGHT_LEFT
                    ManeuverModifier.LEFT, ManeuverModifier.SHARP_LEFT -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT
                    ManeuverModifier.SLIGHT_RIGHT -> Maneuver.TYPE_OFF_RAMP_SLIGHT_RIGHT
                    ManeuverModifier.RIGHT, ManeuverModifier.SHARP_RIGHT -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
                    else -> byModifier(modifier)
                }
                else -> byModifier(modifier)
            }
        }

        private fun byModifier(modifier: ManeuverModifier?): Int = when (modifier) {
            ManeuverModifier.U_TURN -> Maneuver.TYPE_U_TURN_LEFT
            ManeuverModifier.SHARP_RIGHT -> Maneuver.TYPE_TURN_SHARP_RIGHT
            ManeuverModifier.RIGHT -> Maneuver.TYPE_TURN_NORMAL_RIGHT
            ManeuverModifier.SLIGHT_RIGHT -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
            ManeuverModifier.SLIGHT_LEFT -> Maneuver.TYPE_TURN_SLIGHT_LEFT
            ManeuverModifier.LEFT -> Maneuver.TYPE_TURN_NORMAL_LEFT
            ManeuverModifier.SHARP_LEFT -> Maneuver.TYPE_TURN_SHARP_LEFT
            ManeuverModifier.STRAIGHT, null -> Maneuver.TYPE_STRAIGHT
        }

        /** The car library's shape for a lane's arrow. */
        internal fun laneShape(turn: Turn): Int = when (turn) {
            Turn.SLIGHT_LEFT -> LaneDirection.SHAPE_SLIGHT_LEFT
            Turn.LEFT -> LaneDirection.SHAPE_NORMAL_LEFT
            Turn.SHARP_LEFT -> LaneDirection.SHAPE_SHARP_LEFT
            Turn.SLIGHT_RIGHT -> LaneDirection.SHAPE_SLIGHT_RIGHT
            Turn.RIGHT -> LaneDirection.SHAPE_NORMAL_RIGHT
            Turn.SHARP_RIGHT -> LaneDirection.SHAPE_SHARP_RIGHT
            Turn.U_TURN -> LaneDirection.SHAPE_U_TURN_LEFT
            else -> LaneDirection.SHAPE_STRAIGHT
        }
    }

    private enum class Side {
        LEFT, RIGHT, NONE;

        fun pick(left: Int, right: Int, none: Int) = when (this) {
            LEFT -> left
            RIGHT -> right
            NONE -> none
        }

        companion object {
            fun of(modifier: ManeuverModifier?) = when (modifier) {
                ManeuverModifier.LEFT, ManeuverModifier.SLIGHT_LEFT, ManeuverModifier.SHARP_LEFT -> LEFT
                ManeuverModifier.RIGHT, ManeuverModifier.SLIGHT_RIGHT, ManeuverModifier.SHARP_RIGHT -> RIGHT
                else -> NONE
            }
        }
    }
}
