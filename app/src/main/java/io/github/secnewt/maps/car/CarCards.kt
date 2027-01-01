package io.github.secnewt.maps.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Distance
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.withTranslation
import io.github.secnewt.maps.nav.LaneArrow
import io.github.secnewt.maps.nav.RoundedDistance
import io.github.secnewt.maps.nav.Turn
import io.github.secnewt.maps.ui.icon

/**
 * A [CarTurn] in the car library's own pieces. The car (Gearslip, Android Auto) draws the cards
 * from these in its own style and size, and shows the same turn behind the wheel where it can.
 */
object CarCards {

    /** The turn card. While a new route is being found, the car says so instead of an old turn. */
    fun routing(turn: CarTurn): RoutingInfo {
        if (turn.rerouting) return RoutingInfo.Builder().setLoading(true).build()
        return RoutingInfo.Builder()
            .setCurrentStep(step(turn.move, turn.lanes), turn.distance.forCar())
            .apply { turn.then?.let { setNextStep(step(it)) } }
            .build()
    }

    /** Time and distance left, and when I'll arrive. */
    fun estimate(turn: CarTurn): TravelEstimate =
        TravelEstimate.Builder(turn.distanceLeft.forCar(), turn.arrival).setRemainingTimeSeconds(turn.minutesLeft * 60).build()

    /** The same trip for the display behind the wheel, and for the car's own spoken turns. */
    fun trip(turn: CarTurn, destination: String?): Trip =
        Trip.Builder()
            .addDestination(Destination.Builder().setName(destination?.ifBlank { null } ?: "Destination").build(), estimate(turn))
            .setLoading(turn.rerouting)
            .apply {
                // The library takes no steps while loading.
                if (!turn.rerouting) {
                    addStep(step(turn.move, turn.lanes), TravelEstimate.Builder(turn.distance.forCar(), turn.arrival).setRemainingTimeSeconds(turn.secondsToMove).build())
                }
            }
            .build()

    private fun step(move: CarMove, lanes: List<LaneArrow> = emptyList()): Step {
        val maneuver = Maneuver.Builder(move.kind).setIcon(icon(arrow(move.turn)))
        if (move.kind == Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW) maneuver.setRoundaboutExitNumber(move.roundaboutExit ?: 1)
        return Step.Builder(listOfNotNull(move.road, move.toward?.let { "Toward $it" }).joinToString("\n"))
            .setRoad(move.road)
            .setManeuver(maneuver.build())
            .apply {
                if (lanes.isEmpty()) return@apply
                lanes.forEach { addLane(Lane.Builder().addDirection(LaneDirection.create(CarTurn.laneShape(it.turn), it.usable)).build()) }
                setLanesImage(icon(laneRow(lanes)))
            }
            .build()
    }

    private fun RoundedDistance.forCar(): Distance = Distance.create(
        value,
        when {
            feet -> Distance.UNIT_FEET
            value < 10 -> Distance.UNIT_MILES_P1
            else -> Distance.UNIT_MILES
        },
    )

    private fun icon(bitmap: Bitmap) = CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()

    private const val ARROW = 128
    private val arrows = mutableMapOf<Turn, Bitmap>()

    /** The phone card's arrow in white, which the car puts on its own dark color. Kept, as it's sent at every update. */
    private fun arrow(turn: Turn): Bitmap = arrows.getOrPut(turn) {
        createBitmap(ARROW, ARROW).also { draw(Canvas(it), turn, 0f, 0f, ARROW.toFloat(), Color.WHITE) }
    }

    // The size the car library asks for, 294 x 44, and half again for a sharper picture.
    private const val LANES_WIDE = 441
    private const val LANES_TALL = 66

    /** A picture of the lanes, for car apps that don't draw their own: the ones to use white, the rest grey. */
    private fun laneRow(lanes: List<LaneArrow>): Bitmap {
        val picture = createBitmap(LANES_WIDE, LANES_TALL)
        val canvas = Canvas(picture)
        val room = LANES_WIDE.toFloat() / lanes.size
        val size = minOf(room, LANES_TALL.toFloat())
        lanes.forEachIndexed { i, lane ->
            draw(canvas, lane.turn, i * room + (room - size) / 2, (LANES_TALL - size) / 2, size, if (lane.usable) Color.WHITE else UNUSABLE)
        }
        return picture
    }

    private val UNUSABLE = Color.rgb(0x80, 0x80, 0x80)

    private fun draw(canvas: Canvas, turn: Turn, x: Float, y: Float, size: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color }
        val art = turn.icon()
        canvas.withTranslation(x, y) {
            scale(size / art.viewportWidth, size / art.viewportHeight)
            art.root.filterIsInstance<VectorPath>().forEach { part ->
                drawPath(PathParser().addPathNodes(part.pathData).toPath().asAndroidPath(), paint)
            }
        }
    }
}
