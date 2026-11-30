package io.github.secnewt.maps.nav

import java.util.Locale
import uniffi.ferrostar.LaneInfo
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep

/** One lane at the next move, left to right: its arrow, and whether it gets me there. */
data class LaneArrow(val turn: Turn, val usable: Boolean)

/**
 * Which lanes to be in for the next move, from the lane arrows on the road signs that
 * Valhalla passes on. Shown on the card as soon as that move is the next one, said in words
 * ("Use the right 2 lanes"), and added to the early spoken warning so there's time to move over.
 */
object Lanes {

    /** For lanes that aren't side by side: the arrows say which; it isn't spoken. */
    const val SHOWN = "Use the lanes shown"

    /** The lanes for [step]'s move, or empty when Valhalla has none. */
    fun of(step: RouteStep?): List<LaneArrow> =
        step?.visualInstructions?.firstNotNullOfOrNull { it.subContent?.laneInfo?.takeIf { lanes -> lanes.isNotEmpty() } }
            ?.map(::arrow).orEmpty()

    fun arrow(lane: LaneInfo): LaneArrow =
        LaneArrow(direction(if (lane.active) lane.activeDirection ?: lane.directions.firstOrNull() else lane.directions.firstOrNull()), lane.active)

    /** Valhalla's lane direction words, as arrows. */
    fun direction(word: String?): Turn = when (word) {
        "slight left" -> Turn.SLIGHT_LEFT
        "left" -> Turn.LEFT
        "sharp left" -> Turn.SHARP_LEFT
        "slight right" -> Turn.SLIGHT_RIGHT
        "right" -> Turn.RIGHT
        "sharp right" -> Turn.SHARP_RIGHT
        "uturn" -> Turn.U_TURN
        else -> Turn.STRAIGHT
    }

    /**
     * "Use the right lane", "Use the left 2 lanes", "Use the middle lane". Null when every
     * lane works (nothing to do) or none is marked (nothing to go on).
     */
    fun words(usable: List<Boolean>): String? {
        val picked = usable.indices.filter { usable[it] }
        if (picked.isEmpty() || picked.size == usable.size) return null
        val together = picked.last() - picked.first() + 1 == picked.size
        if (!together) return SHOWN
        val which = when {
            picked.last() == usable.lastIndex -> "right"
            picked.first() == 0 -> "left"
            else -> "middle"
        }
        return if (picked.size == 1) "Use the $which lane" else "Use the $which ${picked.size} lanes"
    }

    /**
     * [route] with the lanes added to each move's early spoken warning: "In 1 mile, use the
     * right lane to take exit 12 on the right." The warning is the closest "In ..." call
     * before the move; with none, the call at the move itself gets it.
     */
    fun addTo(route: Route): Route {
        var changed = false
        val steps = route.steps.map { step -> withLaneCall(step).also { if (it !== step) changed = true } }
        return if (changed) route.copy(steps = steps) else route
    }

    private fun withLaneCall(step: RouteStep): RouteStep {
        val words = words(of(step).map { it.usable })?.takeIf { it != SHOWN } ?: return step
        val calls = step.spokenInstructions
        val moves = calls.filter { !HighwayCalls.isContinueFor(it.text) }
        val atMove = moves.minByOrNull { it.triggerDistanceBeforeManeuver } ?: return step
        // The closest early warning, but not the 2-mile one: the lanes matter nearer the move.
        val early = moves.filter { it.text.startsWith("In ") && it !== atMove && it.triggerDistanceBeforeManeuver < HighwayCalls.TWO_MILES - 1 }
            .minByOrNull { it.triggerDistanceBeforeManeuver }
        val target = early ?: atMove
        return step.copy(spokenInstructions = calls.map { if (it === target) it.copy(text = withLanes(it.text, words), ssml = null) else it })
    }

    /**
     * "In 1 mile, Take exit 12 on the right." becomes "In 1 mile, use the right lane to take
     * exit 12 on the right."; "Turn right onto Elm Street." becomes "Use the right lane to turn
     * right onto Elm Street."
     */
    fun withLanes(call: String, words: String): String {
        val lead = Regex("^(In [^,]+, )(.*)$").find(call)
        return if (lead != null) {
            "${lead.groupValues[1]}${words.lowercaseFirst()} to ${lead.groupValues[2].lowercaseFirst()}"
        } else {
            "$words to ${call.lowercaseFirst()}"
        }
    }

    private fun String.lowercaseFirst() = replaceFirstChar { it.lowercase(Locale.US) }
}
