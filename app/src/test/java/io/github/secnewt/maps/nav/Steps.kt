package io.github.secnewt.maps.nav

import java.util.UUID
import uniffi.ferrostar.BoundingBox
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.ManeuverModifier
import uniffi.ferrostar.ManeuverType
import uniffi.ferrostar.Route
import uniffi.ferrostar.RouteStep
import uniffi.ferrostar.SpokenInstruction
import uniffi.ferrostar.VisualInstruction
import uniffi.ferrostar.VisualInstructionContent

/** Small hand-made route steps, shaped like what Ferrostar makes of Valhalla's answers. */
object Steps {

    fun step(
        road: String,
        meters: Double,
        type: ManeuverType,
        modifier: ManeuverModifier? = ManeuverModifier.STRAIGHT,
        sign: String = road,
        calls: List<Pair<Double, String>> = emptyList(),
        points: Int = 2,
    ) = RouteStep(
        geometry = List(points) { GeographicCoordinate(32.9, -96.7 + it * 0.001) },
        distance = meters,
        duration = meters / 25,
        roadName = road,
        exits = emptyList(),
        instruction = "Drive on $road.",
        visualInstructions = listOf(
            VisualInstruction(VisualInstructionContent(sign, type, modifier, null, null, emptyList()), null, null, meters),
        ),
        spokenInstructions = calls.map { (at, text) -> SpokenInstruction(text, null, at, UUID.randomUUID()) },
        annotations = null,
        incidents = emptyList(),
        drivingSide = null,
        roundaboutExitNumber = null,
    )

    fun route(vararg steps: RouteStep) = Route(
        geometry = steps.flatMap { it.geometry },
        bbox = BoundingBox(GeographicCoordinate(32.0, -97.0), GeographicCoordinate(33.0, -96.0)),
        distance = steps.sumOf { it.distance },
        waypoints = emptyList(),
        steps = steps.toList(),
    )
}
