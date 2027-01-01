package io.github.secnewt.maps.car

import androidx.annotation.DrawableRes
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import io.github.secnewt.maps.R
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The map with its buttons, and the turn and trip cards while a trip is running on the phone.
 * The car draws the buttons and cards; [CarMap] draws the map under them.
 * Every button works from a knob as well as by touch: [Action.PAN] is how a car without a
 * touchscreen moves the map.
 */
class CarMapScreen(carContext: CarContext, private val map: CarMap, private val guide: CarGuide) : Screen(carContext) {

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = map.loadSaved()
        })
        // Redrawn only when something shown changes.
        lifecycleScope.launch { combine(guide.turn, map.following) { turn, following -> turn to following }.collect { invalidate() } }
    }

    override fun onGetTemplate(): Template {
        val turn = guide.turn.value
        return NavigationTemplate.Builder()
            .setActionStrip(if (turn == null) mapButtons() else tripButtons())
            .setMapActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.PAN)
                    .addAction(iconAction(R.drawable.ic_car_zoom_in) { map.zoomBy(1.0) })
                    .addAction(iconAction(R.drawable.ic_car_zoom_out) { map.zoomBy(-1.0) })
                    .build(),
            )
            .apply {
                if (turn != null) {
                    setNavigationInfo(CarCards.routing(turn))
                    setDestinationTravelEstimate(CarCards.estimate(turn))
                }
            }
            .build()
    }

    private fun mapButtons() = ActionStrip.Builder()
        .addAction(wordAction(CarPlacesScreen.TITLE) { screenManager.push(CarPlacesScreen(carContext, map::here)) })
        .addAction(wordAction(WHERE_AM_I, ::whereAmI))
        .build()

    /**
     * Re-center only once the map has been moved away. No voice button: in a car without the
     * phone's sound, the car app speaks the turns itself, and a button here couldn't quiet it.
     */
    private fun tripButtons() = ActionStrip.Builder()
        .apply { if (!map.following.value) addAction(wordAction(RE_CENTER, ::whereAmI)) }
        // Gearslip leaves this out, going by the word, since it has its own X on the trip card.
        .addAction(wordAction(END, guide::end))
        .build()

    private fun whereAmI() {
        val problem = map.whereAmI() ?: return
        CarToast.makeText(carContext, problem, CarToast.LENGTH_LONG).show()
    }

    private fun wordAction(word: String, onClick: () -> Unit): Action =
        Action.Builder().setTitle(word).setOnClickListener(onClick).build()

    private fun iconAction(@DrawableRes icon: Int, onClick: () -> Unit): Action =
        Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
            .setOnClickListener(onClick)
            .build()

    companion object {
        const val WHERE_AM_I = "Where am I"
        const val RE_CENTER = "Re-center"
        const val END = "End"
    }
}
