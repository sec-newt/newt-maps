package io.github.secnewt.maps.nav

import com.stadiamaps.ferrostar.core.NavigationState
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** A trip under way: where it is now, where it's going, and how to end it from another screen. */
class ActiveTrip(
    val state: StateFlow<NavigationState>,
    /** "Home", or null when the place has no name. */
    val destination: String?,
    /** End the trip on the phone too. Call on the main thread. */
    val end: () -> Unit,
)

/**
 * The trip the phone is running, for the car's screen to show. The phone's map screen still owns
 * the trip; this is how the car finds it, in the same app, even with the phone locked. Nothing
 * here leaves the phone.
 */
object SharedTrip {
    private val running = MutableStateFlow<ActiveTrip?>(null)
    private val arrived = MutableSharedFlow<String?>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The trip under way, or null. */
    val current: StateFlow<ActiveTrip?> = running.asStateFlow()

    /** Where I've just arrived (its name, when it has one), once per trip. */
    val arrivals: SharedFlow<String?> = arrived.asSharedFlow()

    fun start(trip: ActiveTrip) {
        running.value = trip
    }

    /** The trip is over, [arrived] or stopped early. Does nothing when none is running. */
    fun finish(arrived: Boolean) {
        val trip = running.value ?: return
        running.value = null
        if (arrived) this.arrived.tryEmit(trip.destination)
    }
}
