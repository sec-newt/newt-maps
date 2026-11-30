package io.github.secnewt.maps.nav

import java.util.Locale
import uniffi.ferrostar.LaneInfo
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.VisualInstruction

/** One lane at the next move, left to right: its arrow, and whether it gets me there. */
data class LaneArrow(val turn: Turn, val usable: Boolean)

/**
 * Which lanes to be in for the next move, from the lane arrows on the road signs that
 * Valhalla passes on. Shown on the card as arrows near the move, read out in words by
 * screen readers ("Use the right 2 lanes"), and added to the early spoken warning.
 */
object Lanes {

    /** The lanes for [step]'s move, from any of its signs, or empty when Valhalla has none. */
    fun of(step: RouteStep?): List<LaneArrow> =
        on(step?.visualInstructions?.firstOrNull { !it.subContent?.laneInfo.isNullOrEmpty() })

    /** The lanes on [sign], or empty when it has none. */
    fun on(sign: VisualInstruction?): List<LaneArrow> {
        val lanes = sign?.subContent?.laneInfo ?: return emptyList()
        val move = sign.primaryContent.maneuverModifier?.let(::modifierWord)
        return lanes.map { arrow(it, move) }
    }

    /**
     * What the card shows: the lane arrows on the sign showing now, with their words for
     * screen readers; nothing when every lane works. Valhalla puts lanes on the sign for the
     * last stretch before the move (about a quarter mile), so they show only when they matter.
     */
    fun forCard(sign: VisualInstruction?): Pair<List<LaneArrow>, String?> {
        val lanes = on(sign)
        val words = words(lanes.map { it.usable }) ?: return emptyList<LaneArrow>() to null
        return lanes to words
    }

    /**
     * A usable lane shows the way it's used. When Valhalla doesn't say which of its arrows
     * that is, the one matching the move ([move]: "slight right") is used, then its first.
     */
    fun arrow(lane: LaneInfo, move: String? = null): LaneArrow {
        val word = if (lane.active) lane.activeDirection ?: lane.directions.firstOrNull { it == move } ?: lane.directions.firstOrNull()
        else lane.directions.firstOrNull()
        return LaneArrow(direction(word), lane.active)
    }

    private fun modifierWord(modifier: uniffi.ferrostar.ManeuverModifier): String = modifier.name.lowercase(Locale.US).replace('_', ' ')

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
        // Lanes that aren't side by side, counted from the left: "Use lanes 1 and 3 from the left".
        if (!together) {
            val numbers = picked.map { it + 1 }
            return "Use lanes ${numbers.dropLast(1).joinToString(", ")} and ${numbers.last()} from the left"
        }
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
     * before the move; with none, the lanes are only shown.
     */
    fun addTo(route: Route): Route {
        var changed = false
        val steps = route.steps.map { step -> withLaneCall(step).also { if (it !== step) changed = true } }
        return if (changed) route.copy(steps = steps) else route
    }

    private fun withLaneCall(step: RouteStep): RouteStep {
        val words = words(of(step).map { it.usable }) ?: return step
        val calls = step.spokenInstructions
        // The closest early warning, but not the 2-mile one: the lanes matter nearer the move.
        // With no early warning, nothing is said: at the move itself it's too late to change lanes.
        val early = calls.filter { it.text.startsWith("In ") && it.triggerDistanceBeforeManeuver < HighwayCalls.TWO_MILES - 1 }
            .minByOrNull { it.triggerDistanceBeforeManeuver } ?: return step
        return step.copy(spokenInstructions = calls.map { if (it === early) it.copy(text = withLanes(it.text, words), ssml = null) else it })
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

    private val VERBS = setOf("Take", "Turn", "Keep", "Continue", "Merge", "Bear", "Exit", "Make", "Enter", "Go", "Stay", "Drive", "Head", "Use")

    /** "Take exit 12" becomes "take exit 12"; a road name like "I 30 West" keeps its capitals. */
    private fun String.lowercaseFirst() =
        if (substringBefore(' ') in VERBS) replaceFirstChar { it.lowercase(Locale.US) } else this
}
