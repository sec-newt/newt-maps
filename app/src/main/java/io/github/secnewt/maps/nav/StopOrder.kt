package io.github.secnewt.maps.nav

import io.github.secnewt.maps.search.PhotonSearch

/** Which stops a new route keeps when one more is added mid-trip. */
object StopOrder {
    private const val SAME_SPOT_MILES = 0.03 // about 50 m

    /**
     * The stops still ahead from Ferrostar's [remaining] waypoints, in order, without the
     * [destination] itself (the route adds that last). Ferrostar's list ends with the destination.
     */
    fun stillAhead(remaining: List<Pair<Double, Double>>, destination: Pair<Double, Double>): List<Pair<Double, Double>> =
        remaining.filterNot { PhotonSearch.miles(it.first, it.second, destination.first, destination.second) < SAME_SPOT_MILES }
}
