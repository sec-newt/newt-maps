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
import io.github.secnewt.maps.R

/**
 * The map with its buttons. The car draws the buttons; [CarMap] draws the map under them.
 * Every button works from a knob as well as by touch: [Action.PAN] is how a car without a
 * touchscreen moves the map.
 */
class CarMapScreen(carContext: CarContext, private val map: CarMap) : Screen(carContext) {

    override fun onGetTemplate(): Template =
        NavigationTemplate.Builder()
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.Builder().setTitle(WHERE_AM_I).setOnClickListener(::whereAmI).build())
                    .build(),
            )
            .setMapActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.PAN)
                    .addAction(iconAction(R.drawable.ic_car_zoom_in) { map.zoomBy(1.0) })
                    .addAction(iconAction(R.drawable.ic_car_zoom_out) { map.zoomBy(-1.0) })
                    .build(),
            )
            .build()

    private fun whereAmI() {
        val problem = map.whereAmI() ?: return
        CarToast.makeText(carContext, problem, CarToast.LENGTH_LONG).show()
    }

    private fun iconAction(@DrawableRes icon: Int, onClick: () -> Unit): Action =
        Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
            .setOnClickListener(onClick)
            .build()

    companion object {
        const val WHERE_AM_I = "Where am I"
    }
}
