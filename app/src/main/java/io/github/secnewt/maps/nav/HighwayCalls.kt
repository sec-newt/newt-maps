package io.github.secnewt.maps.nav

import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.SpokenInstruction

/**
 * Says what's coming earlier on long stretches, like Google and Apple do. Valhalla's own
 * calls on a highway are "Continue for 5 miles." when the stretch starts, then "In 1 mile,
 * take exit 12" and the exit itself. This, before a drive starts:
 *
 *  - turns "Continue for 5 miles." into "Continue on I 99 for 5 miles, then take exit 12 on
 *    the right toward Elm Street.", so getting onto a highway says where I'll leave it, and
 *  - adds "In 2 miles, take exit 12 on the right toward Elm Street." before ramps, forks and
 *    merges at the end of a stretch at least 2½ miles long.
 *
 * Valhalla's other calls stay.
 */
object HighwayCalls {

    const val MILE = 1609.344
    const val TWO_MILES = 2 * MILE

    /** The 2-mile call only on stretches this long, so it isn't said right on top of the opening one. */
    private const val TWO_MILE_STRETCH = 2.5 * MILE

    /** No 2-mile call when another call is already this close to that spot. */
    private const val CLEAR = 300.0

    private val HIGHWAY_MOVES = setOf(ManeuverType.ON_RAMP, ManeuverType.OFF_RAMP, ManeuverType.FORK, ManeuverType.MERGE)

    private val CONTINUE_FOR = Regex("^Continue( on .+)? for ")

    /** Valhalla's opening call on a stretch: "Continue for 5 miles." or "Continue on US 75 for 5 miles." */
    fun isContinueFor(text: String): Boolean = CONTINUE_FOR.containsMatchIn(text)

    /**
     * The call made at the move itself: the closest one, leaving out the opening call and
     * the early "In 1 mile, ..." ones. Null when there's none.
     */
    fun atMove(calls: List<SpokenInstruction>): String? =
        calls.filter { !isContinueFor(it.text) && !it.text.startsWith("In ") }
            .minByOrNull { it.triggerDistanceBeforeManeuver }?.text?.let(::move)

    /** "1 mile", "5 miles"; "a half mile" under ¾ of a mile. */
    fun spokenMiles(meters: Double): String {
        val miles = meters / MILE
        return when {
            miles < 0.75 -> "a half mile"
            miles < 1.5 -> "1 mile"
            else -> "${miles.roundToInt()} miles"
        }
    }

    /** The move itself, without Valhalla's "Then ..." about the one after it: "Take exit 12 on the right." */
    fun move(call: String): String = call.substringBefore(". Then ").trim().let { if (it.endsWith('.')) it else "$it." }

    /** "Continue on I 99 for 5 miles, then take exit 12 on the right toward Elm Street." */
    fun opening(road: String?, meters: Double, next: String?): String {
        val on = road?.takeIf { it.isNotBlank() }?.let { " on $it" }.orEmpty()
        val then = next?.let { ", then ${it.lowercaseFirst()}" } ?: "."
        return "Continue$on for ${spokenMiles(meters)}$then"
    }

    /** "In 2 miles, take exit 12 on the right toward Elm Street." */
    fun twoMileCall(move: String) = "In 2 miles, ${move.lowercaseFirst()}"

    fun addTo(route: Route): Route {
        var changed = false
        val steps = route.steps.map { step -> withCalls(step).also { if (it !== step) changed = true } }
        return if (changed) route.copy(steps = steps) else route
    }

    private fun withCalls(step: RouteStep): RouteStep {
        val calls = step.spokenInstructions
        if (calls.isEmpty()) return step
        val end = step.visualInstructions.firstOrNull()?.primaryContent?.maneuverType
        val next = atMove(calls).takeIf { end != ManeuverType.ARRIVE }
        var out = calls.map { call ->
            // Only on stretches of a mile or more: shorter ones are said in feet, which
            // [spokenMiles] doesn't do.
            if (isContinueFor(call.text) && call.triggerDistanceBeforeManeuver >= MILE) call.copy(text = opening(step.roadName, call.triggerDistanceBeforeManeuver, next), ssml = null) else call
        }
        if (next != null && end in HIGHWAY_MOVES && step.distance >= TWO_MILE_STRETCH &&
            out.none { abs(it.triggerDistanceBeforeManeuver - TWO_MILES) < CLEAR }
        ) {
            out = out + SpokenInstruction(twoMileCall(next), null, TWO_MILES, UUID.randomUUID())
        }
        return if (out == calls) step else step.copy(spokenInstructions = out.sortedByDescending { it.triggerDistanceBeforeManeuver })
    }

    private fun String.lowercaseFirst() = replaceFirstChar { it.lowercase(Locale.US) }
}
