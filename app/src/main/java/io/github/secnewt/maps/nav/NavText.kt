package io.github.secnewt.maps.nav

import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Distances, times and turns in plain US words. Kept free of Android so it can be tested. */
object NavText {

    private const val METERS_PER_MILE = 1609.344
    private const val FEET_PER_METER = 3.28084

    /** "300 ft" up close, "0.4 mi" further, "12 mi" far. Feet round to 50, like road signs. */
    fun distance(meters: Double): String {
        val shown = rounded(meters)
        return when {
            shown.feet -> "${shown.value.roundToInt()} ft"
            shown.value < 10 -> String.format(Locale.US, "%.1f mi", shown.value)
            else -> "${shown.value.roundToInt()} mi"
        }
    }

    /** The number [distance] shows, for the car, which writes its own units. */
    fun rounded(meters: Double): RoundedDistance {
        val miles = meters / METERS_PER_MILE
        return when {
            miles < 0.1 -> RoundedDistance((((meters * FEET_PER_METER) / 50).roundToInt() * 50).coerceAtLeast(50).toDouble(), feet = true)
            miles < 10 -> RoundedDistance((miles * 10).roundToInt() / 10.0, feet = false)
            else -> RoundedDistance(miles.roundToInt().toDouble(), feet = false)
        }
    }

    /** "4 min", "1 hr 12 min". Never "0 min". */
    fun duration(seconds: Double): String {
        val minutes = minutes(seconds)
        val hours = minutes / 60
        return if (hours == 0L) "$minutes min" else "$hours hr ${minutes % 60} min"
    }

    /** Whole minutes, never 0. */
    fun minutes(seconds: Double): Long = (seconds / 60).roundToLong().coerceAtLeast(1)

    /** When I'll get there: "3:45 PM". */
    fun arrival(secondsFromNow: Double, now: LocalTime = LocalTime.now()): String =
        now.plusSeconds(secondsFromNow.toLong()).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))

    /**
     * What the card says about the next move, like a highway sign: the exit number, the road,
     * and where it leads. Valhalla sometimes names an exit ramp after the freeway I'm already
     * on ("Example Freeway", exit 12, toward "Elm Street"); then the road shown is
     * where it leads, so the card never just names the road I'm on.
     */
    fun sign(primary: String?, secondary: String?, exitNumbers: List<String>, onRoad: String?, fallback: String): Sign {
        val main = primary?.takeIf { it.isNotBlank() }
        val toward = secondary?.takeIf { it.isNotBlank() }
        val sameRoad = main != null && onRoad != null && main.equals(onRoad, ignoreCase = true)
        val road = when {
            main == null -> toward ?: fallback
            sameRoad && toward != null -> toward
            else -> main
        }
        return Sign(
            exit = exitNumbers.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.joinToString("/", prefix = "Exit "),
            road = road,
            toward = toward?.takeIf { !it.equals(road, ignoreCase = true) },
        )
    }

    /** Which arrow to show for a maneuver. */
    fun turn(type: ManeuverType?, modifier: ManeuverModifier?): Turn = when (type) {
        ManeuverType.ARRIVE -> Turn.ARRIVE
        ManeuverType.MERGE -> Turn.MERGE
        ManeuverType.ROUNDABOUT, ManeuverType.ROTARY, ManeuverType.ROUNDABOUT_TURN,
        ManeuverType.EXIT_ROUNDABOUT, ManeuverType.EXIT_ROTARY,
        ->
            if (modifier.isLeft()) Turn.ROUNDABOUT_LEFT else Turn.ROUNDABOUT_RIGHT
        ManeuverType.ON_RAMP, ManeuverType.OFF_RAMP ->
            if (modifier.isLeft()) {
                Turn.RAMP_LEFT
            } else if (modifier.isRight()) {
                Turn.RAMP_RIGHT
            } else {
                byModifier(modifier)
            }
        ManeuverType.FORK -> if (modifier.isLeft()) Turn.FORK_LEFT else Turn.FORK_RIGHT
        else -> byModifier(modifier)
    }

    private fun byModifier(modifier: ManeuverModifier?): Turn = when (modifier) {
        ManeuverModifier.U_TURN -> Turn.U_TURN
        ManeuverModifier.SHARP_RIGHT -> Turn.SHARP_RIGHT
        ManeuverModifier.RIGHT -> Turn.RIGHT
        ManeuverModifier.SLIGHT_RIGHT -> Turn.SLIGHT_RIGHT
        ManeuverModifier.SLIGHT_LEFT -> Turn.SLIGHT_LEFT
        ManeuverModifier.LEFT -> Turn.LEFT
        ManeuverModifier.SHARP_LEFT -> Turn.SHARP_LEFT
        ManeuverModifier.STRAIGHT, null -> Turn.STRAIGHT
    }

    private fun ManeuverModifier?.isLeft() = this == ManeuverModifier.LEFT || this == ManeuverModifier.SLIGHT_LEFT || this == ManeuverModifier.SHARP_LEFT
    private fun ManeuverModifier?.isRight() = this == ManeuverModifier.RIGHT || this == ManeuverModifier.SLIGHT_RIGHT || this == ManeuverModifier.SHARP_RIGHT

    /**
     * Route options sent to Valhalla: miles; with No tolls / No highways on, those are avoided
     * strongly but not forbidden (a place only reachable by one still gets a route); and the
     * spots on roads I marked to avoid, which are forbidden.
     */
    fun valhallaOptions(options: RouteOptions): Map<String, Any> = buildMap {
        put("units", "miles")
        put(
            "costing_options",
            mapOf(
                "auto" to buildMap<String, Any> {
                    put("use_tolls", if (options.avoidTolls) 0.0 else 0.5)
                    put("use_highways", if (options.avoidHighways) 0.0 else 1.0)
                    // Valhalla's own switch: distance alone, ignoring speed limits and traffic lights.
                    put("shortest", options.shortest)
                    // Shortest turns off the use_* preferences above, so keep tolls and highways out
                    // outright instead.
                    if (options.shortest && options.avoidTolls) put("exclude_tolls", true)
                    if (options.shortest && options.avoidHighways) put("exclude_highways", true)
                },
            ),
        )
        if (options.avoid.isNotEmpty()) put("exclude_locations", options.avoid.map { mapOf("lat" to it.lat, "lon" to it.lng) })
    }
}

/** A distance as shown: whole feet (by 50) up close, otherwise miles. */
data class RoundedDistance(val value: Double, val feet: Boolean)

/** The next move as the card shows it: "Exit 12", "I 30 West", toward "Fort Worth". */
data class Sign(val exit: String?, val road: String, val toward: String?)

/** The arrow for the next turn. */
enum class Turn {
    STRAIGHT,
    SLIGHT_LEFT,
    LEFT,
    SHARP_LEFT,
    SLIGHT_RIGHT,
    RIGHT,
    SHARP_RIGHT,
    U_TURN,
    MERGE,
    FORK_LEFT,
    FORK_RIGHT,
    RAMP_LEFT,
    RAMP_RIGHT,
    ROUNDABOUT_LEFT,
    ROUNDABOUT_RIGHT,
    ARRIVE,
}
