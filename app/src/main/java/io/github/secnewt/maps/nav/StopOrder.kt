package io.github.secnewt.maps.nav

import io.github.secnewt.maps.search.PhotonSearch

/** Which stops a new route keeps when one more is added mid-trip. */
object StopOrder {
    /**
     * The stops still ahead from Ferrostar's [remaining] waypoints, in order, without the
     * destination: Ferrostar's list always ends with it, and the route adds it back last.
     */
    fun stillAhead(remaining: List<Pair<Double, Double>>): List<Pair<Double, Double>> = remaining.dropLast(1)

    /**
     * Where [stop] goes among the stops [ahead], from [here] on the way to [destination]: the
     * spot that adds the least extra distance, so a new stop never sends me back the way I came.
     */
    fun insert(here: Pair<Double, Double>, ahead: List<Pair<Double, Double>>, destination: Pair<Double, Double>, stop: Pair<Double, Double>): List<Pair<Double, Double>> {
        val legs = listOf(here) + ahead + listOf(destination)
        val best = (0 until legs.size - 1).minBy { i -> miles(legs[i], stop) + miles(stop, legs[i + 1]) - miles(legs[i], legs[i + 1]) }
        return ahead.toMutableList().apply { add(best, stop) }
    }

    private fun miles(a: Pair<Double, Double>, b: Pair<Double, Double>) = PhotonSearch.miles(a.first, a.second, b.first, b.second)
}
