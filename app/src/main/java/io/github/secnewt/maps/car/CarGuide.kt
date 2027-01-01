package io.github.secnewt.maps.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.coroutineScope
import io.github.secnewt.maps.nav.ActiveTrip
import io.github.secnewt.maps.nav.SharedTrip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Follows the phone's trip for as long as the car is connected: what to show now ([turn]), and
 * telling the car a route is running, which is what feeds its own spoken turns and the display
 * behind the wheel. Losing the car doesn't end the trip; it carries on on the phone.
 */
class CarGuide(private val carContext: CarContext, lifecycle: Lifecycle) {

    private val now = MutableStateFlow<CarTurn?>(null)
    val turn: StateFlow<CarTurn?> = now.asStateFlow()

    private val car = carContext.getCarService(NavigationManager::class.java)

    // The car library refuses updates once the car has stopped the route, so this is checked first.
    private var running = false

    init {
        car.setNavigationManagerCallback(object : NavigationManagerCallback {
            /** The car's own stop button, or another map app taking over. */
            override fun onStopNavigation() {
                running = false
                end()
            }
        })
        lifecycle.coroutineScope.launch { SharedTrip.current.collectLatest(::follow) }
        lifecycle.coroutineScope.launch {
            SharedTrip.arrivals.collect { place ->
                CarToast.makeText(carContext, if (place != null) "You've arrived at $place." else "You've arrived.", CarToast.LENGTH_LONG).show()
            }
        }
    }

    /** End the trip, on the phone as well. */
    fun end() {
        SharedTrip.current.value?.end?.invoke()
    }

    private suspend fun follow(trip: ActiveTrip?) {
        if (trip == null) {
            now.value = null
            if (running) car.navigationEnded()
            running = false
            return
        }
        car.navigationStarted()
        running = true
        trip.state.map { CarTurn.from(it) }.distinctUntilChanged().collect { turn ->
            now.value = turn
            if (turn != null && running) car.updateTrip(CarCards.trip(turn, trip.destination))
        }
    }
}
