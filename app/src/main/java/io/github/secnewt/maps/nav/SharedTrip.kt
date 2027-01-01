package io.github.secnewt.maps.nav

import com.stadiamaps.ferrostar.core.NavigationState
import io.github.secnewt.maps.saved.SavedPlace
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** A trip under way: where it is now, where it's going, and what it was asked to avoid. */
class ActiveTrip(
    val state: StateFlow<NavigationState>,
    val destination: SavedPlace,
    val options: RouteOptions = RouteOptions(avoidTolls = false),
    /** Driving itself along the route, for trying it out without moving. */
    val practice: Boolean = false,
) {
    /** Set when it's over: true when it got there, false when it was stopped early. */
    var arrived = false
        internal set
}

/**
 * The trip under way, for the phone's map and the car's screen to show. Either can start or end
 * it ([Trips] does the work), and it carries on with the phone locked. Nothing here leaves the phone.
 */
object SharedTrip {
    private val running = MutableStateFlow<ActiveTrip?>(null)
    private val arrivedAt = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The trip under way, or null. */
    val current: StateFlow<ActiveTrip?> = running.asStateFlow()

    /** The name of where I've just arrived, once per trip. */
    val arrivals: SharedFlow<String> = arrivedAt.asSharedFlow()

    fun start(trip: ActiveTrip) {
        running.value = trip
    }

    /** The trip is over, [arrived] or stopped early. Does nothing when none is running. */
    fun finish(arrived: Boolean) {
        val trip = running.value ?: return
        trip.arrived = arrived
        running.value = null
        if (arrived) arrivedAt.tryEmit(trip.destination.name)
    }
}
