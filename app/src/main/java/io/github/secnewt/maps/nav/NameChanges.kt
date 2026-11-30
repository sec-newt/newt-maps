package io.github.secnewt.maps.nav

import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep

/**
 * Leaves out the spots where the road only changes its name. Valhalla counts "US 75 becomes
 * I 45" as a turn, so for miles the card showed the road I was already on, and the real
 * exit after it came up only once that spot was passed. Here the step leading to a name
 * change is joined with the step after it, so the card and the voice go straight to the
 * next real move.
 *
 * A step's instructions describe the move at its end, so a step whose banner says "new name"
 * (going straight) is the one to join with the next.
 */
object NameChanges {

    /** Whether [step] ends where the road just changes its name and I keep going straight. */
    fun endsInNameChange(type: ManeuverType?, modifier: ManeuverModifier?): Boolean =
        type == ManeuverType.NEW_NAME && (modifier == null || modifier == ManeuverModifier.STRAIGHT)

    fun merge(route: Route): Route {
        val steps = route.steps.toMutableList()
        var i = 0
        var changed = false
        // Never the last step: there's nothing after it to join.
        while (i < steps.size - 1) {
            val banner = steps[i].visualInstructions.firstOrNull()?.primaryContent
            if (endsInNameChange(banner?.maneuverType, banner?.maneuverModifier)) {
                steps[i] = join(steps[i], steps[i + 1])
                steps.removeAt(i + 1)
                changed = true
                // Stay on i: the joined step may end in another name change.
            } else {
                i++
            }
        }
        return if (changed) route.copy(steps = steps) else route
    }

    /**
     * [a] then [b] as one step: [a]'s start (road, instruction), [b]'s end (signs and calls).
     * [a]'s own calls were about the name change, so they go, except its opening "Continue
     * for 10 miles", which [HighwayCalls] rewrites with the new length.
     */
    fun join(a: RouteStep, b: RouteStep): RouteStep {
        val distance = a.distance + b.distance
        // Signs and calls are placed by distance before the end of the step, so [b]'s stay
        // right. Only the first sign is stretched to the new start: Ferrostar shows nothing
        // until the first sign's distance is reached.
        val signs = b.visualInstructions.mapIndexed { index, sign ->
            if (index == 0) sign.copy(triggerDistanceBeforeManeuver = distance) else sign
        }
        val opening = a.spokenInstructions.filter { HighwayCalls.isContinueFor(it.text) }
            .map { it.copy(triggerDistanceBeforeManeuver = it.triggerDistanceBeforeManeuver + b.distance) }
        val offset = (a.geometry.size - 1).coerceAtLeast(0).toULong()
        return a.copy(
            // The two share the point where they meet.
            geometry = a.geometry + b.geometry.drop(1),
            distance = distance,
            duration = a.duration + b.duration,
            visualInstructions = signs,
            spokenInstructions = (opening + b.spokenInstructions).sortedByDescending { it.triggerDistanceBeforeManeuver },
            annotations = if (a.annotations != null && b.annotations != null) a.annotations!! + b.annotations!! else null,
            incidents = a.incidents + b.incidents.map { incident ->
                incident.copy(
                    geometryIndexStart = incident.geometryIndexStart + offset,
                    geometryIndexEnd = incident.geometryIndexEnd?.plus(offset),
                )
            },
        )
    }
}
