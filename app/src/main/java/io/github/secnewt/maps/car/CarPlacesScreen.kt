package io.github.secnewt.maps.car

import android.Manifest
import android.content.pm.PackageManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.lifecycleScope
import io.github.secnewt.maps.nav.RouteProblem
import io.github.secnewt.maps.nav.SharedTrip
import io.github.secnewt.maps.nav.TripChoices
import io.github.secnewt.maps.nav.Trips
import io.github.secnewt.maps.saved.SavedPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home, saved and recent places. One tap finds the route and starts the trip: no second question
 * while driving, and a wrong tap is undone by ending the trip or going back. The list is the
 * phone's own; nothing can be added or changed here.
 */
class CarPlacesScreen(
    carContext: CarContext,
    private val here: () -> Pair<Double, Double>?,
    private val drive: suspend (SavedPlace) -> Unit = { driveTo(carContext, it) },
) : Screen(carContext) {

    private sealed interface Showing {
        data object Loading : Showing
        data class Places(val places: List<CarPlace>) : Showing
        data class Finding(val place: SavedPlace) : Showing
        data class Problem(val place: SavedPlace, val message: String) : Showing
    }

    private var showing: Showing = Showing.Loading
        set(value) {
            field = value
            invalidate()
        }

    init {
        lifecycleScope.launch {
            val limit = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
            val near = here()
            showing = Showing.Places(withContext(Dispatchers.IO) { CarPlaces.load(carContext, near, limit) })
        }
        // Back to the map as soon as a trip starts, from here or from the phone.
        lifecycleScope.launch {
            SharedTrip.current.first { it != null }
            screenManager.popToRoot()
        }
    }

    override fun onGetTemplate(): Template = when (val now = showing) {
        Showing.Loading -> ListTemplate.Builder().setHeader(header(TITLE)).setLoading(true).build()
        is Showing.Finding -> ListTemplate.Builder().setHeader(header("Finding a route to ${now.place.name}…")).setLoading(true).build()
        is Showing.Places -> ListTemplate.Builder().setHeader(header(TITLE)).setSingleList(rows(now.places)).build()
        is Showing.Problem -> MessageTemplate.Builder(now.message)
            .setHeader(header(now.place.name))
            .addAction(Action.Builder().setTitle(TRY_AGAIN).setOnClickListener { go(now.place) }.build())
            .build()
    }

    private fun header(title: String) = Header.Builder().setStartHeaderAction(Action.BACK).setTitle(title).build()

    private fun rows(places: List<CarPlace>) = ItemList.Builder()
        .setNoItemsMessage(NO_PLACES)
        .apply {
            places.forEach { (place, detail) ->
                addItem(
                    Row.Builder().setTitle(place.name.ifBlank { "Unnamed place" })
                        .apply { if (detail.isNotEmpty()) addText(detail) }
                        .setOnClickListener { go(place) }
                        .build(),
                )
            }
        }
        .build()

    private fun go(place: SavedPlace) {
        // A second tap before the car shows the first one's answer.
        if (showing is Showing.Finding) return
        showing = Showing.Finding(place)
        // Going back closes this screen, which drops the route being looked up.
        lifecycleScope.launch {
            try {
                drive(place)
            } catch (problem: RouteProblem) {
                showing = Showing.Problem(place, problem.message.orEmpty())
            }
        }
    }

    companion object {
        const val TITLE = "Places"
        const val TRY_AGAIN = "Try again"
        const val NO_PLACES = "No places yet. Save some in Newt Maps on the phone, and they'll show here."

        /** With the route choices and practice switch as last set on the phone. */
        private suspend fun driveTo(car: CarContext, place: SavedPlace) {
            if (car.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                throw RouteProblem(CarMap.ALLOW_LOCATION)
            }
            val options = withContext(Dispatchers.IO) { TripChoices.options(car) }
            // The car's connection keeps it, not this screen, which closes once the trip starts.
            val navigator = Trips.navigator(car.applicationContext, car)
            val route = navigator.route(place.lat, place.lng, options)
            Trips.start(car.applicationContext, navigator, route, place, options, TripChoices.practice(TripChoices.prefs(car)))
        }
    }
}
